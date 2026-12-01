package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataMongoTest
@Testcontainers
class PaymentRepositoryTest {

    private static final Instant START =
            Instant.parse("2026-01-01T00:00:00Z");

    private static final Instant END =
            Instant.parse("2026-01-31T23:59:59Z");

    @Container
    @ServiceConnection
    static final MongoDBContainer MONGO =
            new MongoDBContainer("mongo:7.0");

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void cleanUp() {
        paymentRepository.deleteAll();
    }

    // ---------- сохранение и маппинг ----------

    @Test
    void save_shouldStoreFieldsUnderDocumentNamesAndAmountAsDecimal128() {
        Payment saved = paymentRepository.save(
                payment(7L, 101L, PaymentStatus.PENDING,
                        "25.50", "2026-01-10T12:00:00Z"));

        assertThat(saved.getId()).isNotBlank();

        Document raw = mongoTemplate.getCollection("payments")
                .find()
                .first();

        assertThat(raw).isNotNull();
        assertThat(raw.getLong("order_id")).isEqualTo(101L);
        assertThat(raw.getLong("user_id")).isEqualTo(7L);
        assertThat(raw.getString("status")).isEqualTo("PENDING");
        assertThat(raw.get("payment_amount")).isInstanceOf(Decimal128.class);
        assertThat(raw.getDate("timestamp")).isNotNull();
    }

