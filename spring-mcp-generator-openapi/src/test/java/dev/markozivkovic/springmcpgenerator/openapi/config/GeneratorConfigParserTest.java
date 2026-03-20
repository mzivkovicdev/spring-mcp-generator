package dev.markozivkovic.springmcpgenerator.openapi.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.config.GeneratorConfigParser;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorOverrides;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class GeneratorConfigParserTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesGeneratorAndToolOverrides() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                generator:
                  basePackage: dev.markozivkovic.generated.orders
                  artifactId: order-mcp-server
                  projectName: Order MCP Server
                  description: Generated MCP server for Order API

                mcp:
                  server:
                    name: order-mcp-server
                    version: 0.1.0
                  tools:
                    - operationId: createOrder
                      enabled: true
                      exposedName: create_order
                      tags: [orders, write]
                      security:
                        authenticated: true
                      audit:
                        enabled: true
                        maskFields: [creditCardNumber]
                      rateLimit:
                        requestsPerMinute: 30
                """);

        GeneratorOverrides overrides = new GeneratorConfigParser().parse(config);

        assertEquals("order-mcp-server", overrides.generator().artifactId());
        assertEquals("Order MCP Server", overrides.generator().projectName());
        assertEquals("order-mcp-server", overrides.mcp().server().name());
        assertEquals(1, overrides.mcp().tools().size());
        assertTrue(overrides.mcp().tools().get(0).securityPolicy().authenticated());
        assertTrue(overrides.mcp().tools().get(0).securityPolicy().authRequired());
        assertTrue(overrides.mcp().tools().get(0).auditPolicy().enabled());
        assertEquals(30, overrides.mcp().tools().get(0).rateLimitPolicy().requestsPerMinute());
        assertFalse(overrides.mcp().tools().get(0).tags().isEmpty());
    }

    @Test
    void parsesExposureMetadataFromToolOverrides() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      exposure:
                        exposed: false
                        level: internal
                """);

        GeneratorOverrides overrides = new GeneratorConfigParser().parse(config);

        assertEquals(1, overrides.mcp().tools().size());
        assertFalse(overrides.mcp().tools().get(0).exposurePolicy().exposed());
        assertEquals("internal", overrides.mcp().tools().get(0).exposurePolicy().level());
    }

    @Test
    void failsForAuditMaskFieldsWhenAuditDisabled() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      audit:
                        enabled: false
                        maskFields: [customerId]
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("audit.maskFields"));
    }

    @Test
    void parsesAuthRequiredAndClassificationMetadata() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      authRequired: true
                      classification: [pii, internal]
                """);

        GeneratorOverrides overrides = new GeneratorConfigParser().parse(config);

        assertEquals(1, overrides.mcp().tools().size());
        assertTrue(overrides.mcp().tools().get(0).securityPolicy().authRequired());
        assertEquals(List.of("pii", "internal"), overrides.mcp().tools().get(0).tags());
    }

    @Test
    void failsWhenAuthRequiredConflictsWithSecurityAuthenticated() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      authRequired: true
                      security:
                        authenticated: false
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("Conflicting boolean values"));
    }

    @Test
    void failsWhenAuditMaskFieldsContainBlankOrDuplicates() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      audit:
                        enabled: true
                        maskFields: [password, "   ", password]
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("maskFields"));
    }

    @Test
    void failsForNonPositiveRateLimit() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      rateLimit:
                        requestsPerMinute: 0
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("rateLimit.requestsPerMinute"));
    }

    @Test
    void failsForUnsupportedToolOverrideMetadataKeys() throws Exception {
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      authz: required
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("Unsupported key"));
    }

    @Test
    void parsesModernDslWithDefaultsSelectionAndSelectors() throws Exception {
        Path config = tempDir.resolve("mcp-generator-modern.yaml");
        Files.writeString(config, """
                mcp:
                  toolDefaults:
                    enabled: true
                    tags: [global]
                    authRequired: true
                    exposure:
                      level: internal
                  toolOverrides:
                    byOperationId:
                      createOrder:
                        enabled: false
                        audit:
                          enabled: true
                          maskFields: [customerId]
                    byToolName:
                      list_orders:
                        exposedName: list_orders_public
                        rateLimit:
                          requestsPerMinute: 25
                  selection:
                    include:
                      operationIds: [createOrder, listOrders]
                    exclude:
                      toolNames: [delete_order]
                """);

        GeneratorOverrides overrides = new GeneratorConfigParser().parse(config);

        assertEquals(List.of("global"), overrides.mcp().toolDefaults().tags());
        assertTrue(overrides.mcp().toolDefaults().securityPolicy().authRequired());
        assertEquals("internal", overrides.mcp().toolDefaults().exposurePolicy().level());
        assertEquals(List.of("createOrder", "listOrders"), overrides.mcp().selection().includeOperationIds());
        assertEquals(List.of("delete_order"), overrides.mcp().selection().excludeToolNames());
        assertEquals(1, overrides.toolOverridesByOperationId().size());
        assertEquals(1, overrides.toolOverridesByToolName().size());
        assertEquals(false, overrides.toolOverridesByOperationId().get("createOrder").enabled());
        assertEquals("list_orders_public", overrides.toolOverridesByToolName().get("list_orders").exposedName());
    }

    @Test
    void preservesLegacyAllowlistSemanticsThroughSelectionMapping() throws Exception {
        Path config = tempDir.resolve("mcp-generator-legacy-allowlist.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      enabled: true
                    - operationId: getOrder
                      enabled: false
                """);

        GeneratorOverrides overrides = new GeneratorConfigParser().parse(config);

        assertEquals(List.of("createOrder", "getOrder"), overrides.mcp().selection().includeOperationIds());
        assertEquals(2, overrides.toolOverridesByOperationId().size());
    }

    @Test
    void failsForDuplicateSelectorAcrossLegacyAndModernBlocks() throws Exception {
        Path config = tempDir.resolve("mcp-generator-duplicate-selector.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      enabled: true
                  toolOverrides:
                    byOperationId:
                      createOrder:
                        enabled: false
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("Duplicate tool override selector"));
    }

    @Test
    void failsForSelectionIncludeExcludeConflicts() throws Exception {
        Path config = tempDir.resolve("mcp-generator-selection-conflict.yaml");
        Files.writeString(config, """
                mcp:
                  selection:
                    include:
                      operationIds: [createOrder]
                    exclude:
                      operationIds: [createOrder]
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("include/exclude conflict"));
    }
}
