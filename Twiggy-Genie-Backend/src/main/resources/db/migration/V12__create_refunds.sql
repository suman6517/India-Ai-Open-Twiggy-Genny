-- V12: Refund records for sandbox payment reversals.

CREATE TABLE refunds (
    id                  UUID          NOT NULL,
    payment_attempt_id  UUID          NOT NULL,
    checkout_group_id   UUID          NOT NULL,
    customer_order_id   UUID          NULL,
    user_id             UUID          NOT NULL,
    razorpay_refund_id  VARCHAR(100)  NULL,
    amount              BIGINT        NOT NULL,
    currency            CHAR(3)       NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    reason              VARCHAR(255)  NOT NULL,
    failure_reason      VARCHAR(255)  NULL,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_refunds PRIMARY KEY (id),
    CONSTRAINT fk_refunds_payment_attempt_id__payment_attempts_id
        FOREIGN KEY (payment_attempt_id) REFERENCES payment_attempts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_checkout_group_id__checkout_groups_id
        FOREIGN KEY (checkout_group_id) REFERENCES checkout_groups (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_customer_order_id__customer_orders_id
        FOREIGN KEY (customer_order_id) REFERENCES customer_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_refunds_amount CHECK (amount > 0),
    CONSTRAINT ck_refunds_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_refunds_status CHECK (status IN ('PENDING', 'PROCESSED', 'FAILED'))
);

CREATE INDEX ix_refunds_user_id_created_at
    ON refunds (user_id, created_at DESC);
CREATE INDEX ix_refunds_payment_attempt_id
    ON refunds (payment_attempt_id);
CREATE INDEX ix_refunds_checkout_group_id
    ON refunds (checkout_group_id);
CREATE INDEX ix_refunds_customer_order_id
    ON refunds (customer_order_id);
CREATE UNIQUE INDEX uk_refunds_razorpay_refund_id
    ON refunds (razorpay_refund_id)
    WHERE razorpay_refund_id IS NOT NULL;
CREATE UNIQUE INDEX uk_refunds_order_active
    ON refunds (customer_order_id)
    WHERE customer_order_id IS NOT NULL AND status IN ('PENDING', 'PROCESSED');
CREATE UNIQUE INDEX uk_refunds_checkout_full_active
    ON refunds (payment_attempt_id)
    WHERE customer_order_id IS NULL AND status IN ('PENDING', 'PROCESSED');
