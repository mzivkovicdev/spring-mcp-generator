package dev.markozivkovic.springmcpgenerator.scannerservice;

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
 * Canonical reader extension point for scanning Spring service-layer methods.
 *
 * <p>This reader is a foundation for future service-driven generation workflows.
 * OpenAPI and controller-based generation remain the primary production paths.</p>
 */
public class SpringServiceCanonicalModelReader implements CanonicalModelReader {

    private static final String MODE_AUTO = "auto";
    private static final String MODE_SOURCE = "source";
    private static final String MODE_COMPILED = "compiled";
    private static final ToolOverrideApplier TOOL_OVERRIDE_APPLIER = new ToolOverrideApplier();

    private final ServiceMethodScanner scanner;
    private final GeneratorConfigParser configParser;
    private final String scanMode;
    private final boolean failOnUnsupported;

    /**
     * Creates a reader with default scanner/config parser and strict unsupported handling.
     */
    public SpringServiceCanonicalModelReader() {
        this(new ServiceMethodScanner(), new GeneratorConfigParser(), MODE_AUTO, true);
    }

    /**
     * Creates a reader with a custom scanner and default strict behavior.
     *
     * @param scanner scanner implementation used for analysis
     */
    public SpringServiceCanonicalModelReader(ServiceMethodScanner scanner) {
        this(scanner, new GeneratorConfigParser(), MODE_AUTO, true);
    }

    /**
     * Creates a reader with configurable scan mode and unsupported handling.
     */
    public SpringServiceCanonicalModelReader(
            ServiceMethodScanner scanner,
            String scanMode,
            boolean failOnUnsupported
    ) {
        this(scanner, new GeneratorConfigParser(), scanMode, failOnUnsupported);
    }

    /**
     * Creates a reader with fully explicit dependencies and behavior.
     */
    public SpringServiceCanonicalModelReader(
            ServiceMethodScanner scanner,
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
     * Reads Spring service input into effective canonical generation state.
     *
     * <p>The reader validates scan input, merges project overrides, validates override selectors,
     * and returns only effective exposed supported tools.</p>
     */
    @Override
    public GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults) {
        if (primaryInput == null || !Files.exists(primaryInput)) {
            throw new GeneratorValidationException("Service input directory does not exist: " + primaryInput);
        }
        if (!Files.isDirectory(primaryInput)) {
            throw new GeneratorValidationException("Service input must be a directory: " + primaryInput);
        }
        Objects.requireNonNull(defaults, "defaults must not be null");

        GeneratorOverrides overrides = configParser.parse(optionalConfig);
        GeneratorProjectSpec projectSpec = mergeProjectSpec(defaults, overrides.generator());

        ServiceMethodScanner.ServiceScanReport report = scan(primaryInput);
        long unsupportedCount = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                .count();
        if (unsupportedCount > 0 && failOnUnsupported) {
            String firstUnsupported = report.methods().stream()
                    .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                    .findFirst()
                    .map(method -> method.serviceClass() + "#" + method.methodSignature() + ": " + method.detail())
                    .orElse("Unknown unsupported service pattern.");
            throw new GeneratorValidationException("Service scanning found " + unsupportedCount
                    + " unsupported method(s). First issue: " + firstUnsupported);
        }

        validateOverrideReferences(overrides, report);
        if (report.supportedTools().isEmpty()) {
            throw new GeneratorValidationException("No exposed service methods found. Annotate methods with @McpTool.");
        }

        List<ToolDefinition> tools = TOOL_OVERRIDE_APPLIER.apply(report.supportedTools(), overrides);

        String serverName = pick(overrides.mcp().server().name(), projectSpec.artifactId());
        String serverVersion = pick(overrides.mcp().server().version(), projectSpec.version());

        return new GeneratorSpec(
                projectSpec,
                new McpServerSpec(serverName, serverVersion, tools),
                "service"
        );
    }

    private ServiceMethodScanner.ServiceScanReport scan(Path primaryInput) {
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

        throw new GeneratorValidationException("Service input directory contains no .java or .class files: " + primaryInput);
    }

    private String normalizeScanMode(String rawMode) {
        String mode = rawMode == null ? MODE_AUTO : rawMode.trim().toLowerCase(Locale.ROOT);
        if (!MODE_AUTO.equals(mode) && !MODE_SOURCE.equals(mode) && !MODE_COMPILED.equals(mode)) {
            throw new IllegalArgumentException("Unsupported service scan mode '" + rawMode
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
            ServiceMethodScanner.ServiceScanReport report
    ) {
        Set<String> supportedOperationIds = report.supportedTools().stream()
                .map(ToolDefinition::operationId)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> supportedToolNames = report.supportedTools().stream()
                .map(ToolDefinition::toolName)
                .collect(java.util.stream.Collectors.toSet());

        Set<String> unsupportedOperationIds = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                .map(ServiceMethodScanner.ServiceMethodAnalysis::operationId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> notExposedOperationIds = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED)
                .map(ServiceMethodScanner.ServiceMethodAnalysis::operationId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());

        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (unsupportedOperationIds.contains(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unsupported service operationId: "
                        + overrideOperationId + ". Fix scanner issues or remove that override.");
            }
            if (notExposedOperationIds.contains(overrideOperationId)) {
                throw new GeneratorValidationException("Override references service operationId that is not exposed: "
                        + overrideOperationId + ". Annotate the method with @McpTool or remove that override.");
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
            throw new GeneratorValidationException("Failed inspecting service input directory: " + root, e);
        }
    }
}
