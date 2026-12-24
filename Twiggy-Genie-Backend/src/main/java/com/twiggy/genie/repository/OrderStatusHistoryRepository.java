package com.twiggy.genie.repository;

import com.twiggy.genie.entity.OrderStatusHistory;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, UUID> {

    List<OrderStatusHistory> findByOrderIdOrderByChangedAtAscIdAsc(UUID orderId);

    List<OrderStatusHistory> findByOrderIdOrderByHistorySequenceAsc(UUID orderId);

    List<OrderStatusHistory> findByOrderIdInOrderByChangedAtAscIdAsc(Collection<UUID> orderIds);

    List<OrderStatusHistory> findByOrderIdInOrderByHistorySequenceAsc(Collection<UUID> orderIds);
}
