package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Resolves service scan mode and input path for plugin goals that consume Spring service scanner input.
 */
final class ServiceScanInputResolver {

    ScanInput resolve(
            File serviceScanPath,
            String serviceScanMode,
            File projectBuildOutputDirectory,
            File projectSourceDirectory
    ) {
        Objects.requireNonNull(projectBuildOutputDirectory, "projectBuildOutputDirectory must not be null");
        Objects.requireNonNull(projectSourceDirectory, "projectSourceDirectory must not be null");

        String mode = normalizeMode(serviceScanMode);

        if (serviceScanPath != null) {
            Path path = serviceScanPath.toPath();
            if (!Files.exists(path)) {
                throw new IllegalArgumentException("serviceScanPath does not exist: " + path);
            }

            if ("auto".equals(mode)) {
                return autoDetect(path);
            }
            return new ScanInput(mode, path);
        }

        if ("source".equals(mode)) {
            return new ScanInput("source", projectSourceDirectory.toPath());
        }
        if ("compiled".equals(mode)) {
            return new ScanInput("compiled", projectBuildOutputDirectory.toPath());
        }

        Path buildPath = projectBuildOutputDirectory.toPath();
        if (Files.exists(buildPath) && containsFiles(buildPath, ".class")) {
            return new ScanInput("compiled", buildPath);
        }

        Path sourcePath = projectSourceDirectory.toPath();
        if (Files.exists(sourcePath) && containsFiles(sourcePath, ".java")) {
            return new ScanInput("source", sourcePath);
        }

        throw new IllegalArgumentException("Auto scan mode could not detect usable input. "
                + "Expected .class files under " + buildPath + " or .java files under " + sourcePath + ".");
    }

    private ScanInput autoDetect(Path path) {
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException("serviceScanPath must be a directory: " + path);
        }
        if (containsFiles(path, ".class")) {
            return new ScanInput("compiled", path);
        }
        if (containsFiles(path, ".java")) {
            return new ScanInput("source", path);
        }
        throw new IllegalArgumentException("serviceScanPath does not contain .class or .java files: " + path);
    }

    private String normalizeMode(String rawMode) {
        String mode = rawMode == null ? "auto" : rawMode.trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("compiled") && !mode.equals("source")) {
            throw new IllegalArgumentException("Unsupported serviceScanMode '" + rawMode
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

    record ScanInput(String mode, Path path) {
    }
}
