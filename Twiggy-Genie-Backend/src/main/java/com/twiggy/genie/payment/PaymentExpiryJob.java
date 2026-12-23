package com.twiggy.genie.payment;

import com.twiggy.genie.repository.PaymentAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Expires abandoned Razorpay payment attempts. The on-demand expiry in
 * {@link PaymentService} remains a fallback.
 */
@Component
@Slf4j
public class PaymentExpiryJob {

    private static final Duration PAYMENT_TIMEOUT = PaymentService.PAYMENT_TIMEOUT;

    private final PaymentAttemptRepository paymentAttemptRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;

    public PaymentExpiryJob(PaymentAttemptRepository paymentAttemptRepository,
                            TransactionTemplate transactionTemplate,
                            Clock clock,
                            @Value("${twiggy.payments.expiry.batch-size:100}") int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("Payment expiry batch size must be positive");
        }
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(
            fixedDelayString = "${twiggy.payments.expiry.interval-ms:60000}",
            initialDelayString = "${twiggy.payments.expiry.initial-delay-ms:60000}")
    public void scheduledExpiry() {
        int expired = expirePendingPayments(Instant.now(clock));
        if (expired > 0) {
            log.info("Expired {} stale payment attempt(s)", expired);
        }
    }

    /**
     * Testable entry point. Runs short batches, each in its own transaction.
     */
    public int expirePendingPayments(Instant now) {
        Instant cutoff = now.minus(PAYMENT_TIMEOUT);
        int total = 0;
        while (true) {
            Integer updated = transactionTemplate.execute(
                    status -> paymentAttemptRepository.expirePendingBefore(cutoff, now, batchSize));
            int batchCount = updated == null ? 0 : updated;
            total += batchCount;
            if (batchCount < batchSize) {
                return total;
            }
        }
    }
}
