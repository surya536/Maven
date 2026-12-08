package com.example.demo.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entiy.Student;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        request = new MockHttpServletRequest();
        request.setRequestURI("/api/students");
    }

    @Test
    void responseStatusExceptionPreservesHttpStatusAndReason() {
        ResponseStatusException exception = new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Student not found with id: 99");

        ResponseEntity<Map<String, Object>> response =
                handler.handleResponseStatusException(exception, request);

        assertEquals(404, response.getStatusCodeValue());
        assertEquals("Student not found with id: 99", response.getBody().get("message"));
        assertCommonErrorFields(response, 404, "Not Found");
    }

    @Test
    void validationExceptionReturnsFieldErrorsAndBadRequest() {
        BindingResult bindingResult = new BeanPropertyBindingResult(new Student(), "student");
        bindingResult.rejectValue("name", "NotBlank", "Student name is required");
        MethodArgumentNotValidException exception =
                new MethodArgumentNotValidException(null, bindingResult);

        ResponseEntity<Map<String, Object>> response =
                handler.handleValidationException(exception, request);

        assertEquals(400, response.getStatusCodeValue());
        assertEquals("Request validation failed", response.getBody().get("message"));
        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) response.getBody().get("validationErrors");
        assertEquals("Student name is required", errors.get("name"));
        assertCommonErrorFields(response, 400, "Bad Request");
    }

    @Test
    void unreadableRequestReturnsSafeBadRequestMessage() {
        HttpMessageNotReadableException exception =
                new HttpMessageNotReadableException("Malformed JSON");

        ResponseEntity<Map<String, Object>> response =
                handler.handleUnreadableRequest(exception, request);

        assertEquals(400, response.getStatusCodeValue());
        assertEquals(
                "Request body is missing or contains invalid JSON",
                response.getBody().get("message"));
        assertCommonErrorFields(response, 400, "Bad Request");
    }

    @Test
    void unexpectedExceptionDoesNotExposeInternalDetails() {
        IllegalStateException exception =
                new IllegalStateException("sensitive internal diagnostic");

        ResponseEntity<Map<String, Object>> response =
                handler.handleUnexpectedException(exception, request);

        assertEquals(500, response.getStatusCodeValue());
        assertEquals("An unexpected error occurred", response.getBody().get("message"));
        assertCommonErrorFields(response, 500, "Internal Server Error");
    }

    private void assertCommonErrorFields(
            ResponseEntity<Map<String, Object>> response, int status, String error) {
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(status, body.get("status"));
        assertEquals(error, body.get("error"));
        assertEquals("/api/students", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }
}
