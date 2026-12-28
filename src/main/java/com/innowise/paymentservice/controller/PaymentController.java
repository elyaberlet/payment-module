package com.innowise.paymentservice.controller;

import com.innowise.paymentservice.dto.CreatePaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.exception.InvalidJwtClaimException;
import com.innowise.paymentservice.exception.PaymentAccessDeniedException;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentFilter;
import com.innowise.paymentservice.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "timestamp",
            "paymentAmount",
            "status",
            "orderId"
    );

    private final PaymentService paymentService;

    @PostMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Long currentUserId = getUserId(jwt);

        PaymentResponse response = paymentService.createPayment(
                request,
                currentUserId
        );

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<PaymentResponse> getPaymentById(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Long currentUserId = getUserId(jwt);
        boolean admin = isAdmin(jwt);

        return ResponseEntity.ok(
                paymentService.getPaymentById(id, currentUserId, admin)
        );
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<Page<PaymentResponse>> getPayments(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "timestamp") String sortBy,
            @RequestParam(defaultValue = "DESC") String direction,
            @AuthenticationPrincipal Jwt jwt
    ) {
        validatePagination(page, size);
        validateSortField(sortBy);

        Sort.Direction sortDirection = parseSortDirection(direction);

        PaymentFilter filter = new PaymentFilter();
        filter.setOrderId(orderId);
        filter.setStatus(status);

        filter.setUserId(isAdmin(jwt) ? userId : getUserId(jwt));

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(sortDirection, sortBy)
        );

        return ResponseEntity.ok(
                paymentService.getPayments(filter, pageable)
        );
    }

    @GetMapping("/users/{userId}/summary")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ResponseEntity<BigDecimal> getUserPaymentSummary(
            @PathVariable Long userId,
            @RequestParam @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            ) Instant startDate,
            @RequestParam @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            ) Instant endDate,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Long currentUserId = getUserId(jwt);

        if (!isAdmin(jwt) && !userId.equals(currentUserId)) {
            throw new PaymentAccessDeniedException(
                    "You are not allowed to access this payment summary"
            );
        }

        return ResponseEntity.ok(
                paymentService.getUserPaymentSummary(
                        userId,
                        startDate,
                        endDate
                )
        );
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<BigDecimal> getPlatformPaymentSummary(
            @RequestParam @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            ) Instant startDate,
            @RequestParam @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            ) Instant endDate
    ) {
        return ResponseEntity.ok(
                paymentService.getPlatformPaymentSummary(
                        startDate,
                        endDate
                )
        );
    }

    private void validatePagination(int page, int size) {
        if (page < DEFAULT_PAGE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page number must not be negative"
            );
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE
            );
        }
    }

    private void validateSortField(String sortBy) {
        if (!ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported sort field: " + sortBy
            );
        }
    }

    private Sort.Direction parseSortDirection(String direction) {
        try {
            return Sort.Direction.fromString(direction);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Direction must be ASC or DESC"
            );
        }
    }

    private Long getUserId(Jwt jwt) {
        if (jwt == null) {
            throw new InvalidJwtClaimException("JWT is missing");
        }

        Object claim = jwt.getClaim("user_id");

        try {
            if (claim instanceof Number number) {
                long userId = number.longValue();

                if (userId > 0 && number.doubleValue() == userId) {
                    return userId;
                }
            }

            if (claim instanceof String value && !value.isBlank()) {
                long userId = Long.parseLong(value);

                if (userId > 0) {
                    return userId;
                }
            }
        } catch (NumberFormatException exception) {
            throw new InvalidJwtClaimException(
                    "JWT contains an invalid user_id claim"
            );
        }

        throw new InvalidJwtClaimException(
                "JWT does not contain a valid user_id claim"
        );
    }

    private boolean isAdmin(Jwt jwt) {
        return jwt != null && "ADMIN".equals(jwt.getClaimAsString("role"));
    }
}
