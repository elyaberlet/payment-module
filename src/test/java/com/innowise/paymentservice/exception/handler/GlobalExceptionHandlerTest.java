package com.innowise.paymentservice.exception.handler;

import com.innowise.paymentservice.exception.InvalidDateRangeException;
import com.innowise.paymentservice.exception.PaymentAccessDeniedException;
import com.innowise.paymentservice.exception.PaymentNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void handlePaymentNotFound_shouldReturn404() {
        ResponseEntity<Map<String, Object>> response =
                handler.handlePaymentNotFound(new PaymentNotFoundException("Payment not found: p-1"));

        assertError(response, HttpStatus.NOT_FOUND, "Payment not found: p-1");
    }

    @Test
    void handlePaymentAccessDenied_shouldReturn403() {
        ResponseEntity<Map<String, Object>> response =
                handler.handlePaymentAccessDenied(new PaymentAccessDeniedException("Not your payment"));

        assertError(response, HttpStatus.FORBIDDEN, "Not your payment");
    }

    @Test
    void handleInvalidDateRange_shouldReturn400() {
        ResponseEntity<Map<String, Object>> response =
                handler.handleInvalidDateRange(new InvalidDateRangeException("Start date must not be after end date"));

        assertError(response, HttpStatus.BAD_REQUEST, "Start date must not be after end date");
    }

    @Test
    void handleValidationException_shouldReturnFirstFieldError() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "orderId", "must not be null"));
        bindingResult.addError(new FieldError("request", "paymentAmount", "must be greater than 0"));

        ResponseEntity<Map<String, Object>> response = handler.handleValidationException(
                new MethodArgumentNotValidException(parameter(), bindingResult));

        assertError(response, HttpStatus.BAD_REQUEST, "orderId: must not be null");
    }

    @Test
    void handleValidationException_shouldFallBackToGenericMessageWithoutFieldErrors() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");

        ResponseEntity<Map<String, Object>> response = handler.handleValidationException(
                new MethodArgumentNotValidException(parameter(), bindingResult));

        assertError(response, HttpStatus.BAD_REQUEST, "Validation failed");
    }

    private void assertError(ResponseEntity<Map<String, Object>> response, HttpStatus status, String message) {
        assertEquals(status, response.getStatusCode());

        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(status.value(), body.get("status"));
        assertEquals(status.getReasonPhrase(), body.get("error"));
        assertEquals(message, body.get("message"));
        assertInstanceOf(Instant.class, body.get("timestamp"));
    }

    private static MethodParameter parameter() throws NoSuchMethodException {
        Method method = GlobalExceptionHandlerTest.class.getDeclaredMethod("handlerMethod", String.class);
        return new MethodParameter(method, 0);
    }

    @SuppressWarnings("unused")
    private void handlerMethod(String body) {
    }
}

