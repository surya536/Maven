package com.example.demo.auth;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies a per-client-IP fixed-window limit to authentication write endpoints.
 * For deployments behind a reverse proxy, configure the proxy so getRemoteAddr()
 * represents the trusted proxy/client address; do not trust arbitrary forwarded headers.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final int maxRequests;
    private final long windowMs;
    private final MeterRegistry meterRegistry;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicInteger cleanupCounter = new AtomicInteger();

    public RateLimitFilter(
            @Value("${app.rate-limit.auth.max-requests:10}") int maxRequests,
            @Value("${app.rate-limit.auth.window-ms:60000}") long windowMs,
            MeterRegistry meterRegistry) {
        if (maxRequests < 1 || windowMs < 1) {
            throw new IllegalArgumentException("Rate limit settings must be positive");
        }
        this.maxRequests = maxRequests;
        this.windowMs = windowMs;
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getServletPath();
        return !("/api/auth/login".equals(path)
                || "/api/auth/register".equals(path)
                || "/api/auth/verify-email".equals(path)
                || "/api/auth/resend-verification".equals(path)
                || "/api/auth/forgot-password".equals(path)
                || "/api/auth/reset-password".equals(path)
                || "/api/auth/refresh".equals(path)
                || "/api/auth/logout".equals(path));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        long now = System.currentTimeMillis();
        String clientKey = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        Window window = windows.compute(clientKey, (key, current) ->
                current == null || now - current.startedAt >= windowMs
                        ? new Window(now)
                        : current);

        int requestCount = window.count.incrementAndGet();
        cleanupExpiredWindows(now);

        if (requestCount > maxRequests) {
            long retryAfterSeconds = Math.max(1,
                    (window.startedAt + windowMs - now + 999) / 1000);
            meterRegistry.counter("app.auth.rate_limit.rejections",
                    "endpoint", request.getServletPath()).increment();
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":429,\"message\":\"Too many authentication requests. Try again later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void cleanupExpiredWindows(long now) {
        if (cleanupCounter.incrementAndGet() % 256 == 0) {
            windows.entrySet().removeIf(entry ->
                    now - entry.getValue().startedAt >= windowMs);
        }
    }

    private static final class Window {
        private final long startedAt;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}
