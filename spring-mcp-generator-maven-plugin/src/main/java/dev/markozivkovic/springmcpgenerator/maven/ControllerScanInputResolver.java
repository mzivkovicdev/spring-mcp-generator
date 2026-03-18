package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Resolves controller scan mode and input path for plugin goals that consume Spring MVC scanner input.
 */
final class ControllerScanInputResolver {

    private final ScanInputResolver delegate = new ScanInputResolver(
            "controllerScanPath",
            "controllerScanMode"
    );

    ScanInput resolve(
            File controllerScanPath,
            String controllerScanMode,
            File projectBuildOutputDirectory,
            File projectSourceDirectory
    ) {
        Objects.requireNonNull(projectBuildOutputDirectory, "projectBuildOutputDirectory must not be null");
        Objects.requireNonNull(projectSourceDirectory, "projectSourceDirectory must not be null");

        ScanInputResolver.ResolvedInput resolved = delegate.resolve(
                controllerScanPath,
                controllerScanMode,
                projectBuildOutputDirectory.toPath(),
                projectSourceDirectory.toPath()
        );
        return new ScanInput(resolved.mode(), resolved.path());
    }

    record ScanInput(String mode, Path path) {
    }
}
