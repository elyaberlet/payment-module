package com.innowise.paymentservice.event;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.innowise.paymentservice.model.PaymentStatus;

import java.math.BigDecimal;

public record PaymentCompletedEvent(
        @JsonProperty("payment_id") String paymentId,
        @JsonProperty("order_id") Long orderId,
        @JsonProperty("user_id") Long userId,
        PaymentStatus status,
        @JsonProperty("payment_amount") BigDecimal paymentAmount
) {
}

