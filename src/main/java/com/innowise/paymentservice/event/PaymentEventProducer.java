package com.innowise.paymentservice.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventProducer {

    private final KafkaTemplate<String, PaymentCompletedEvent> kafkaTemplate;

    @Value("${app.kafka.payment-events-topic:payment-events}")
    private String topic;

    public void sendPaymentCompletedEvent(PaymentCompletedEvent event) {
        kafkaTemplate.send(topic, event.orderId().toString(), event)
                .whenComplete((result, exception) -> {
                    if (exception == null) {
                        log.info(
                                "Payment event sent to Kafka. Payment ID: {}, Order ID: {}, topic: {}",
                                event.paymentId(),
                                event.orderId(),
                                topic
                        );
                    } else {
                        log.error(
                                "Failed to send payment event. Payment ID: {}, Order ID: {}, topic: {}",
                                event.paymentId(),
                                event.orderId(),
                                topic,
                                exception
                        );
                    }
                });
    }
}
