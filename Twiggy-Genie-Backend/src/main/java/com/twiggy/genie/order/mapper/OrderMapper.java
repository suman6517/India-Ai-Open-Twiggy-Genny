package com.twiggy.genie.order.mapper;

import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.OrderItem;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.order.dto.response.OrderAddressSnapshotResponse;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.dto.response.OrderHistoryEntryResponse;
import com.twiggy.genie.order.dto.response.OrderHistoryResponse;
import com.twiggy.genie.order.dto.response.OrderItemResponse;
import com.twiggy.genie.order.dto.response.OrderStatusHistoryResponse;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Explicit order mapping. Snapshots and totals are copied field by field, so
 * no entity or sensitive account field can leak into the API.
 */
@Component
public class OrderMapper {

    public OrderDetailResponse toDetail(CustomerOrder order,
                                        List<OrderItem> items,
                                        List<OrderStatusHistory> history) {
        List<OrderItemResponse> itemResponses = new ArrayList<>();
        for (OrderItem item : items) {
            itemResponses.add(toItem(item));
        }
        List<OrderStatusHistoryResponse> historyResponses = new ArrayList<>();
        for (OrderStatusHistory entry : history) {
            historyResponses.add(toHistory(entry));
        }
        return new OrderDetailResponse(
                order.getId(),
                order.getCheckoutGroup().getId(),
                order.getRestaurant().getId(),
                order.getRestaurantNameSnapshot(),
                order.getStatus(),
                order.getPaymentStatus(),
                order.getItemTotal(),
                order.getDeliveryFee(),
                order.getTaxes(),
                order.getDiscountTotal(),
                order.getGrandTotal(),
                order.getCurrency(),
                order.getPlacedAt(),
                order.getCancelledAt(),
                order.getCancelReason(),
                toAddressSnapshot(order),
                List.copyOf(itemResponses),
                List.copyOf(historyResponses));
    }

    private OrderItemResponse toItem(OrderItem item) {
        Set<Allergen> allergens = new LinkedHashSet<>();
        List<Allergen> sorted = new ArrayList<>(item.getAllergensSnapshot());
        sorted.sort(Allergen::compareTo);
        allergens.addAll(sorted);
        return new OrderItemResponse(
                item.getId(),
                item.getDish().getId(),
                item.getDishNameSnapshot(),
                item.getVegTypeSnapshot(),
                item.isJainFriendlySnapshot(),
                item.getSpiceLevelSnapshot(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal(),
                allergens);
    }

    private OrderStatusHistoryResponse toHistory(OrderStatusHistory history) {
        return new OrderStatusHistoryResponse(
                history.getFromStatus(),
                history.getToStatus(),
                history.getChangedByType(),
                history.getNote(),
                history.getChangedAt());
    }

    private OrderAddressSnapshotResponse toAddressSnapshot(CustomerOrder order) {
        return new OrderAddressSnapshotResponse(
                order.getDeliveryLabelSnapshot(),
                order.getDeliveryLine1Snapshot(),
                order.getDeliveryLine2Snapshot(),
                order.getDeliveryCitySnapshot(),
                order.getDeliveryStateSnapshot(),
                order.getDeliveryPostalCodeSnapshot(),
                order.getDeliveryLatSnapshot(),
                order.getDeliveryLngSnapshot(),
                order.getDeliveryContactPhoneSnapshot());
    }

    public OrderHistoryResponse toHistory(CheckoutGroup group,
                                          List<CustomerOrder> orders,
                                          Map<UUID, Long> itemCounts) {
        List<OrderHistoryEntryResponse> entries = new ArrayList<>();
        for (CustomerOrder order : orders) {
            entries.add(new OrderHistoryEntryResponse(
                    order.getId(),
                    order.getRestaurant().getId(),
                    order.getRestaurantNameSnapshot(),
                    order.getStatus(),
                    order.getGrandTotal(),
                    itemCounts.getOrDefault(order.getId(), 0L)));
        }
        return new OrderHistoryResponse(
                group.getId(),
                group.getCreatedAt(),
                group.getGrandTotal(),
                group.getCurrency(),
                List.copyOf(entries));
    }
}
