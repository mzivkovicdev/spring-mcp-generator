package ${basePackage}.governance;

import ${basePackage}.config.ToolRegistration;

import java.util.Map;

public interface ToolAuthorizer {

    void authorize(ToolRegistration registration, Map<String, Object> input);
}
