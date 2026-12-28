package com.innowise.paymentservice.service;

import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
@Slf4j
public class PendingPaymentRecoveryJob {

    /** Gives a newly created payment time to be processed the normal way. */
    private static final Duration GRACE_PERIOD = Duration.ofMinutes(1);
    private static final int BATCH_SIZE = 100;

    private final MongoTemplate mongoTemplate;
    private final PaymentProcessingService paymentProcessingService;

    @Scheduled(fixedDelayString = "${app.payments.recovery-delay-ms:60000}")
    public void recoverStuckPayments() {
        Instant now = Instant.now();

        Criteria lockAvailable = new Criteria().orOperator(
                Criteria.where("processingUntil").is(null),
                Criteria.where("processingUntil").lte(now)
        );

        Query query = new Query(
                new Criteria().andOperator(
                        Criteria.where("status").is(PaymentStatus.PENDING),
                        Criteria.where("timestamp").lte(now.minus(GRACE_PERIOD)),
                        lockAvailable
                )
        )
                .with(Sort.by(Sort.Direction.ASC, "timestamp"))
                .limit(BATCH_SIZE);

        for (Payment payment : mongoTemplate.find(query, Payment.class)) {
            log.warn("Retrying stuck payment {}", payment.getId());
            paymentProcessingService.processPaymentAsync(payment.getId());
        }
    }
}
