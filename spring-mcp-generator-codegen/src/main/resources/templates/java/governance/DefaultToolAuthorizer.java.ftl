package ${basePackage}.governance;

import ${basePackage}.config.ToolRegistration;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class DefaultToolAuthorizer implements ToolAuthorizer {

    @Override
    public void authorize(ToolRegistration registration, Map<String, Object> input) {
        if (!registration.requiresAuthentication()) {
            return;
        }

        Map<String, Object> safeInput = input == null ? Map.of() : input;
        Object subject = safeInput.get("auth.subject");
        if (subject == null || String.valueOf(subject).isBlank()) {
            throw new IllegalStateException("Tool '" + registration.name()
                    + "' requires authentication. Provide input field 'auth.subject' "
                    + "or replace ToolAuthorizer with a project-specific implementation.");
        }
    }
}
