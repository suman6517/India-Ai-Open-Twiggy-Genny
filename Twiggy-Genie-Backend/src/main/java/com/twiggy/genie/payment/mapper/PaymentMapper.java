package com.twiggy.genie.payment.mapper;

import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.payment.dto.response.PaymentDetailsResponse;
import org.springframework.stereotype.Component;

@Component
public class PaymentMapper {

    public PaymentDetailsResponse toDetails(PaymentAttempt attempt) {
        return new PaymentDetailsResponse(
                attempt.getId(),
                attempt.getCheckoutGroup().getId(),
                attempt.getRazorpayOrderId(),
                attempt.getAmount(),
                attempt.getCurrency(),
                attempt.getStatus(),
                attempt.getCreatedAt(),
                attempt.getUpdatedAt());
    }
}
