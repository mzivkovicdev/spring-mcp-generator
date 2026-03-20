package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Comparator;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;
import dev.markozivkovic.springmcpgenerator.scannerservice.SpringServiceCanonicalModelReader;

/**
 * Plans file-level regeneration changes from Spring service input without writing files.
 */
@Mojo(name = "plan-regeneration-from-services")
public class PlanRegenerationFromServicesMojo extends AbstractGeneratorMojo {

    private final ServiceScanInputResolver scanInputResolver = new ServiceScanInputResolver();

    /**
     * Optional explicit path for service scanning.
     */
    @Parameter(property = "springMcp.serviceScanPath")
    private File serviceScanPath;

    /**
     * Service scan mode: {@code auto}, {@code source}, or {@code compiled}.
     */
    @Parameter(property = "springMcp.serviceScanMode", defaultValue = "auto")
    private String serviceScanMode;

    /**
     * Whether unsupported service patterns fail planning.
     */
    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    /**
     * Builds a service-driven regeneration plan without writing files.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);
            requireExplicitInputModuleForAggregatorScan(
                    paths,
                    serviceScanPath,
                    serviceScanMode,
                    "plan-regeneration-from-services"
            );

            Path resolvedServiceScanPath = resolvePathInInputModule(serviceScanPath, paths);
            Path resolvedClassesDirectory = paths.inputModuleDirectory().resolve("target/classes").normalize();
            Path resolvedSourceDirectory = paths.inputModuleDirectory().resolve("src/main/java").normalize();

            ServiceMethodScanner scanner = new ServiceMethodScanner();
            ServiceScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    resolvedServiceScanPath == null ? null : resolvedServiceScanPath.toFile(),
                    serviceScanMode,
                    resolvedClassesDirectory.toFile(),
                    resolvedSourceDirectory.toFile()
            );
            ServiceMethodScanner.ServiceScanReport report = analyze(scanner, input);
            ServiceAnalysisLogSupport.Summary summary = ServiceAnalysisLogSupport.summarize(report);

            getLog().info("Service-driven regeneration planning analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Services discovered: " + summary.serviceCount());
            getLog().info("Mapped methods: " + summary.methodsCount());
            getLog().info("Exposed methods: " + summary.exposedCount());
            getLog().info("Not exposed methods: " + summary.notExposedCount());
            getLog().info("Unsupported methods: " + summary.unsupportedCount());
            ServiceAnalysisLogSupport.logMethods(getLog(), report);

            if (report.methods().isEmpty()) {
                throw new MojoFailureException("No eligible public methods discovered in @Service classes.");
            }
            if (summary.unsupportedCount() > 0 && failOnUnsupported) {
                String firstUnsupported = report.methods().stream()
                        .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                        .findFirst()
                        .map(method -> method.serviceClass() + "#"
                                + ServiceAnalysisLogSupport.methodName(method.methodSignature()) + ": " + method.detail())
                        .orElse("Unknown unsupported service pattern.");
                throw new MojoFailureException("Service regeneration planning found unsupported patterns ("
                        + summary.unsupportedCount() + "). First issue: " + firstUnsupported
                        + ". Re-run with -DspringMcp.failOnUnsupported=false to plan only exposed supported methods.");
            }

            GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                    new SpringServiceCanonicalModelReader(scanner, input.mode(), false),
                    new SpringBootMcpProjectGenerator()
            );
            GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                    input.path(),
                    paths.generatorConfig(),
                    paths.outputDirectory(),
                    defaults()
            );
            GenerationExecutionResult result = engine.previewIncremental(request, overwriteChangedFiles, mergeSafe);
            GeneratorSpec spec = result.spec();

            getLog().info("Service-driven regeneration plan complete.");
            getLog().info("Included methods in planned project: " + spec.mcpServerSpec().tools().size());
            spec.mcpServerSpec().tools().stream()
                    .sorted(Comparator.comparing(ToolDefinition::operationId))
                    .forEach(tool -> getLog().info(" [PLANNED] " + tool.httpMethod() + " " + tool.path()
                            + " -> " + tool.toolName() + " (" + tool.operationId() + ")"));
            getLog().info("Overwrite changed files (if generate-from-services is executed): " + overwriteChangedFiles);
            getLog().info("Merge-safe mode: " + mergeSafe);
            if (paths.generatorConfig() != null) {
                getLog().info("Generator config: " + displayPath(paths, paths.generatorConfig()));
            }
            getLog().info("Planned output directory: " + displayPath(paths, paths.outputDirectory()));
            logRegenerationSummary(result.report(), "Planned regeneration summary: ");
            getLog().info("No files were written. Run goal 'generate-from-services' to apply this plan.");
        } catch (MojoFailureException e) {
            throw e;
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected service-driven regeneration planning failure", e);
        }
    }

    private ServiceMethodScanner.ServiceScanReport analyze(
            ServiceMethodScanner scanner,
            ServiceScanInputResolver.ScanInput input
    ) {
        return switch (input.mode()) {
            case "compiled" -> scanner.analyzeCompiledClasses(input.path());
            case "source" -> scanner.analyzeSourceDirectory(input.path());
            default -> throw new IllegalArgumentException("Unexpected scan mode: " + input.mode());
        };
    }
}
