package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Resolves service scan mode and input path for plugin goals that consume Spring service scanner input.
 */
final class ServiceScanInputResolver {

    private final ScanInputResolver delegate = new ScanInputResolver(
            "serviceScanPath",
            "serviceScanMode"
    );

    ScanInput resolve(
            File serviceScanPath,
            String serviceScanMode,
            File projectBuildOutputDirectory,
            File projectSourceDirectory
    ) {
        Objects.requireNonNull(projectBuildOutputDirectory, "projectBuildOutputDirectory must not be null");
        Objects.requireNonNull(projectSourceDirectory, "projectSourceDirectory must not be null");

        ScanInputResolver.ResolvedInput resolved = delegate.resolve(
                serviceScanPath,
                serviceScanMode,
                projectBuildOutputDirectory.toPath(),
                projectSourceDirectory.toPath()
        );
        return new ScanInput(resolved.mode(), resolved.path());
    }

    record ScanInput(String mode, Path path) {
    }
}
