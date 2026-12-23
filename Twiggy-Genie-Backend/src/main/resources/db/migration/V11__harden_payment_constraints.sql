-- V11: Payment hardening deferred from the already-applied V10.

DROP INDEX ix_checkout_group_items_group_id;

ALTER TABLE payment_attempts
    ADD CONSTRAINT ck_payment_attempts_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_payment_attempts_paid_payment
        CHECK (status <> 'PAID' OR razorpay_payment_id IS NOT NULL);

CREATE INDEX ix_payment_webhook_events_received_at
    ON payment_webhook_events (received_at);
