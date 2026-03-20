package dev.markozivkovic.springmcpgenerator.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Plans file-level regeneration changes from OpenAPI input without writing files.
 */
@Mojo(name = "plan-regeneration")
public class PlanRegenerationMojo extends AbstractGeneratorMojo {

    /**
     * Produces incremental regeneration plan output without writing files.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);

            GenerationExecutionResult result = engine().previewIncremental(
                    request(paths),
                    overwriteChangedFiles,
                    mergeSafe
            );
            GeneratorSpec spec = result.spec();

            getLog().info("Regeneration plan ready for " + spec.mcpServerSpec().tools().size() + " tool(s)");
            getLog().info("Overwrite changed files (if generate is executed): " + overwriteChangedFiles);
            getLog().info("Merge-safe mode: " + mergeSafe);
            getLog().info("OpenAPI input: " + displayPath(paths, paths.inputSpec()));
            if (paths.generatorConfig() != null) {
                getLog().info("Generator config: " + displayPath(paths, paths.generatorConfig()));
            }
            getLog().info("Planned output directory: " + displayPath(paths, paths.outputDirectory()));
            logRegenerationSummary(result.report(), "Planned regeneration summary: ");
            getLog().info("No files were written. Run goal 'generate' to apply this plan.");
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected regeneration planning failure", e);
        }
    }
}
