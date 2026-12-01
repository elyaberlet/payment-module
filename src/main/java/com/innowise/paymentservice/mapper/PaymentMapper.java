package com.innowise.paymentservice.mapper;

import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.model.Payment;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PaymentMapper {

    PaymentResponse toResponse(Payment payment);
}
