package ${basePackage}.tools;

import ${basePackage}.config.ToolRegistration;

import java.util.Map;

public interface ToolHandler {

    ToolRegistration registration();

    Map<String, Object> handle(Map<String, Object> input);
}
