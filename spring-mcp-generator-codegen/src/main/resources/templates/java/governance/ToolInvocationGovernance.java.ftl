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

    public Map<String, Object> beforeInvocation(ToolRegistration registration, Map<String, Object> input) {
        Map<String, Object> safeInput = input == null ? Map.of() : input;
        Map<String, Object> governedInput = safeInput;
        try {
            enforceEnabledAndExposed(registration);
            ToolAuthorizationRequest authorizationRequest = ToolAuthorizationRequest.from(registration, safeInput);
            governedInput = authorizationRequest.input();
            authorizer.authorize(authorizationRequest);
            ToolRateLimitRequest rateLimitRequest = ToolRateLimitRequest.from(registration, governedInput);
            ToolRateLimitDecision rateLimitDecision = rateLimiter.evaluate(rateLimitRequest);
            if (rateLimitDecision == null) {
                throw new IllegalStateException("ToolRateLimiter.evaluate returned null decision.");
            }
            if (!rateLimitDecision.allowed()) {
                throw ToolGovernanceException.rateLimitExceeded(
                        registration.name(),
                        rateLimitRequest.requestsPerMinute(),
                        rateLimitDecision.diagnostic()
                );
            }
            auditHook.onInvocationStart(registration, governedInput);
            return governedInput;
        } catch (RuntimeException ex) {
            auditFailureSafely(registration, governedInput, ex);
            throw ex;
        }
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

    private void enforceEnabledAndExposed(ToolRegistration registration) {
        if (!registration.enabled() || !registration.exposed()) {
            throw ToolGovernanceException.disabledOrNotExposed(registration.name());
        }
    }

    private void auditFailureSafely(
            ToolRegistration registration,
            Map<String, Object> safeInput,
            RuntimeException error
    ) {
        try {
            auditHook.onInvocationFailure(registration, safeInput, error);
        } catch (RuntimeException auditError) {
            error.addSuppressed(auditError);
        }
    }
}
