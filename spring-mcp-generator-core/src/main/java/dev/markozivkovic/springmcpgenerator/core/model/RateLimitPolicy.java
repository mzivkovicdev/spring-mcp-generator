package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Future policy hook for rate limiting.
 */
public record RateLimitPolicy(Integer requestsPerMinute) {

    public static RateLimitPolicy defaultPolicy() {
        return new RateLimitPolicy(null);
    }
}
