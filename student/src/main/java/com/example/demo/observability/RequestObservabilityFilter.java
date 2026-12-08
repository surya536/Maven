package com.example.demo.observability;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Adds a safe correlation ID, records low-cardinality request metrics, and logs
 * request timing without recording query strings, bodies, or credentials.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestObservabilityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestObservabilityFilter.class);
    private static final String REQUEST_ID_HEADER = "X-Request-ID";
    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final MeterRegistry meterRegistry;

    public RequestObservabilityFilter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String requestId = resolveRequestId(request.getHeader(REQUEST_ID_HEADER));
        long startedAt = System.nanoTime();
        String previousRequestId = MDC.get("requestId");
        MDC.put("requestId", requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationNanos = System.nanoTime() - startedAt;
            long durationMs = TimeUnit.NANOSECONDS.toMillis(durationNanos);
            int status = response.getStatus();
            String method = request.getMethod();
            String outcome = status < 300 ? "success" : status < 400 ? "redirect"
                    : status < 500 ? "client_error" : "server_error";

            meterRegistry.counter("app.http.requests",
                    "method", method,
                    "status", String.valueOf(status),
                    "outcome", outcome).increment();
            Timer.builder("app.http.request.duration")
                    .description("HTTP request duration recorded by the application filter")
                    .publishPercentileHistogram()
                    .tag("method", method)
                    .tag("outcome", outcome)
                    .register(meterRegistry)
                    .record(durationNanos, TimeUnit.NANOSECONDS);

            if (status >= 500) {
                log.error("http_request method={} path={} status={} durationMs={}",
                        method, request.getRequestURI(), status, durationMs);
            } else if (status >= 400) {
                log.warn("http_request method={} path={} status={} durationMs={}",
                        method, request.getRequestURI(), status, durationMs);
            } else {
                log.info("http_request method={} path={} status={} durationMs={}",
                        method, request.getRequestURI(), status, durationMs);
            }
            if (previousRequestId == null) {
                MDC.remove("requestId");
            } else {
                MDC.put("requestId", previousRequestId);
            }
        }
    }

    private String resolveRequestId(String supplied) {
        if (supplied != null && SAFE_REQUEST_ID.matcher(supplied).matches()) {
            return supplied;
        }
        return UUID.randomUUID().toString();
    }
}
