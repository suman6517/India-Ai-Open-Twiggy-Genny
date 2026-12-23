package com.twiggy.genie.order.service;

import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.OrderNotFoundException;
import com.twiggy.genie.order.dto.request.CancelOrderRequest;
import com.twiggy.genie.order.dto.request.OrderHistoryRequest;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.dto.response.OrderHistoryResponse;
import com.twiggy.genie.order.mapper.OrderMapper;
import com.twiggy.genie.order.policy.OrderStatusPolicy;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import com.twiggy.genie.util.SearchSortResolver;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "id", "id",
            "createdat", "createdAt",
            "grandtotal", "grandTotal");
    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    private final CustomerOrderRepository customerOrderRepository;
    private final CheckoutGroupRepository checkoutGroupRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderMapper orderMapper;

    public PageResponse<OrderHistoryResponse> history(UUID userId, OrderHistoryRequest request) {
        Sort sort = SearchSortResolver.resolve(request.sort(), SORTABLE_FIELDS, DEFAULT_SORT);
        Page<CheckoutGroup> groups = checkoutGroupRepository.findByUserId(
                userId, PageRequest.of(request.page(), request.size(), sort));
        List<UUID> groupIds = new ArrayList<>();
        for (CheckoutGroup group : groups) {
            groupIds.add(group.getId());
        }

        Map<UUID, List<CustomerOrder>> ordersByGroup = new HashMap<>();
        Map<UUID, Long> itemCounts = new HashMap<>();
        if (!groupIds.isEmpty()) {
            List<CustomerOrder> orders = customerOrderRepository
                    .findByCheckoutGroupIdInOrderByCreatedAtAscIdAsc(groupIds);
            List<UUID> orderIds = new ArrayList<>();
            for (CustomerOrder order : orders) {
                UUID groupId = order.getCheckoutGroup().getId();
                List<CustomerOrder> groupOrders = ordersByGroup.get(groupId);
                if (groupOrders == null) {
                    groupOrders = new ArrayList<>();
                    ordersByGroup.put(groupId, groupOrders);
                }
                groupOrders.add(order);
                orderIds.add(order.getId());
            }
            if (!orderIds.isEmpty()) {
                for (OrderItemRepository.OrderItemSummary summary
                        : orderItemRepository.summarizeByOrderIds(orderIds)) {
                    itemCounts.put(summary.getOrderId(), summary.getItemCount());
                }
            }
        }

        List<OrderHistoryResponse> content = new ArrayList<>();
        for (CheckoutGroup group : groups) {
            content.add(orderMapper.toHistory(
                    group,
                    ordersByGroup.getOrDefault(group.getId(), List.of()),
                    itemCounts));
        }
        return new PageResponse<>(
                List.copyOf(content),
                groups.getNumber(),
                groups.getSize(),
                groups.getTotalElements(),
                groups.getTotalPages(),
                groups.isFirst(),
                groups.isLast());
    }

    public OrderDetailResponse detail(UUID userId, UUID orderId) {
        CustomerOrder order = customerOrderRepository
                .findDetailByIdAndUserId(orderId, userId)
                .orElseThrow(OrderNotFoundException::new);
        return toDetail(order);
    }

    @Transactional
    public OrderDetailResponse cancel(UUID userId, UUID orderId, CancelOrderRequest request) {
        CustomerOrder order = customerOrderRepository
                .findByIdAndUserIdForUpdate(orderId, userId)
                .orElseThrow(OrderNotFoundException::new);
        OrderStatusPolicy.requireCustomerCancel(order.getStatus());

        OrderStatus previousStatus = order.getStatus();
        String reason = request.reason() == null ? "Cancelled by customer" : request.reason();
        Instant now = Instant.now();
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
        return toDetail(order);
    }

    private OrderDetailResponse toDetail(CustomerOrder order) {
        return orderMapper.toDetail(
                order,
                orderItemRepository.findByOrderIdOrderByIdAsc(order.getId()),
                orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscIdAsc(order.getId()));
    }
}
