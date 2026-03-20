package dev.markozivkovic.springmcpgenerator.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Validates OpenAPI and generator overrides without writing files.
 */
@Mojo(name = "validate")
public class ValidateMojo extends AbstractGeneratorMojo {

    /**
     * Validates input/config into canonical state without generating files.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);

            GeneratorSpec spec = engine().validate(request(paths));
            getLog().info("Validation successful.");
            getLog().info("OpenAPI input: " + displayPath(paths, paths.inputSpec()));
            if (paths.generatorConfig() != null) {
                getLog().info("Generator config: " + displayPath(paths, paths.generatorConfig()));
            }
            getLog().info("Project artifactId: " + spec.projectSpec().artifactId());
            getLog().info("Eligible tools: " + spec.mcpServerSpec().tools().size());
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected validation failure", e);
        }
    }
}
