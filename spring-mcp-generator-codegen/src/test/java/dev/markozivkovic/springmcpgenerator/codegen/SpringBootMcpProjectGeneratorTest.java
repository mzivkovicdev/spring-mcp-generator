package dev.markozivkovic.springmcpgenerator.codegen;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpringBootMcpProjectGeneratorTest {

    @TempDir
    Path tempDir;

    @Test
    void plansAndWritesExpectedFiles() throws Exception {
        GeneratorSpec spec = sampleSpec();
        SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        List<GenerationFile> plannedFiles = generator.plan(spec);

        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().equals("pom.xml")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().equals("README.md")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("tools/CreateOrderToolHandler.java")));
        assertTrue(plannedFiles.stream()
                .filter(f -> f.relativePath().equals("pom.xml"))
                .findFirst()
                .orElseThrow()
                .content()
                .contains("<artifactId>order-mcp-server</artifactId>"));

        generator.generate(spec, tempDir);

        assertTrue(Files.exists(tempDir.resolve("pom.xml")));
        assertTrue(Files.exists(tempDir.resolve("src/main/resources/application.yml")));
        assertTrue(Files.exists(tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/CreateOrderToolHandler.java")));

        String pom = Files.readString(tempDir.resolve("pom.xml"));
        String toolHandler = Files.readString(
                tempDir.resolve("src/main/java/dev/markozivkovic/generated/orders/tools/CreateOrderToolHandler.java"));

        assertTrue(pom.contains("<name>Order MCP Server</name>"));
        assertTrue(toolHandler.contains("class CreateOrderToolHandler"));
        assertTrue(toolHandler.contains("operationId\", \"createOrder\""));
        assertFalse(toolHandler.contains("${tool.toolName}"));
    }

    private GeneratorSpec sampleSpec() {
        GeneratorProjectSpec projectSpec = new GeneratorProjectSpec(
                "dev.markozivkovic",
                "order-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated.orders",
                "Order MCP Server",
                "Generated MCP server"
        );

        ToolDefinition tool = new ToolDefinition(
                "createOrder",
                "createOrder",
                "Create order",
                "POST",
                "/orders",
                true,
                List.of("orders"),
                new InputSchema(List.of(new SchemaField("customerId", "string", true, "", "requestBody"))),
                new OutputSchema("application/json", "object", ""),
                new SecurityPolicy(true),
                new AuditPolicy(true, List.of("creditCardNumber")),
                new RateLimitPolicy(30)
        );

        return new GeneratorSpec(projectSpec, new McpServerSpec("order-mcp-server", "0.1.0", List.of(tool)));
    }
}
