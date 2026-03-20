package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorConfigParser;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorOverrides;
import dev.markozivkovic.springmcpgenerator.core.config.ToolOverrideApplier;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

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
    private static final ToolOverrideApplier TOOL_OVERRIDE_APPLIER = new ToolOverrideApplier();

    private final SpringControllerScanner scanner;
    private final GeneratorConfigParser configParser;
    private final String scanMode;
    private final boolean failOnUnsupported;

    /**
     * Creates a reader with default scanner/config parser and strict unsupported handling.
     */
    public SpringMvcCanonicalModelReader() {
        this(new SpringControllerScanner(), new GeneratorConfigParser(), MODE_AUTO, true);
    }

    /**
     * Creates a reader with a custom scanner and default strict behavior.
     *
     * @param scanner scanner implementation used for analysis
     */
    public SpringMvcCanonicalModelReader(SpringControllerScanner scanner) {
        this(scanner, new GeneratorConfigParser(), MODE_AUTO, true);
    }

    /**
     * Creates a reader with configurable scan mode and unsupported handling.
     */
    public SpringMvcCanonicalModelReader(
            SpringControllerScanner scanner,
            String scanMode,
            boolean failOnUnsupported
    ) {
        this(scanner, new GeneratorConfigParser(), scanMode, failOnUnsupported);
    }

    /**
     * Creates a reader with fully explicit dependencies and behavior.
     */
    public SpringMvcCanonicalModelReader(
            SpringControllerScanner scanner,
            GeneratorConfigParser configParser,
            String scanMode,
            boolean failOnUnsupported
    ) {
        this.scanner = Objects.requireNonNull(scanner, "scanner must not be null");
        this.configParser = Objects.requireNonNull(configParser, "configParser must not be null");
        this.scanMode = normalizeScanMode(scanMode);
        this.failOnUnsupported = failOnUnsupported;
    }

    /**
     * Reads Spring MVC controller input into effective canonical generation state.
     *
     * <p>The reader validates scan input, merges project overrides, validates override selectors,
     * and returns only effective supported tools.</p>
     */
    @Override
    public GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults) {
        if (primaryInput == null || !Files.exists(primaryInput)) {
            throw new GeneratorValidationException("Spring MVC input directory does not exist: " + primaryInput);
        }
        if (!Files.isDirectory(primaryInput)) {
            throw new GeneratorValidationException("Spring MVC input must be a directory: " + primaryInput);
        }
        Objects.requireNonNull(defaults, "defaults must not be null");
        GeneratorOverrides overrides = configParser.parse(optionalConfig);
        GeneratorProjectSpec projectSpec = mergeProjectSpec(defaults, overrides.generator());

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

        validateOverrideReferences(overrides, report);
        List<ToolDefinition> tools = TOOL_OVERRIDE_APPLIER.apply(report.supportedTools(), overrides);
        if (tools.isEmpty()) {
            throw new GeneratorValidationException("No eligible public request-mapped methods found in @RestController classes.");
        }

        String serverName = pick(overrides.mcp().server().name(), projectSpec.artifactId());
        String serverVersion = pick(overrides.mcp().server().version(), projectSpec.version());

        return new GeneratorSpec(
                projectSpec,
                new McpServerSpec(serverName, serverVersion, tools),
                "controller"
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

    private GeneratorProjectSpec mergeProjectSpec(
            GeneratorProjectSpec defaults,
            GeneratorOverrides.GeneratorProjectOverrides overrides
    ) {
        return new GeneratorProjectSpec(
                pick(overrides.groupId(), defaults.groupId()),
                pick(overrides.artifactId(), defaults.artifactId()),
                pick(overrides.version(), defaults.version()),
                pick(overrides.basePackage(), defaults.basePackage()),
                pick(overrides.projectName(), defaults.projectName()),
                pick(overrides.description(), defaults.description())
        );
    }

    private void validateOverrideReferences(
            GeneratorOverrides overrides,
            SpringControllerScanner.ControllerScanReport report
    ) {
        Set<String> supportedOperationIds = report.supportedTools().stream()
                .map(ToolDefinition::operationId)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> supportedToolNames = report.supportedTools().stream()
                .map(ToolDefinition::toolName)
                .collect(java.util.stream.Collectors.toSet());

        Set<String> unsupportedOperationIds = report.operations().stream()
                .filter(operation -> !operation.supported())
                .map(SpringControllerScanner.ControllerMethodAnalysis::operationId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());

        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (unsupportedOperationIds.contains(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unsupported controller operationId: "
                        + overrideOperationId + ". Fix scanner issues or remove that override.");
            }
        }
        TOOL_OVERRIDE_APPLIER.validateOverrideReferences(supportedOperationIds, supportedToolNames, overrides);
    }

    private String pick(String first, String fallback) {
        return (first == null || first.isBlank()) ? fallback : first.trim();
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
