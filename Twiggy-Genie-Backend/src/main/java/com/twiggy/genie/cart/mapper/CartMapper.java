package com.twiggy.genie.cart.mapper;

import com.twiggy.genie.cart.dto.response.CartItemResponse;
import com.twiggy.genie.cart.dto.response.CartResponse;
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
 * Builds cart aggregates. Item conversion goes through the shared
 * {@link ModelMapper}; totals are computed explicitly with BigDecimal.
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
        List<CartItemResponse> itemResponses = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        long totalItems = 0;
        for (CartItem item : items) {
            CartItemResponse response = modelMapper.map(item, CartItemResponse.class);
            itemResponses.add(response);
            subtotal = subtotal.add(response.subtotal());
            totalItems += response.quantity();
        }

        Restaurant restaurant = cart.getRestaurant();
        return new CartResponse(
                cart.getId(),
                restaurant == null ? null : restaurant.getId(),
                restaurant == null ? null : restaurant.getName(),
                cart.getStatus(),
                List.copyOf(itemResponses),
                subtotal.setScale(2, RoundingMode.HALF_UP),
                totalItems);
    }

    public CartResponse empty() {
        return new CartResponse(
                null,
                null,
                null,
                CartStatus.ACTIVE,
                List.of(),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                0);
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
}
