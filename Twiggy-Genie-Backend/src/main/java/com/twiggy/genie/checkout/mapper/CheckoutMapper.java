package com.twiggy.genie.checkout.mapper;

import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CheckoutMapper {

    public CheckoutDetailResponse toDetail(CheckoutGroup group,
                                           List<OrderDetailResponse> orders) {
        return new CheckoutDetailResponse(
                group.getId(),
                group.getCart() == null ? null : group.getCart().getId(),
                List.copyOf(orders),
                group.getItemTotal(),
                group.getDeliveryFee(),
                group.getTaxes(),
                group.getGrandTotal(),
                group.getCurrency(),
                group.getCreatedAt());
    }
}
