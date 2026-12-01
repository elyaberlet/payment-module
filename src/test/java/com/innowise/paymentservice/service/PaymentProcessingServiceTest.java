package com.innowise.paymentservice.service;

import com.innowise.paymentservice.client.PaymentGatewayClient;
import com.innowise.paymentservice.event.PaymentCompletedEvent;
import com.innowise.paymentservice.event.PaymentEventProducer;
import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentProcessingServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentGatewayClient paymentGatewayClient;

    @Mock
    private PaymentEventProducer paymentEventProducer;

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private PaymentProcessingService paymentProcessingService;

    @Test
    void evenRandomNumberMarksPaymentSuccessfulAndPublishesEvent() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber()).thenReturn(42);
        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentProcessingService.processPaymentAsync("p-1");

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertNull(payment.getProcessingUntil());

        ArgumentCaptor<PaymentCompletedEvent> event =
                ArgumentCaptor.forClass(PaymentCompletedEvent.class);

        verify(paymentEventProducer).sendPaymentCompletedEvent(event.capture());

        assertEquals("p-1", event.getValue().paymentId());
        assertEquals(101L, event.getValue().orderId());
        assertEquals(7L, event.getValue().userId());
        assertEquals(PaymentStatus.SUCCESS, event.getValue().status());
        assertEquals(new BigDecimal("25.50"), event.getValue().paymentAmount());
    }

    @Test
    void oddRandomNumberMarksPaymentFailedAndPublishesEvent() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber()).thenReturn(41);
        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentProcessingService.processPaymentAsync("p-1");

        assertEquals(PaymentStatus.FAILED, payment.getStatus());

        verify(paymentEventProducer).sendPaymentCompletedEvent(
                argThat(event -> event.status() == PaymentStatus.FAILED)
        );
    }

    @Test
    void zeroIsEvenAndMarksPaymentSuccessful() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber()).thenReturn(0);
        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentProcessingService.processPaymentAsync("p-1");

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
    }

    @Test
    void gatewayFailureDoesNotLeavePaymentPendingAndPublishesFailedEvent() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber())
                .thenThrow(new IllegalStateException("Gateway unavailable"));

        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentProcessingService.processPaymentAsync("p-1");

        assertEquals(PaymentStatus.FAILED, payment.getStatus());

        verify(paymentEventProducer).sendPaymentCompletedEvent(
                argThat(event -> event.status() == PaymentStatus.FAILED)
        );
    }

    @Test
    void gatewayReturningNullIsTreatedAsFailure() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber()).thenReturn(null);

        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentProcessingService.processPaymentAsync("p-1");

        assertEquals(PaymentStatus.FAILED, payment.getStatus());

        verify(paymentEventProducer).sendPaymentCompletedEvent(
                argThat(event -> event.status() == PaymentStatus.FAILED)
        );
    }

    @Test
    void kafkaFailureDoesNotBreakProcessingAndPaymentIsStillSaved() {
        Payment payment = payment();
        mockPaymentClaim(payment);

        when(paymentGatewayClient.generateRandomNumber()).thenReturn(42);

        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        doThrow(new IllegalStateException("Kafka is down"))
                .when(paymentEventProducer)
                .sendPaymentCompletedEvent(any(PaymentCompletedEvent.class));

        assertDoesNotThrow(
                () -> paymentProcessingService.processPaymentAsync("p-1")
        );

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());

        verify(paymentRepository).save(payment);
    }

    @Test
    void paymentNotClaimedDoesNotCallGatewayOrPublishEvent() {
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Payment.class)
        )).thenReturn(null);

        paymentProcessingService.processPaymentAsync("p-1");

        verifyNoInteractions(paymentGatewayClient, paymentEventProducer);
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void mongoFailureWhileClaimingPaymentIsPropagated() {
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Payment.class)
        )).thenThrow(new IllegalStateException("Mongo is down"));

        assertThrows(
                IllegalStateException.class,
                () -> paymentProcessingService.processPaymentAsync("p-1")
        );

        verifyNoInteractions(paymentGatewayClient, paymentEventProducer);
        verifyNoInteractions(paymentRepository);
    }

    private void mockPaymentClaim(Payment payment) {
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Payment.class)
        )).thenReturn(payment);
    }

    private static Payment payment() {
        Payment payment = new Payment();
        payment.setId("p-1");
        payment.setOrderId(101L);
        payment.setUserId(7L);
        payment.setPaymentAmount(new BigDecimal("25.50"));
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTimestamp(Instant.parse("2026-01-10T12:00:00Z"));
        return payment;
    }
}
