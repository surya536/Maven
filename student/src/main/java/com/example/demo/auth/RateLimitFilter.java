package com.example.demo.auth;

import java.io.IOException;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies a shared Redis-backed fixed-window limit to authentication write endpoints.
 * The client address must come from the servlet connection or a trusted proxy only.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final int maxRequests;
    private final long windowMs;
    private final MeterRegistry meterRegistry;
    private final RateLimitService rateLimitService;

    public RateLimitFilter(
            @Value("${app.rate-limit.auth.max-requests:10}") int maxRequests,
            @Value("${app.rate-limit.auth.window-ms:60000}") long windowMs,
            MeterRegistry meterRegistry,
            RateLimitService rateLimitService) {
        if (maxRequests < 1 || windowMs < 1) {
            throw new IllegalArgumentException("Rate limit settings must be positive");
        }
        this.maxRequests = maxRequests;
        this.windowMs = windowMs;
        this.meterRegistry = meterRegistry;
        this.rateLimitService = rateLimitService;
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

        String clientAddress = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        long requestCount;
        try {
            requestCount = rateLimitService.consume(clientAddress, request.getServletPath(), windowMs);
        } catch (DataAccessException | IllegalStateException exception) {
            // Fail closed: never bypass authentication throttling when shared state is unavailable.
            meterRegistry.counter("app.auth.rate_limit.storage_errors").increment();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setHeader("Retry-After", "5");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":503,\"message\":\"Authentication service temporarily unavailable. Try again shortly.\"}");
            return;
        }

        if (requestCount > maxRequests) {
            meterRegistry.counter("app.auth.rate_limit.rejections",
                    "endpoint", request.getServletPath()).increment();
            response.setStatus(HttpServletResponse.SC_TOO_MANY_REQUESTS);
            response.setHeader("Retry-After", String.valueOf(Math.max(1, (windowMs + 999) / 1000)));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":429,\"message\":\"Too many authentication requests. Try again later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
