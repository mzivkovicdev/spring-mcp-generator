package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Future policy hook for rate limiting.
 */
public record RateLimitPolicy(Integer requestsPerMinute) {

    public RateLimitPolicy {
        if (requestsPerMinute != null && requestsPerMinute <= 0) {
            throw new IllegalArgumentException("rateLimit.requestsPerMinute must be positive");
        }
    }

    /**
     * Default rate limit policy for all tools (no rate limiting).
     */
    public static RateLimitPolicy defaultPolicy() {
        return new RateLimitPolicy(null);
    }
}
