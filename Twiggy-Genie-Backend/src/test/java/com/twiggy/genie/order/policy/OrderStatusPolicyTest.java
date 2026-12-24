package com.twiggy.genie.order.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import org.junit.jupiter.api.Test;

class OrderStatusPolicyTest {

    @Test
    void allowsOnlyForwardLifecycleTransitions() {
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.PLACED, OrderStatus.ACCEPTED)).isTrue();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.ACCEPTED, OrderStatus.PREPARING)).isTrue();
        assertThat(OrderStatusPolicy.canTransition(
                OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY)).isTrue();
        assertThat(OrderStatusPolicy.canTransition(
                OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.ACCEPTED, OrderStatus.PLACED)).isFalse();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.PLACED, OrderStatus.REJECTED)).isTrue();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.REJECTED, OrderStatus.ACCEPTED)).isFalse();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.DELIVERED, OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatusPolicy.canTransition(OrderStatus.CANCELLED, OrderStatus.ACCEPTED)).isFalse();
    }

    @Test
    void restaurantTransitionsAreRestrictedToOperations() {
        assertThat(OrderStatusPolicy.canRestaurantTransition(
                OrderStatus.PLACED, OrderStatus.ACCEPTED)).isTrue();
        assertThat(OrderStatusPolicy.canRestaurantTransition(
                OrderStatus.PLACED, OrderStatus.REJECTED)).isTrue();
        assertThat(OrderStatusPolicy.canRestaurantTransition(
                OrderStatus.PLACED, OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatusPolicy.canRestaurantTransition(
                OrderStatus.ACCEPTED, OrderStatus.PREPARING)).isTrue();
        assertThat(OrderStatusPolicy.nextDeliverySimulationStatus(OrderStatus.ACCEPTED))
                .isEqualTo(OrderStatus.PREPARING);
        assertThat(OrderStatusPolicy.nextDeliverySimulationStatus(OrderStatus.OUT_FOR_DELIVERY))
                .isEqualTo(OrderStatus.DELIVERED);
        assertThat(OrderStatusPolicy.nextDeliverySimulationStatus(OrderStatus.DELIVERED))
                .isNull();
    }

    @Test
    void customerMayCancelOnlyBeforePreparation() {
        assertThat(OrderStatusPolicy.canCustomerCancel(OrderStatus.PLACED)).isTrue();
        assertThat(OrderStatusPolicy.canCustomerCancel(OrderStatus.ACCEPTED)).isTrue();
        assertThat(OrderStatusPolicy.canCustomerCancel(OrderStatus.PREPARING)).isFalse();

        assertThatThrownBy(() -> OrderStatusPolicy.requireCustomerCancel(OrderStatus.CANCELLED))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("no longer be cancelled");
    }
}
