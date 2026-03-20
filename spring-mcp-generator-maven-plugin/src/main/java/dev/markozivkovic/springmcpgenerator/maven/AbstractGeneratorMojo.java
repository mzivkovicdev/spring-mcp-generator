package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Shared Maven plugin parameter surface and execution-path resolution logic.
 *
 * <p>All concrete Mojos inherit these options to keep OpenAPI/controller/service goals
 * behaviorally consistent.</p>
 *
 * <p>Plugin-internal base type.</p>
 */
public abstract class AbstractGeneratorMojo extends AbstractMojo {

    /**
     * Optional reactor module containing primary input (OpenAPI or scan input).
     */
    @Parameter(property = "springMcp.inputModule")
    protected String inputModule;

    /**
     * Optional reactor module that should receive generated output.
     */
    @Parameter(property = "springMcp.outputModule")
    protected String outputModule;

    /**
     * Primary OpenAPI input file for OpenAPI goals.
     */
    @Parameter(property = "springMcp.inputSpec")
    protected File inputSpec;

    /**
     * Optional override configuration file ({@code mcp-generator.yaml}).
     */
    @Parameter(property = "springMcp.generatorConfig")
    protected File generatorConfig;

    /**
     * Optional explicit generation output directory.
     */
    @Parameter(property = "springMcp.outputDirectory")
    protected File outputDirectory;

    /**
     * Reactor execution root directory resolved by Maven session.
     */
    @Parameter(defaultValue = "${session.executionRootDirectory}", readonly = true)
    protected File executionRootDirectory;

    /**
     * Current Maven module base directory.
     */
    @Parameter(defaultValue = "${project.basedir}", readonly = true)
    protected File projectBaseDirectory;

    /**
     * Current Maven module build directory.
     */
    @Parameter(defaultValue = "${project.build.directory}", readonly = true)
    protected File projectBuildDirectory;

    /**
     * Generated project groupId default.
     */
    @Parameter(property = "springMcp.groupId", defaultValue = "dev.markozivkovic")
    protected String generatedGroupId;

    /**
     * Generated project artifactId default.
     */
    @Parameter(property = "springMcp.artifactId", defaultValue = "generated-mcp-server")
    protected String generatedArtifactId;

    /**
     * Generated project version default.
     */
    @Parameter(property = "springMcp.version", defaultValue = "1.0.0")
    protected String generatedVersion;

    /**
     * Base Java package for generated source files.
     */
    @Parameter(property = "springMcp.basePackage", defaultValue = "dev.markozivkovic.generated")
    protected String generatedBasePackage;

    /**
     * Human-readable generated project name.
     */
    @Parameter(property = "springMcp.projectName", defaultValue = "Generated MCP Server")
    protected String generatedProjectName;

    /**
     * Human-readable generated project description.
     */
    @Parameter(property = "springMcp.description", defaultValue = "Generated Spring Boot MCP server")
    protected String generatedDescription;

    /**
     * Whether changed managed files may be overwritten during incremental generation.
     */
    @Parameter(property = "springMcp.overwriteChangedFiles", defaultValue = "true")
    protected boolean overwriteChangedFiles;

    /**
     * Whether unchanged files should be logged in regeneration summaries.
     */
    @Parameter(property = "springMcp.logUnchangedFiles", defaultValue = "false")
    protected boolean logUnchangedFiles;

    /**
     * Enables merge-safe ownership behavior for incremental regeneration.
     */
    @Parameter(property = "springMcp.mergeSafe", defaultValue = "false")
    protected boolean mergeSafe;

    /**
     * Creates a new execution engine for the current goal invocation.
     */
    protected GeneratorExecutionEngine engine() {
        return new GeneratorExecutionEngine();
    }

    /**
     * Builds canonical project defaults from plugin parameters.
     */
    protected GeneratorProjectSpec defaults() {
        return new GeneratorProjectSpec(
                generatedGroupId,
                generatedArtifactId,
                generatedVersion,
                generatedBasePackage,
                generatedProjectName,
                generatedDescription
        );
    }

