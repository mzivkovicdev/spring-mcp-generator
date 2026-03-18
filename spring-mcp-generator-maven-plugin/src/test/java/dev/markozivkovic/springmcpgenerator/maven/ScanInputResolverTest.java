package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScanInputResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void autoModePrefersCompiledDirectoryWhenClassFilesExist() throws Exception {
        Path compiled = tempDir.resolve("target/classes");
        Path source = tempDir.resolve("src/main/java");
        Files.createDirectories(compiled.resolve("demo"));
        Files.createDirectories(source.resolve("demo"));
        Files.writeString(compiled.resolve("demo/OrderService.class"), "bytecode");
        Files.writeString(source.resolve("demo/OrderService.java"), "class OrderService {}");

        ScanInputResolver resolver = new ScanInputResolver("controllerScanPath", "controllerScanMode");
        ScanInputResolver.ResolvedInput resolved = resolver.resolve(null, "auto", compiled, source);

        assertEquals("compiled", resolved.mode());
        assertEquals(compiled, resolved.path());
    }

    @Test
    void autoModeFallsBackToSourceWhenCompiledArtifactsDoNotExist() throws Exception {
        Path compiled = tempDir.resolve("target/classes");
        Path source = tempDir.resolve("src/main/java");
        Files.createDirectories(compiled);
        Files.createDirectories(source.resolve("demo"));
        Files.writeString(source.resolve("demo/OrderService.java"), "class OrderService {}");

        ScanInputResolver resolver = new ScanInputResolver("serviceScanPath", "serviceScanMode");
        ScanInputResolver.ResolvedInput resolved = resolver.resolve(null, "auto", compiled, source);

        assertEquals("source", resolved.mode());
        assertEquals(source, resolved.path());
    }

    @Test
    void configuredPathAutoDetectsSourceMode() throws Exception {
        Path scanRoot = tempDir.resolve("scan");
        Files.createDirectories(scanRoot.resolve("demo"));
        Files.writeString(scanRoot.resolve("demo/OrdersController.java"), "class OrdersController {}");

        ScanInputResolver resolver = new ScanInputResolver("controllerScanPath", "controllerScanMode");
        ScanInputResolver.ResolvedInput resolved = resolver.resolve(scanRoot.toFile(), "auto", tempDir, tempDir);

        assertEquals("source", resolved.mode());
        assertEquals(scanRoot, resolved.path());
    }

    @Test
    void rejectsUnsupportedModeWithSpecificPropertyName() {
        ScanInputResolver resolver = new ScanInputResolver("controllerScanPath", "controllerScanMode");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve(null, "invalid", tempDir, tempDir));

        assertTrue(ex.getMessage().contains("Unsupported controllerScanMode"));
    }

    @Test
    void rejectsMissingConfiguredPathWithSpecificPropertyName() {
        ScanInputResolver resolver = new ScanInputResolver("serviceScanPath", "serviceScanMode");
        Path missingPath = tempDir.resolve("missing-dir");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve(missingPath.toFile(), "auto", tempDir, tempDir));

        assertTrue(ex.getMessage().contains("serviceScanPath does not exist"));
    }
}
