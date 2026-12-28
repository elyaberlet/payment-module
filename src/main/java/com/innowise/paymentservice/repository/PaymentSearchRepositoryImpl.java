package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.Payment;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class PaymentSearchRepositoryImpl implements PaymentSearchRepository {

    private final MongoTemplate mongoTemplate;

    @Override
    public Page<Payment> findByFilters(
            PaymentFilter filter,
            Pageable pageable
    ) {
        List<Criteria> criteriaList = new ArrayList<>();

        if (filter.getUserId() != null) {
            criteriaList.add(
                    Criteria.where("user_id").is(filter.getUserId())
            );
        }

        if (filter.getOrderId() != null) {
            criteriaList.add(
                    Criteria.where("order_id").is(filter.getOrderId())
            );
        }

        if (filter.getStatus() != null) {
            criteriaList.add(
                    Criteria.where("status").is(filter.getStatus())
            );
        }

        Query query = new Query();

        if (!criteriaList.isEmpty()) {
            query.addCriteria(
                    new Criteria().andOperator(
                            criteriaList.toArray(new Criteria[0])
                    )
            );
        }

        Query countQuery = Query.of(query);

        query.with(pageable);

        List<Payment> payments = mongoTemplate.find(
                query,
                Payment.class
        );

        countQuery.skip(0);
        countQuery.limit(0);

        long total = mongoTemplate.count(
                countQuery,
                Payment.class
        );

        return new PageImpl<>(payments, pageable, total);
    }
}
