package com.example.demo.auth;

/**
 * Shared fixed-window counter for authentication endpoint throttling.
 */
public interface RateLimitService {

    /**
     * Atomically increments and returns the number of requests in the current window.
     */
    long consume(String clientAddress, String endpoint, long windowMs);
}
