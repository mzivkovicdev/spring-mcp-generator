package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Shared plugin parameters and wiring.
 */
public abstract class AbstractGeneratorMojo extends AbstractMojo {

    @Parameter(property = "springMcp.inputModule")
    protected String inputModule;

    @Parameter(property = "springMcp.outputModule")
    protected String outputModule;

    @Parameter(property = "springMcp.inputSpec")
    protected File inputSpec;

    @Parameter(property = "springMcp.generatorConfig")
    protected File generatorConfig;

    @Parameter(property = "springMcp.outputDirectory")
    protected File outputDirectory;

    @Parameter(defaultValue = "${session.executionRootDirectory}", readonly = true)
    protected File executionRootDirectory;

    @Parameter(defaultValue = "${project.basedir}", readonly = true)
    protected File projectBaseDirectory;

    @Parameter(defaultValue = "${project.build.directory}", readonly = true)
    protected File projectBuildDirectory;

    @Parameter(property = "springMcp.groupId", defaultValue = "dev.markozivkovic")
    protected String generatedGroupId;

    @Parameter(property = "springMcp.artifactId", defaultValue = "generated-mcp-server")
    protected String generatedArtifactId;

    @Parameter(property = "springMcp.version", defaultValue = "0.1.0-SNAPSHOT")
    protected String generatedVersion;

    @Parameter(property = "springMcp.basePackage", defaultValue = "dev.markozivkovic.generated")
    protected String generatedBasePackage;

    @Parameter(property = "springMcp.projectName", defaultValue = "Generated MCP Server")
    protected String generatedProjectName;

    @Parameter(property = "springMcp.description", defaultValue = "Generated Spring Boot MCP server")
    protected String generatedDescription;

    @Parameter(property = "springMcp.overwriteChangedFiles", defaultValue = "true")
    protected boolean overwriteChangedFiles;

    @Parameter(property = "springMcp.logUnchangedFiles", defaultValue = "false")
    protected boolean logUnchangedFiles;

    @Parameter(property = "springMcp.mergeSafe", defaultValue = "false")
    protected boolean mergeSafe;

    protected GeneratorExecutionEngine engine() {
        return new GeneratorExecutionEngine();
    }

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

    protected Path resolvePathInInputModule(File configuredPath, ResolvedExecutionPaths paths) {
        return paths.resolver().resolvePathInModule(configuredPath, paths.inputModuleDirectory());
    }

    protected Path resolvePathInOutputContext(File configuredPath, ResolvedExecutionPaths paths) {
        Path baseDirectory = paths.outputModuleConfigured()
                ? paths.outputModuleDirectory()
                : paths.executionModuleDirectory();
        return paths.resolver().resolvePathInModule(configuredPath, baseDirectory);
    }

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
