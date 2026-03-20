package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Effective rate-limit metadata for a tool.
 *
 * <p>The canonical model currently carries static per-tool metadata
 * ({@code requestsPerMinute}) that generated runtime hooks can enforce or delegate.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record RateLimitPolicy(Integer requestsPerMinute) {

    public RateLimitPolicy {
        if (requestsPerMinute != null && requestsPerMinute <= 0) {
            throw new IllegalArgumentException("rateLimit.requestsPerMinute must be positive");
        }
    }

    /**
     * Returns the default rate-limit policy (no limit configured).
     */
    public static RateLimitPolicy defaultPolicy() {
        return new RateLimitPolicy(null);
    }
}
