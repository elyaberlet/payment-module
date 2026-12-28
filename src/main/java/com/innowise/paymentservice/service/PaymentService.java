package com.innowise.paymentservice.service;

import com.innowise.paymentservice.dto.CreatePaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.exception.InvalidDateRangeException;
import com.innowise.paymentservice.exception.PaymentAccessDeniedException;
import com.innowise.paymentservice.exception.PaymentNotFoundException;
import com.innowise.paymentservice.mapper.PaymentMapper;
import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentFilter;
import com.innowise.paymentservice.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentMapper paymentMapper;
    private final PaymentRepository paymentRepository;
    private final PaymentProcessingService paymentProcessingService;

    public PaymentResponse createPayment(
            CreatePaymentRequest request,
            Long userId
    ) {
        Payment payment = new Payment();

        payment.setOrderId(request.orderId());
        payment.setPaymentAmount(request.paymentAmount());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTimestamp(Instant.now());
        payment.setUserId(userId);

        Payment savedPayment = paymentRepository.save(payment);

        paymentProcessingService.processPaymentAsync(savedPayment.getId());

        log.info("Payment created. Asynchronous processing scheduled.");

        return paymentMapper.toResponse(savedPayment);
    }

    public PaymentResponse getPaymentById(
            String paymentId,
            Long userId,
            boolean isAdmin
    ) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(
                        "Payment not found"
                ));

        if (!isAdmin && !userId.equals(payment.getUserId())) {
            throw new PaymentAccessDeniedException(
                    "You are not allowed to access this payment"
            );
        }

        return paymentMapper.toResponse(payment);
    }

    public Page<PaymentResponse> getPayments(
            PaymentFilter filter,
            Pageable pageable
    ) {
        return paymentRepository.findByFilters(filter, pageable)
                .map(paymentMapper::toResponse);
    }

    public BigDecimal getUserPaymentSummary(
            Long userId,
            Instant startDate,
            Instant endDate
    ) {
        validateDateRange(startDate, endDate);

        return paymentRepository.getTotalAmountByUserIdAndDateRange(
                userId,
                startDate,
                endDate
        );
    }

    public BigDecimal getPlatformPaymentSummary(
            Instant startDate,
            Instant endDate
    ) {
        validateDateRange(startDate, endDate);

        return paymentRepository.getTotalAmountByDateRange(
                startDate,
                endDate
        );
    }

    private void validateDateRange(Instant startDate, Instant endDate) {
        if (startDate == null || endDate == null) {
            throw new InvalidDateRangeException(
                    "Start date and end date must not be null"
            );
        }

        if (startDate.isAfter(endDate)) {
            throw new InvalidDateRangeException(
                    "Start date must not be after end date"
            );
        }
    }
}