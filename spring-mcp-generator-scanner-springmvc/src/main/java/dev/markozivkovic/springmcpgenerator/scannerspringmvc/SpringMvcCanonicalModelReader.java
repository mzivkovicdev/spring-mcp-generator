package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Canonical reader extension point for scanning Spring MVC controllers.
 *
 * <p>OpenAPI remains the primary generation path. This reader enables
 * controller-driven canonical model generation for supported patterns.</p>
 */
public class SpringMvcCanonicalModelReader implements CanonicalModelReader {

    private static final String MODE_AUTO = "auto";
    private static final String MODE_SOURCE = "source";
    private static final String MODE_COMPILED = "compiled";

    private final SpringControllerScanner scanner;
    private final String scanMode;
    private final boolean failOnUnsupported;

    public SpringMvcCanonicalModelReader() {
        this(new SpringControllerScanner(), MODE_AUTO, true);
    }

    public SpringMvcCanonicalModelReader(SpringControllerScanner scanner) {
        this(scanner, MODE_AUTO, true);
    }

    public SpringMvcCanonicalModelReader(
            SpringControllerScanner scanner,
            String scanMode,
            boolean failOnUnsupported
    ) {
        this.scanner = Objects.requireNonNull(scanner, "scanner must not be null");
        this.scanMode = normalizeScanMode(scanMode);
        this.failOnUnsupported = failOnUnsupported;
    }

    @Override
    public GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults) {
        if (primaryInput == null || !Files.exists(primaryInput)) {
            throw new GeneratorValidationException("Spring MVC input directory does not exist: " + primaryInput);
        }
        if (!Files.isDirectory(primaryInput)) {
            throw new GeneratorValidationException("Spring MVC input must be a directory: " + primaryInput);
        }
        Objects.requireNonNull(defaults, "defaults must not be null");

        SpringControllerScanner.ControllerScanReport report = scan(primaryInput);
        long unsupportedCount = report.operations().stream().filter(operation -> !operation.supported()).count();
        if (unsupportedCount > 0 && failOnUnsupported) {
            String firstUnsupported = report.operations().stream()
                    .filter(operation -> !operation.supported())
                    .findFirst()
                    .map(operation -> operation.controllerClass() + "#" + operation.methodSignature() + ": " + operation.detail())
                    .orElse("Unknown unsupported controller pattern.");
            throw new GeneratorValidationException("Controller scanning found " + unsupportedCount
                    + " unsupported operation(s). First issue: " + firstUnsupported);
        }

        List<ToolDefinition> tools = report.supportedTools();
        if (tools.isEmpty()) {
            throw new GeneratorValidationException("No eligible public request-mapped methods found in @RestController classes.");
        }

        return new GeneratorSpec(
                defaults,
                new McpServerSpec(defaults.artifactId(), defaults.version(), tools)
        );
    }

    private SpringControllerScanner.ControllerScanReport scan(Path primaryInput) {
        if (MODE_COMPILED.equals(scanMode)) {
            return scanner.analyzeCompiledClasses(primaryInput);
        }
        if (MODE_SOURCE.equals(scanMode)) {
            return scanner.analyzeSourceDirectory(primaryInput);
        }

        if (containsFiles(primaryInput, ".class")) {
            return scanner.analyzeCompiledClasses(primaryInput);
        }
        if (containsFiles(primaryInput, ".java")) {
            return scanner.analyzeSourceDirectory(primaryInput);
        }

        throw new GeneratorValidationException("Spring MVC input directory contains no .java or .class files: "
                + primaryInput);
    }

    private String normalizeScanMode(String rawMode) {
        String mode = rawMode == null ? MODE_AUTO : rawMode.trim().toLowerCase(Locale.ROOT);
        if (!MODE_AUTO.equals(mode) && !MODE_SOURCE.equals(mode) && !MODE_COMPILED.equals(mode)) {
            throw new IllegalArgumentException("Unsupported Spring MVC scan mode '" + rawMode
                    + "'. Supported values: auto, source, compiled.");
        }
        return mode;
    }

    private boolean containsFiles(Path root, String suffix) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .anyMatch(path -> path.getFileName().toString().endsWith(suffix));
        } catch (Exception e) {
            throw new GeneratorValidationException("Failed inspecting Spring MVC input directory: " + root, e);
        }
    }
}
