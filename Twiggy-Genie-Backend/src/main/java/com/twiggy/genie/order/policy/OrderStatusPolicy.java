package com.twiggy.genie.order.policy;

import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import java.util.Map;
import java.util.Set;

/**
 * Central order lifecycle policy. The current customer API only exposes
 * cancellation; forward transitions are reserved for restaurant/admin actors in
 * later phases.
 */
public final class OrderStatusPolicy {

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = Map.of(
            OrderStatus.PLACED, Set.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED),
            OrderStatus.ACCEPTED, Set.of(OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.PREPARING, Set.of(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.CANCELLED),
            OrderStatus.OUT_FOR_DELIVERY, Set.of(OrderStatus.DELIVERED, OrderStatus.CANCELLED),
            OrderStatus.DELIVERED, Set.of(),
            OrderStatus.CANCELLED, Set.of());

    private OrderStatusPolicy() {
    }

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public static boolean canCustomerCancel(OrderStatus status) {
        return status == OrderStatus.PLACED || status == OrderStatus.ACCEPTED;
    }

    public static void requireCustomerCancel(OrderStatus status) {
        if (!canCustomerCancel(status)) {
            throw new InvalidOrderStateException("Order can no longer be cancelled");
        }
    }
}
