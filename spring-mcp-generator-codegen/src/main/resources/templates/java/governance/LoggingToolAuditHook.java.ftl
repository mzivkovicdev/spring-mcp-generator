package ${basePackage}.governance;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@ConditionalOnMissingBean(ToolAuditHook.class)
@Component
public class LoggingToolAuditHook implements ToolAuditHook {

    private static final Logger log = LoggerFactory.getLogger(LoggingToolAuditHook.class);
    private final ToolAuditSink auditSink;

    public LoggingToolAuditHook(ToolAuditSink auditSink) {
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink must not be null");
    }

    @Override
    public void onInvocationStart(ToolRegistration registration, Map<String, Object> input) {
        if (!registration.auditEnabled()) {
            return;
        }
        Map<String, Object> maskedInput = maskedInput(registration, input);
        persistSafely(new ToolAuditEvent(
                Instant.now(),
                ToolAuditEvent.Outcome.START,
                registration.name(),
                registration.tags(),
                registration.exposureLevel(),
                registration.authRequired(),
                maskedInput,
                List.of(),
                null,
                null
        ));
        log.info(
                "tool={} event=START input={} tags={} exposureLevel={} authRequired={}",
                registration.name(),
                maskedInput,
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
        Map<String, Object> safeOutput = safeMap(output);
        List<String> outputKeys = safeOutput.keySet().stream()
                .map(String::valueOf)
                .sorted()
                .toList();
        persistSafely(new ToolAuditEvent(
                Instant.now(),
                ToolAuditEvent.Outcome.SUCCESS,
                registration.name(),
                registration.tags(),
                registration.exposureLevel(),
                registration.authRequired(),
                maskedInput(registration, input),
                outputKeys,
                null,
                null
        ));
        log.info(
                "tool={} event=SUCCESS outputKeys={} tags={}",
                registration.name(),
                outputKeys,
                registration.tags()
        );
    }

    @Override
    public void onInvocationFailure(ToolRegistration registration, Map<String, Object> input, RuntimeException error) {
        if (!registration.auditEnabled()) {
            return;
        }
        Map<String, Object> maskedInput = maskedInput(registration, input);
        persistSafely(new ToolAuditEvent(
                Instant.now(),
                ToolAuditEvent.Outcome.FAILURE,
                registration.name(),
                registration.tags(),
                registration.exposureLevel(),
                registration.authRequired(),
                maskedInput,
                List.of(),
                error == null ? "RuntimeException" : error.getClass().getSimpleName(),
                error == null ? "" : error.getMessage()
        ));
        log.warn("tool={} event=FAILURE input={} tags={} reason={} error={}",
                registration.name(),
                maskedInput,
                registration.tags(),
                error == null ? "RuntimeException" : error.getClass().getSimpleName(),
                error == null ? "" : error.getMessage());
    }

    private void persistSafely(ToolAuditEvent event) {
        try {
            auditSink.write(event);
        } catch (RuntimeException sinkError) {
            log.warn("Failed writing audit event to persistent sink: {}", sinkError.getMessage());
        }
    }

    private Map<String, Object> maskedInput(ToolRegistration registration, Map<String, Object> input) {
        return AuditMasking.maskInput(safeMap(input), registration.auditMaskFields());
    }

    private Map<String, Object> safeMap(Map<String, Object> value) {
        return value == null ? Map.of() : value;
    }
}
