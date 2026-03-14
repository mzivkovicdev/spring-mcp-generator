package dev.markozivkovic.springmcpgenerator.maven;

import java.util.List;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Prints generation plan without writing files.
 */
@Mojo(name = "dry-run")
public class DryRunMojo extends AbstractGeneratorMojo {

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            List<GenerationFile> files = engine().dryRun(request());
            getLog().info("Dry run successful. Files that would be generated:");
            files.forEach(file -> getLog().info(" - " + file.relativePath()));
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected dry-run failure", e);
        }
    }
}
