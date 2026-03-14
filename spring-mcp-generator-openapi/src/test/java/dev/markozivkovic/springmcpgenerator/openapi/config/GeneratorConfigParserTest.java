package dev.markozivkovic.springmcpgenerator.openapi.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.config.GeneratorOverrides;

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

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new GeneratorConfigParser().parse(config));
        assertTrue(ex.getMessage().contains("audit.maskFields"));
    }
}
