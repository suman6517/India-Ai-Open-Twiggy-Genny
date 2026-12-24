package com.twiggy.genie.order.service;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import com.twiggy.genie.order.policy.OrderStatusPolicy;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies a validated order status change and its audit history. Callers own
 * the surrounding transaction and any actor-specific authorization.
 */
@Service
@RequiredArgsConstructor
public class OrderLifecycleService {

    private final OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void transition(CustomerOrder order,
                           OrderStatus targetStatus,
                           OrderActorType actorType,
                           AppUser actor,
                           String note,
                           Instant now) {
        OrderStatus previousStatus = order.getStatus();
        if (!OrderStatusPolicy.canTransition(previousStatus, targetStatus)) {
            throw new InvalidOrderStateException(
                    "Invalid order transition from " + previousStatus + " to " + targetStatus);
        }
        order.updateStatus(targetStatus, now);
        orderStatusHistoryRepository.save(new OrderStatusHistory(
                UUID.randomUUID(),
                order,
                previousStatus,
                targetStatus,
                actorType,
                actor,
                note,
                now));
    }
}
