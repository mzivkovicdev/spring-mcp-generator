package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolAuditHook {

    /**
     * Lifecycle callback invoked after pre-invocation governance checks pass.
     */
    void onInvocationStart(ToolRegistration registration, Map<String, Object> input);

    /**
     * Lifecycle callback invoked when tool invocation succeeds.
     */
    void onInvocationSuccess(ToolRegistration registration, Map<String, Object> input, Map<String, Object> output);

    /**
     * Lifecycle callback invoked when pre-invocation checks or tool execution fails.
     */
    void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error);
}
