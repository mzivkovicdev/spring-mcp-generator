package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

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

class SpringMvcCanonicalModelReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void readsSourceControllersIntoCanonicalSpec() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedController();
        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                true
        );

        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("OrdersController.list", spec.mcpServerSpec().tools().get(0).operationId());
        assertEquals("GET", spec.mcpServerSpec().tools().get(0).httpMethod());
        assertEquals("/orders", spec.mcpServerSpec().tools().get(0).path());
    }

    @Test
    void failsWhenUnsupportedControllerPatternsPresentAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = createSourceRootWithMixedSupport();
        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                true
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> reader.read(sourceRoot, null, defaults()));
        assertTrue(ex.getMessage().contains("unsupported operation"));
        assertTrue(ex.getMessage().contains("@RequestPart"));
    }

    @Test
    void keepsSupportedOperationsWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = createSourceRootWithMixedSupport();
        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                false
        );

        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());
        assertEquals("controller", spec.sourceType());
        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("MixedController.ok", spec.mcpServerSpec().tools().get(0).operationId());
    }

    @Test
    void appliesGeneratorConfigOverridesForControllerDerivedGeneration() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedController();
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                generator:
                  artifactId: controller-server-custom
                  basePackage: dev.markozivkovic.generated.controllers
                mcp:
                  server:
                    name: controller-server
                    version: 1.2.3
                  tools:
                    - operationId: OrdersController.list
                      exposedName: list_orders_custom
                      description: Custom controller-derived description
                      tags: [controllers, read]
                      exposure:
                        exposed: false
                        level: internal
                      authRequired: true
                      audit:
                        enabled: true
                        maskFields: [query.status]
                      rateLimit:
                        requestsPerMinute: 15
                """);

        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                true
        );
        GeneratorSpec spec = reader.read(sourceRoot, config, defaults());

        assertEquals("controller-server-custom", spec.projectSpec().artifactId());
        assertEquals("dev.markozivkovic.generated.controllers", spec.projectSpec().basePackage());
        assertEquals("controller-server", spec.mcpServerSpec().name());
        assertEquals("1.2.3", spec.mcpServerSpec().version());
        assertEquals(1, spec.mcpServerSpec().tools().size());

        assertEquals("list_orders_custom", spec.mcpServerSpec().tools().get(0).toolName());
        assertEquals("Custom controller-derived description", spec.mcpServerSpec().tools().get(0).description());
        assertEquals(List.of("controllers", "read"), spec.mcpServerSpec().tools().get(0).tags());
        assertEquals(false, spec.mcpServerSpec().tools().get(0).exposurePolicy().exposed());
        assertEquals("internal", spec.mcpServerSpec().tools().get(0).exposurePolicy().level());
        assertEquals(true, spec.mcpServerSpec().tools().get(0).securityPolicy().authRequired());
        assertEquals(true, spec.mcpServerSpec().tools().get(0).auditPolicy().enabled());
        assertEquals(List.of("query.status"), spec.mcpServerSpec().tools().get(0).auditPolicy().maskFields());
        assertEquals(15, spec.mcpServerSpec().tools().get(0).rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void failsWhenControllerOverrideReferencesUnknownOperation() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedController();
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: does.not.exist
                      enabled: true
                """);

        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                true
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> reader.read(sourceRoot, config, defaults()));
        assertTrue(ex.getMessage().contains("unknown operationId"));
    }

    @Test
    void appliesModernDslOverridesForControllerDerivedTools() throws Exception {
        Path sourceRoot = createSourceRootWithSingleSupportedController();
        Path config = tempDir.resolve("mcp-generator-modern-controller.yaml");
        Files.writeString(config, """
                mcp:
                  toolDefaults:
                    tags: [controllers]
                    authRequired: true
                  toolOverrides:
                    byToolName:
                      orders_controller_list:
                        exposedName: controller_list_alias
                    byOperationId:
                      OrdersController.list:
                        description: Controller override
                        rateLimit:
                          requestsPerMinute: 12
                """);

        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(
                new SpringControllerScanner(),
                "source",
                true
        );

        GeneratorSpec spec = reader.read(sourceRoot, config, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("controller_list_alias", spec.mcpServerSpec().tools().get(0).toolName());
        assertEquals("Controller override", spec.mcpServerSpec().tools().get(0).description());
        assertEquals(List.of("controllers"), spec.mcpServerSpec().tools().get(0).tags());
        assertTrue(spec.mcpServerSpec().tools().get(0).authRequired());
        assertEquals(12, spec.mcpServerSpec().tools().get(0).rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void rejectsUnknownScanMode() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new SpringMvcCanonicalModelReader(new SpringControllerScanner(), "bad-mode", true));
        assertTrue(ex.getMessage().contains("Unsupported Spring MVC scan mode"));
    }

    private Path createSourceRootWithSingleSupportedController() throws Exception {
        Path sourceRoot = tempDir.resolve("src-supported");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class OrdersController {

                    @GetMapping("/orders")
                    public String list(@RequestParam(name = "status", required = false) String status) {
                        return "ok";
                    }
                }
                """);
        return sourceRoot;
    }

    private Path createSourceRootWithMixedSupport() throws Exception {
        Path sourceRoot = tempDir.resolve("src-mixed");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("MixedController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestPart;
                import org.springframework.web.bind.annotation.RestController;
                import org.springframework.web.multipart.MultipartFile;

                @RestController
                public class MixedController {

                    @GetMapping("/ok")
                    public String ok() {
                        return "ok";
                    }

                    @PostMapping("/bad")
                    public String bad(@RequestPart("file") MultipartFile file) {
                        return "bad";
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
