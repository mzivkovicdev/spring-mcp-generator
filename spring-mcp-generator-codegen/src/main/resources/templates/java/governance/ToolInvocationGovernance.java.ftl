package ${basePackage}.governance;

import java.util.Map;

import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@Component
public class ToolInvocationGovernance {

    private final ToolAuthorizer authorizer;
    private final ToolRateLimiter rateLimiter;
    private final ToolAuditHook auditHook;

    public ToolInvocationGovernance(
            ToolAuthorizer authorizer,
            ToolRateLimiter rateLimiter,
            ToolAuditHook auditHook
    ) {
        this.authorizer = authorizer;
        this.rateLimiter = rateLimiter;
        this.auditHook = auditHook;
    }

    public void beforeInvocation(ToolRegistration registration, Map<String, Object> input) {
        if (!registration.enabled() || !registration.exposed()) {
            throw new IllegalStateException("Tool '" + registration.name()
                    + "' is disabled or not exposed for runtime invocation.");
        }
        Map<String, Object> safeInput = input == null ? Map.of() : input;
        authorizer.authorize(registration, safeInput);
        rateLimiter.checkRateLimit(registration, safeInput);
        auditHook.onInvocationStart(registration, safeInput);
    }

    public void onInvocationSuccess(
            ToolRegistration registration,
            Map<String, Object> input,
            Map<String, Object> output
    ) {
        auditHook.onInvocationSuccess(registration, input == null ? Map.of() : input, output == null ? Map.of() : output);
    }

    public void onInvocationFailure(
            ToolRegistration registration,
            Map<String, Object> input,
            RuntimeException error
    ) {
        auditHook.onInvocationFailure(registration, input == null ? Map.of() : input, error);
    }
}
