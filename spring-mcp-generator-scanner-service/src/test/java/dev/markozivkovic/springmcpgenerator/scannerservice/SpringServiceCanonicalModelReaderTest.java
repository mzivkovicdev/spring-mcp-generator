package dev.markozivkovic.springmcpgenerator.scannerservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class SpringServiceCanonicalModelReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void readsSourceServicesIntoCanonicalSpec() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedService();
        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );

        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("OrdersService.list", spec.mcpServerSpec().tools().get(0).operationId());
        assertEquals("POST", spec.mcpServerSpec().tools().get(0).httpMethod());
        assertEquals("/services/orders_service_list", spec.mcpServerSpec().tools().get(0).path());
    }

    @Test
    void failsWhenUnsupportedServicePatternsPresentAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = createSourceRootWithMixedSupport();
        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> reader.read(sourceRoot, null, defaults()));
        assertTrue(ex.getMessage().contains("unsupported method"));
        assertTrue(ex.getMessage().contains("Infrastructure parameter type"));
    }

    @Test
    void keepsSupportedMethodsWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = createSourceRootWithMixedSupport();
        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                false
        );

        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());
        assertEquals("service", spec.sourceType());
        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("MixedService.ok", spec.mcpServerSpec().tools().get(0).operationId());
    }

    @Test
    void appliesGeneratorConfigOverridesForServiceDerivedCanonicalModel() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedService();
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                generator:
                  artifactId: service-server-custom
                  basePackage: dev.markozivkovic.generated.services
                mcp:
                  server:
                    name: service-server
                    version: 2.0.0
                  tools:
                    - operationId: OrdersService.list
                      exposedName: list_orders_service
                      description: Custom service-derived description
                      tags: [services, read]
                      exposure:
                        exposed: false
                        level: internal
                      authRequired: true
                      audit:
                        enabled: true
                        maskFields: [status]
                      rateLimit:
                        requestsPerMinute: 20
                """);

        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );
        GeneratorSpec spec = reader.read(sourceRoot, config, defaults());

        assertEquals("service-server-custom", spec.projectSpec().artifactId());
        assertEquals("dev.markozivkovic.generated.services", spec.projectSpec().basePackage());
        assertEquals("service-server", spec.mcpServerSpec().name());
        assertEquals("2.0.0", spec.mcpServerSpec().version());
        assertEquals(1, spec.mcpServerSpec().tools().size());

        assertEquals("list_orders_service", spec.mcpServerSpec().tools().get(0).toolName());
        assertEquals("Custom service-derived description", spec.mcpServerSpec().tools().get(0).description());
        assertEquals(List.of("services", "read"), spec.mcpServerSpec().tools().get(0).tags());
        assertEquals(false, spec.mcpServerSpec().tools().get(0).exposurePolicy().exposed());
        assertEquals("internal", spec.mcpServerSpec().tools().get(0).exposurePolicy().level());
        assertEquals(true, spec.mcpServerSpec().tools().get(0).securityPolicy().authRequired());
        assertEquals(true, spec.mcpServerSpec().tools().get(0).auditPolicy().enabled());
        assertEquals(List.of("status"), spec.mcpServerSpec().tools().get(0).auditPolicy().maskFields());
        assertEquals(20, spec.mcpServerSpec().tools().get(0).rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void failsWhenServiceOverrideReferencesUnknownOperation() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedService();
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: does.not.exist
                      enabled: true
                """);

        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> reader.read(sourceRoot, config, defaults()));
        assertTrue(ex.getMessage().contains("unknown operationId"));
    }

    @Test
    void failsWhenServiceOverrideReferencesNotExposedOperation() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedService();
        Path config = tempDir.resolve("mcp-generator-not-exposed.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: OrdersService.hidden
                      enabled: true
                """);

        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> reader.read(sourceRoot, config, defaults()));
        assertTrue(ex.getMessage().contains("not exposed"));
    }

    @Test
    void appliesModernDslOverridesForServiceDerivedTools() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedService();
        Path config = tempDir.resolve("mcp-generator-modern-service.yaml");
        Files.writeString(config, """
                mcp:
                  toolDefaults:
                    tags: [services]
                    authRequired: true
                  toolOverrides:
                    byToolName:
                      orders_service_list:
                        exposedName: service_list_alias
                    byOperationId:
                      OrdersService.list:
                        description: Service override
                        rateLimit:
                          requestsPerMinute: 18
                """);

        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(
                new ServiceMethodScanner(),
                "source",
                true
        );

        GeneratorSpec spec = reader.read(sourceRoot, config, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("service_list_alias", spec.mcpServerSpec().tools().get(0).toolName());
        assertEquals("Service override", spec.mcpServerSpec().tools().get(0).description());
        assertEquals(List.of("services"), spec.mcpServerSpec().tools().get(0).tags());
        assertTrue(spec.mcpServerSpec().tools().get(0).authRequired());
        assertEquals(18, spec.mcpServerSpec().tools().get(0).rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void rejectsUnknownScanMode() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new SpringServiceCanonicalModelReader(new ServiceMethodScanner(), "bad-mode", true));
        assertTrue(ex.getMessage().contains("Unsupported service scan mode"));
    }

    private Path createSourceRootWithSingleSupportedService() throws Exception {
        Path sourceRoot = tempDir.resolve("src-supported");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list(String status) {
                        return "ok";
                    }

                    public String hidden(String internal) {
                        return internal;
                    }
                }
                """);
        return sourceRoot;
    }

    private Path createSourceRootWithMixedSupport() throws Exception {
        Path sourceRoot = tempDir.resolve("src-mixed");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("MixedService.java"), """
                package demo;

                import org.springframework.context.ApplicationContext;
                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class MixedService {

                    @McpTool
                    public String ok(String status) {
                        return "ok";
                    }

                    @McpTool
                    public String bad(ApplicationContext context) {
                        return context.getApplicationName();
                    }
                }
                """);
        return sourceRoot;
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
}
