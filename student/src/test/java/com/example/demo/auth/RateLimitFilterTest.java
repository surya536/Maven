package com.example.demo.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    @Test
    void limitsLoginRequestsFromSameClientAddress() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(2, 60_000);
        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest request = loginRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(200, response.getStatus());
        }

        MockHttpServletRequest blockedRequest = loginRequest();
        MockHttpServletResponse blockedResponse = new MockHttpServletResponse();
        MockFilterChain blockedChain = mock(MockFilterChain.class);

        filter.doFilter(blockedRequest, blockedResponse, blockedChain);

        assertEquals(429, blockedResponse.getStatus());
        int retryAfter = Integer.parseInt(blockedResponse.getHeader("Retry-After"));
        assertTrue(retryAfter >= 1 && retryAfter <= 60);
        assertTrue(blockedResponse.getContentAsString().contains("Too many authentication requests"));
        verify(blockedChain, never()).doFilter(blockedRequest, blockedResponse);
    }

    @Test
    void doesNotLimitStudentReadRequests() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(1, 60_000);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.setServletPath("/api/students");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
    }

    private MockHttpServletRequest loginRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setServletPath("/api/auth/login");
        request.setRemoteAddr("192.0.2.10");
        return request;
    }
}
