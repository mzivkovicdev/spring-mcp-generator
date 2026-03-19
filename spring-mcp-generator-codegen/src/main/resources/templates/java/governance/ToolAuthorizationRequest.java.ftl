package ${basePackage}.governance;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import ${basePackage}.config.ToolRegistration;

public record ToolAuthorizationRequest(
        ToolRegistration registration,
        Map<String, Object> input,
        String subject,
        boolean authenticated,
        List<String> authorities,
        String subjectSource
) {

    public ToolAuthorizationRequest {
        registration = Objects.requireNonNull(registration, "registration must not be null");
        input = input == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(input));
        authorities = authorities == null ? List.of() : List.copyOf(authorities);
        subjectSource = subjectSource == null ? "none" : subjectSource;
    }

    public static ToolAuthorizationRequest from(ToolRegistration registration, Map<String, Object> input) {
        Map<String, Object> normalizedInput = input == null ? new LinkedHashMap<>() : new LinkedHashMap<>(input);

        String explicitSubject = normalizeSubject(normalizedInput.get("auth.subject"));
        if (explicitSubject != null) {
            normalizedInput.put("auth.subject", explicitSubject);
            return new ToolAuthorizationRequest(
                    registration,
                    normalizedInput,
                    explicitSubject,
                    true,
                    List.of(),
                    "input.auth.subject"
            );
        }

        SpringSecurityAuthenticationResolver.ResolvedAuthentication resolvedAuthentication =
                SpringSecurityAuthenticationResolver.resolve().orElse(null);
        if (resolvedAuthentication != null && resolvedAuthentication.authenticated()) {
            normalizedInput.put("auth.subject", resolvedAuthentication.subject());
            if (!resolvedAuthentication.authorities().isEmpty()) {
                normalizedInput.putIfAbsent("auth.authorities", resolvedAuthentication.authorities());
            }
            return new ToolAuthorizationRequest(
                    registration,
                    normalizedInput,
                    resolvedAuthentication.subject(),
                    true,
                    resolvedAuthentication.authorities(),
                    "spring-security"
            );
        }

        return new ToolAuthorizationRequest(
                registration,
                normalizedInput,
                null,
                false,
                List.of(),
                "none"
        );
    }

    private static String normalizeSubject(Object value) {
        if (value == null) {
            return null;
        }
        String normalized = String.valueOf(value).trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
