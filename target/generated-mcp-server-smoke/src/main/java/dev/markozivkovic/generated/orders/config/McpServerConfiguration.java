package dev.markozivkovic.generated.orders.config;

import dev.markozivkovic.generated.orders.tools.ToolHandler;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(UpstreamApiProperties.class)
public class McpServerConfiguration {

    @Bean
    public List<ToolRegistration> toolRegistrations(List<ToolHandler> toolHandlers) {
        // Extension point: wire ToolRegistration data into a concrete MCP runtime adapter.
        return toolHandlers.stream().map(ToolHandler::registration).toList();
    }
}
