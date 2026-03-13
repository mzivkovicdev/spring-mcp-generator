package dev.markozivkovic.springmcpgenerator.openapi;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenApiCanonicalModelReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void mapsOpenApiToCanonicalToolsWithoutOverridesUsingDeterministicToolNames() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Minimal Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create an order
                      responses:
                        '201':
                          description: Created
                    get:
                      operationId: listOrders
                      summary: List orders
                      responses:
                        '200':
                          description: OK
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        assertEquals(2, spec.mcpServerSpec().tools().size());
        assertEquals(List.of("create_order", "list_orders"),
                spec.mcpServerSpec().tools().stream().map(ToolDefinition::toolName).toList());
    }

    @Test
    void appliesOverridePrecedenceAndDefaultsEnabledToTrueWhenListed() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create order
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                    delete:
                      operationId: deleteOrder
                      summary: Delete order
                      responses:
                        '204':
                          description: Deleted
                """);

        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      exposedName: create_order_custom
                      description: Custom override description
                      tags: [custom, write]
                      exposure:
                        exposed: false
                        level: internal
                      security:
                        authenticated: true
                      audit:
                        enabled: true
                        maskFields: [customerId]
                      rateLimit:
                        requestsPerMinute: 50
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, config, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("create_order_custom", tool.toolName());
        assertEquals("Custom override description", tool.description());
        assertEquals(List.of("custom", "write"), tool.tags());
        assertTrue(!tool.exposurePolicy().exposed());
        assertEquals("internal", tool.exposurePolicy().level());
        assertTrue(tool.securityPolicy().authenticated());
        assertTrue(tool.auditPolicy().enabled());
        assertEquals(List.of("customerId"), tool.auditPolicy().maskFields());
        assertEquals(50, tool.rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void mapsPathQueryHeaderAndRequestBodyFieldsIncludingNestedObjectAndArrays() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders/{orderId}:
                    put:
                      operationId: updateOrder
                      summary: Update order
                      parameters:
                        - name: orderId
                          in: path
                          required: true
                          schema:
                            type: string
                        - name: dryRun
                          in: query
                          schema:
                            type: boolean
                        - name: X-Request-Id
                          in: header
                          schema:
                            type: string
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId, metadata]
                              properties:
                                customerId:
                                  type: string
                                metadata:
                                  type: object
                                  required: [channel]
                                  properties:
                                    channel:
                                      type: string
                                    note:
                                      type: string
                                items:
                                  type: array
                                  items:
                                    type: string
                      responses:
                        '200':
                          description: Updated
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals(7, fields.size());

        assertTrue(fields.get("path.orderId").required());
        assertEquals("string", fields.get("path.orderId").type());

        assertEquals("query", fields.get("query.dryRun").source());
        assertEquals("boolean", fields.get("query.dryRun").type());
        assertTrue(!fields.get("query.dryRun").required());

        assertEquals("header", fields.get("header.x_request_id").source());
        assertEquals("string", fields.get("header.x_request_id").type());

        assertTrue(fields.get("customerId").required());
        assertTrue(fields.get("metadata.channel").required());
        assertTrue(!fields.get("metadata.note").required());
        assertEquals("array<string>", fields.get("items").type());
    }

    @Test
    void marksBodyPropertiesOptionalWhenRequestBodyIsOptional() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId]
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        SchemaField field = spec.mcpServerSpec().tools().get(0).inputSchema().fields().get(0);
        assertEquals("customerId", field.name());
        assertTrue(!field.required());
    }

    @Test
    void marksNoContentSuccessfulResponsesAsNoneOutputSchema() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders/{orderId}:
                    delete:
                      operationId: deleteOrder
                      parameters:
                        - name: orderId
                          in: path
                          required: true
                          schema:
                            type: string
                      responses:
                        '204':
                          description: Deleted
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        assertEquals("none", tool.outputSchema().schemaType());
        assertEquals("", tool.outputSchema().contentType());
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

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));
        assertTrue(ex.getMessage().contains("unknown operationId"));
    }

    @Test
    void failsOnDuplicateDerivedToolNames() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /a:
                    get:
                      operationId: createOrder
                      responses:
                        '200':
                          description: ok
                  /b:
                    get:
                      operationId: create_order
                      responses:
                        '200':
                          description: ok
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults()));

        assertTrue(ex.getMessage().contains("Duplicate tool names"));
    }

    @Test
    void failsOnUnsupportedSchemaShape() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                payload:
                                  oneOf:
                                    - type: string
                                    - type: number
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults()));

        assertTrue(ex.getMessage().contains("oneOf"));
    }

    @Test
    void failsOnInvalidExposedNameOverridePattern() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, minimalOpenApi());
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      enabled: true
                      exposedName: Create Order
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));

        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
    }

    @Test
    void failsOnUnknownAuditMaskFieldReferenceFromOverrides() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                """);
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      audit:
                        enabled: true
                        maskFields: [doesNotExist]
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));

        assertTrue(ex.getMessage().contains("audit.maskFields"));
    }

    private GeneratorProjectSpec defaults() {
        return new GeneratorProjectSpec(
                "dev.markozivkovic",
                "generated-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated",
                "Generated MCP Server",
                "Generated project"
        );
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
