package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolAuditHook {

    void onInvocationStart(ToolRegistration registration, Map<String, Object> input);

    void onInvocationSuccess(ToolRegistration registration, Map<String, Object> input, Map<String, Object> output);

    void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error);
}
