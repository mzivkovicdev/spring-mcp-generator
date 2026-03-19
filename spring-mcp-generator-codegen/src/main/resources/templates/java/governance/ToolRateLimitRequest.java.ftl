package ${basePackage}.governance;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import ${basePackage}.config.ToolRegistration;

public record ToolRateLimitRequest(
        ToolRegistration registration,
        Map<String, Object> input,
        String subject,
        Integer requestsPerMinute,
        Instant timestamp
) {

    public ToolRateLimitRequest {
        registration = Objects.requireNonNull(registration, "registration must not be null");
        input = input == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(input));
        subject = (subject == null || subject.isBlank()) ? "anonymous" : subject;
        timestamp = timestamp == null ? Instant.now() : timestamp;
    }

    public static ToolRateLimitRequest from(ToolRegistration registration, Map<String, Object> input) {
        Map<String, Object> safeInput = input == null ? Map.of() : input;
        return new ToolRateLimitRequest(
                registration,
                safeInput,
                resolveSubject(safeInput),
                registration.requestsPerMinute(),
                Instant.now()
        );
    }

    private static String resolveSubject(Map<String, Object> input) {
        Object value = input.get("auth.subject");
        if (value == null) {
            return "anonymous";
        }
        String subject = String.valueOf(value).trim();
        return subject.isBlank() ? "anonymous" : subject;
    }
}
