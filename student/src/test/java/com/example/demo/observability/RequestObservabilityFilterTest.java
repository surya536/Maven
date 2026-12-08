package com.example.demo.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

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
        RequestObservabilityFilter filter = new RequestObservabilityFilter(new SimpleMeterRegistry());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.addHeader("X-Request-ID", "frontend-request_123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("frontend-request_123", response.getHeader("X-Request-ID"));
    }

    @Test
    void replacesUnsafeRequestIdWithGeneratedValue() throws Exception {
        RequestObservabilityFilter filter = new RequestObservabilityFilter(new SimpleMeterRegistry());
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
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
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

            new RequestObservabilityFilter(new SimpleMeterRegistry()).doFilter(request, response, new MockFilterChain());

            List<ILoggingEvent> events = appender.list;
            assertEquals(1, events.size());
            ILoggingEvent event = events.get(0);
            assertEquals("trace-safe-123", event.getMDCPropertyMap().get("requestId"));
            assertFalse(event.getFormattedMessage().contains("very-secret-reset-token"));
            assertFalse(event.getFormattedMessage().contains("very-secret-access-token"));
            assertFalse(event.getFormattedMessage().contains("token="));
            assertTrue(event.getFormattedMessage().startsWith(
                    "http_request method=GET path=/api/auth/reset-password status=200 durationMs="));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }


    @Test
    void recordsLowCardinalityRequestCountAndLatencyMetrics() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students/123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(503);

        new RequestObservabilityFilter(registry).doFilter(
                request, response, new MockFilterChain());

        assertEquals(1.0, registry.get("app.http.requests")
                .tag("method", "GET")
                .tag("status", "503")
                .tag("outcome", "server_error")
                .counter().count());
        assertEquals(1L, registry.get("app.http.request.duration")
                .tag("method", "GET")
                .tag("outcome", "server_error")
                .timer().count());
        assertTrue(registry.getMeters().stream()
                .noneMatch(meter -> meter.getId().getTag("uri") != null));
    }

    @Test
    void restoresPreviousMdcValueAfterRequest() throws Exception {
        MDC.put("requestId", "outer-request");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.addHeader("X-Request-ID", "inner-request");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestObservabilityFilter(new SimpleMeterRegistry()).doFilter(request, response, new MockFilterChain());

        assertEquals("outer-request", MDC.get("requestId"));
    }
}
