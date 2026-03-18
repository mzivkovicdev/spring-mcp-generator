package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Shared plugin parameters and wiring.
 */
public abstract class AbstractGeneratorMojo extends AbstractMojo {

    @Parameter(property = "springMcp.inputSpec")
    protected File inputSpec;

    @Parameter(property = "springMcp.generatorConfig")
    protected File generatorConfig;

    @Parameter(property = "springMcp.outputDirectory", defaultValue = "${project.build.directory}/generated-mcp-server")
    protected File outputDirectory;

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

    protected GeneratorExecutionRequest request() {
        return new GeneratorExecutionRequest(
                inputSpec == null ? null : inputSpec.toPath(),
                generatorConfig == null ? null : generatorConfig.toPath(),
                outputDirectory.toPath(),
                defaults()
        );
    }

    protected void logRegenerationSummary(IncrementalGenerationReport report, boolean dryRunMode) {
        getLog().info((dryRunMode ? "Dry-run incremental summary: " : "Incremental regeneration summary: ")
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
}
