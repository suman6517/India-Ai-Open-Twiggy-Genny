package com.twiggy.genie.cart.mapper;

import com.twiggy.genie.cart.dto.response.CartItemResponse;
import com.twiggy.genie.cart.dto.response.CartResponse;
import com.twiggy.genie.cart.dto.response.RestaurantCartGroupResponse;
import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.entity.CartItem;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.CartStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeMap;
import org.springframework.stereotype.Component;

/**
 * Builds cart aggregates grouped by restaurant. Item conversion goes through
 * the shared {@link ModelMapper}; totals are computed explicitly with
 * BigDecimal.
 */
@Component
public class CartMapper {

    private final ModelMapper modelMapper;

    public CartMapper(ModelMapper modelMapper) {
        this.modelMapper = modelMapper;
        TypeMap<CartItem, CartItemResponse> typeMap =
                modelMapper.getTypeMap(CartItem.class, CartItemResponse.class);
        if (typeMap == null) {
            typeMap = modelMapper.createTypeMap(CartItem.class, CartItemResponse.class);
        }
        typeMap.setConverter(context -> toItemResponse(context.getSource()));
    }

    public CartResponse toResponse(Cart cart, List<CartItem> items) {
        List<RestaurantGroup> groups = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        long totalItems = 0;

        for (CartItem item : items) {
            Restaurant restaurant = item.getDish().getRestaurant();
            RestaurantGroup group = findGroup(groups, restaurant.getId());
            if (group == null) {
                group = new RestaurantGroup(restaurant.getId(), restaurant.getName());
                groups.add(group);
            }
            CartItemResponse itemResponse = modelMapper.map(item, CartItemResponse.class);
            group.items.add(itemResponse);
            group.subtotal = group.subtotal.add(itemResponse.subtotal());
            subtotal = subtotal.add(itemResponse.subtotal());
            totalItems += itemResponse.quantity();
        }

        groups.sort((first, second) -> first.restaurantId.compareTo(second.restaurantId));
        List<RestaurantCartGroupResponse> groupResponses = new ArrayList<>();
        for (RestaurantGroup group : groups) {
            groupResponses.add(new RestaurantCartGroupResponse(
                    group.restaurantId,
                    group.restaurantName,
                    List.copyOf(group.items),
                    group.subtotal.setScale(2, RoundingMode.HALF_UP)));
        }

        return new CartResponse(
                cart.getId(),
                cart.getStatus(),
                List.copyOf(groupResponses),
                subtotal.setScale(2, RoundingMode.HALF_UP),
                totalItems,
                groupResponses.size());
    }

    public CartResponse empty() {
        return new CartResponse(
                null,
                CartStatus.ACTIVE,
                List.of(),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                0,
                0);
    }

    private static RestaurantGroup findGroup(List<RestaurantGroup> groups, String restaurantId) {
        for (RestaurantGroup group : groups) {
            if (group.restaurantId.equals(restaurantId)) {
                return group;
            }
        }
        return null;
    }

    private static CartItemResponse toItemResponse(CartItem item) {
        BigDecimal unitPrice = item.getUnitPriceSnapshot().setScale(2, RoundingMode.HALF_UP);
        BigDecimal subtotal = unitPrice
                .multiply(BigDecimal.valueOf(item.getQuantity()))
                .setScale(2, RoundingMode.HALF_UP);
        return new CartItemResponse(
                item.getId(),
                item.getDish().getId(),
                item.getDish().getName(),
                item.getQuantity(),
                unitPrice,
                subtotal);
    }

    private static final class RestaurantGroup {

        private final String restaurantId;
        private final String restaurantName;
        private final List<CartItemResponse> items = new ArrayList<>();
        private BigDecimal subtotal = BigDecimal.ZERO;

        private RestaurantGroup(String restaurantId, String restaurantName) {
            this.restaurantId = restaurantId;
            this.restaurantName = restaurantName;
        }
    }
}
