package com.twiggy.genie.entity;

import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "order_status_history")
public class OrderStatusHistory {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 30)
    private OrderStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 30)
    private OrderStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "changed_by_type", nullable = false, length = 20)
    private OrderActorType changedByType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by_user_id")
    private AppUser changedByUser;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @Column(name = "history_sequence", insertable = false, updatable = false)
    private Long historySequence;

    public OrderStatusHistory(UUID id,
                              CustomerOrder order,
                              OrderStatus fromStatus,
                              OrderStatus toStatus,
                              OrderActorType changedByType,
                              AppUser changedByUser,
                              String note,
                              Instant changedAt) {
        this.id = id;
        this.order = order;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.changedByType = changedByType;
        this.changedByUser = changedByUser;
        this.note = note;
        this.changedAt = changedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "OrderStatusHistory");
        EntityLifecycleValidator.requireNonNull(order, "OrderStatusHistory", "order");
        EntityLifecycleValidator.requireNonNull(toStatus, "OrderStatusHistory", "toStatus");
        EntityLifecycleValidator.requireNonNull(changedByType, "OrderStatusHistory", "changedByType");
        EntityLifecycleValidator.requireNonNull(changedAt, "OrderStatusHistory", "changedAt");
    }
}
