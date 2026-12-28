package com.innowise.paymentservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record CreatePaymentRequest(

        @JsonProperty("order_id")
        @NotNull
        @Positive
        Long orderId,

        @JsonProperty("payment_amount")
        @NotNull
        @Positive
        @Digits(integer = 10, fraction = 2)
        BigDecimal paymentAmount

) {
}
