package dev.markozivkovic.springmcpgenerator.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Generates a Spring Boot MCP server skeleton from OpenAPI input.
 */
@Mojo(name = "generate")
public class GenerateMojo extends AbstractGeneratorMojo {

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            GenerationExecutionResult result = engine().generateIncremental(request(), overwriteChangedFiles, mergeSafe);
            GeneratorSpec spec = result.spec();
            getLog().info("Generated MCP server project for " + spec.mcpServerSpec().tools().size() + " tool(s)");
            getLog().info("Overwrite changed files: " + overwriteChangedFiles);
            getLog().info("Merge-safe mode: " + mergeSafe);
            getLog().info("Output directory: " + outputDirectory);
            logRegenerationSummary(result.report(), false);
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected generation failure", e);
        }
    }
}
