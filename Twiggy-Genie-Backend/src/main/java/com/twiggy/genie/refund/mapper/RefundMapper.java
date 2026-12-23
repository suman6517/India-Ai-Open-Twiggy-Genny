package com.twiggy.genie.refund.mapper;

import com.twiggy.genie.entity.Refund;
import com.twiggy.genie.refund.dto.response.RefundResponse;
import org.springframework.stereotype.Component;

@Component
public class RefundMapper {

    public RefundResponse toResponse(Refund refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getPaymentAttempt().getId(),
                refund.getCheckoutGroup().getId(),
                refund.getCustomerOrder() == null ? null : refund.getCustomerOrder().getId(),
                refund.getRazorpayRefundId(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getStatus(),
                refund.getReason(),
                refund.getCreatedAt(),
                refund.getUpdatedAt());
    }
}
