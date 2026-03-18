package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Shared scan mode/path resolver used by Spring-native Maven goals.
 */
final class ScanInputResolver {

    private final String scanPathPropertyName;
    private final String scanModePropertyName;

    ScanInputResolver(
            String scanPathPropertyName,
            String scanModePropertyName
    ) {
        this.scanPathPropertyName = Objects.requireNonNull(scanPathPropertyName, "scanPathPropertyName must not be null");
        this.scanModePropertyName = Objects.requireNonNull(scanModePropertyName, "scanModePropertyName must not be null");
    }

    ResolvedInput resolve(
            File configuredScanPath,
            String configuredScanMode,
            Path compiledDirectory,
            Path sourceDirectory
    ) {
        Objects.requireNonNull(compiledDirectory, "compiledDirectory must not be null");
        Objects.requireNonNull(sourceDirectory, "sourceDirectory must not be null");

        String mode = normalizeMode(configuredScanMode);

        if (configuredScanPath != null) {
            Path path = configuredScanPath.toPath();
            if (!Files.exists(path)) {
                throw new IllegalArgumentException(scanPathPropertyName + " does not exist: " + path);
            }

            if ("auto".equals(mode)) {
                return autoDetect(path);
            }
            return new ResolvedInput(mode, path);
        }

        if ("source".equals(mode)) {
            return new ResolvedInput("source", sourceDirectory);
        }
        if ("compiled".equals(mode)) {
            return new ResolvedInput("compiled", compiledDirectory);
        }

        if (Files.exists(compiledDirectory) && containsFiles(compiledDirectory, ".class")) {
            return new ResolvedInput("compiled", compiledDirectory);
        }
        if (Files.exists(sourceDirectory) && containsFiles(sourceDirectory, ".java")) {
            return new ResolvedInput("source", sourceDirectory);
        }

        throw new IllegalArgumentException("Auto scan mode could not detect usable input. "
                + "Expected .class files under " + compiledDirectory + " or .java files under " + sourceDirectory + ".");
    }

    private ResolvedInput autoDetect(Path path) {
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException(scanPathPropertyName + " must be a directory: " + path);
        }
        if (containsFiles(path, ".class")) {
            return new ResolvedInput("compiled", path);
        }
        if (containsFiles(path, ".java")) {
            return new ResolvedInput("source", path);
        }
        throw new IllegalArgumentException(scanPathPropertyName + " does not contain .class or .java files: " + path);
    }

    private String normalizeMode(String rawMode) {
        String mode = rawMode == null ? "auto" : rawMode.trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("compiled") && !mode.equals("source")) {
            throw new IllegalArgumentException("Unsupported " + scanModePropertyName + " '" + rawMode
                    + "'. Supported values: auto, compiled, source.");
        }
        return mode;
    }

    private boolean containsFiles(Path root, String suffix) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .anyMatch(path -> path.getFileName().toString().endsWith(suffix));
        } catch (Exception e) {
            return false;
        }
    }

    record ResolvedInput(String mode, Path path) {
    }
}
