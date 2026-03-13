package dev.markozivkovic.springmcpgenerator.openapi;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OpenApiCanonicalModelReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void mapsOpenApiToCanonicalToolsWithoutOverrides() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, minimalOpenApi());

        GeneratorProjectSpec defaults = new GeneratorProjectSpec(
                "dev.markozivkovic",
                "generated-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated",
                "Generated MCP Server",
                "Generated project"
        );

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults);
        assertEquals(2, spec.mcpServerSpec().tools().size());
        assertEquals("createOrder", spec.mcpServerSpec().tools().get(0).operationId());
    }

    @Test
    void failsWhenOverrideReferencesUnknownOperationId() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, minimalOpenApi());
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: doesNotExist
                      enabled: true
                """);

        GeneratorProjectSpec defaults = new GeneratorProjectSpec(
                "dev.markozivkovic",
                "generated-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated",
                "Generated MCP Server",
                "Generated project"
        );

        assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults));
    }

    private String minimalOpenApi() {
        return """
                openapi: 3.0.3
                info:
                  title: Minimal Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create an order
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId]
                              properties:
                                customerId:
                                  type: string
                                amount:
                                  type: number
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                    get:
                      operationId: listOrders
                      summary: List orders
                      parameters:
                        - name: status
                          in: query
                          schema:
                            type: string
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: array
                """;
    }
}
