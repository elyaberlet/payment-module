package com.innowise.paymentservice.mapper;

import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PaymentMapperTest {

    private final PaymentMapper mapper = Mappers.getMapper(PaymentMapper.class);

    @Test
    void toResponse_shouldMapAllFields() {
        Payment payment = new Payment();
        payment.setId("p-1");
        payment.setOrderId(101L);
        payment.setUserId(7L);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setTimestamp(Instant.parse("2026-01-10T12:00:00Z"));
        payment.setPaymentAmount(new BigDecimal("25.50"));

        PaymentResponse response = mapper.toResponse(payment);

        assertEquals("p-1", response.id());
        assertEquals(101L, response.orderId());
        assertEquals(7L, response.userId());
        assertEquals(PaymentStatus.SUCCESS, response.status());
        assertEquals(Instant.parse("2026-01-10T12:00:00Z"), response.timestamp());
        assertEquals(new BigDecimal("25.50"), response.paymentAmount());
    }

    @Test
    void toResponse_shouldReturnNullForNullPayment() {
        assertNull(mapper.toResponse(null));
    }
}
