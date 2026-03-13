package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;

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
}
