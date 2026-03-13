package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolAuthorizer {

    void authorize(ToolRegistration registration, Map<String, Object> input);
}
