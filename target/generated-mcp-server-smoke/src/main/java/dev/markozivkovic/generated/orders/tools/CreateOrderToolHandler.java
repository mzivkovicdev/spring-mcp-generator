package dev.markozivkovic.generated.orders.tools;

import dev.markozivkovic.generated.orders.config.ToolRegistration;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class CreateOrderToolHandler implements ToolHandler {

    @Override
    public ToolRegistration registration() {
        return new ToolRegistration(
                "create_order",
                "Create a new order",
                "POST",
                "/orders",
                List.of("orders", "write"),
                true,
                true,
                30
        );
    }

    @Override
    public Map<String, Object> handle(Map<String, Object> input) {
        // Input fields inferred from OpenAPI:
        // - amount (number, source=requestBody, required=false)
        // - customerId (string, source=requestBody, required=true)
        // TODO implement MCP tool behavior and/or delegate to UpstreamApiClient.
        return Map.of(
                "status", "TODO",
                "operationId", "createOrder"
        );
    }
}
