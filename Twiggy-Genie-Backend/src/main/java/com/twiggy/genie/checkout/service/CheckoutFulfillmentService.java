package com.twiggy.genie.checkout.service;

import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CheckoutGroupItem;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.OrderItem;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.exception.CheckoutConflictException;
import com.twiggy.genie.exception.CheckoutNotFoundException;
import com.twiggy.genie.repository.CheckoutGroupItemRepository;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates restaurant orders from a checkout snapshot exactly once. Payment
 * state is separate from restaurant acceptance; all child orders start PLACED.
 */
@Service
@RequiredArgsConstructor
public class CheckoutFulfillmentService {

    private static final long CONFIRMATION_LIFETIME_SECONDS = 900;
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");

    private final CheckoutGroupRepository checkoutGroupRepository;
    private final CheckoutGroupItemRepository checkoutGroupItemRepository;
    private final CustomerOrderRepository customerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Transactional
    public void fulfillIfNeeded(UUID checkoutId) {
        CheckoutGroup group = checkoutGroupRepository.findByIdForUpdate(checkoutId)
                .orElseThrow(CheckoutNotFoundException::new);
        if (group.getOrdersCreatedAt() != null) {
            return;
        }
        if (group.getDeliveryFeePerRestaurant() == null || group.getTaxRate() == null) {
            throw new CheckoutConflictException("Checkout pricing snapshot is missing");
        }

        List<CheckoutGroupItem> groupItems = checkoutGroupItemRepository
                .findByCheckoutGroupIdOrderByRestaurantIdAscDishIdAsc(checkoutId);
        if (groupItems.isEmpty()) {
            throw new CheckoutConflictException("Checkout has no items to fulfill");
        }

        List<RestaurantFulfillment> restaurantGroups = new ArrayList<>();
        for (CheckoutGroupItem groupItem : groupItems) {
            RestaurantFulfillment restaurantGroup = findRestaurantGroup(
                    restaurantGroups, groupItem.getRestaurant().getId());
            if (restaurantGroup == null) {
                restaurantGroup = new RestaurantFulfillment(groupItem.getRestaurant());
                restaurantGroups.add(restaurantGroup);
            }
            restaurantGroup.items.add(groupItem);
            restaurantGroup.itemTotal = restaurantGroup.itemTotal.add(groupItem.getLineTotal());
        }

        Instant now = Instant.now();
        BigDecimal combinedItemTotal = BigDecimal.ZERO;
        BigDecimal combinedDeliveryFee = BigDecimal.ZERO;
        BigDecimal combinedTaxes = BigDecimal.ZERO;
        BigDecimal combinedGrandTotal = BigDecimal.ZERO;

        for (RestaurantFulfillment restaurantGroup : restaurantGroups) {
            BigDecimal deliveryFee = group.getDeliveryFeePerRestaurant()
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxes = restaurantGroup.itemTotal
                    .multiply(group.getTaxRate())
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal grandTotal = restaurantGroup.itemTotal
                    .add(deliveryFee)
                    .add(taxes)
                    .setScale(2, RoundingMode.HALF_UP);

            combinedItemTotal = combinedItemTotal.add(restaurantGroup.itemTotal);
            combinedDeliveryFee = combinedDeliveryFee.add(deliveryFee);
            combinedTaxes = combinedTaxes.add(taxes);
            combinedGrandTotal = combinedGrandTotal.add(grandTotal);

            CustomerOrder order = new CustomerOrder(
                    UUID.randomUUID(),
                    group.getUser(),
                    restaurantGroup.restaurant,
                    restaurantGroup.restaurant.getName(),
                    restaurantGroup.restaurant.getCity(),
                    restaurantGroup.restaurant.getCuisine(),
                    restaurantGroup.restaurant.getLat(),
                    restaurantGroup.restaurant.getLng(),
                    group.getDeliveryAddress(),
                    group.getDeliveryLabelSnapshot(),
                    group.getDeliveryLine1Snapshot(),
                    group.getDeliveryLine2Snapshot(),
                    group.getDeliveryCitySnapshot(),
                    group.getDeliveryStateSnapshot(),
                    group.getDeliveryPostalCodeSnapshot(),
                    group.getDeliveryLatSnapshot(),
                    group.getDeliveryLngSnapshot(),
                    group.getDeliveryContactPhoneSnapshot(),
                    OrderStatus.PLACED,
                    PaymentStatus.PAID,
                    restaurantGroup.itemTotal,
                    deliveryFee,
                    taxes,
                    ZERO_MONEY,
                    grandTotal,
                    group.getCurrency(),
                    null,
                    UUID.randomUUID(),
                    now.plusSeconds(CONFIRMATION_LIFETIME_SECONDS),
                    now,
                    group.getCartVersion(),
                    now,
                    null,
                    null,
                    now,
                    now,
                    group);
            customerOrderRepository.saveAndFlush(order);

            List<OrderItem> orderItems = new ArrayList<>();
            for (CheckoutGroupItem groupItem : restaurantGroup.items) {
                OrderItem orderItem = new OrderItem(
                        UUID.randomUUID(),
                        order,
                        groupItem.getDish(),
                        groupItem.getDishNameSnapshot(),
                        groupItem.getVegTypeSnapshot(),
                        groupItem.isJainFriendlySnapshot(),
                        groupItem.getSpiceLevelSnapshot(),
                        groupItem.getUnitPrice(),
                        groupItem.getQuantity(),
                        groupItem.getLineTotal());
                for (com.twiggy.genie.enums.Allergen allergen : groupItem.getAllergensSnapshot()) {
                    orderItem.addAllergenSnapshot(allergen);
                }
                orderItems.add(orderItem);
            }
            orderItemRepository.saveAll(orderItems);
            orderStatusHistoryRepository.save(new OrderStatusHistory(
                    UUID.randomUUID(),
                    order,
                    null,
                    OrderStatus.PLACED,
                    OrderActorType.CUSTOMER,
                    group.getUser(),
                    "Order placed after successful payment",
                    now));
        }

        combinedItemTotal = combinedItemTotal.setScale(2, RoundingMode.HALF_UP);
        combinedDeliveryFee = combinedDeliveryFee.setScale(2, RoundingMode.HALF_UP);
        combinedTaxes = combinedTaxes.setScale(2, RoundingMode.HALF_UP);
        combinedGrandTotal = combinedGrandTotal.setScale(2, RoundingMode.HALF_UP);
        if (combinedItemTotal.compareTo(group.getItemTotal()) != 0
                || combinedDeliveryFee.compareTo(group.getDeliveryFee()) != 0
                || combinedTaxes.compareTo(group.getTaxes()) != 0
                || combinedGrandTotal.compareTo(group.getGrandTotal()) != 0) {
            throw new CheckoutConflictException(
                    "Checkout snapshot totals do not match the created orders");
        }
        group.markOrdersCreated(now);
    }

    private RestaurantFulfillment findRestaurantGroup(List<RestaurantFulfillment> groups,
                                                      String restaurantId) {
        for (RestaurantFulfillment group : groups) {
            if (group.restaurant.getId().equals(restaurantId)) {
                return group;
            }
        }
        return null;
    }

    private static final class RestaurantFulfillment {

        private final Restaurant restaurant;
        private final List<CheckoutGroupItem> items = new ArrayList<>();
        private BigDecimal itemTotal = BigDecimal.ZERO;

        private RestaurantFulfillment(Restaurant restaurant) {
            this.restaurant = restaurant;
        }
    }
}
