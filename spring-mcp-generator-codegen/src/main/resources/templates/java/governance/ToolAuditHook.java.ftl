package ${basePackage}.governance;

import ${basePackage}.config.ToolRegistration;

import java.util.Map;

public interface ToolAuditHook {

    void onInvocationStart(ToolRegistration registration, Map<String, Object> input);

    void onInvocationSuccess(ToolRegistration registration, Map<String, Object> input, Map<String, Object> output);

    void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error);
}
