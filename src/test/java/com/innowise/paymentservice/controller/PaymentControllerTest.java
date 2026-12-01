package com.innowise.paymentservice.controller;

import com.innowise.paymentservice.config.SecurityConfig;
import com.innowise.paymentservice.dto.CreatePaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.exception.InvalidDateRangeException;
import com.innowise.paymentservice.exception.PaymentAccessDeniedException;
import com.innowise.paymentservice.exception.PaymentNotFoundException;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentFilter;
import com.innowise.paymentservice.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties =
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:9/.well-known/jwks.json")
class PaymentControllerTest {

    private static final String START = "2026-01-01T00:00:00Z";
    private static final String END = "2026-01-31T23:59:59Z";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void createPayment_shouldReturnAcceptedWithPendingStatus() throws Exception {
        when(paymentService.createPayment(any(CreatePaymentRequest.class), org.mockito.ArgumentMatchers.eq(7L)))
                .thenReturn(response("p-1", 101L, 7L, PaymentStatus.PENDING));

        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.50}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value("p-1"))
                .andExpect(jsonPath("$.order_id").value(101))
                .andExpect(jsonPath("$.user_id").value(7))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.payment_amount").value(25.5));

        ArgumentCaptor<CreatePaymentRequest> captor =
                ArgumentCaptor.forClass(CreatePaymentRequest.class);

        verify(paymentService).createPayment(captor.capture(), org.mockito.ArgumentMatchers.eq(7L));

        assertEquals(101L, captor.getValue().orderId());
        assertEquals(new BigDecimal("25.50"), captor.getValue().paymentAmount());
    }

    @Test
    void createPayment_shouldAcceptUserIdClaimGivenAsString() throws Exception {
        when(paymentService.createPayment(any(CreatePaymentRequest.class), org.mockito.ArgumentMatchers.eq(7L)))
                .thenReturn(response("p-1", 101L, 7L, PaymentStatus.PENDING));

        mockMvc.perform(post("/api/payments")
                        .with(jwt().jwt(token -> token
                                        .claim("user_id", "7")
                                        .claim("role", "USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.50}"))
                .andExpect(status().isAccepted());

        verify(paymentService).createPayment(any(CreatePaymentRequest.class), org.mockito.ArgumentMatchers.eq(7L));
    }

    @Test
    void createPayment_shouldBeAllowedForAdmin() throws Exception {
        when(paymentService.createPayment(any(CreatePaymentRequest.class), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(response("p-1", 101L, 1L, PaymentStatus.PENDING));

        mockMvc.perform(post("/api/payments")
                        .with(asUser(1, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":10}"))
                .andExpect(status().isAccepted());
    }

    @Test
    void createPayment_shouldRejectMissingOrderId() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payment_amount\":25.50}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldRejectNonPositiveAmount() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":-5}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldRejectAmountWithMoreThanTwoDecimalPlaces() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.555}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldRejectAmountWithTooManyIntegerDigits() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":12345678901.00}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldRejectMalformedJson() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldReturnUnauthorizedWhenTokenHasNoUserIdClaim() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(jwt().jwt(token -> token
                                        .claim("role", "USER")
                                        .claim("token_type", "access"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.50}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldReturnUnauthorizedWhenUserIdClaimIsInvalid() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(jwt().jwt(token -> token
                                        .claim("user_id", "abc")
                                        .claim("role", "USER")
                                        .claim("token_type", "access"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.50}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(paymentService);
    }

    @Test
    void createPayment_shouldReturnForbiddenForServiceRole() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":101,\"payment_amount\":25.50}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPaymentById_shouldReturnPaymentForOwner() throws Exception {
        when(paymentService.getPaymentById("p-1", 7L, false))
                .thenReturn(response("p-1", 101L, 7L, PaymentStatus.SUCCESS));

        mockMvc.perform(get("/api/payments/p-1").with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("p-1"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.order_id").value(101))
                .andExpect(jsonPath("$.user_id").value(7));
    }

    @Test
    void getPaymentById_shouldPassAdminFlagForAdmin() throws Exception {
        when(paymentService.getPaymentById("p-1", 1L, true))
                .thenReturn(response("p-1", 101L, 7L, PaymentStatus.SUCCESS));

        mockMvc.perform(get("/api/payments/p-1").with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user_id").value(7));
    }

    @Test
    void getPaymentById_shouldReturnNotFound() throws Exception {
        when(paymentService.getPaymentById("missing", 7L, false))
                .thenThrow(new PaymentNotFoundException("Payment not found: missing"));

        mockMvc.perform(get("/api/payments/missing").with(asUser(7, "USER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Payment not found: missing"));
    }

    @Test
    void getPaymentById_shouldReturnForbiddenForForeignPayment() throws Exception {
        when(paymentService.getPaymentById("p-1", 8L, false))
                .thenThrow(new PaymentAccessDeniedException(
                        "You are not allowed to access this payment"));

        mockMvc.perform(get("/api/payments/p-1").with(asUser(8, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message")
                        .value("You are not allowed to access this payment"));
    }

    @Test
    void getPaymentById_shouldReturnUnauthorizedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/payments/p-1"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- GET /api/payments ----------

    @Test
    void getPayments_shouldOverrideUserIdWithJwtUserForRegularUser() throws Exception {
        Page<PaymentResponse> paymentPage = new PageImpl<>(
                List.of(response("p-1", 105L, 7L, PaymentStatus.SUCCESS)),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "timestamp")),
                1
        );

        when(paymentService.getPayments(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(paymentPage);

        mockMvc.perform(get("/api/payments")
                        .param("userId", "999")
                        .param("orderId", "105")
                        .param("status", "SUCCESS")
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("p-1"))
                .andExpect(jsonPath("$.content[0].order_id").value(105))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20));

        PaymentFilter filter = capturedFilter();

        assertEquals(7L, filter.getUserId());
        assertEquals(105L, filter.getOrderId());
        assertEquals(PaymentStatus.SUCCESS, filter.getStatus());

        Pageable pageable = capturedPageable();

        assertEquals(0, pageable.getPageNumber());
        assertEquals(20, pageable.getPageSize());
        assertEquals(Sort.Direction.DESC,
                pageable.getSort().getOrderFor("timestamp").getDirection());
    }

    @Test
    void getPayments_shouldRestrictRegularUserToOwnPaymentsWithoutUserIdParameter()
            throws Exception {

        when(paymentService.getPayments(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/api/payments")
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.number").value(0));

        PaymentFilter filter = capturedFilter();

        assertEquals(7L, filter.getUserId());
        assertNull(filter.getOrderId());
        assertNull(filter.getStatus());
    }

    @Test
    void getPayments_shouldAllowAdminToFilterByAnyUser() throws Exception {
        when(paymentService.getPayments(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/api/payments")
                        .param("userId", "999")
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk());

        assertEquals(999L, capturedFilter().getUserId());
    }

    @Test
    void getPayments_shouldNotRestrictAdminWithoutUserIdParameter() throws Exception {
        when(paymentService.getPayments(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/api/payments")
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk());

        assertNull(capturedFilter().getUserId());
    }

    @Test
    void getPayments_shouldRejectUnknownStatus() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("status", "UNKNOWN")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPayments_shouldApplyRequestedPaginationAndSorting() throws Exception {
        when(paymentService.getPayments(any(PaymentFilter.class), any(Pageable.class)))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/api/payments")
                        .param("page", "2")
                        .param("size", "10")
                        .param("sortBy", "paymentAmount")
                        .param("direction", "ASC")
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk());

        Pageable pageable = capturedPageable();

        assertEquals(2, pageable.getPageNumber());
        assertEquals(10, pageable.getPageSize());
        assertEquals(Sort.Direction.ASC,
                pageable.getSort().getOrderFor("paymentAmount").getDirection());
    }

    @Test
    void getPayments_shouldRejectNegativePage() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("page", "-1")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPayments_shouldRejectPageSizeGreaterThanMaximum() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("size", "101")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPayments_shouldRejectZeroPageSize() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("size", "0")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPayments_shouldRejectUnsupportedSortField() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("sortBy", "userId")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPayments_shouldRejectInvalidSortDirection() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .param("direction", "INVALID")
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    // ---------- GET /api/payments/users/{userId}/summary ----------

    @Test
    void getUserPaymentSummary_shouldReturnTotalForOwnUser() throws Exception {
        when(paymentService.getUserPaymentSummary(
                7L, Instant.parse(START), Instant.parse(END)))
                .thenReturn(new BigDecimal("75.00"));

        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(75.0));
    }

    @Test
    void getUserPaymentSummary_shouldRejectForeignUserForRegularUser() throws Exception {
        mockMvc.perform(get("/api/payments/users/8/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .with(asUser(7, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("You are not allowed to access this payment summary"));

        verifyNoInteractions(paymentService);
    }

    @Test
    void getUserPaymentSummary_shouldAllowAdminToReadAnyUser() throws Exception {
        when(paymentService.getUserPaymentSummary(
                8L, Instant.parse(START), Instant.parse(END)))
                .thenReturn(new BigDecimal("10.00"));

        mockMvc.perform(get("/api/payments/users/8/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(10.0));
    }

    @Test
    void getUserPaymentSummary_shouldRequireDateRange() throws Exception {
        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", START)
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getUserPaymentSummary_shouldRejectMalformedDate() throws Exception {
        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", "yesterday")
                        .param("endDate", END)
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getUserPaymentSummary_shouldReturnBadRequestForInvertedRange() throws Exception {
        when(paymentService.getUserPaymentSummary(
                7L, Instant.parse(END), Instant.parse(START)))
                .thenThrow(new InvalidDateRangeException(
                        "Start date must not be after end date"));

        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", END)
                        .param("endDate", START)
                        .with(asUser(7, "USER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Start date must not be after end date"));
    }

    // ---------- GET /api/payments/summary ----------

    @Test
    void getPlatformPaymentSummary_shouldReturnTotalForAdmin() throws Exception {
        when(paymentService.getPlatformPaymentSummary(
                Instant.parse(START), Instant.parse(END)))
                .thenReturn(new BigDecimal("155.00"));

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(155.0));
    }

    @Test
    void getPlatformPaymentSummary_shouldBeForbiddenForRegularUser() throws Exception {
        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .with(asUser(7, "USER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(paymentService);
    }

    @Test
    void getPlatformPaymentSummary_shouldReturnUnauthorizedWithoutToken()
            throws Exception {
        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", START)
                        .param("endDate", END))
                .andExpect(status().isUnauthorized());
    }

    private PaymentFilter capturedFilter() {
        ArgumentCaptor<PaymentFilter> captor =
                ArgumentCaptor.forClass(PaymentFilter.class);

        verify(paymentService).getPayments(
                captor.capture(),
                org.mockito.ArgumentMatchers.any(Pageable.class)
        );

        return captor.getValue();
    }

    private Pageable capturedPageable() {
        ArgumentCaptor<Pageable> captor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(paymentService).getPayments(
                org.mockito.ArgumentMatchers.any(PaymentFilter.class),
                captor.capture()
        );

        return captor.getValue();
    }

    private static RequestPostProcessor asUser(long userId, String role) {
        return jwt()
                .jwt(token -> token
                        .claim("user_id", userId)
                        .claim("role", role)
                        .claim("token_type", "access"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static PaymentResponse response(
            String id,
            Long orderId,
            Long userId,
            PaymentStatus status
    ) {
        return new PaymentResponse(
                id,
                orderId,
                userId,
                status,
                Instant.parse("2026-01-10T12:00:00Z"),
                new BigDecimal("25.50")
        );
    }
}
