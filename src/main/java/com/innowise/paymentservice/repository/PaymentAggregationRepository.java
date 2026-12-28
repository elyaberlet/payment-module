package com.innowise.paymentservice.repository;

import java.math.BigDecimal;
import java.time.Instant;

public interface PaymentAggregationRepository {

    BigDecimal getTotalAmountByUserIdAndDateRange(
            Long userId,
            Instant startDate,
            Instant endDate
    );

    BigDecimal getTotalAmountByDateRange(
            Instant startDate,
            Instant endDate
    );
}