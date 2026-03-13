package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;

/**
 * Generates a Spring Boot MCP server skeleton from Spring MVC {@code @RestController} input.
 */
@Mojo(name = "generate-from-controllers")
public class GenerateFromControllersMojo extends AbstractGeneratorMojo {

    private final ControllerScanInputResolver scanInputResolver = new ControllerScanInputResolver();

    @Parameter(property = "springMcp.controllerScanPath")
    private File controllerScanPath;

    @Parameter(property = "springMcp.controllerScanMode", defaultValue = "auto")
    private String controllerScanMode;

    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private File projectBuildOutputDirectory;

    @Parameter(defaultValue = "${project.basedir}/src/main/java", readonly = true)
    private File projectSourceDirectory;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ControllerScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    controllerScanPath,
                    controllerScanMode,
                    projectBuildOutputDirectory,
                    projectSourceDirectory
            );

            GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                    new SpringMvcCanonicalModelReader(new SpringControllerScanner(), input.mode(), failOnUnsupported),
                    new SpringBootMcpProjectGenerator()
            );
            GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                    input.path(),
                    generatorConfig == null ? null : generatorConfig.toPath(),
                    outputDirectory.toPath(),
                    defaults()
            );
            GeneratorSpec spec = engine.generate(request);

            getLog().info("Controller-driven MCP generation complete.");
            getLog().info("Input path: " + input.path());
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Generated MCP server project for " + spec.mcpServerSpec().tools().size() + " tool(s)");
            getLog().info("Output directory: " + outputDirectory);
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected controller-driven generation failure", e);
        }
    }
}
