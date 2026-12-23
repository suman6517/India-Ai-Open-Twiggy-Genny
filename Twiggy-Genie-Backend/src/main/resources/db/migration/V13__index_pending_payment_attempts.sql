-- V13: Support the scheduled pending-payment expiry scan.
CREATE INDEX ix_payment_attempts_pending_created_at
    ON payment_attempts (created_at)
    WHERE status = 'PENDING';
