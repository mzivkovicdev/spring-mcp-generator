package dev.markozivkovic.springmcpgenerator.codegen;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.api.ProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * Deterministic Spring Boot code generator for the first MCP server skeleton.
 */
public class SpringBootMcpProjectGenerator implements ProjectGenerator {

    @Override
    public List<GenerationFile> plan(GeneratorSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");

        GeneratorProjectSpec project = spec.projectSpec();
        String basePackagePath = packageToPath(project.basePackage());
        String applicationClassName = toClassName(project.artifactId()) + "Application";

        List<GenerationFile> files = new ArrayList<>();
        files.add(new GenerationFile("pom.xml", renderPom(project)));
        files.add(new GenerationFile("README.md", renderReadme(spec, applicationClassName)));
        files.add(new GenerationFile("src/main/resources/application.yml", renderApplicationYaml(spec)));

        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/" + applicationClassName + ".java",
                renderApplicationClass(project.basePackage(), applicationClassName)
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/McpServerConfiguration.java",
                renderMcpConfiguration(project.basePackage())
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/ToolRegistration.java",
                renderToolRegistration(project.basePackage())
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/UpstreamApiProperties.java",
                renderUpstreamProperties(project.basePackage())
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/tools/ToolHandler.java",
                renderToolHandlerInterface(project.basePackage())
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/client/UpstreamApiClient.java",
                renderUpstreamApiClient(project.basePackage())
        ));

        spec.mcpServerSpec().tools().stream()
                .sorted(Comparator.comparing(ToolDefinition::toolName))
                .forEach(tool -> files.add(new GenerationFile(
                        "src/main/java/" + basePackagePath + "/tools/" + toClassName(tool.toolName()) + "ToolHandler.java",
                        renderToolHandler(project.basePackage(), tool)
                )));

        files.sort(Comparator.comparing(GenerationFile::relativePath));
        return files;
    }

    @Override
    public void generate(GeneratorSpec spec, Path outputDirectory) {
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");

        List<GenerationFile> plannedFiles = plan(spec);

        for (GenerationFile file : plannedFiles) {
            Path targetPath = outputDirectory.resolve(file.relativePath()).normalize();
            try {
                Path parent = targetPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(targetPath, file.content());
            } catch (IOException e) {
                throw new GeneratorValidationException("Failed writing generated file: " + targetPath, e);
            }
        }
    }

    private String renderPom(GeneratorProjectSpec project) {
        return """
                <project xmlns=\"http://maven.apache.org/POM/4.0.0\"
                         xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"
                         xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd\">
                    <modelVersion>4.0.0</modelVersion>

                    <parent>
                        <groupId>org.springframework.boot</groupId>
                        <artifactId>spring-boot-starter-parent</artifactId>
                        <version>3.3.6</version>
                        <relativePath/>
                    </parent>

                    <groupId>%s</groupId>
                    <artifactId>%s</artifactId>
                    <version>%s</version>
                    <name>%s</name>
                    <description>%s</description>

                    <properties>
                        <java.version>17</java.version>
                    </properties>

                    <dependencies>
                        <dependency>
                            <groupId>org.springframework.boot</groupId>
                            <artifactId>spring-boot-starter-web</artifactId>
                        </dependency>
                        <dependency>
                            <groupId>org.springframework.boot</groupId>
                            <artifactId>spring-boot-configuration-processor</artifactId>
                            <optional>true</optional>
                        </dependency>
                        <dependency>
                            <groupId>org.springframework.boot</groupId>
                            <artifactId>spring-boot-starter-test</artifactId>
                            <scope>test</scope>
                        </dependency>
                    </dependencies>

                    <build>
                        <plugins>
                            <plugin>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-maven-plugin</artifactId>
                            </plugin>
                        </plugins>
                    </build>
                </project>
                """.formatted(
                escapeXml(project.groupId()),
                escapeXml(project.artifactId()),
                escapeXml(project.version()),
                escapeXml(project.projectName()),
                escapeXml(project.description())
        );
    }

    private String renderReadme(GeneratorSpec spec, String applicationClassName) {
        GeneratorProjectSpec project = spec.projectSpec();
        StringJoiner tools = new StringJoiner(System.lineSeparator());
        spec.mcpServerSpec().tools().forEach(tool ->
                tools.add("- `" + tool.toolName() + "` -> `" + tool.httpMethod() + " " + tool.path() + "`"));

        return """
                # %s

                This project was generated by Spring MCP Generator.

                ## What Was Generated

                - Spring Boot application class: `%s`
                - MCP tool registration configuration
                - Tool handler stubs mapped from OpenAPI operations
                - Upstream API client abstraction and typed properties
                - Basic `application.yml` template

                ## Generated Tools

                %s

                ## Next Steps

                1. Implement the TODO logic in `tools/*ToolHandler.java` classes.
                2. Integrate real MCP runtime bindings in `config/McpServerConfiguration.java`.
                3. Extend `client/UpstreamApiClient.java` with concrete upstream HTTP calls.
                4. Adjust generated policies to match your production security and governance requirements.
                """.formatted(project.projectName(), applicationClassName, tools);
    }

    private String renderApplicationYaml(GeneratorSpec spec) {
        return """
                spring:
                  application:
                    name: %s

                generated:
                  mcp:
                    server:
                      name: %s
                      version: %s
                  upstream:
                    base-url: http://localhost:8080
                    connect-timeout-ms: 1000
                    read-timeout-ms: 3000
                """.formatted(
                spec.projectSpec().artifactId(),
                spec.mcpServerSpec().name(),
                spec.mcpServerSpec().version()
        );
    }

    private String renderApplicationClass(String basePackage, String className) {
        return """
                package %s;

                import org.springframework.boot.SpringApplication;
                import org.springframework.boot.autoconfigure.SpringBootApplication;

                @SpringBootApplication
                public class %s {

                    public static void main(String[] args) {
                        SpringApplication.run(%s.class, args);
                    }
                }
                """.formatted(basePackage, className, className);
    }

    private String renderMcpConfiguration(String basePackage) {
        return """
                package %s.config;

                import %s.tools.ToolHandler;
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
                """.formatted(basePackage, basePackage);
    }

    private String renderToolRegistration(String basePackage) {
        return """
                package %s.config;

                import java.util.List;

                public record ToolRegistration(
                        String name,
                        String description,
                        String httpMethod,
                        String path,
                        List<String> tags,
                        boolean requiresAuthentication,
                        boolean auditEnabled,
                        Integer requestsPerMinute
                ) {
                }
                """.formatted(basePackage);
    }

    private String renderUpstreamProperties(String basePackage) {
        return """
                package %s.config;

                import org.springframework.boot.context.properties.ConfigurationProperties;

                @ConfigurationProperties(prefix = "generated.upstream")
                public class UpstreamApiProperties {

                    private String baseUrl = "http://localhost:8080";
                    private int connectTimeoutMs = 1000;
                    private int readTimeoutMs = 3000;

                    public String getBaseUrl() {
                        return baseUrl;
                    }

                    public void setBaseUrl(String baseUrl) {
                        this.baseUrl = baseUrl;
                    }

                    public int getConnectTimeoutMs() {
                        return connectTimeoutMs;
                    }

                    public void setConnectTimeoutMs(int connectTimeoutMs) {
                        this.connectTimeoutMs = connectTimeoutMs;
                    }

                    public int getReadTimeoutMs() {
                        return readTimeoutMs;
                    }

                    public void setReadTimeoutMs(int readTimeoutMs) {
                        this.readTimeoutMs = readTimeoutMs;
                    }
                }
                """.formatted(basePackage);
    }

    private String renderToolHandlerInterface(String basePackage) {
        return """
                package %s.tools;

                import %s.config.ToolRegistration;

                import java.util.Map;

                public interface ToolHandler {

                    ToolRegistration registration();

                    Map<String, Object> handle(Map<String, Object> input);
                }
                """.formatted(basePackage, basePackage);
    }

    private String renderUpstreamApiClient(String basePackage) {
        return """
                package %s.client;

                import %s.config.UpstreamApiProperties;
                import org.springframework.stereotype.Component;
                import org.springframework.web.client.RestClient;

                import java.util.Map;

                @Component
                public class UpstreamApiClient {

                    private final RestClient restClient;

                    public UpstreamApiClient(RestClient.Builder restClientBuilder, UpstreamApiProperties properties) {
                        this.restClient = restClientBuilder.baseUrl(properties.getBaseUrl()).build();
                    }

                    public Map<String, Object> invoke(String operationId, Map<String, Object> input) {
                        // Extension point: translate tool input to upstream API request.
                        throw new UnsupportedOperationException(
                                "TODO implement upstream HTTP call for operationId: " + operationId);
                    }
                }
                """.formatted(basePackage, basePackage);
    }

    private String renderToolHandler(String basePackage, ToolDefinition tool) {
        String className = toClassName(tool.toolName()) + "ToolHandler";
        String description = tool.description().isBlank() ? "Generated from operationId " + tool.operationId() : tool.description();

        StringJoiner tags = new StringJoiner(", ");
        tool.tags().forEach(tag -> tags.add("\"" + escapeJava(tag) + "\""));

        StringJoiner schemaComments = new StringJoiner(System.lineSeparator());
        tool.inputSchema().fields().forEach(field ->
                schemaComments.add("        // - " + field.name() + " (" + field.type() + ", source=" + field.source()
                        + ", required=" + field.required() + ")"));
        if (tool.inputSchema().fields().isEmpty()) {
            schemaComments.add("        // - no explicit input fields mapped");
        }

        return """
                package %s.tools;

                import %s.config.ToolRegistration;
                import org.springframework.stereotype.Component;

                import java.util.List;
                import java.util.Map;

                @Component
                public class %s implements ToolHandler {

                    @Override
                    public ToolRegistration registration() {
                        return new ToolRegistration(
                                \"%s\",
                                \"%s\",
                                \"%s\",
                                \"%s\",
                                List.of(%s),
                                %s,
                                %s,
                                %s
                        );
                    }

                    @Override
                    public Map<String, Object> handle(Map<String, Object> input) {
                        // Input fields inferred from OpenAPI:
                %s
                        // TODO implement MCP tool behavior and/or delegate to UpstreamApiClient.
                        return Map.of(
                                \"status\", \"TODO\",
                                \"operationId\", \"%s\"
                        );
                    }
                }
                """.formatted(
                basePackage,
                basePackage,
                className,
                escapeJava(tool.toolName()),
                escapeJava(description),
                escapeJava(tool.httpMethod()),
                escapeJava(tool.path()),
                tags,
                tool.securityPolicy().authenticated(),
                tool.auditPolicy().enabled(),
                tool.rateLimitPolicy().requestsPerMinute() == null ? "null" : tool.rateLimitPolicy().requestsPerMinute(),
                schemaComments,
                escapeJava(tool.operationId())
        );
    }

    private String packageToPath(String basePackage) {
        return basePackage.replace('.', '/');
    }

    private String toClassName(String rawName) {
        String cleaned = rawName == null ? "Generated" : rawName.trim();
        if (cleaned.isEmpty()) {
            return "Generated";
        }
        String normalized = cleaned.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        String[] parts = normalized.split("[^A-Za-z0-9]+");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
        }
        if (builder.isEmpty()) {
            builder.append("Generated");
        }
        if (Character.isDigit(builder.charAt(0))) {
            builder.insert(0, "Tool");
        }
        return builder.toString();
    }

    private String escapeJava(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n");
    }

    private String escapeXml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
