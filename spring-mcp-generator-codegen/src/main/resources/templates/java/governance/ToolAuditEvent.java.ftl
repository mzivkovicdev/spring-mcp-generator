package ${basePackage}.governance;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ToolAuditEvent(
        Instant timestamp,
        Outcome outcome,
        String toolName,
        List<String> tags,
        String exposureLevel,
        boolean authRequired,
        Map<String, Object> maskedInput,
        List<String> outputKeys,
        String errorType,
        String errorMessage
) {

    public ToolAuditEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
        if (outcome == null) {
            throw new IllegalArgumentException("outcome must not be null");
        }
        toolName = toolName == null ? "" : toolName;
        tags = tags == null ? List.of() : List.copyOf(tags);
        exposureLevel = exposureLevel == null ? "" : exposureLevel;
        maskedInput = maskedInput == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(maskedInput));
        outputKeys = outputKeys == null ? List.of() : List.copyOf(outputKeys);
    }

    public enum Outcome {
        START,
        SUCCESS,
        FAILURE
    }
}
