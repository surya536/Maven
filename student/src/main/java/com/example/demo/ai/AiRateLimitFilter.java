package com.example.demo.ai;

import java.io.IOException;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.example.demo.auth.RateLimitService;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies a shared per-authenticated-user request limit to AI endpoints.
 * AI requests can incur provider costs, so storage failures fail closed.
 */
@Component
public class AiRateLimitFilter extends OncePerRequestFilter {

    private final int maxRequests;
    private final long windowMs;
    private final MeterRegistry meterRegistry;
    private final RateLimitService rateLimitService;

    public AiRateLimitFilter(
            @Value("${app.rate-limit.ai.max-requests:20}") int maxRequests,
            @Value("${app.rate-limit.ai.window-ms:60000}") long windowMs,
            MeterRegistry meterRegistry,
            RateLimitService rateLimitService) {
        if (maxRequests < 1 || windowMs < 1) {
            throw new IllegalArgumentException("AI rate limit settings must be positive");
        }
        this.maxRequests = maxRequests;
        this.windowMs = windowMs;
        this.meterRegistry = meterRegistry;
        this.rateLimitService = rateLimitService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod())
                || !request.getServletPath().startsWith("/api/ai/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            filterChain.doFilter(request, response);
            return;
        }

        long requestCount;
        try {
            requestCount = rateLimitService.consume(
                    "user:" + authentication.getName(), request.getServletPath(), windowMs);
        } catch (DataAccessException | IllegalStateException exception) {
            meterRegistry.counter("app.ai.rate_limit.storage_errors").increment();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setHeader("Retry-After", "5");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":503,\"message\":\"AI service temporarily unavailable. Try again shortly.\"}");
            return;
        }

        if (requestCount > maxRequests) {
            meterRegistry.counter("app.ai.rate_limit.rejections",
                    "endpoint", request.getServletPath()).increment();
            response.setStatus(HttpServletResponse.SC_TOO_MANY_REQUESTS);
            response.setHeader("Retry-After", String.valueOf(Math.max(1, (windowMs + 999) / 1000)));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":429,\"message\":\"AI request limit reached. Try again later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
