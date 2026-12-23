package com.twiggy.genie.payment;

import com.twiggy.genie.checkout.service.CheckoutFulfillmentService;
import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.entity.PaymentWebhookEvent;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.exception.PaymentVerificationException;
import com.twiggy.genie.refund.service.RefundService;
import com.twiggy.genie.repository.PaymentAttemptRepository;
import com.twiggy.genie.repository.PaymentWebhookEventRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentWebhookService {

    private final PaymentAttemptRepository paymentAttemptRepository;
    private final PaymentWebhookEventRepository paymentWebhookEventRepository;
    private final RazorpayProperties razorpayProperties;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final CheckoutFulfillmentService checkoutFulfillmentService;
    private final RefundService refundService;

    public void handle(byte[] rawBody, String signature, String eventIdHeader) {
        if (signature == null || signature.isBlank()) {
            throw new PaymentVerificationException("Missing webhook signature");
        }
        String expected = PaymentService.hmacSha256Hex(
                new String(rawBody, StandardCharsets.UTF_8),
                razorpayProperties.webhookSecret());
        if (!PaymentService.constantTimeEquals(expected, signature)) {
            throw new PaymentVerificationException("Invalid webhook signature");
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody);
        } catch (RuntimeException ex) {
            throw new PaymentVerificationException("Malformed webhook payload");
        }
        String eventType = payload.path("event").asString("unknown");
        if (eventType.length() > 80) {
            eventType = eventType.substring(0, 80);
        }
        String eventId = eventIdHeader;
        if (eventId == null || eventId.isBlank() || eventId.length() > 100) {
            eventId = sha256Hex(rawBody);
        }
        if (paymentWebhookEventRepository.existsById(eventId)) {
            return;
        }

        String finalEventId = eventId;
        String finalEventType = eventType;
        try {
            transactionTemplate.executeWithoutResult(status ->
                    processEvent(finalEventId, finalEventType, payload));
        } catch (DataIntegrityViolationException ex) {
            String detail = ex.getMostSpecificCause().getMessage();
            if (detail != null && detail.contains("pk_payment_webhook_events")) {
                log.info("Ignoring duplicate Razorpay webhook event {}", finalEventId);
                return;
            }
            throw ex;
        }
    }

    private void processEvent(String eventId, String eventType, JsonNode payload) {
        Instant now = Instant.now();
        PaymentWebhookEvent event = new PaymentWebhookEvent(eventId, eventType, now);
        paymentWebhookEventRepository.saveAndFlush(event);

        JsonNode paymentEntity = payload.path("payload").path("payment").path("entity");
        if (!paymentEntity.isMissingNode() && paymentEntity.hasNonNull("order_id")) {
            processPaymentEvent(eventType, paymentEntity, now);
        }
        JsonNode refundEntity = payload.path("payload").path("refund").path("entity");
        if (!refundEntity.isMissingNode() && refundEntity.hasNonNull("id")) {
            refundService.applyWebhookEvent(eventType, refundEntity, now);
        }
        event.markProcessed(Instant.now());
    }

    private void processPaymentEvent(String eventType, JsonNode paymentEntity, Instant now) {
        String orderId = paymentEntity.get("order_id").asString();
        PaymentAttempt attempt = paymentAttemptRepository
                .findByRazorpayOrderIdForUpdate(orderId)
                .orElse(null);
        if (attempt == null) {
            log.warn("Ignoring Razorpay webhook for unknown order {}", orderId);
            return;
        }

        if ("payment.captured".equals(eventType)) {
            long amount = paymentEntity.path("amount").asLong(-1);
            String currency = paymentEntity.path("currency").asString("");
            if (amount != attempt.getAmount() || !currency.equals(attempt.getCurrency())) {
                log.warn("Ignoring Razorpay webhook with amount/currency mismatch for order {}",
                        orderId);
                return;
            }
            String paymentId = paymentEntity.path("id").asString(null);
            if (paymentId == null || paymentId.isBlank()) {
                log.warn("Ignoring captured Razorpay webhook without a payment id for order {}",
                        orderId);
                return;
            }
            if (attempt.getStatus() != PaymentStatus.PAID) {
                attempt.markPaid(paymentId, now);
            }
            checkoutFulfillmentService.fulfillIfNeeded(attempt.getCheckoutGroup().getId());
        } else if ("payment.failed".equals(eventType)) {
            // The entity ignores this when the attempt is already PAID, so a
            // delayed failure cannot overwrite a captured payment.
            attempt.markFailed("Razorpay payment failed", now);
        }
    }

    private static String sha256Hex(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
