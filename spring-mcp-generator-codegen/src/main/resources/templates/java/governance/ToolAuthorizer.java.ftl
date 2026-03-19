package ${basePackage}.governance;

import java.util.Map;

import ${basePackage}.config.ToolRegistration;

@FunctionalInterface
public interface ToolAuthorizer {

    void authorize(ToolRegistration registration, Map<String, Object> input);

    default void authorize(ToolAuthorizationRequest request) {
        authorize(request.registration(), request.input());
    }
}
