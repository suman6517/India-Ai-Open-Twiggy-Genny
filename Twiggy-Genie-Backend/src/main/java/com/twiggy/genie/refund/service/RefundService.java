package com.twiggy.genie.refund.service;

import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.Refund;
import com.twiggy.genie.enums.OrderStatus;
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
import com.twiggy.genie.refund.dto.request.RefundHistoryRequest;
import com.twiggy.genie.refund.dto.response.CheckoutCancellationResponse;
import com.twiggy.genie.refund.dto.response.OrderCancellationResponse;
import com.twiggy.genie.refund.dto.response.RefundResponse;
import com.twiggy.genie.refund.mapper.RefundMapper;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import com.twiggy.genie.repository.RefundRepository;
import com.twiggy.genie.util.SearchSortResolver;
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

@Service
@RequiredArgsConstructor
@Slf4j
public class RefundService {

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
    private final RefundRepository refundRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final RefundMapper refundMapper;
    private final OrderService orderService;
    private final CheckoutService checkoutService;

    public OrderCancellationResponse cancelOrder(UUID userId,
                                                 UUID orderId,
                                                 CancelOrderRequest request) {
        String reason = reason(request.reason(), "Cancelled by customer");
        transactionTemplate.execute(status -> {
            prepareOrderCancellation(userId, orderId, reason);
            return null;
        });
        OrderDetailResponse order = orderService.detail(userId, orderId);
        return new OrderCancellationResponse(order, null);
    }

    public CheckoutCancellationResponse cancelCheckout(UUID userId,
                                                       UUID checkoutId,
                                                       CancelOrderRequest request) {
        String reason = reason(request.reason(), "Checkout cancelled by customer");
        transactionTemplate.execute(status -> {
            prepareCheckoutCancellation(userId, checkoutId, reason);
            return null;
        });
        return new CheckoutCancellationResponse(
                checkoutService.getCheckout(userId, checkoutId), null);
    }

    /**
     * Payment gateway is removed from the active workflow. Cancellations and
     * rejections do not create artificial refund records.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundPreparation prepareRefundForOrder(CustomerOrder order, String reason) {
        return null;
    }

    /**
     * No-op: payment gateway is removed from the active workflow.
     */
    public void executePreparedRefund(RefundPreparation preparation, String reason) {
        // Intentionally no-op. Historical refund records remain readable.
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

    private void prepareOrderCancellation(UUID userId,
                                          UUID orderId,
                                          String reason) {
        CustomerOrder order = customerOrderRepository
                .findByIdAndUserIdForUpdate(orderId, userId)
                .orElseThrow(OrderNotFoundException::new);
        OrderStatusPolicy.requireCustomerCancel(order.getStatus());
        Instant now = Instant.now();
        cancelOrderAndHistory(order, reason, now);
    }

    private void prepareCheckoutCancellation(UUID userId,
                                             UUID checkoutId,
                                             String reason) {
        checkoutGroupRepository.findByIdAndUserId(checkoutId, userId)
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
        for (CustomerOrder order : lockedOrders) {
            if (order.getStatus() != OrderStatus.CANCELLED) {
                cancelOrderAndHistory(order, reason, now);
            }
        }
    }

    private void cancelOrderAndHistory(CustomerOrder order, String reason, Instant now) {
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return;
        }
        OrderStatus from = order.getStatus();
        order.cancel(reason, now);
        orderStatusHistoryRepository.save(new com.twiggy.genie.entity.OrderStatusHistory(
                UUID.randomUUID(),
                order,
                from,
                OrderStatus.CANCELLED,
                com.twiggy.genie.enums.OrderActorType.CUSTOMER,
                order.getUser(),
                reason,
                now));
    }

    private static String reason(String requested, String fallback) {
        return requested == null || requested.isBlank() ? fallback : requested.trim();
    }

    public record RefundPreparation(UUID refundId, long amount, String razorpayPaymentId) {
    }
}
