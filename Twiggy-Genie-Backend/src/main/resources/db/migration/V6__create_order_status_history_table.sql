-- V6: Order status history table

CREATE TABLE order_status_history (
    id                 UUID         NOT NULL,
    order_id           UUID         NOT NULL,
    from_status        VARCHAR(30)  NULL,
    to_status          VARCHAR(30)  NOT NULL,
    changed_by_type    VARCHAR(20)  NOT NULL,
    changed_by_user_id UUID         NULL,
    note               VARCHAR(255) NULL,
    changed_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_order_status_history PRIMARY KEY (id),
    CONSTRAINT fk_order_status_history_order_id__customer_orders_id
        FOREIGN KEY (order_id) REFERENCES customer_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_status_history_changed_by_user_id__app_users_id
        FOREIGN KEY (changed_by_user_id) REFERENCES app_users (id) ON DELETE SET NULL,
    CONSTRAINT ck_order_status_history_from_status
        CHECK (from_status IS NULL OR from_status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT ck_order_status_history_to_status
        CHECK (to_status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT ck_order_status_history_changed_by_type
        CHECK (changed_by_type IN ('SYSTEM', 'CUSTOMER', 'ADMIN', 'MCP_SERVICE'))
);

CREATE INDEX ix_order_status_history_order_id_changed_at
    ON order_status_history (order_id, changed_at);
