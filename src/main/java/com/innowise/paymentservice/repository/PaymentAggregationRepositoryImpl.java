package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.PaymentStatus;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.match;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.group;

@Repository
@RequiredArgsConstructor
public class PaymentAggregationRepositoryImpl implements PaymentAggregationRepository {

    private final MongoTemplate mongoTemplate;

    @Override
    public BigDecimal getTotalAmountByUserIdAndDateRange(
            Long userId,
            Instant startDate,
            Instant endDate
    ) {
        Aggregation aggregation = Aggregation.newAggregation(
                match(
                        Criteria.where("user_id").is(userId)
                                .and("status").is(PaymentStatus.SUCCESS)
                                .and("timestamp").gte(startDate).lte(endDate)
                ),
                group().sum("payment_amount").as("totalAmount")
        );

        return getTotalAmount(aggregation);
    }

    @Override
    public BigDecimal getTotalAmountByDateRange(
            Instant startDate,
            Instant endDate
    ) {
        Aggregation aggregation = Aggregation.newAggregation(
                match(
                        Criteria.where("timestamp").gte(startDate).lte(endDate)
                                .and("status").is(PaymentStatus.SUCCESS)
                ),
                group().sum("payment_amount").as("totalAmount")
        );

        return getTotalAmount(aggregation);
    }

    private BigDecimal getTotalAmount(Aggregation aggregation) {
        AggregationResults<PaymentTotal> results =
                mongoTemplate.aggregate(
                        aggregation,
                        "payments",
                        PaymentTotal.class
                );

        PaymentTotal result = results.getUniqueMappedResult();

        return result != null && result.getTotalAmount() != null
                ? result.getTotalAmount()
                : BigDecimal.ZERO;
    }

    @Getter
    public static class PaymentTotal {

        private BigDecimal totalAmount;
    }
}
