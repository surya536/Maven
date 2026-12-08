package com.example.demo.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestObservabilityFilterTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void preservesSafeRequestIdAndReturnsItToCaller() throws Exception {
        RequestObservabilityFilter filter = new RequestObservabilityFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.addHeader("X-Request-ID", "frontend-request_123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("frontend-request_123", response.getHeader("X-Request-ID"));
    }

    @Test
    void replacesUnsafeRequestIdWithGeneratedValue() throws Exception {
        RequestObservabilityFilter filter = new RequestObservabilityFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.addHeader("X-Request-ID", "bad request\r\nforged");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader("X-Request-ID");
        assertNotNull(requestId);
        assertNotEquals("bad request\r\nforged", requestId);
        assertEquals(36, requestId.length());
    }

    @Test
    void requestLogContainsCorrelationIdButNeverQueryOrAuthorizationSecrets() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(RequestObservabilityFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/reset-password");
            request.setQueryString("token=very-secret-reset-token");
            request.addHeader("Authorization", "Bearer very-secret-access-token");
            request.addHeader("X-Request-ID", "trace-safe-123");
            MockHttpServletResponse response = new MockHttpServletResponse();

            new RequestObservabilityFilter().doFilter(request, response, new MockFilterChain());

            List<ILoggingEvent> events = appender.list;
            assertEquals(1, events.size());
            ILoggingEvent event = events.get(0);
            assertEquals("trace-safe-123", event.getMDCPropertyMap().get("requestId"));
            assertFalse(event.getFormattedMessage().contains("very-secret-reset-token"));
            assertFalse(event.getFormattedMessage().contains("very-secret-access-token"));
            assertFalse(event.getFormattedMessage().contains("token="));
            assertEquals("http_request method=GET path=/api/auth/reset-password status=200 durationMs="
                    .substring(0, "http_request method=GET path=/api/auth/reset-password status=200 durationMs=".length() - 1),
                    event.getFormattedMessage().substring(0, "http_request method=GET path=/api/auth/reset-password status=200 durationMs=".length() - 1));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void restoresPreviousMdcValueAfterRequest() throws Exception {
        MDC.put("requestId", "outer-request");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.addHeader("X-Request-ID", "inner-request");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestObservabilityFilter().doFilter(request, response, new MockFilterChain());

        assertEquals("outer-request", MDC.get("requestId"));
    }
}
