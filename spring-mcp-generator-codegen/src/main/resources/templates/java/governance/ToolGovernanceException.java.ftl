package ${basePackage}.governance;

/**
 * Runtime governance failure with deterministic reason.
 */
public class ToolGovernanceException extends RuntimeException {

    public enum Reason {
        DISABLED_OR_NOT_EXPOSED,
        AUTH_REQUIRED,
        RATE_LIMIT_EXCEEDED
    }

    private final String toolName;
    private final Reason reason;

    private ToolGovernanceException(String toolName, Reason reason, String message) {
        super(message);
        this.toolName = toolName;
        this.reason = reason;
    }

    public String toolName() {
        return toolName;
    }

    public Reason reason() {
        return reason;
    }

    public static ToolGovernanceException disabledOrNotExposed(String toolName) {
        return new ToolGovernanceException(
                toolName,
                Reason.DISABLED_OR_NOT_EXPOSED,
                "Tool '" + toolName + "' is disabled or not exposed for runtime invocation."
        );
    }

    public static ToolGovernanceException authenticationRequired(String toolName) {
        return new ToolGovernanceException(
                toolName,
                Reason.AUTH_REQUIRED,
                "Tool '" + toolName + "' requires authentication. Provide input field 'auth.subject', "
                        + "configure Spring Security Authentication in the runtime context, "
                        + "or replace ToolAuthorizer with a project-specific implementation."
        );
    }

    public static ToolGovernanceException rateLimitExceeded(String toolName, Integer requestsPerMinute) {
        return rateLimitExceeded(toolName, requestsPerMinute, null);
    }

    public static ToolGovernanceException rateLimitExceeded(
            String toolName,
            Integer requestsPerMinute,
            String diagnosticReason
    ) {
        String limitText = requestsPerMinute == null
                ? "unspecified limit"
                : requestsPerMinute + " requests/minute";
        String reasonText = diagnosticReason == null || diagnosticReason.isBlank()
                ? ""
                : " Reason: " + diagnosticReason;

        return new ToolGovernanceException(
                toolName,
                Reason.RATE_LIMIT_EXCEEDED,
                "Rate limit exceeded for tool '" + toolName
                        + "' (limit " + limitText + ")."
                        + reasonText
        );
    }
}
