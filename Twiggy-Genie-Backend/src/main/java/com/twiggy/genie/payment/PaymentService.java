package com.twiggy.genie.payment;

import com.twiggy.genie.checkout.service.CheckoutFulfillmentService;
import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.exception.CheckoutNotFoundException;
import com.twiggy.genie.exception.PaymentConflictException;
import com.twiggy.genie.exception.PaymentNotFoundException;
import com.twiggy.genie.exception.PaymentVerificationException;
import com.twiggy.genie.exception.RazorpayGatewayException;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.payment.RazorpayClient.RazorpayOrder;
import com.twiggy.genie.payment.RazorpayClient.RazorpayPayment;
import com.twiggy.genie.payment.dto.request.VerifyPaymentRequest;
import com.twiggy.genie.payment.dto.response.PaymentDetailsResponse;
import com.twiggy.genie.payment.dto.response.PaymentOrderResponse;
import com.twiggy.genie.payment.dto.response.PaymentVerificationResponse;
import com.twiggy.genie.payment.mapper.PaymentMapper;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.PaymentAttemptRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private static final List<PaymentStatus> ACTIVE_STATUSES =
            List.of(PaymentStatus.PENDING, PaymentStatus.PAID);
    private static final Duration PAYMENT_TIMEOUT = Duration.ofMinutes(15);

    private final PaymentAttemptRepository paymentAttemptRepository;
    private final CheckoutGroupRepository checkoutGroupRepository;
    private final RazorpayClient razorpayClient;
    private final RazorpayProperties razorpayProperties;
    private final TransactionTemplate transactionTemplate;
    private final CheckoutFulfillmentService checkoutFulfillmentService;
    private final CheckoutService checkoutService;
    private final PaymentMapper paymentMapper;

    public PaymentOrderResponse createPayment(UUID userId, UUID checkoutId) {
        PaymentPreparation preparation = transactionTemplate.execute(
                status -> preparePayment(userId, checkoutId));
        if (preparation == null) {
            throw new PaymentConflictException("Unable to prepare payment");
        }

        RazorpayOrder order;
        try {
            order = razorpayClient.createOrder(
                    preparation.amount, preparation.currency, preparation.paymentId.toString());
        } catch (RazorpayGatewayException ex) {
            transactionTemplate.executeWithoutResult(status ->
                    failAttempt(preparation.paymentId, ex.getMessage()));
            throw ex;
        }

        try {
            transactionTemplate.executeWithoutResult(status ->
                    attachOrderId(preparation.paymentId, order.id()));
        } catch (RuntimeException ex) {
            transactionTemplate.executeWithoutResult(status ->
                    failAttempt(preparation.paymentId, "Unable to store Razorpay order"));
            throw ex;
        }

        return new PaymentOrderResponse(
                preparation.paymentId,
                order.id(),
                razorpayProperties.keyId(),
                preparation.amount,
                preparation.currency,
                preparation.checkoutId);
    }

    public PaymentVerificationResponse verifyPayment(UUID userId, VerifyPaymentRequest request) {
        PaymentAttempt attempt = paymentAttemptRepository
                .findByRazorpayOrderId(request.razorpayOrderId())
                .orElseThrow(PaymentNotFoundException::new);
        if (!attempt.getUser().getId().equals(userId)) {
            throw new PaymentNotFoundException();
        }
        verifyPaymentSignature(
                request.razorpayOrderId(), request.razorpayPaymentId(), request.razorpaySignature());

        RazorpayPayment payment = razorpayClient.fetchPayment(request.razorpayPaymentId());
        validatePayment(attempt, request, payment);

        PaymentStatus status = transactionTemplate.execute(
                transactionStatus -> completePaymentAndFulfill(attempt.getId(), payment.id()));
        CheckoutDetailResponse checkout = checkoutService.getCheckout(
                userId, attempt.getCheckoutGroup().getId());
        return new PaymentVerificationResponse(
                attempt.getId(), status == null ? PaymentStatus.PENDING : status, checkout);
    }

    public PaymentDetailsResponse getPayment(UUID userId, UUID paymentId) {
        PaymentAttempt attempt = paymentAttemptRepository.findByIdAndUserId(paymentId, userId)
                .orElseThrow(PaymentNotFoundException::new);
        return paymentMapper.toDetails(attempt);
    }

    private PaymentPreparation preparePayment(UUID userId, UUID checkoutId) {
        CheckoutGroup group = checkoutGroupRepository.findByIdAndUserId(checkoutId, userId)
                .orElseThrow(CheckoutNotFoundException::new);
        if (group.getOrdersCreatedAt() != null) {
            throw new PaymentConflictException("Checkout has already been paid and fulfilled");
        }
        Instant now = Instant.now();
        Optional<PaymentAttempt> activeAttempt = paymentAttemptRepository
                .findByCheckoutGroupIdAndStatusInForUpdate(checkoutId, ACTIVE_STATUSES);
        if (activeAttempt.isPresent()) {
            PaymentAttempt attempt = activeAttempt.get();
            if (attempt.getStatus() == PaymentStatus.PENDING
                    && attempt.getCreatedAt().isBefore(now.minus(PAYMENT_TIMEOUT))) {
                attempt.markFailed("Payment attempt expired", now);
                paymentAttemptRepository.flush();
            } else {
                throw new PaymentConflictException(
                        "A payment attempt already exists for this checkout");
            }
        }
        long amount = toPaise(group.getGrandTotal());
        PaymentAttempt attempt = new PaymentAttempt(
                UUID.randomUUID(),
                group,
                group.getUser(),
                amount,
                group.getCurrency(),
                PaymentStatus.PENDING,
                now,
                now);
        try {
            paymentAttemptRepository.saveAndFlush(attempt);
        } catch (DataIntegrityViolationException ex) {
            String detail = ex.getMostSpecificCause().getMessage();
            if (detail != null && detail.contains("uk_payment_attempts_checkout_active")) {
                throw new PaymentConflictException(
                        "A payment attempt already exists for this checkout");
            }
            throw ex;
        }
        return new PaymentPreparation(
                attempt.getId(), checkoutId, amount, group.getCurrency());
    }

    private void attachOrderId(UUID paymentId, String razorpayOrderId) {
        PaymentAttempt attempt = paymentAttemptRepository.findByIdForUpdate(paymentId)
                .orElseThrow(PaymentNotFoundException::new);
        if (attempt.getStatus() != PaymentStatus.PENDING) {
            throw new PaymentConflictException("Payment attempt is no longer pending");
        }
        attempt.attachRazorpayOrderId(razorpayOrderId, Instant.now());
    }

    private void failAttempt(UUID paymentId, String reason) {
        PaymentAttempt attempt = paymentAttemptRepository.findByIdForUpdate(paymentId)
                .orElse(null);
        if (attempt != null && attempt.getStatus() == PaymentStatus.PENDING) {
            attempt.markFailed(reason, Instant.now());
        }
    }

    private PaymentStatus completePaymentAndFulfill(UUID paymentId, String razorpayPaymentId) {
        PaymentAttempt attempt = paymentAttemptRepository.findByIdForUpdate(paymentId)
                .orElseThrow(PaymentNotFoundException::new);
        if (attempt.getStatus() == PaymentStatus.PAID) {
            if (attempt.getRazorpayPaymentId() != null
                    && !attempt.getRazorpayPaymentId().equals(razorpayPaymentId)) {
                throw new PaymentConflictException(
                        "Payment attempt already completed with another payment");
            }
        } else {
            attempt.markPaid(razorpayPaymentId, Instant.now());
        }
        // Same transaction: a fulfillment failure rolls back a first-time PAID
        // transition, so a retry can recover instead of stranding the payment.
        checkoutFulfillmentService.fulfillIfNeeded(attempt.getCheckoutGroup().getId());
        return PaymentStatus.PAID;
    }

    private void validatePayment(PaymentAttempt attempt,
                                 VerifyPaymentRequest request,
                                 RazorpayPayment payment) {
        if (!payment.id().equals(request.razorpayPaymentId())) {
            throw new PaymentVerificationException("Razorpay payment ID does not match");
        }
        if (payment.orderId() == null
                || !payment.orderId().equals(attempt.getRazorpayOrderId())) {
            throw new PaymentVerificationException("Payment does not belong to this order");
        }
        if (payment.amount() != attempt.getAmount()) {
            throw new PaymentVerificationException("Payment amount does not match");
        }
        if (!payment.currency().equals(attempt.getCurrency())) {
            throw new PaymentVerificationException("Payment currency does not match");
        }
        if (!payment.isCaptured()) {
            if ("failed".equals(payment.status())) {
                transactionTemplate.executeWithoutResult(status ->
                        failAttempt(attempt.getId(), "Razorpay payment failed"));
            }
            throw new PaymentVerificationException("Payment has not been captured");
        }
    }

    private void verifyPaymentSignature(String orderId, String paymentId, String signature) {
        String expected = hmacSha256Hex(
                orderId + "|" + paymentId, razorpayProperties.keySecret());
        if (!constantTimeEquals(expected, signature)) {
            throw new PaymentVerificationException("Invalid payment signature");
        }
    }

    private static long toPaise(BigDecimal amount) {
        try {
            long paise = amount.movePointRight(2)
                    .setScale(0, RoundingMode.UNNECESSARY)
                    .longValueExact();
            if (paise <= 0) {
                throw new PaymentConflictException("Checkout amount must be positive");
            }
            return paise;
        } catch (ArithmeticException ex) {
            throw new PaymentConflictException("Checkout amount is not payable");
        }
    }

    static String hmacSha256Hex(String value, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", ex);
        }
    }

    static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private record PaymentPreparation(
            UUID paymentId, UUID checkoutId, long amount, String currency) {
    }
}
