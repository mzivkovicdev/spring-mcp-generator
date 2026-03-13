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
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Canonical reader extension point for scanning Spring MVC controllers.
 *
 * <p>OpenAPI remains the primary generation path. This reader is a foundation
 * for future controller-driven flows.</p>
 */
public class SpringMvcCanonicalModelReader implements CanonicalModelReader {

    private final SpringControllerScanner scanner;

    public SpringMvcCanonicalModelReader() {
        this(new SpringControllerScanner());
    }

    public SpringMvcCanonicalModelReader(SpringControllerScanner scanner) {
        this.scanner = Objects.requireNonNull(scanner, "scanner must not be null");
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

        List<ToolDefinition> tools;
        if (containsFiles(primaryInput, ".class")) {
            tools = scanner.scanCompiledClasses(primaryInput);
        } else if (containsFiles(primaryInput, ".java")) {
            tools = scanner.scanSourceDirectory(primaryInput);
        } else {
            throw new GeneratorValidationException("Spring MVC input directory contains no .java or .class files: "
                    + primaryInput);
        }

        return new GeneratorSpec(
                defaults,
                new McpServerSpec(defaults.artifactId(), defaults.version(), tools)
        );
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
