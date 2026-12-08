package com.example.demo.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    @Test
    void blocksRequestsAfterSharedLimitAndRecordsMetric() throws Exception {
        RateLimitService sharedStore = mock(RateLimitService.class);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RateLimitFilter filter = new RateLimitFilter(2, 60_000, registry, sharedStore);
        when(sharedStore.consume("192.0.2.10", "/api/auth/login", 60_000))
                .thenReturn(1L, 2L, 3L);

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
        assertEquals("60", blockedResponse.getHeader("Retry-After"));
        assertTrue(blockedResponse.getContentAsString().contains("Too many authentication requests"));
        verify(blockedChain, never()).doFilter(blockedRequest, blockedResponse);
        verify(sharedStore, org.mockito.Mockito.times(3))
                .consume("192.0.2.10", "/api/auth/login", 60_000);
        assertEquals(1.0, registry.get("app.auth.rate_limit.rejections")
                .tag("endpoint", "/api/auth/login")
                .counter().count());
    }

    @Test
    void failsClosedWhenRedisIsUnavailable() throws Exception {
        RateLimitService sharedStore = mock(RateLimitService.class);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RateLimitFilter filter = new RateLimitFilter(10, 60_000, registry, sharedStore);
        when(sharedStore.consume("192.0.2.10", "/api/auth/login", 60_000))
                .thenThrow(new DataAccessResourceFailureException("Redis unavailable"));

        MockHttpServletRequest request = loginRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = mock(MockFilterChain.class);

        filter.doFilter(request, response, chain);

        assertEquals(503, response.getStatus());
        assertEquals("5", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("temporarily unavailable"));
        verify(chain, never()).doFilter(request, response);
        assertEquals(1.0, registry.counter("app.auth.rate_limit.storage_errors").count());
    }

    @Test
    void doesNotCallSharedStoreForNonAuthenticationRequests() throws Exception {
        RateLimitService sharedStore = mock(RateLimitService.class);
        RateLimitFilter filter = new RateLimitFilter(1, 60_000,
                new SimpleMeterRegistry(), sharedStore);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/students");
        request.setServletPath("/api/students");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
        verify(sharedStore, never()).consume(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong());
    }

    private MockHttpServletRequest loginRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setServletPath("/api/auth/login");
        request.setRemoteAddr("192.0.2.10");
        return request;
    }
}
