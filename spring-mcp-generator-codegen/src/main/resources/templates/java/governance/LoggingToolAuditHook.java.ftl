package ${basePackage}.governance;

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
        log.info(
                "tool={} event=START input={} tags={} exposureLevel={} authRequired={}",
                registration.name(),
                maskedInput(registration, input),
                registration.tags(),
                registration.exposureLevel(),
                registration.authRequired()
        );
    }

    @Override
    public void onInvocationSuccess(ToolRegistration registration, Map<String, Object> input, Map<String, Object> output) {
        if (!registration.auditEnabled()) {
            return;
        }
        log.info(
                "tool={} event=SUCCESS outputKeys={} tags={}",
                registration.name(),
                safeMap(output).keySet(),
                registration.tags()
        );
    }

    @Override
    public void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error) {
        if (!registration.auditEnabled()) {
            return;
        }
        log.warn("tool={} event=FAILURE input={} tags={} reason={} error={}",
                registration.name(),
                maskedInput(registration, input),
                registration.tags(),
                error.getClass().getSimpleName(),
                error.getMessage());
    }

    private Map<String, Object> maskedInput(ToolRegistration registration, Map<String, Object> input) {
        return AuditMasking.maskInput(safeMap(input), registration.auditMaskFields());
    }

    private Map<String, Object> safeMap(Map<String, Object> value) {
        return value == null ? Map.of() : value;
    }
}
