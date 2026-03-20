package ${basePackage}.governance;

import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@ConditionalOnMissingBean(ToolAuthorizer.class)
@Component
public class DefaultToolAuthorizer implements ToolAuthorizer {

    @Override
    public void authorize(ToolRegistration registration, Map<String, Object> input) {
        authorize(ToolAuthorizationRequest.from(registration, input));
    }

    @Override
    public void authorize(ToolAuthorizationRequest request) {
        ToolRegistration registration = request.registration();
        if (!registration.authRequired()) {
            return;
        }

        if (request.authenticated() && request.subject() != null && !request.subject().isBlank()) {
            return;
        }

        throw ToolGovernanceException.authenticationRequired(registration.name());
    }
}
