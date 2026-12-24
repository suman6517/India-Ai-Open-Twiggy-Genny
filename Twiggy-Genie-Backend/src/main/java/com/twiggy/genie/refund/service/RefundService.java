package com.twiggy.genie.refund.service;

import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.entity.Refund;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.enums.RefundStatus;
import com.twiggy.genie.exception.CheckoutConflictException;
import com.twiggy.genie.exception.CheckoutNotFoundException;
import com.twiggy.genie.exception.InvalidOrderStateException;
import com.twiggy.genie.exception.OrderNotFoundException;
import com.twiggy.genie.exception.RefundConflictException;
import com.twiggy.genie.exception.RefundNotFoundException;
import com.twiggy.genie.order.dto.request.CancelOrderRequest;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.policy.OrderStatusPolicy;
import com.twiggy.genie.order.service.OrderService;
import com.twiggy.genie.payment.RazorpayClient;
import com.twiggy.genie.payment.RazorpayClient.RazorpayRefund;
import com.twiggy.genie.refund.dto.request.RefundHistoryRequest;
import com.twiggy.genie.refund.dto.response.CheckoutCancellationResponse;
import com.twiggy.genie.refund.dto.response.OrderCancellationResponse;
import com.twiggy.genie.refund.dto.response.RefundResponse;
import com.twiggy.genie.refund.mapper.RefundMapper;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import com.twiggy.genie.repository.PaymentAttemptRepository;
import com.twiggy.genie.repository.RefundRepository;
import com.twiggy.genie.util.SearchSortResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefundService {

    private static final List<RefundStatus> ACTIVE_REFUND_STATUSES =
            List.of(RefundStatus.PENDING, RefundStatus.PROCESSED);
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "id", "id",
            "createdat", "createdAt",
            "amount", "amount",
            "status", "status");
    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    private final TransactionTemplate transactionTemplate;
    private final CustomerOrderRepository customerOrderRepository;
    private final CheckoutGroupRepository checkoutGroupRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final RefundRepository refundRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final RazorpayClient razorpayClient;
    private final RefundMapper refundMapper;
    private final OrderService orderService;
    private final CheckoutService checkoutService;

    public OrderCancellationResponse cancelOrder(UUID userId,
                                                 UUID orderId,
                                                 CancelOrderRequest request) {
        String reason = reason(request.reason(), "Cancelled by customer");
        OrderCancelPreparation preparation = transactionTemplate.execute(
                status -> prepareOrderCancellation(userId, orderId, reason));
        if (preparation == null) {
            throw new RefundConflictException("Unable to prepare cancellation");
        }

        RefundResponse refund = null;
        if (preparation.refund() != null) {
            executeRefund(preparation.refund(), reason);
            refund = getRefund(userId, preparation.refund().refundId());
        }
        OrderDetailResponse order = orderService.detail(userId, orderId);
        return new OrderCancellationResponse(order, refund);
    }

    public CheckoutCancellationResponse cancelCheckout(UUID userId,
                                                       UUID checkoutId,
                                                       CancelOrderRequest request) {
        String reason = reason(request.reason(), "Checkout cancelled by customer");
        CheckoutCancelPreparation preparation = transactionTemplate.execute(
                status -> prepareCheckoutCancellation(userId, checkoutId, reason));
        if (preparation == null) {
            throw new RefundConflictException("Unable to prepare cancellation");
        }

        RefundResponse refund = null;
        if (preparation.refund() != null) {
            executeRefund(preparation.refund(), reason);
            refund = getRefund(userId, preparation.refund().refundId());
        }
        return new CheckoutCancellationResponse(
                checkoutService.getCheckout(userId, checkoutId), refund);
    }

    /**
     * Creates a pending refund for an order inside the caller's transaction.
     * Used by cancellation and restaurant rejection.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundPreparation prepareRefundForOrder(CustomerOrder order, String reason) {
        return prepareRefundForOrder(order, reason, Instant.now());
    }

    /**
     * Executes a previously persisted refund outside a database transaction.
     */
    public void executePreparedRefund(RefundPreparation preparation, String reason) {
        executeRefund(preparation, reason);
    }

    public PageResponse<RefundResponse> history(UUID userId, RefundHistoryRequest request) {
        Sort sort = SearchSortResolver.resolve(request.sort(), SORTABLE_FIELDS, DEFAULT_SORT);
        Page<Refund> page = refundRepository.findByUserId(
                userId, PageRequest.of(request.page(), request.size(), sort));
        List<RefundResponse> content = new ArrayList<>();
        for (Refund refund : page) {
            content.add(refundMapper.toResponse(refund));
        }
        return new PageResponse<>(
                List.copyOf(content),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast());
    }

    public RefundResponse getRefund(UUID userId, UUID refundId) {
        return refundRepository.findByIdAndUserId(refundId, userId)
                .map(refundMapper::toResponse)
                .orElseThrow(RefundNotFoundException::new);
    }

    public List<RefundResponse> getOrderRefunds(UUID userId, UUID orderId) {
        customerOrderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(OrderNotFoundException::new);
        List<RefundResponse> responses = new ArrayList<>();
        for (Refund refund : refundRepository
                .findByCustomerOrderIdAndUserIdOrderByCreatedAtAscIdAsc(orderId, userId)) {
            responses.add(refundMapper.toResponse(refund));
        }
        return List.copyOf(responses);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void applyWebhookEvent(String eventType, JsonNode refundEntity, Instant now) {
        String razorpayRefundId = refundEntity.path("id").asString(null);
        if (razorpayRefundId == null || razorpayRefundId.isBlank()) {
            return;
        }
        Refund snapshot = refundRepository.findByRazorpayRefundId(razorpayRefundId).orElse(null);
        if (snapshot == null) {
            String receipt = refundEntity.path("receipt").asString(null);
            if (receipt != null) {
                try {
                    snapshot = refundRepository.findById(UUID.fromString(receipt)).orElse(null);
                } catch (IllegalArgumentException ex) {
                    snapshot = null;
                }
            }
        }
        if (snapshot == null) {
            log.warn("Ignoring refund webhook for unknown Razorpay refund {}", razorpayRefundId);
            return;
        }
        paymentAttemptRepository.findByIdForUpdate(snapshot.getPaymentAttempt().getId());
        Refund refund = refundRepository.findByIdForUpdate(snapshot.getId()).orElse(null);
        if (refund == null) {
            return;
        }
        if (refund.getRazorpayRefundId() == null) {
            refund.attachRazorpayRefundId(razorpayRefundId, now);
        } else if (!refund.getRazorpayRefundId().equals(razorpayRefundId)) {
            log.warn("Refund webhook ID mismatch for refund {}", refund.getId());
            return;
        }
        long amount = refundEntity.path("amount").asLong(-1);
        String currency = refundEntity.path("currency").asString("");
        if (amount != refund.getAmount() || !currency.equals(refund.getCurrency())) {
            log.warn("Ignoring refund webhook with amount/currency mismatch for refund {}",
                    refund.getId());
            return;
        }

        RefundStatus status = mapWebhookStatus(eventType, refundEntity.path("status").asString(""));
        refund.applyStatus(status, "Razorpay refund failed", now);
    }

    private OrderCancelPreparation prepareOrderCancellation(UUID userId,
                                                             UUID orderId,
                                                             String reason) {
        CustomerOrder order = customerOrderRepository
                .findByIdAndUserIdForUpdate(orderId, userId)
                .orElseThrow(OrderNotFoundException::new);
        OrderStatusPolicy.requireCustomerCancel(order.getStatus());
        Instant now = Instant.now();

        RefundPreparation refundPreparation = prepareRefundForOrder(order, reason, now);
        cancelOrderAndHistory(order, reason, now);
        return new OrderCancelPreparation(orderId, refundPreparation);
    }

    private RefundPreparation prepareRefundForOrder(CustomerOrder order,
                                                    String reason,
                                                    Instant now) {
        PaymentAttempt paidAttempt = paymentAttemptRepository
                .findByCheckoutGroupIdAndStatusInForUpdate(
                        order.getCheckoutGroup().getId(), List.of(PaymentStatus.PAID))
                .orElse(null);
        if (paidAttempt == null) {
            return null;
        }
        if (paidAttempt.getRazorpayPaymentId() == null) {
            throw new RefundConflictException("Captured payment has no payment ID");
        }
        long alreadyRefunded = refundRepository.sumAmountByPaymentAttemptAndStatusIn(
                paidAttempt.getId(), ACTIVE_REFUND_STATUSES);
        long remaining = paidAttempt.getAmount() - alreadyRefunded;
        long requested = toPaise(order.getGrandTotal());
        if (remaining <= 0) {
            throw new RefundConflictException("No refundable amount remains");
        }
        if (requested > remaining) {
            throw new RefundConflictException(
                    "Refund would exceed the remaining captured amount");
        }

        Refund refund = new Refund(
                UUID.randomUUID(),
                paidAttempt,
                order.getCheckoutGroup(),
                order,
                order.getUser(),
                requested,
                paidAttempt.getCurrency(),
                RefundStatus.PENDING,
                reason,
                now,
                now);
        try {
            refundRepository.saveAndFlush(refund);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new RefundConflictException("A refund already exists for this order");
        }
        return new RefundPreparation(
                refund.getId(), requested, paidAttempt.getRazorpayPaymentId());
    }

    private CheckoutCancelPreparation prepareCheckoutCancellation(UUID userId,
                                                                  UUID checkoutId,
                                                                  String reason) {
        CheckoutGroup group = checkoutGroupRepository.findByIdAndUserId(checkoutId, userId)
                .orElseThrow(CheckoutNotFoundException::new);
        List<CustomerOrder> orders = customerOrderRepository
                .findByCheckoutGroupIdOrderByCreatedAtAscIdAsc(checkoutId);
        if (orders.isEmpty()) {
            throw new CheckoutConflictException("Checkout has no orders");
        }

        List<UUID> orderIds = new ArrayList<>();
        for (CustomerOrder order : orders) {
            orderIds.add(order.getId());
        }
        orderIds.sort(Comparator.naturalOrder());

        List<CustomerOrder> lockedOrders = new ArrayList<>();
        for (UUID orderId : orderIds) {
            lockedOrders.add(customerOrderRepository
                    .findByIdAndUserIdForUpdate(orderId, userId)
                    .orElseThrow(OrderNotFoundException::new));
        }
        for (CustomerOrder order : lockedOrders) {
            if (order.getStatus() != OrderStatus.CANCELLED
                    && !OrderStatusPolicy.canCustomerCancel(order.getStatus())) {
                throw new InvalidOrderStateException(
                        "Checkout contains an order that can no longer be cancelled");
            }
        }

        Instant now = Instant.now();
        RefundPreparation refundPreparation = prepareFullRefund(group, reason, now);
        for (CustomerOrder order : lockedOrders) {
            if (order.getStatus() != OrderStatus.CANCELLED) {
                cancelOrderAndHistory(order, reason, now);
            }
        }
        return new CheckoutCancelPreparation(checkoutId, refundPreparation);
    }

    private RefundPreparation prepareFullRefund(CheckoutGroup group,
                                                String reason,
                                                Instant now) {
        PaymentAttempt paidAttempt = paymentAttemptRepository
                .findByCheckoutGroupIdAndStatusInForUpdate(
                        group.getId(), List.of(PaymentStatus.PAID))
                .orElse(null);
        if (paidAttempt == null) {
            return null;
        }
        if (paidAttempt.getRazorpayPaymentId() == null) {
            throw new RefundConflictException("Captured payment has no payment ID");
        }
        long pendingRefunds = refundRepository.sumAmountByPaymentAttemptAndStatusIn(
                paidAttempt.getId(), List.of(RefundStatus.PENDING));
        if (pendingRefunds > 0) {
            throw new RefundConflictException(
                    "A refund is still pending; retry full cancellation after it settles");
        }
        long processedRefunds = refundRepository.sumAmountByPaymentAttemptAndStatusIn(
                paidAttempt.getId(), List.of(RefundStatus.PROCESSED));
        long remaining = paidAttempt.getAmount() - processedRefunds;
        if (remaining <= 0) {
            return null;
        }

        Refund refund = new Refund(
                UUID.randomUUID(),
                paidAttempt,
                group,
                null,
                paidAttempt.getUser(),
                remaining,
                paidAttempt.getCurrency(),
                RefundStatus.PENDING,
                reason,
                now,
                now);
        try {
            refundRepository.saveAndFlush(refund);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new RefundConflictException(
                    "A checkout refund already exists or is pending");
        }
        return new RefundPreparation(
                refund.getId(), remaining, paidAttempt.getRazorpayPaymentId());
    }

    private void cancelOrderAndHistory(CustomerOrder order, String reason, Instant now) {
        OrderStatus previousStatus = order.getStatus();
        order.cancel(reason, now);
        orderStatusHistoryRepository.save(new OrderStatusHistory(
                UUID.randomUUID(),
                order,
                previousStatus,
                OrderStatus.CANCELLED,
                OrderActorType.CUSTOMER,
                order.getUser(),
                reason,
                now));
    }

    private void executeRefund(RefundPreparation preparation, String reason) {
        RazorpayRefund razorpayRefund;
        try {
            razorpayRefund = razorpayClient.createRefund(
                    preparation.razorpayPaymentId(),
                    preparation.amount(),
                    preparation.refundId().toString(),
                    reason);
        } catch (com.twiggy.genie.exception.RazorpayRefundException ex) {
            transactionTemplate.executeWithoutResult(status ->
                    recordRefundFailure(preparation.refundId(), ex));
            throw ex;
        }
        transactionTemplate.executeWithoutResult(status ->
                applyRazorpayRefund(preparation.refundId(), razorpayRefund));
    }

    private void recordRefundFailure(UUID refundId,
                                     com.twiggy.genie.exception.RazorpayRefundException ex) {
        Refund refund = lockRefundWithAttempt(refundId);
        if (refund == null || refund.getStatus() == RefundStatus.PROCESSED) {
            return;
        }
        Instant now = Instant.now();
        if (ex.isUncertain()) {
            refund.recordFailureReason(
                    "Refund outcome unknown; reconciliation required", now);
        } else {
            refund.applyStatus(RefundStatus.FAILED, ex.getMessage(), now);
        }
    }

    private void applyRazorpayRefund(UUID refundId, RazorpayRefund razorpayRefund) {
        Refund refund = lockRefundWithAttempt(refundId);
        if (refund == null || refund.getStatus() == RefundStatus.PROCESSED) {
            return;
        }
        Instant now = Instant.now();
        refund.attachRazorpayRefundId(razorpayRefund.id(), now);
        if (razorpayRefund.paymentId() != null
                && !razorpayRefund.paymentId().equals(
                        refund.getPaymentAttempt().getRazorpayPaymentId())) {
            refund.applyStatus(RefundStatus.FAILED,
                    "Razorpay refund belongs to another payment", now);
            return;
        }
        if (razorpayRefund.amount() != refund.getAmount()
                || !razorpayRefund.currency().equals(refund.getCurrency())) {
            refund.applyStatus(RefundStatus.FAILED,
                    "Razorpay refund amount or currency mismatch", now);
            return;
        }
        if (razorpayRefund.isProcessed()) {
            refund.applyStatus(RefundStatus.PROCESSED, null, now);
        } else if (razorpayRefund.isFailed()) {
            refund.applyStatus(RefundStatus.FAILED, "Razorpay refund failed", now);
        } else {
            refund.applyStatus(RefundStatus.PENDING, null, now);
        }
    }

    private Refund lockRefundWithAttempt(UUID refundId) {
        Refund snapshot = refundRepository.findById(refundId).orElse(null);
        if (snapshot == null) {
            return null;
        }
        paymentAttemptRepository.findByIdForUpdate(snapshot.getPaymentAttempt().getId());
        return refundRepository.findByIdForUpdate(refundId).orElse(null);
    }

    private RefundStatus mapWebhookStatus(String eventType, String razorpayStatus) {
        if ("refund.processed".equals(eventType)) {
            return RefundStatus.PROCESSED;
        }
        if ("refund.failed".equals(eventType)) {
            return RefundStatus.FAILED;
        }
        if ("processed".equals(razorpayStatus)) {
            return RefundStatus.PROCESSED;
        }
        if ("failed".equals(razorpayStatus)) {
            return RefundStatus.FAILED;
        }
        return RefundStatus.PENDING;
    }

    private static long toPaise(BigDecimal amount) {
        try {
            long paise = amount.movePointRight(2)
                    .setScale(0, RoundingMode.UNNECESSARY)
                    .longValueExact();
            if (paise <= 0) {
                throw new RefundConflictException("Refund amount must be positive");
            }
            return paise;
        } catch (ArithmeticException ex) {
            throw new RefundConflictException("Refund amount is invalid");
        }
    }

    private static String reason(String requested, String fallback) {
        return requested == null || requested.isBlank() ? fallback : requested.trim();
    }

    public record RefundPreparation(UUID refundId, long amount, String razorpayPaymentId) {
    }

    private record OrderCancelPreparation(UUID orderId, RefundPreparation refund) {
    }

    private record CheckoutCancelPreparation(UUID checkoutId, RefundPreparation refund) {
    }
}
