package ${basePackage}.tools;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolHandler {

    ToolRegistration registration();

    Map<String, Object> handle(Map<String, Object> input);
}
