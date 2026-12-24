-- V15: Restaurant actor type, deterministic history sequence and simulator index.

ALTER TABLE order_status_history
    DROP CONSTRAINT ck_order_status_history_changed_by_type;
ALTER TABLE order_status_history
    ADD CONSTRAINT ck_order_status_history_changed_by_type
        CHECK (changed_by_type IN ('SYSTEM', 'CUSTOMER', 'ADMIN', 'MCP_SERVICE',
                                   'RESTAURANT')) NOT VALID;
ALTER TABLE order_status_history
    VALIDATE CONSTRAINT ck_order_status_history_changed_by_type;

-- Preserve chronological order for rows created before the sequence existed.
WITH ordered AS (
    SELECT id, row_number() OVER (ORDER BY changed_at, id) AS sequence_number
    FROM order_status_history
)
UPDATE order_status_history history
SET history_sequence = ordered.sequence_number
FROM ordered
WHERE history.id = ordered.id;

SELECT setval(
    pg_get_serial_sequence('order_status_history', 'history_sequence'),
    COALESCE((SELECT MAX(history_sequence) FROM order_status_history), 0) + 1,
    false);

CREATE INDEX ix_customer_orders_status_updated_at
    ON customer_orders (status, updated_at);
