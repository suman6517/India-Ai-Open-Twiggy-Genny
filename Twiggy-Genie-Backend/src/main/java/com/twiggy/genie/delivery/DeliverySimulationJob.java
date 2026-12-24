package com.twiggy.genie.delivery;

import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.order.policy.OrderStatusPolicy;
import com.twiggy.genie.order.service.OrderLifecycleService;
import com.twiggy.genie.repository.CustomerOrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Configurable delivery simulation. It advances accepted orders one lifecycle
 * step per eligible tick; rejected, cancelled and delivered orders are excluded.
 */
@Component
@Slf4j
public class DeliverySimulationJob {

    private final CustomerOrderRepository customerOrderRepository;
    private final OrderLifecycleService orderLifecycleService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final boolean enabled;
    private final long stepDelaySeconds;
    private final int batchSize;

    public DeliverySimulationJob(
            CustomerOrderRepository customerOrderRepository,
            OrderLifecycleService orderLifecycleService,
            TransactionTemplate transactionTemplate,
            Clock clock,
            @Value("${twiggy.delivery.simulation.enabled:false}") boolean enabled,
            @Value("${twiggy.delivery.simulation.step-delay-seconds:300}") long stepDelaySeconds,
            @Value("${twiggy.delivery.simulation.batch-size:50}") int batchSize) {
        if (stepDelaySeconds < 1) {
            throw new IllegalArgumentException("Delivery simulation step delay must be positive");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("Delivery simulation batch size must be positive");
        }
        this.customerOrderRepository = customerOrderRepository;
        this.orderLifecycleService = orderLifecycleService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.enabled = enabled;
        this.stepDelaySeconds = stepDelaySeconds;
        this.batchSize = batchSize;
    }

    @Scheduled(
            fixedDelayString = "${twiggy.delivery.simulation.interval-ms:60000}",
            initialDelayString = "${twiggy.delivery.simulation.initial-delay-ms:60000}")
    public void scheduledSimulation() {
        if (enabled) {
            int advanced = simulate(Instant.now(clock));
            if (advanced > 0) {
                log.info("Delivery simulator advanced {} order(s)", advanced);
            }
        }
    }

    /**
     * Testable entry point. Each order advances at most one step per call.
     */
    public int simulate(Instant now) {
        Instant cutoff = now.minusSeconds(stepDelaySeconds);
        List<UUID> orderIds = customerOrderRepository.findIdsForDeliverySimulation(
                List.of(OrderStatus.ACCEPTED, OrderStatus.PREPARING,
                        OrderStatus.OUT_FOR_DELIVERY),
                cutoff,
                PageRequest.of(0, batchSize));
        int advanced = 0;
        for (UUID orderId : orderIds) {
            try {
                Integer result = transactionTemplate.execute(
                        status -> advance(orderId, now, cutoff));
                if (result != null) {
                    advanced += result;
                }
            } catch (RuntimeException ex) {
                log.warn("Delivery simulation failed for order {}", orderId, ex);
            }
        }
        return advanced;
    }

    private int advance(UUID orderId, Instant now, Instant cutoff) {
        CustomerOrder order = customerOrderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getUpdatedAt().isAfter(cutoff)) {
            return 0;
        }
        OrderStatus target = OrderStatusPolicy.nextDeliverySimulationStatus(order.getStatus());
        if (target == null) {
            return 0;
        }
        orderLifecycleService.transition(
                order, target, OrderActorType.SYSTEM, null, "Delivery simulator", now);
        return 1;
    }
}
