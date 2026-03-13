package dev.markozivkovic.generated.orders.tools;

import dev.markozivkovic.generated.orders.config.ToolRegistration;

import java.util.Map;

public interface ToolHandler {

    ToolRegistration registration();

    Map<String, Object> handle(Map<String, Object> input);
}
