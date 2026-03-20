package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Comparator;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Generates a Spring Boot MCP server skeleton from Spring MVC {@code @RestController} input.
 */
@Mojo(name = "generate-from-controllers")
public class GenerateFromControllersMojo extends AbstractGeneratorMojo {

    private final ControllerScanInputResolver scanInputResolver = new ControllerScanInputResolver();

    /**
     * Optional explicit path for controller scanning.
     */
    @Parameter(property = "springMcp.controllerScanPath")
    private File controllerScanPath;

    /**
     * Controller scan mode: {@code auto}, {@code source}, or {@code compiled}.
     */
    @Parameter(property = "springMcp.controllerScanMode", defaultValue = "auto")
    private String controllerScanMode;

    /**
     * Whether unsupported controller patterns fail generation.
     */
    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    /**
     * Executes controller-driven generation with incremental regeneration behavior.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);
            requireExplicitInputModuleForAggregatorScan(
                    paths,
                    controllerScanPath,
                    controllerScanMode,
                    "generate-from-controllers"
            );

            Path resolvedControllerScanPath = resolvePathInInputModule(controllerScanPath, paths);
            Path resolvedClassesDirectory = paths.inputModuleDirectory().resolve("target/classes").normalize();
            Path resolvedSourceDirectory = paths.inputModuleDirectory().resolve("src/main/java").normalize();

            SpringControllerScanner scanner = new SpringControllerScanner();
            ControllerScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    resolvedControllerScanPath == null ? null : resolvedControllerScanPath.toFile(),
                    controllerScanMode,
                    resolvedClassesDirectory.toFile(),
                    resolvedSourceDirectory.toFile()
            );
            SpringControllerScanner.ControllerScanReport report = analyze(scanner, input);
            ControllerAnalysisLogSupport.Summary summary = ControllerAnalysisLogSupport.summarize(report);

            getLog().info("Controller-driven generation analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Controllers discovered: " + summary.controllerCount());
            getLog().info("Mapped operations: " + summary.operationsCount());
            getLog().info("Supported operations: " + summary.supportedCount());
            getLog().info("Unsupported operations: " + summary.unsupportedCount());
            ControllerAnalysisLogSupport.logOperations(getLog(), report);

            if (report.operations().isEmpty()) {
                throw new MojoFailureException("No request-mapped methods discovered in @RestController classes.");
            }
            if (summary.unsupportedCount() > 0 && failOnUnsupported) {
                String firstUnsupported = report.operations().stream()
                        .filter(operation -> !operation.supported())
                        .findFirst()
                        .map(operation -> operation.controllerClass() + "#"
                                + ControllerAnalysisLogSupport.methodName(operation.methodSignature()) + ": " + operation.detail())
                        .orElse("Unknown unsupported controller pattern.");
                throw new MojoFailureException("Controller generation found unsupported patterns ("
                        + summary.unsupportedCount() + "). First issue: " + firstUnsupported
                        + ". Re-run with -DspringMcp.failOnUnsupported=false to generate only supported operations.");
            }

            GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                    new SpringMvcCanonicalModelReader(scanner, input.mode(), false),
                    new SpringBootMcpProjectGenerator()
            );
            GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                    input.path(),
                    paths.generatorConfig(),
                    paths.outputDirectory(),
                    defaults()
            );
            GenerationExecutionResult result = engine.generateIncremental(request, overwriteChangedFiles, mergeSafe);
            GeneratorSpec spec = result.spec();

            getLog().info("Controller-driven MCP generation complete.");
            getLog().info("Included operations in generated project: " + spec.mcpServerSpec().tools().size());
            spec.mcpServerSpec().tools().stream()
                    .sorted(Comparator.comparing(ToolDefinition::operationId))
                    .forEach(tool -> getLog().info(" [GENERATED] " + tool.httpMethod() + " " + tool.path()
                            + " -> " + tool.toolName() + " (" + tool.operationId() + ")"));
            getLog().info("Generated MCP server project for " + spec.mcpServerSpec().tools().size() + " tool(s)");
            getLog().info("Overwrite changed files: " + overwriteChangedFiles);
            getLog().info("Merge-safe mode: " + mergeSafe);
            if (paths.generatorConfig() != null) {
                getLog().info("Generator config: " + displayPath(paths, paths.generatorConfig()));
            }
            getLog().info("Output directory: " + displayPath(paths, paths.outputDirectory()));
            logRegenerationSummary(result.report(), false);
        } catch (MojoFailureException e) {
            throw e;
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected controller-driven generation failure", e);
        }
    }

    private SpringControllerScanner.ControllerScanReport analyze(
            SpringControllerScanner scanner,
            ControllerScanInputResolver.ScanInput input
    ) {
        return switch (input.mode()) {
            case "compiled" -> scanner.analyzeCompiledClasses(input.path());
            case "source" -> scanner.analyzeSourceDirectory(input.path());
            default -> throw new IllegalArgumentException("Unexpected scan mode: " + input.mode());
        };
    }

}
