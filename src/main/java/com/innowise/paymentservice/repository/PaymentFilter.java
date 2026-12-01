package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.PaymentStatus;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentFilter {

    private Long userId;

    private Long orderId;

    private PaymentStatus status;
}
