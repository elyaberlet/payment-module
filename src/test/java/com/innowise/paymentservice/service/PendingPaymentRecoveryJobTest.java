package com.innowise.paymentservice.service;

import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataMongoTest
@Testcontainers
@Import(PendingPaymentRecoveryJob.class)
class PendingPaymentRecoveryJobTest {

    @Container
    @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7.0");

    @Autowired
    private PendingPaymentRecoveryJob job;

    @Autowired
    private MongoTemplate mongoTemplate;

    @MockitoBean
    private PaymentProcessingService paymentProcessingService;

    @BeforeEach
    void cleanUp() {
        mongoTemplate.remove(new Query(), Payment.class);
    }

    @Test
    void retriesOnlyOldPendingPaymentsWithoutActiveLock() {
        Instant now = Instant.now();
        Instant old = now.minus(Duration.ofMinutes(10));

        save("no-lock", PaymentStatus.PENDING, old, null);
        save("expired-lock", PaymentStatus.PENDING, old, now.minusSeconds(60));
        save("active-lock", PaymentStatus.PENDING, old, now.plusSeconds(300));
        save("just-created", PaymentStatus.PENDING, now, null);
        save("completed", PaymentStatus.SUCCESS, old, null);

        job.recoverStuckPayments();

        verify(paymentProcessingService).processPaymentAsync("no-lock");
        verify(paymentProcessingService).processPaymentAsync("expired-lock");
        verifyNoMoreInteractions(paymentProcessingService);
    }

    private void save(String id, PaymentStatus status, Instant createdAt, Instant lockedUntil) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setStatus(status);
        payment.setTimestamp(createdAt);
        payment.setProcessingUntil(lockedUntil);
        mongoTemplate.save(payment);
    }
}
