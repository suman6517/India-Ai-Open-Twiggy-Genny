package com.twiggy.genie.restaurant.service;

import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import com.twiggy.genie.exception.OrderNotFoundException;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.mapper.OrderMapper;
import com.twiggy.genie.order.policy.OrderStatusPolicy;
import com.twiggy.genie.order.service.OrderLifecycleService;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import com.twiggy.genie.refund.service.RefundService;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.restaurant.dto.request.RejectOrderRequest;
import com.twiggy.genie.restaurant.dto.request.RestaurantOrderSearchRequest;
import com.twiggy.genie.restaurant.dto.request.UpdateOrderStatusRequest;
import com.twiggy.genie.restaurant.dto.response.RestaurantOrderSummaryResponse;
import com.twiggy.genie.util.SearchSortResolver;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantOrderService {

    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "id", "id",
            "createdat", "createdAt",
            "grandtotal", "grandTotal",
            "status", "status");
    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    private final CustomerOrderRepository customerOrderRepository;
    private final RestaurantRepository restaurantRepository;
    private final AppUserRepository appUserRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderLifecycleService orderLifecycleService;
    private final OrderMapper orderMapper;
    private final RefundService refundService;
    private final TransactionTemplate transactionTemplate;

    public PageResponse<RestaurantOrderSummaryResponse> list(
            UUID userId, String restaurantId, RestaurantOrderSearchRequest request) {
        requireOperator(userId, restaurantId);
        Sort sort = SearchSortResolver.resolve(request.sort(), SORTABLE_FIELDS, DEFAULT_SORT);
        Page<CustomerOrder> page = customerOrderRepository.findForRestaurant(
                restaurantId, request.status(), PageRequest.of(request.page(), request.size(), sort));
        List<RestaurantOrderSummaryResponse> content = new ArrayList<>();
        for (CustomerOrder order : page) {
            content.add(new RestaurantOrderSummaryResponse(
                    order.getId(),
                    order.getCheckoutGroup().getId(),
                    order.getRestaurant().getId(),
                    order.getRestaurantNameSnapshot(),
                    order.getStatus(),
                    order.getPaymentStatus(),
                    order.getItemTotal(),
                    order.getDeliveryFee(),
                    order.getTaxes(),
                    order.getGrandTotal(),
                    order.getCurrency(),
                    order.getPlacedAt()));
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

    public OrderDetailResponse detail(UUID userId, String restaurantId, UUID orderId) {
        requireOperator(userId, restaurantId);
        CustomerOrder order = customerOrderRepository
                .findDetailByIdAndRestaurantId(orderId, restaurantId)
                .orElseThrow(OrderNotFoundException::new);
        return toDetail(order);
    }

    @Transactional
    public OrderDetailResponse accept(UUID userId, String restaurantId, UUID orderId) {
        return transition(userId, restaurantId, orderId, OrderStatus.ACCEPTED,
                "Restaurant accepted order");
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderDetailResponse reject(UUID userId,
                                      String restaurantId,
                                      UUID orderId,
                                      RejectOrderRequest request) {
        String reason = request.reason() == null ? "Rejected by restaurant" : request.reason();
        RejectionPreparation preparation = transactionTemplate.execute(status -> {
            requireOperator(userId, restaurantId);
            CustomerOrder order = customerOrderRepository
                    .findByIdAndRestaurantIdForUpdate(orderId, restaurantId)
                    .orElseThrow(OrderNotFoundException::new);
            OrderStatusPolicy.requireRestaurantTransition(order.getStatus(), OrderStatus.REJECTED);
            RefundService.RefundPreparation refundPreparation =
                    refundService.prepareRefundForOrder(order, reason);
            AppUser actor = appUserRepository.getReferenceById(userId);
            Instant now = Instant.now();
            orderLifecycleService.transition(order, OrderStatus.REJECTED,
                    OrderActorType.RESTAURANT, actor, reason, now);
            return new RejectionPreparation(refundPreparation);
        });
        if (preparation != null && preparation.refund() != null) {
            refundService.executePreparedRefund(preparation.refund(), reason);
        }
        return detail(userId, restaurantId, orderId);
    }

    @Transactional
    public OrderDetailResponse updateStatus(UUID userId,
                                            String restaurantId,
                                            UUID orderId,
                                            UpdateOrderStatusRequest request) {
        OrderStatus target = request.status();
        if (target != OrderStatus.PREPARING
                && target != OrderStatus.OUT_FOR_DELIVERY
                && target != OrderStatus.DELIVERED) {
            throw new InvalidOrderStateException(
                    "Restaurants may only move orders to PREPARING, OUT_FOR_DELIVERY or DELIVERED");
        }
        return transition(userId, restaurantId, orderId, target,
                "Restaurant changed status to " + target);
    }

    private OrderDetailResponse transition(UUID userId,
                                           String restaurantId,
                                           UUID orderId,
                                           OrderStatus target,
                                           String note) {
        requireOperator(userId, restaurantId);
        CustomerOrder order = customerOrderRepository
                .findByIdAndRestaurantIdForUpdate(orderId, restaurantId)
                .orElseThrow(OrderNotFoundException::new);
        OrderStatusPolicy.requireRestaurantTransition(order.getStatus(), target);
        AppUser actor = appUserRepository.getReferenceById(userId);
        Instant now = Instant.now();
        orderLifecycleService.transition(
                order, target, OrderActorType.RESTAURANT, actor, note, now);
        return toDetail(order);
    }

    private void requireOperator(UUID userId, String restaurantId) {
        if (!restaurantRepository.isOperatorForRestaurant(userId, restaurantId)) {
            throw new AccessDeniedException("Restaurant access denied");
        }
    }

    private OrderDetailResponse toDetail(CustomerOrder order) {
        return orderMapper.toDetail(
                order,
                orderItemRepository.findByOrderIdOrderByIdAsc(order.getId()),
                orderStatusHistoryRepository.findByOrderIdOrderByHistorySequenceAsc(
                        order.getId()));
    }

    private record RejectionPreparation(RefundService.RefundPreparation refund) {
    }
}
