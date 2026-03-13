package ${basePackage}.config;

import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ${basePackage}.tools.ToolHandler;

@Configuration
@EnableConfigurationProperties(UpstreamApiProperties.class)
public class McpServerConfiguration {

    @Bean
    public List<ToolRegistration> toolRegistrations(List<ToolHandler> toolHandlers) {
        // Extension point: wire ToolRegistration data into a concrete MCP runtime adapter.
        return toolHandlers.stream()
                .map(ToolHandler::registration)
                .filter(registration -> registration.enabled() && registration.exposed())
                .toList();
    }
}
