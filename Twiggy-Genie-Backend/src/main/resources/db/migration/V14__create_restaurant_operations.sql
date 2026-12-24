-- V14: Restaurant operations, REJECTED status and chronological history.

ALTER TABLE customer_orders
    DROP CONSTRAINT ck_customer_orders_status;
ALTER TABLE customer_orders
    ADD CONSTRAINT ck_customer_orders_status
        CHECK (status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY',
                          'DELIVERED', 'CANCELLED', 'REJECTED'));

ALTER TABLE order_status_history
    DROP CONSTRAINT ck_order_status_history_from_status;
ALTER TABLE order_status_history
    ADD CONSTRAINT ck_order_status_history_from_status
        CHECK (from_status IS NULL OR from_status IN ('PLACED', 'ACCEPTED', 'PREPARING',
               'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED', 'REJECTED'));

ALTER TABLE order_status_history
    DROP CONSTRAINT ck_order_status_history_to_status;
ALTER TABLE order_status_history
    ADD CONSTRAINT ck_order_status_history_to_status
        CHECK (to_status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY',
                             'DELIVERED', 'CANCELLED', 'REJECTED'));

-- Monotonic order for status history. Existing rows are numbered in physical
-- order; new rows always increase.
ALTER TABLE order_status_history
    ADD COLUMN history_sequence BIGSERIAL;

CREATE INDEX ix_order_status_history_order_sequence
    ON order_status_history (order_id, history_sequence);

CREATE TABLE restaurant_operators (
    user_id       UUID        NOT NULL,
    restaurant_id VARCHAR(10) NOT NULL,
    CONSTRAINT pk_restaurant_operators PRIMARY KEY (user_id, restaurant_id),
    CONSTRAINT fk_restaurant_operators_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE CASCADE,
    CONSTRAINT fk_restaurant_operators_restaurant_id__restaurants_id
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE CASCADE
);

CREATE INDEX ix_restaurant_operators_restaurant_id
    ON restaurant_operators (restaurant_id);
