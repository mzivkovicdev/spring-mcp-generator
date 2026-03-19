package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolRateLimiter {

    ToolRateLimitDecision evaluate(ToolRateLimitRequest request);

    default void checkRateLimit(ToolRegistration registration, Map<String, Object> input) {
        ToolRateLimitRequest request = ToolRateLimitRequest.from(registration, input);
        ToolRateLimitDecision decision = evaluate(request);
        if (decision == null) {
            throw new IllegalStateException("ToolRateLimiter.evaluate returned null decision.");
        }
        if (!decision.allowed()) {
            throw ToolGovernanceException.rateLimitExceeded(
                    request.registration().name(),
                    request.requestsPerMinute(),
                    decision.diagnostic()
            );
        }
    }
}
