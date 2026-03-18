package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;
import dev.markozivkovic.springmcpgenerator.scannerservice.SpringServiceCanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;

class IncrementalRegenerationIntegrationTest {

    private static final String FIXTURE_ROOT = "fixtures/smoke";

    @TempDir
    Path tempDir;

    @Test
    void openApiFlowReportsUnchangedFilesOnSecondRunWithoutRewriting() throws Exception {
        Path fixture = fixturePath("openapi");
        Path output = tempDir.resolve("generated-openapi");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("openapi.yaml"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("incremental-openapi", "dev.markozivkovic.generated.incremental.openapi")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        GenerationExecutionResult first = engine.generateIncremental(request, true);
        assertTrue(first.report().addedCount() > 0);

        Path pom = output.resolve("pom.xml");
        FileTime before = Files.getLastModifiedTime(pom);
        Thread.sleep(1200L);

        GenerationExecutionResult second = engine.generateIncremental(request, true);

        assertEquals(0, second.report().addedCount());
        assertEquals(0, second.report().changedCount());
        assertEquals(0, second.report().skippedCount());
        assertEquals(second.report().files().size(), second.report().unchangedCount());
        assertEquals(before, Files.getLastModifiedTime(pom));
    }

    @Test
    void controllerFlowReportsUnchangedFilesOnSecondRunWithoutRewriting() throws Exception {
        Path fixture = fixturePath("controller");
        Path output = tempDir.resolve("generated-controller");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("incremental-controller", "dev.markozivkovic.generated.incremental.controller")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringMvcCanonicalModelReader(new SpringControllerScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        GenerationExecutionResult first = engine.generateIncremental(request, true);
        assertTrue(first.report().addedCount() > 0);

        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/incremental/controller/tools/OrdersControllerGetOrderToolHandler.java");
        FileTime before = Files.getLastModifiedTime(handler);
        Thread.sleep(1200L);

        GenerationExecutionResult second = engine.generateIncremental(request, true);

        assertEquals(0, second.report().addedCount());
        assertEquals(0, second.report().changedCount());
        assertEquals(0, second.report().skippedCount());
        assertEquals(second.report().files().size(), second.report().unchangedCount());
        assertEquals(before, Files.getLastModifiedTime(handler));
    }

    @Test
    void serviceFlowReportsUnchangedFilesOnSecondRunWithoutRewriting() throws Exception {
        Path fixture = fixturePath("service");
        Path output = tempDir.resolve("generated-service");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("incremental-service", "dev.markozivkovic.generated.incremental.service")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringServiceCanonicalModelReader(new ServiceMethodScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        GenerationExecutionResult first = engine.generateIncremental(request, true);
        assertTrue(first.report().addedCount() > 0);

        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/incremental/service/tools/OrdersServiceGetOrderToolHandler.java");
        FileTime before = Files.getLastModifiedTime(handler);
        Thread.sleep(1200L);

        GenerationExecutionResult second = engine.generateIncremental(request, true);

        assertEquals(0, second.report().addedCount());
        assertEquals(0, second.report().changedCount());
        assertEquals(0, second.report().skippedCount());
        assertEquals(second.report().files().size(), second.report().unchangedCount());
        assertEquals(before, Files.getLastModifiedTime(handler));
    }

    @Test
    void openApiFlowMergeSafePreservesEditedProtectedHandlerAsConflict() throws Exception {
        Path fixture = fixturePath("openapi");
        Path output = tempDir.resolve("generated-openapi-merge-safe");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("openapi.yaml"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("merge-safe-openapi", "dev.markozivkovic.generated.mergesafe.openapi")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        engine.generateIncremental(request, true, true);

        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/mergesafe/openapi/tools/CreateOrderToolHandler.java");
        Files.writeString(handler, "user-edit-openapi");

        GenerationExecutionResult second = engine.generateIncremental(request, true, true);

        assertTrue(second.report().conflictCount() > 0);
        assertEquals("user-edit-openapi", Files.readString(handler));
    }

    @Test
    void controllerFlowMergeSafePreservesEditedProtectedHandlerAsConflict() throws Exception {
        Path fixture = fixturePath("controller");
        Path output = tempDir.resolve("generated-controller-merge-safe");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("merge-safe-controller", "dev.markozivkovic.generated.mergesafe.controller")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringMvcCanonicalModelReader(new SpringControllerScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generateIncremental(request, true, true);

        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/mergesafe/controller/tools/OrdersControllerCreateOrderToolHandler.java");
        Files.writeString(handler, "user-edit-controller");

        GenerationExecutionResult second = engine.generateIncremental(request, true, true);

        assertTrue(second.report().conflictCount() > 0);
        assertEquals("user-edit-controller", Files.readString(handler));
    }

    @Test
    void serviceFlowMergeSafePreservesEditedProtectedHandlerAsConflict() throws Exception {
        Path fixture = fixturePath("service");
        Path output = tempDir.resolve("generated-service-merge-safe");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("merge-safe-service", "dev.markozivkovic.generated.mergesafe.service")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringServiceCanonicalModelReader(new ServiceMethodScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generateIncremental(request, true, true);

        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/mergesafe/service/tools/OrdersServiceCreateOrderToolHandler.java");
        Files.writeString(handler, "user-edit-service");

        GenerationExecutionResult second = engine.generateIncremental(request, true, true);

        assertTrue(second.report().conflictCount() > 0);
        assertEquals("user-edit-service", Files.readString(handler));
    }

    private GeneratorProjectSpec defaults(String artifactId, String basePackage) {
        return new GeneratorProjectSpec(
                "dev.markozivkovic",
                artifactId,
                "0.1.0-SNAPSHOT",
                basePackage,
                "Incremental test project",
                "Generated for incremental integration tests"
        );
    }

    private Path fixturePath(String relativePath) throws Exception {
        String fixtureResourcePath = FIXTURE_ROOT + "/" + relativePath;
        URL resource = Thread.currentThread().getContextClassLoader().getResource(fixtureResourcePath);
        assertNotNull(resource, "Missing smoke fixture resource: " + fixtureResourcePath);
        return Path.of(resource.toURI());
    }
}