    /**
     * Resolves all execution paths (input, config, output, modules) for the current run.
     */
    protected ResolvedExecutionPaths resolveExecutionPaths() {
        Path executionModule = (projectBaseDirectory == null
                ? Path.of("").toAbsolutePath().normalize()
                : projectBaseDirectory.toPath().toAbsolutePath().normalize());
        Path executionRoot = (executionRootDirectory == null
                ? executionModule
                : executionRootDirectory.toPath().toAbsolutePath().normalize());

        ReactorModulePathResolver resolver = new ReactorModulePathResolver(executionRoot, executionModule);
        boolean inputModuleConfigured = inputModule != null && !inputModule.isBlank();
        boolean outputModuleConfigured = outputModule != null && !outputModule.isBlank();

        Path inputModuleDirectory = resolver.resolveModuleDirectory(inputModule, "springMcp.inputModule");
        Path outputModuleDirectory = resolver.resolveModuleDirectory(outputModule, "springMcp.outputModule");
        Path resolvedInputSpec = resolver.resolvePathInModule(inputSpec, inputModuleDirectory);
        Path resolvedGeneratorConfig = resolver.resolvePathInModule(generatorConfig, inputModuleDirectory);
        Path defaultOutputDirectory = defaultOutputDirectory(outputModuleDirectory, outputModuleConfigured, executionModule);
        Path resolvedOutputDirectory = resolver.resolveOutputDirectory(
                outputDirectory,
                outputModuleDirectory,
                outputModuleConfigured,
                defaultOutputDirectory
        );

        return new ResolvedExecutionPaths(
                resolver,
                executionRoot,
                executionModule,
                inputModuleDirectory,
                outputModuleDirectory,
                resolvedInputSpec,
                resolvedGeneratorConfig,
                resolvedOutputDirectory,
                inputModuleConfigured,
                outputModuleConfigured
        );
    }

    /**
     * Resolves a user-provided path relative to the resolved input module.
     */
    protected Path resolvePathInInputModule(File configuredPath, ResolvedExecutionPaths paths) {
        return paths.resolver().resolvePathInModule(configuredPath, paths.inputModuleDirectory());
    }

    /**
     * Resolves a user-provided path in the output context (output module or execution module).
     */
    protected Path resolvePathInOutputContext(File configuredPath, ResolvedExecutionPaths paths) {
        Path baseDirectory = paths.outputModuleConfigured()
                ? paths.outputModuleDirectory()
                : paths.executionModuleDirectory();
        return paths.resolver().resolvePathInModule(configuredPath, baseDirectory);
    }

    /**
     * Formats a resolved path for Maven log output.
     */
    protected String displayPath(ResolvedExecutionPaths paths, Path path) {
        return paths.resolver().displayPath(path);
    }

    protected void requireExplicitInputModuleForAggregatorScan(
            ResolvedExecutionPaths paths,
            File explicitScanPath,
            String scanMode,
            String goalName
    ) {
        if (paths.inputModuleConfigured() || explicitScanPath != null) {
            return;
        }
        if (!paths.executionModuleDirectory().equals(paths.executionRootDirectory())) {
            return;
        }
        if (paths.resolver().declaredModuleDirectories().size() <= 1) {
            return;
        }

        String mode = scanMode == null ? "auto" : scanMode.trim().toLowerCase(Locale.ROOT);
        if (!"auto".equals(mode) && !"source".equals(mode) && !"compiled".equals(mode)) {
            return;
        }

        String modules = paths.resolver().declaredModuleDirectories().stream()
                .map(paths.resolver()::displayPath)
                .reduce((left, right) -> left + ", " + right)
                .orElse("(none)");
        throw new IllegalArgumentException("Ambiguous module resolution for " + goalName
                + " when running from reactor root '" + displayPath(paths, paths.executionRootDirectory())
                + "'. Configure -DspringMcp.inputModule explicitly or set a direct scan path."
                + " Reactor modules: " + modules);
    }

