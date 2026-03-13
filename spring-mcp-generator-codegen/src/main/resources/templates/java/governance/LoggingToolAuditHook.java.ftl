package ${basePackage}.governance;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@Component
public class LoggingToolAuditHook implements ToolAuditHook {

    private static final Logger log = LoggerFactory.getLogger(LoggingToolAuditHook.class);

    @Override
    public void onInvocationStart(ToolRegistration registration, Map<String, Object> input) {
        if (!registration.auditEnabled()) {
            return;
        }
        log.info("tool={} event=START input={}", registration.name(), maskSensitiveInput(registration, input));
    }

    @Override
    public void onInvocationSuccess(ToolRegistration registration, Map<String, Object> input, Map<String, Object> output) {
        if (!registration.auditEnabled()) {
            return;
        }
        log.info("tool={} event=SUCCESS outputKeys={}", registration.name(), safeMap(output).keySet());
    }

    @Override
    public void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error) {
        if (!registration.auditEnabled()) {
            return;
        }
        log.warn("tool={} event=FAILURE input={} error={}",
                registration.name(),
                maskSensitiveInput(registration, input),
                error.getMessage());
    }

    private Map<String, Object> maskSensitiveInput(ToolRegistration registration, Map<String, Object> input) {
        Map<String, Object> masked = new LinkedHashMap<>(safeMap(input));
        for (String maskField : registration.auditMaskFields()) {
            if (masked.containsKey(maskField)) {
                masked.put(maskField, "***");
            }
        }
        return masked;
    }

    private Map<String, Object> safeMap(Map<String, Object> value) {
        return value == null ? Map.of() : value;
    }
}
