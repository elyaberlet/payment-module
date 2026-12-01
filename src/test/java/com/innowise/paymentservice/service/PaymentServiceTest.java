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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentMapper paymentMapper;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentProcessingService paymentProcessingService;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void createPaymentStoresPendingPaymentOwnedByJwtUserAndStartsAsyncProcessing() {
        CreatePaymentRequest request =
                new CreatePaymentRequest(101L, new BigDecimal("25.50"));

        PaymentResponse response = response("p-1", 7L);

        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            payment.setId("p-1");
            return payment;
        });

        when(paymentMapper.toResponse(any(Payment.class))).thenReturn(response);

        PaymentResponse actual = paymentService.createPayment(request, 7L);

        assertEquals(response, actual);

        ArgumentCaptor<Payment> captor =
                ArgumentCaptor.forClass(Payment.class);

        verify(paymentRepository).save(captor.capture());

        Payment saved = captor.getValue();

        assertEquals(101L, saved.getOrderId());
        assertEquals(7L, saved.getUserId());
        assertEquals(PaymentStatus.PENDING, saved.getStatus());
        assertEquals(new BigDecimal("25.50"), saved.getPaymentAmount());
        assertNotNull(saved.getTimestamp());

        verify(paymentProcessingService).processPaymentAsync("p-1");
    }

    @Test
    void createPaymentStartsAsyncProcessingOnlyAfterPaymentIsSaved() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            payment.setId("p-1");
            return payment;
        });

        when(paymentMapper.toResponse(any(Payment.class)))
                .thenReturn(response("p-1", 7L));

        paymentService.createPayment(
                new CreatePaymentRequest(101L, new BigDecimal("25.50")),
                7L
        );

        InOrder inOrder = inOrder(paymentRepository, paymentProcessingService);

        inOrder.verify(paymentRepository).save(any(Payment.class));
        inOrder.verify(paymentProcessingService).processPaymentAsync("p-1");
    }

    @Test
    void getPaymentByIdAllowsOwner() {
        Payment payment = payment("p-1", 7L);
        PaymentResponse response = response("p-1", 7L);

        when(paymentRepository.findById("p-1"))
                .thenReturn(Optional.of(payment));

        when(paymentMapper.toResponse(payment))
                .thenReturn(response);

        assertEquals(
                response,
                paymentService.getPaymentById("p-1", 7L, false)
        );
    }

    @Test
    void getPaymentByIdRejectsAnotherUser() {
        when(paymentRepository.findById("p-1"))
                .thenReturn(Optional.of(payment("p-1", 8L)));

        assertThrows(
                PaymentAccessDeniedException.class,
                () -> paymentService.getPaymentById("p-1", 7L, false)
        );

        verifyNoInteractions(paymentMapper);
    }

    @Test
    void adminCanGetAnotherUsersPayment() {
        Payment payment = payment("p-1", 8L);
        PaymentResponse response = response("p-1", 8L);

        when(paymentRepository.findById("p-1"))
                .thenReturn(Optional.of(payment));

        when(paymentMapper.toResponse(payment))
                .thenReturn(response);

        assertEquals(
                response,
                paymentService.getPaymentById("p-1", 7L, true)
        );
    }

    @Test
    void getPaymentByIdThrowsWhenPaymentDoesNotExist() {
        when(paymentRepository.findById("missing"))
                .thenReturn(Optional.empty());

        PaymentNotFoundException exception = assertThrows(
                PaymentNotFoundException.class,
                () -> paymentService.getPaymentById("missing", 7L, false)
        );

        assertEquals("Payment not found: missing", exception.getMessage());

        verifyNoInteractions(paymentMapper);
    }

    // ---------- getPayments ----------

    @Test
    void getPaymentsMapsRepositoryResultsAndPreservesPageMetadata() {
        Payment payment = payment("p-1", 7L);
        PaymentResponse response = response("p-1", 7L);

        Pageable pageable = PageRequest.of(
                0,
                10,
                Sort.by(Sort.Direction.DESC, "timestamp")
        );

        Page<Payment> repositoryPage = new PageImpl<>(
                List.of(payment),
                pageable,
                21
        );

        when(paymentRepository.findByFilters(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(repositoryPage);

        when(paymentMapper.toResponse(payment))
                .thenReturn(response);

        Page<PaymentResponse> actual =
                paymentService.getPayments(new PaymentFilter(), pageable);

        assertEquals(List.of(response), actual.getContent());
        assertEquals(21, actual.getTotalElements());
        assertEquals(3, actual.getTotalPages());
        assertEquals(0, actual.getNumber());
        assertEquals(10, actual.getSize());

        verify(paymentRepository).findByFilters(any(PaymentFilter.class), any(Pageable.class));
        verify(paymentMapper).toResponse(payment);
    }

    @Test
    void getPaymentsPassesFilterAndPageableToRepositoryAsIs() {
        PaymentFilter filter = new PaymentFilter();
        filter.setUserId(7L);
        filter.setOrderId(101L);
        filter.setStatus(PaymentStatus.SUCCESS);

        Pageable pageable = PageRequest.of(
                2,
                5,
                Sort.by(Sort.Direction.ASC, "paymentAmount")
        );

        when(paymentRepository.findByFilters(filter, pageable))
                .thenReturn(Page.empty(pageable));

        Page<PaymentResponse> actual =
                paymentService.getPayments(filter, pageable);

        assertTrue(actual.isEmpty());

        ArgumentCaptor<PaymentFilter> filterCaptor =
                ArgumentCaptor.forClass(PaymentFilter.class);

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(paymentRepository).findByFilters(
                filterCaptor.capture(),
                pageableCaptor.capture()
        );

        assertSame(filter, filterCaptor.getValue());
        assertSame(pageable, pageableCaptor.getValue());
    }

    @Test
    void getPaymentsReturnsEmptyPageWhenRepositoryReturnsNoPayments() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<Payment> emptyPage = Page.empty(pageable);

        when(paymentRepository.findByFilters(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(emptyPage);

        Page<PaymentResponse> actual =
                paymentService.getPayments(new PaymentFilter(), pageable);

        assertTrue(actual.isEmpty());
        assertEquals(0, actual.getTotalElements());
        assertEquals(0, actual.getTotalPages());

        verifyNoInteractions(paymentMapper);
    }

    // ---------- агрегации ----------

    @Test
    void userSummaryDelegatesToAggregationRepository() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        Instant end = Instant.parse("2026-01-31T23:59:59Z");
        BigDecimal expected = new BigDecimal("75.00");

        when(paymentRepository.getTotalAmountByUserIdAndDateRange(7L, start, end))
                .thenReturn(expected);

        assertSame(
                expected,
                paymentService.getUserPaymentSummary(7L, start, end)
        );
    }

    @Test
    void platformSummaryDelegatesToAggregationRepository() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        Instant end = Instant.parse("2026-01-31T23:59:59Z");
        BigDecimal expected = new BigDecimal("175.00");

        when(paymentRepository.getTotalAmountByDateRange(start, end))
                .thenReturn(expected);

        assertSame(
                expected,
                paymentService.getPlatformPaymentSummary(start, end)
        );
    }

    @Test
    void summaryAllowsSingleInstantRange() {
        Instant moment = Instant.parse("2026-01-15T10:00:00Z");

        when(paymentRepository.getTotalAmountByDateRange(moment, moment))
                .thenReturn(BigDecimal.ZERO);

        assertEquals(
                BigDecimal.ZERO,
                paymentService.getPlatformPaymentSummary(moment, moment)
        );
    }

    @Test
    void rejectsInvertedDateRange() {
        Instant start = Instant.parse("2026-02-01T00:00:00Z");
        Instant end = Instant.parse("2026-01-01T00:00:00Z");

        assertThrows(
                InvalidDateRangeException.class,
                () -> paymentService.getPlatformPaymentSummary(start, end)
        );

        assertThrows(
                InvalidDateRangeException.class,
                () -> paymentService.getUserPaymentSummary(7L, start, end)
        );

        verifyNoInteractions(paymentRepository);
    }

    @Test
    void rejectsNullDateRange() {
        assertThrows(
                InvalidDateRangeException.class,
                () -> paymentService.getUserPaymentSummary(
                        7L, null, Instant.now()
                )
        );

        assertThrows(
                InvalidDateRangeException.class,
                () -> paymentService.getPlatformPaymentSummary(
                        Instant.now(), null
                )
        );

        verifyNoInteractions(paymentRepository);
    }

    // ---------- helpers ----------

    private static Payment payment(String id, Long userId) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setUserId(userId);
        payment.setOrderId(101L);
        payment.setPaymentAmount(new BigDecimal("25.50"));
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setTimestamp(Instant.parse("2026-01-10T12:00:00Z"));
        return payment;
    }

    private static PaymentResponse response(String id, Long userId) {
        return new PaymentResponse(
                id,
                101L,
                userId,
                PaymentStatus.SUCCESS,
                Instant.parse("2026-01-10T12:00:00Z"),
                new BigDecimal("25.50")
        );
    }
}
