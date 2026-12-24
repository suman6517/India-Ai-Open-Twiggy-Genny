package com.twiggy.genie.order.policy;

import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import java.util.Map;
import java.util.Set;

/**
 * Central order lifecycle policy shared by customer, restaurant and simulator
 * operations.
 */
public final class OrderStatusPolicy {

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = Map.of(
            OrderStatus.PLACED, Set.of(OrderStatus.ACCEPTED, OrderStatus.REJECTED,
                    OrderStatus.CANCELLED),
            OrderStatus.ACCEPTED, Set.of(OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.PREPARING, Set.of(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.CANCELLED),
            OrderStatus.OUT_FOR_DELIVERY, Set.of(OrderStatus.DELIVERED, OrderStatus.CANCELLED),
            OrderStatus.DELIVERED, Set.of(),
            OrderStatus.CANCELLED, Set.of(),
            OrderStatus.REJECTED, Set.of());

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

    public static boolean canRestaurantTransition(OrderStatus from, OrderStatus to) {
        if (from == OrderStatus.PLACED) {
            return to == OrderStatus.ACCEPTED || to == OrderStatus.REJECTED;
        }
        if (from == OrderStatus.ACCEPTED) {
            return to == OrderStatus.PREPARING;
        }
        if (from == OrderStatus.PREPARING) {
            return to == OrderStatus.OUT_FOR_DELIVERY;
        }
        if (from == OrderStatus.OUT_FOR_DELIVERY) {
            return to == OrderStatus.DELIVERED;
        }
        return false;
    }

    public static void requireRestaurantTransition(OrderStatus from, OrderStatus to) {
        if (!canRestaurantTransition(from, to)) {
            throw new InvalidOrderStateException(
                    "Invalid restaurant order transition from " + from + " to " + to);
        }
    }

    public static OrderStatus nextDeliverySimulationStatus(OrderStatus status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case ACCEPTED -> OrderStatus.PREPARING;
            case PREPARING -> OrderStatus.OUT_FOR_DELIVERY;
            case OUT_FOR_DELIVERY -> OrderStatus.DELIVERED;
            default -> null;
        };
    }
}
