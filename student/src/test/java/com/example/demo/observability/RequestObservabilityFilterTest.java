package com.example.demo.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestObservabilityFilterTest {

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
}
