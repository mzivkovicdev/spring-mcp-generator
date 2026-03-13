package ${basePackage}.governance;

import ${basePackage}.config.ToolRegistration;

import java.util.Map;

public interface ToolRateLimiter {

    void checkRateLimit(ToolRegistration registration, Map<String, Object> input);
}
