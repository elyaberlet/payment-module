package com.innowise.paymentservice.service;

import com.innowise.paymentservice.client.PaymentGatewayClient;
import com.innowise.paymentservice.event.PaymentCompletedEvent;
import com.innowise.paymentservice.event.PaymentEventProducer;
import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentProcessingService {

    private static final Duration PROCESSING_LOCK_DURATION =
            Duration.ofMinutes(5);

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayClient paymentGatewayClient;
    private final PaymentEventProducer paymentEventProducer;
    private final MongoTemplate mongoTemplate;

    @Async
    public void processPaymentAsync(String paymentId) {

        Payment payment = claimPayment(paymentId);

        if (payment == null) {
            log.info(
                    "Payment {} is already being processed or is not pending. Skipping.",
                    paymentId
            );
            return;
        }

        Integer randomNumber;

        try {
            randomNumber = paymentGatewayClient.generateRandomNumber();

            PaymentStatus status = randomNumber % 2 == 0
                    ? PaymentStatus.SUCCESS
                    : PaymentStatus.FAILED;

            payment.setStatus(status);

        } catch (Exception exception) {
            log.error(
                    "Payment gateway failed for payment {}",
                    paymentId,
                    exception
            );

            payment.setStatus(PaymentStatus.FAILED);
        }

        payment.setProcessingUntil(null);

        Payment updatedPayment = paymentRepository.save(payment);

        publishPaymentEvent(updatedPayment);

        log.info(
                "Payment {} processed. Status: {}",
                paymentId,
                updatedPayment.getStatus()
        );
    }


    private Payment claimPayment(String paymentId) {

        Instant now = Instant.now();
        Instant lockUntil = now.plus(PROCESSING_LOCK_DURATION);

        Criteria lockAvailable = new Criteria().orOperator(
                Criteria.where("processingUntil").exists(false),
                Criteria.where("processingUntil").is(null),
                Criteria.where("processingUntil").lte(now)
        );

        Query query = new Query(
                new Criteria().andOperator(
                        Criteria.where("id").is(paymentId),
                        Criteria.where("status").is(PaymentStatus.PENDING),
                        lockAvailable
                )
        );

        Update update = new Update()
                .set("processingUntil", lockUntil);

        return mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                Payment.class
        );
    }

    private void publishPaymentEvent(Payment payment) {

        PaymentCompletedEvent event = new PaymentCompletedEvent(
                payment.getId(),
                payment.getOrderId(),
                payment.getUserId(),
                payment.getStatus(),
                payment.getPaymentAmount()
        );

        try {
            paymentEventProducer.sendPaymentCompletedEvent(event);
        } catch (Exception exception) {
            log.error(
                    "Failed to publish payment event for {}",
                    payment.getId(),
                    exception
            );
        }
    }
}
