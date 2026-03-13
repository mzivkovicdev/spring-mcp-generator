package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("MixedController.ok", spec.mcpServerSpec().tools().get(0).operationId());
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
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class OrdersController {

                    @GetMapping("/orders")
                    public String list() {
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
