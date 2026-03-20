package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Comparator;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Prints generation plan without writing files.
 */
@Mojo(name = "dry-run")
public class DryRunMojo extends AbstractGeneratorMojo {

    /**
     * Plans generated files and logs them without writing to disk.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);

            GenerationExecutionResult preview = engine().previewIncremental(request(paths), mergeSafe);
            GeneratorSpec spec = preview.spec();
            getLog().info("Dry run successful. Resolved tool metadata:");
            spec.mcpServerSpec().tools().stream()
                    .sorted(Comparator.comparing(ToolDefinition::toolName))
                    .forEach(tool -> getLog().info(" - " + tool.toolName()
                            + " (operationId=" + tool.operationId()
                            + ", enabled=" + tool.enabled()
                            + ", exposed=" + tool.exposurePolicy().exposed()
                            + ", authRequired=" + tool.authRequired()
                            + ", audit.enabled=" + tool.auditPolicy().enabled()
                            + ", rateLimit.requestsPerMinute="
                            + (tool.rateLimitPolicy().requestsPerMinute() == null
                            ? "none"
                            : tool.rateLimitPolicy().requestsPerMinute())
                            + ", inputFields=" + tool.inputSchema().fields().size()
                            + ", outputSchema=" + tool.outputSchema().schemaType()
                            + ", outputFields=" + tool.outputSchema().fields().size()
                            + ", tags=" + tool.tags()
                            + ")"));
            getLog().info("OpenAPI input: " + displayPath(paths, paths.inputSpec()));
            if (paths.generatorConfig() != null) {
                getLog().info("Generator config: " + displayPath(paths, paths.generatorConfig()));
            }
            getLog().info("Dry-run output directory: " + displayPath(paths, paths.outputDirectory()));
            getLog().info("Overwrite changed files (if generate is executed): " + overwriteChangedFiles);
            getLog().info("Merge-safe mode (if generate is executed): " + mergeSafe);
            logRegenerationSummary(preview.report(), true);
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected dry-run failure", e);
        }
    }
}
