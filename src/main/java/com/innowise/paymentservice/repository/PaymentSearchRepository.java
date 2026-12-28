package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PaymentSearchRepository {

    Page<Payment> findByFilters(PaymentFilter filter, Pageable pageable);
}
