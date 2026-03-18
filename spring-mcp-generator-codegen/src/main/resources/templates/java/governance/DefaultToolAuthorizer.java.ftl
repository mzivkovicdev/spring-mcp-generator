package ${basePackage}.governance;

import java.util.Map;

import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@Component
public class DefaultToolAuthorizer implements ToolAuthorizer {

    @Override
    public void authorize(ToolRegistration registration, Map<String, Object> input) {
        if (!registration.authRequired()) {
            return;
        }

        Map<String, Object> safeInput = input == null ? Map.of() : input;
        Object subject = safeInput.get("auth.subject");
        if (subject == null || String.valueOf(subject).isBlank()) {
            throw ToolGovernanceException.authenticationRequired(registration.name());
        }
    }
}
