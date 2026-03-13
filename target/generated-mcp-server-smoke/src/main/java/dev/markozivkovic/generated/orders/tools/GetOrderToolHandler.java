package dev.markozivkovic.generated.orders.tools;

import dev.markozivkovic.generated.orders.config.ToolRegistration;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class GetOrderToolHandler implements ToolHandler {

    @Override
    public ToolRegistration registration() {
        return new ToolRegistration(
                "get_order",
                "Get order by id",
                "GET",
                "/orders/{orderId}",
                List.of("orders", "read"),
                false,
                false,
                null
        );
    }

    @Override
    public Map<String, Object> handle(Map<String, Object> input) {
        // Input fields inferred from OpenAPI:
        // - orderId (string, source=path, required=true)
        // TODO implement MCP tool behavior and/or delegate to UpstreamApiClient.
        return Map.of(
                "status", "TODO",
                "operationId", "getOrder"
        );
    }
}
