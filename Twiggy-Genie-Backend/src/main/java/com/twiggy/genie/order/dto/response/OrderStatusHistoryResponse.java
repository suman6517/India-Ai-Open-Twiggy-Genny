package com.twiggy.genie.order.dto.response;

import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import java.time.Instant;

public record OrderStatusHistoryResponse(
        OrderStatus fromStatus,
        OrderStatus toStatus,
        OrderActorType actorType,
        String note,
        Instant changedAt) {
}