    protected void logModuleContext(ResolvedExecutionPaths paths) {
        getLog().info("Execution root: " + displayPath(paths, paths.executionRootDirectory()));
        getLog().info("Execution module: " + displayPath(paths, paths.executionModuleDirectory()));
        getLog().info("Input module: " + displayPath(paths, paths.inputModuleDirectory())
                + (paths.inputModuleConfigured() ? " (configured)" : " (default)"));
        getLog().info("Output module: " + displayPath(paths, paths.outputModuleDirectory())
                + (paths.outputModuleConfigured() ? " (configured)" : " (default)"));
    }

    protected GeneratorExecutionRequest request(ResolvedExecutionPaths paths) {
        if (paths.inputSpec() == null) {
            throw new IllegalArgumentException("Missing required OpenAPI input. Configure -DspringMcp.inputSpec"
                    + " (optionally with -DspringMcp.inputModule for reactor-relative resolution).");
        }
        return new GeneratorExecutionRequest(
                paths.inputSpec(),
                paths.generatorConfig(),
                paths.outputDirectory(),
                defaults()
        );
    }

    protected GeneratorExecutionRequest request() {
        return request(resolveExecutionPaths());
    }

    protected void logRegenerationSummary(IncrementalGenerationReport report, boolean dryRunMode) {
        logRegenerationSummary(report, dryRunMode ? "Dry-run incremental summary: " : "Incremental regeneration summary: ");
    }

    protected void logRegenerationSummary(IncrementalGenerationReport report, String summaryPrefix) {
        getLog().info(summaryPrefix
                + "added=" + report.addedCount()
                + ", changed=" + report.changedCount()
                + ", unchanged=" + report.unchangedCount()
                + ", skipped=" + report.skippedCount()
                + ", conflicts=" + report.conflictCount());
        getLog().info("Ownership summary: managed=" + report.managedCount()
                + ", protected=" + report.protectedCount()
                + ", mergeSafe=" + mergeSafe);

        logChanges(GenerationFileChangeStatus.ADDED, report.filesWithStatus(GenerationFileChangeStatus.ADDED), false);
        logChanges(GenerationFileChangeStatus.CHANGED, report.filesWithStatus(GenerationFileChangeStatus.CHANGED), false);
        logChanges(GenerationFileChangeStatus.SKIPPED, report.filesWithStatus(GenerationFileChangeStatus.SKIPPED), true);
        logChanges(GenerationFileChangeStatus.CONFLICT, report.filesWithStatus(GenerationFileChangeStatus.CONFLICT), true);
        if (logUnchangedFiles) {
            logChanges(GenerationFileChangeStatus.UNCHANGED, report.filesWithStatus(GenerationFileChangeStatus.UNCHANGED), false);
        }
    }

    private void logChanges(
            GenerationFileChangeStatus status,
            List<GenerationFileChange> files,
            boolean warn
    ) {
        for (GenerationFileChange file : files) {
            String line = " [" + status + "][" + file.ownership() + "] " + file.relativePath()
                    + (file.detail().isBlank() ? "" : " | " + file.detail());
            if (warn) {
                getLog().warn(line);
            } else {
                getLog().info(line);
            }
        }
    }

    private Path defaultOutputDirectory(
            Path outputModuleDirectory,
            boolean outputModuleConfigured,
            Path executionModuleDirectory
    ) {
        if (outputModuleConfigured) {
            return outputModuleDirectory.resolve("target/generated-mcp-server").normalize();
        }
        if (projectBuildDirectory != null) {
            return projectBuildDirectory.toPath().toAbsolutePath().normalize().resolve("generated-mcp-server").normalize();
        }
        return executionModuleDirectory.resolve("target/generated-mcp-server").normalize();
    }

    /**
     * Resolved module and path context for one Mojo execution.
     */
    protected record ResolvedExecutionPaths(
            ReactorModulePathResolver resolver,
            Path executionRootDirectory,
            Path executionModuleDirectory,
            Path inputModuleDirectory,
            Path outputModuleDirectory,
            Path inputSpec,
            Path generatorConfig,
            Path outputDirectory,
            boolean inputModuleConfigured,
            boolean outputModuleConfigured
    ) {
    }
}