    @Test
    void findById_shouldReturnStoredPayment() {
        Payment saved = paymentRepository.save(
                payment(7L, 101L, PaymentStatus.SUCCESS,
                        "25.50", "2026-01-10T12:00:00Z"));

        Payment found = paymentRepository.findById(saved.getId())
                .orElseThrow();

        assertThat(found.getUserId()).isEqualTo(7L);
        assertThat(found.getOrderId()).isEqualTo(101L);
        assertThat(found.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(found.getPaymentAmount()).isEqualByComparingTo("25.50");
        assertThat(found.getTimestamp())
                .isEqualTo(Instant.parse("2026-01-10T12:00:00Z"));
    }

    // ---------- findByFilters ----------

    @Test
    void findByFilters_withoutFiltersShouldReturnAllPayments() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                new PaymentFilter(),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent()).hasSize(4);
        assertThat(result.getTotalElements()).isEqualTo(4);
        assertThat(result.getTotalPages()).isEqualTo(1);
    }

    @Test
    void findByFilters_shouldFilterByUserId() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                filter(7L, null, null),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent())
                .hasSize(3)
                .allMatch(p -> p.getUserId().equals(7L));

        assertThat(result.getTotalElements()).isEqualTo(3);
    }

    @Test
    void findByFilters_shouldFilterByOrderId() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                filter(null, 105L, null),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent())
                .hasSize(2)
                .allMatch(p -> p.getOrderId().equals(105L));

        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void findByFilters_shouldFilterByStatus() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                filter(null, null, PaymentStatus.FAILED),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent())
                .hasSize(1)
                .allMatch(p -> p.getStatus() == PaymentStatus.FAILED);

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void findByFilters_shouldCombineAllFilters() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                filter(7L, 105L, PaymentStatus.SUCCESS),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getPaymentAmount())
                .isEqualByComparingTo("30.00");

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void findByFilters_shouldReturnEmptyPageWhenNothingMatches() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                filter(999L, null, null),
                PageRequest.of(0, 20)
        );

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
    }

    @Test
    void findByFilters_shouldApplyPagination() {
        seedForFilters();

        Page<Payment> firstPage = paymentRepository.findByFilters(
                new PaymentFilter(),
                PageRequest.of(0, 2, Sort.by(Sort.Direction.ASC, "timestamp"))
        );

        Page<Payment> secondPage = paymentRepository.findByFilters(
                new PaymentFilter(),
                PageRequest.of(1, 2, Sort.by(Sort.Direction.ASC, "timestamp"))
        );

        assertThat(firstPage.getContent()).hasSize(2);
        assertThat(secondPage.getContent()).hasSize(2);

        assertThat(firstPage.getTotalElements()).isEqualTo(4);
        assertThat(secondPage.getTotalElements()).isEqualTo(4);

        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(secondPage.getTotalPages()).isEqualTo(2);

        assertThat(firstPage.getNumber()).isZero();
        assertThat(secondPage.getNumber()).isEqualTo(1);

        assertThat(firstPage.getContent())
                .extracting(Payment::getTimestamp)
                .doesNotContainAnyElementsOf(
                        secondPage.getContent().stream()
                                .map(Payment::getTimestamp)
                                .toList()
                );
    }

    @Test
    void findByFilters_shouldSortPaymentsByTimestampDescending() {
        seedForFilters();

        Page<Payment> result = paymentRepository.findByFilters(
                new PaymentFilter(),
                PageRequest.of(
                        0,
                        20,
                        Sort.by(Sort.Direction.DESC, "timestamp")
                )
        );

        assertThat(result.getContent())
                .extracting(Payment::getTimestamp)
                .isSortedAccordingTo((first, second) ->
                        second.compareTo(first));
    }

    // ---------- агрегации ----------

    @Test
    void getTotalAmountByUserIdAndDateRange_shouldSumOnlySuccessfulPaymentsOfUserInRange() {
        seedForAggregation();

        BigDecimal total =
                paymentRepository.getTotalAmountByUserIdAndDateRange(
                        7L, START, END
                );

        // 25.50 + 74.50 (граница конца) + 5.00 (граница начала)
        assertThat(total).isEqualByComparingTo("105.00");
    }

    @Test
    void getTotalAmountByDateRange_shouldSumSuccessfulPaymentsOfAllUsersInRange() {
        seedForAggregation();

        BigDecimal total =
                paymentRepository.getTotalAmountByDateRange(START, END);

        // 105.00 пользователя 7 + 50.00 пользователя 8
        assertThat(total).isEqualByComparingTo("155.00");
    }

    @Test
    void getTotalAmountByUserIdAndDateRange_shouldReturnZeroWhenNothingMatches() {
        seedForAggregation();

        assertThat(
                paymentRepository.getTotalAmountByUserIdAndDateRange(
                        999L, START, END
                )
        ).isEqualByComparingTo("0");
    }

    @Test
    void getTotalAmountByDateRange_shouldReturnZeroForEmptyCollection() {
        assertThat(
                paymentRepository.getTotalAmountByDateRange(START, END)
        ).isEqualByComparingTo("0");
    }

    @Test
    void getTotalAmountByDateRange_shouldReturnZeroWhenRangeHasNoPayments() {
        seedForAggregation();

        Instant from = Instant.parse("2030-01-01T00:00:00Z");
        Instant to = Instant.parse("2030-12-31T23:59:59Z");

        assertThat(
                paymentRepository.getTotalAmountByDateRange(from, to)
        ).isEqualByComparingTo("0");
    }

    // ---------- данные ----------

    private void seedForFilters() {
        paymentRepository.saveAll(List.of(
                payment(7L, 105L, PaymentStatus.SUCCESS,
                        "30.00", "2026-01-10T12:00:00Z"),
                payment(7L, 105L, PaymentStatus.FAILED,
                        "30.00", "2026-01-10T12:05:00Z"),
                payment(7L, 106L, PaymentStatus.PENDING,
                        "15.00", "2026-01-11T09:00:00Z"),
                payment(8L, 107L, PaymentStatus.SUCCESS,
                        "40.00", "2026-01-12T09:00:00Z")
        ));
    }

    private void seedForAggregation() {
        paymentRepository.saveAll(List.of(
                payment(7L, 1L, PaymentStatus.SUCCESS,
                        "25.50", "2026-01-10T12:00:00Z"),
                payment(7L, 2L, PaymentStatus.SUCCESS,
                        "74.50", "2026-01-31T23:59:59Z"), // граница конца
                payment(7L, 3L, PaymentStatus.SUCCESS,
                        "5.00", "2026-01-01T00:00:00Z"), // граница начала
                payment(7L, 4L, PaymentStatus.SUCCESS,
                        "10.00", "2025-12-31T23:59:59Z"), // до диапазона
                payment(7L, 5L, PaymentStatus.SUCCESS,
                        "20.00", "2026-02-01T00:00:00Z"), // после диапазона
                payment(7L, 6L, PaymentStatus.FAILED,
                        "500.00", "2026-01-15T10:00:00Z"), // не успешный
                payment(7L, 7L, PaymentStatus.PENDING,
                        "600.00", "2026-01-16T10:00:00Z"), // не успешный
                payment(8L, 8L, PaymentStatus.SUCCESS,
                        "50.00", "2026-01-20T10:00:00Z") // другой пользователь
        ));
    }

    private static PaymentFilter filter(
            Long userId,
            Long orderId,
            PaymentStatus status
    ) {
        PaymentFilter filter = new PaymentFilter();
        filter.setUserId(userId);
        filter.setOrderId(orderId);
        filter.setStatus(status);
        return filter;
    }

    private static Payment payment(
            Long userId,
            Long orderId,
            PaymentStatus status,
            String amount,
            String timestamp
    ) {
        Payment payment = new Payment();
        payment.setUserId(userId);
        payment.setOrderId(orderId);
        payment.setStatus(status);
        payment.setPaymentAmount(new BigDecimal(amount));
        payment.setTimestamp(Instant.parse(timestamp));
        return payment;
    }
}
