package com.innowise.paymentservice.event;

import com.innowise.paymentservice.model.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventProducerTest {

    private static final String TOPIC = "payment-events";

    @Mock
    private KafkaTemplate<String, PaymentCompletedEvent> kafkaTemplate;

    private PaymentEventProducer producer;

    @BeforeEach
    void setUp() {
        producer = new PaymentEventProducer(kafkaTemplate);
        ReflectionTestUtils.setField(producer, "topic", TOPIC);
    }

    @Test
    void sendPaymentCompletedEvent_shouldSendToConfiguredTopicWithOrderIdAsKey() {
        PaymentCompletedEvent event = event();
        when(kafkaTemplate.send(TOPIC, "101", event))
                .thenReturn(CompletableFuture.completedFuture(null));

        producer.sendPaymentCompletedEvent(event);

        verify(kafkaTemplate).send(TOPIC, "101", event);
    }

    @Test
    void sendPaymentCompletedEvent_shouldNotThrowWhenBrokerRejectsMessage() {
        PaymentCompletedEvent event = event();
        when(kafkaTemplate.send(TOPIC, "101", event))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker is down")));

        assertDoesNotThrow(() -> producer.sendPaymentCompletedEvent(event));

        verify(kafkaTemplate).send(TOPIC, "101", event);
    }

    private static PaymentCompletedEvent event() {
        return new PaymentCompletedEvent(
                "p-1", 101L, 7L, PaymentStatus.SUCCESS, new BigDecimal("25.50"));
    }
}
