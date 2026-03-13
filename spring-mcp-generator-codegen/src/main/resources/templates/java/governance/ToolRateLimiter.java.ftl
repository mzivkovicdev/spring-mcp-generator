package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

public interface ToolRateLimiter {

    void checkRateLimit(ToolRegistration registration, Map<String, Object> input);
}
