package com.innowise.paymentservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.innowise.paymentservice.model.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(

        String id,

        @JsonProperty("order_id")
        Long orderId,

        @JsonProperty("user_id")
        Long userId,

        PaymentStatus status,

        Instant timestamp,

        @JsonProperty("payment_amount")
        BigDecimal paymentAmount

) {
}
