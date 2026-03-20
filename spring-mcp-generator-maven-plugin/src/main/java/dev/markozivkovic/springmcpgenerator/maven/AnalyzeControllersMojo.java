package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

/**
 * Scans Spring MVC controllers and reports canonical mapping analysis.
 */
@Mojo(name = "analyze-controllers")
public class AnalyzeControllersMojo extends AbstractGeneratorMojo {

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
     * Whether to persist analysis report output.
     */
    @Parameter(property = "springMcp.writeControllerAnalysis", defaultValue = "true")
    private boolean writeControllerAnalysis;

    /**
     * Output file for deterministic controller analysis report.
     */
    @Parameter(property = "springMcp.controllerAnalysisOutputFile", defaultValue = "${project.build.directory}/controller-analysis.json")
    private File controllerAnalysisOutputFile;

    /**
     * Export format for controller analysis report.
     */
    @Parameter(property = "springMcp.controllerAnalysisExportFormat", defaultValue = "json")
    private String controllerAnalysisExportFormat;

    /**
     * Whether unsupported controller patterns fail the goal.
     */
    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    /**
     * Executes Spring MVC controller analysis, writes optional JSON report, and enforces fail-on-unsupported policy.
     *
     * @throws MojoExecutionException if an unexpected analysis error occurs
     * @throws MojoFailureException if analysis finds invalid/unsupported input under strict mode
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);
            requireExplicitInputModuleForAggregatorScan(paths, controllerScanPath, controllerScanMode, "analyze-controllers");

            Path resolvedControllerScanPath = resolvePathInInputModule(controllerScanPath, paths);
            Path resolvedClassesDirectory = paths.inputModuleDirectory().resolve("target/classes").normalize();
            Path resolvedSourceDirectory = paths.inputModuleDirectory().resolve("src/main/java").normalize();
            Path resolvedAnalysisOutputPath = resolvePathInOutputContext(controllerAnalysisOutputFile, paths);

            SpringControllerScanner scanner = new SpringControllerScanner();
            ControllerScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    resolvedControllerScanPath == null ? null : resolvedControllerScanPath.toFile(),
                    controllerScanMode,
                    resolvedClassesDirectory.toFile(),
                    resolvedSourceDirectory.toFile()
            );
            SpringControllerScanner.ControllerScanReport report = analyze(scanner, input);
            AnalysisExportFormat exportFormat = AnalysisExportFormat.parse(
                    controllerAnalysisExportFormat,
                    "controller analysis"
            );
            ControllerAnalysisLogSupport.Summary summary = ControllerAnalysisLogSupport.summarize(report);

            getLog().info("Controller analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Controllers discovered: " + summary.controllerCount());
            getLog().info("Mapped operations: " + summary.operationsCount());
            getLog().info("Supported operations: " + summary.supportedCount());
            getLog().info("Unsupported operations: " + summary.unsupportedCount());
            ControllerAnalysisLogSupport.logOperations(getLog(), report);

            if (writeControllerAnalysis) {
                writeReport(report, input, summary.controllerCount(), exportFormat, resolvedAnalysisOutputPath, paths);
            }

            if (summary.unsupportedCount() > 0 && failOnUnsupported) {
                throw new MojoFailureException("Controller analysis found unsupported patterns ("
                        + summary.unsupportedCount() + "). Re-run with -DspringMcp.failOnUnsupported=false to continue.");
            }

            if (report.operations().isEmpty()) {
                throw new MojoFailureException("No request-mapped methods discovered in @RestController classes.");
            }
        } catch (MojoFailureException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected controller analysis failure", e);
        }
    }

    /**
     * Writes deterministic controller analysis report JSON to the configured output file path.
     *
     * @param report analyzed controller operations
     * @param input selected scan input (path + mode)
     * @param controllerCount number of discovered controller classes
     * @throws MojoExecutionException if writing the report fails
     */
    private void writeReport(
            SpringControllerScanner.ControllerScanReport report,
            ControllerScanInputResolver.ScanInput input,
            int controllerCount,
            AnalysisExportFormat exportFormat,
            Path outputPath,
            ResolvedExecutionPaths paths
    ) throws MojoExecutionException {
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }

            String json = switch (exportFormat) {
                case JSON -> ControllerAnalysisReportWriter.toJson(
                        report,
                        input.path().toAbsolutePath().toString(),
                        input.mode(),
                        controllerCount
                );
            };
            Files.writeString(outputPath, json);
            getLog().info("Controller analysis report written to: " + displayPath(paths, outputPath)
                    + " (format: " + exportFormat.value() + ")");
        } catch (Exception e) {
            throw new MojoExecutionException("Failed writing controller analysis report to " + outputPath, e);
        }
    }

    /**
     * Runs controller analysis using the resolved scan mode.
     *
     * @param scanner Spring MVC controller scanner
     * @param input resolved scan input
     * @return controller analysis report with supported and unsupported operations
     */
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
