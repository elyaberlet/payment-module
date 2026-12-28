package com.innowise.paymentservice.event;

import com.innowise.paymentservice.model.Payment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventPublisher {

    private final PaymentEventProducer producer;
    private final MongoTemplate mongoTemplate;

    public CompletableFuture<Void> publish(Payment payment) {
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                payment.getId(),
                payment.getOrderId(),
                payment.getUserId(),
                payment.getStatus(),
                payment.getPaymentAmount()
        );

        try {
            return producer.sendPaymentCompletedEvent(event)
                    .thenAcceptAsync(result -> markPublished(payment.getId()))
                    .exceptionally(exception -> {
                        logFailure(payment.getId(), exception);
                        return null;
                    });
        } catch (Exception exception) {
            logFailure(payment.getId(), exception);
            return CompletableFuture.completedFuture(null);
        }
    }

    private void markPublished(String paymentId) {
        mongoTemplate.updateFirst(
                new Query(Criteria.where("id").is(paymentId)),
                new Update().set("eventPublished", true),
                Payment.class
        );
        log.info("Payment event published. Payment ID: {}", paymentId);
    }

    private void logFailure(String paymentId, Throwable exception) {
        log.error("Failed to publish payment event, will retry. Payment ID: {}", paymentId, exception);
    }
}
