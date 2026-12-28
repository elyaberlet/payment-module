package com.innowise.paymentservice.event;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
@RequiredArgsConstructor
public class PaymentEventProducer {

    private final KafkaTemplate<String, PaymentCompletedEvent> kafkaTemplate;

    @Value("${app.kafka.payment-events-topic:payment-events}")
    private String topic;

    public CompletableFuture<SendResult<String, PaymentCompletedEvent>> sendPaymentCompletedEvent(
            PaymentCompletedEvent event
    ) {
        return kafkaTemplate.send(topic, event.orderId().toString(), event);
    }
}
