package com.innowise.paymentservice.event;

import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
@RequiredArgsConstructor
public class PaymentEventRepublisher {

    private static final int BATCH_SIZE = 100;

    private final MongoTemplate mongoTemplate;
    private final PaymentEventPublisher publisher;

    @Scheduled(fixedDelayString = "${app.kafka.republish-delay-ms:30000}")
    public void republishUnsentEvents() {
        Query query = new Query(
                Criteria.where("status").in(PaymentStatus.SUCCESS, PaymentStatus.FAILED)
                        .and("eventPublished").is(false)
        )
                .with(Sort.by(Sort.Direction.ASC, "timestamp"))
                .limit(BATCH_SIZE);

        CompletableFuture<?>[] sends = mongoTemplate.find(query, Payment.class)
                .stream()
                .map(publisher::publish)
                .toArray(CompletableFuture[]::new);

        CompletableFuture.allOf(sends).join();
    }
}
