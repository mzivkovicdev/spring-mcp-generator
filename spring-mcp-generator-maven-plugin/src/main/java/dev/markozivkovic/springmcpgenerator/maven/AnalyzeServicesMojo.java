package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Scans Spring service-layer classes and reports canonical mapping analysis.
 */
@Mojo(name = "analyze-services")
public class AnalyzeServicesMojo extends AbstractGeneratorMojo {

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
     * Whether to persist analysis report output.
     */
    @Parameter(property = "springMcp.writeServiceAnalysis", defaultValue = "true")
    private boolean writeServiceAnalysis;

    /**
     * Output file for deterministic service analysis report.
     */
    @Parameter(property = "springMcp.serviceAnalysisOutputFile", defaultValue = "${project.build.directory}/service-analysis.json")
    private File serviceAnalysisOutputFile;

    /**
     * Export format for service analysis report.
     */
    @Parameter(property = "springMcp.serviceAnalysisExportFormat", defaultValue = "json")
    private String serviceAnalysisExportFormat;

    /**
     * Whether unsupported service patterns fail the goal.
     */
    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    /**
     * Executes service analysis, optional report export, and strict unsupported checks.
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ResolvedExecutionPaths paths = resolveExecutionPaths();
            logModuleContext(paths);
            requireExplicitInputModuleForAggregatorScan(paths, serviceScanPath, serviceScanMode, "analyze-services");

            Path resolvedServiceScanPath = resolvePathInInputModule(serviceScanPath, paths);
            Path resolvedClassesDirectory = paths.inputModuleDirectory().resolve("target/classes").normalize();
            Path resolvedSourceDirectory = paths.inputModuleDirectory().resolve("src/main/java").normalize();
            Path resolvedAnalysisOutputPath = resolvePathInOutputContext(serviceAnalysisOutputFile, paths);

            ServiceMethodScanner scanner = new ServiceMethodScanner();
            ServiceScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    resolvedServiceScanPath == null ? null : resolvedServiceScanPath.toFile(),
                    serviceScanMode,
                    resolvedClassesDirectory.toFile(),
                    resolvedSourceDirectory.toFile()
            );
            ServiceMethodScanner.ServiceScanReport report = analyze(scanner, input);
            AnalysisExportFormat exportFormat = AnalysisExportFormat.parse(
                    serviceAnalysisExportFormat,
                    "service analysis"
            );
            ServiceAnalysisLogSupport.Summary summary = ServiceAnalysisLogSupport.summarize(report);

            getLog().info("Service analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Services discovered: " + summary.serviceCount());
            getLog().info("Mapped methods: " + summary.methodsCount());
            getLog().info("Exposed methods: " + summary.exposedCount());
            getLog().info("Not exposed methods: " + summary.notExposedCount());
            getLog().info("Unsupported methods: " + summary.unsupportedCount());
            ServiceAnalysisLogSupport.logMethods(getLog(), report);

            if (writeServiceAnalysis) {
                writeReport(report, input, summary.serviceCount(), exportFormat, resolvedAnalysisOutputPath, paths);
            }

            if (summary.unsupportedCount() > 0 && failOnUnsupported) {
                String firstUnsupported = report.methods().stream()
                        .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                        .findFirst()
                        .map(method -> method.serviceClass() + "#"
                                + ServiceAnalysisLogSupport.methodName(method.methodSignature()) + ": " + method.detail())
                        .orElse("Unknown unsupported service pattern.");
                throw new MojoFailureException("Service analysis found unsupported patterns ("
                        + summary.unsupportedCount() + "). First issue: " + firstUnsupported
                        + ". Re-run with -DspringMcp.failOnUnsupported=false to continue.");
            }

            if (report.methods().isEmpty()) {
                throw new MojoFailureException("No eligible public methods discovered in @Service classes.");
            }
        } catch (MojoFailureException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected service analysis failure", e);
        }
    }

    private void writeReport(
            ServiceMethodScanner.ServiceScanReport report,
            ServiceScanInputResolver.ScanInput input,
            int serviceCount,
            AnalysisExportFormat exportFormat,
            Path outputPath,
            ResolvedExecutionPaths paths
    ) throws MojoExecutionException {
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }

            String json = switch (exportFormat) {
                case JSON -> ServiceAnalysisReportWriter.toJson(
                        report,
                        input.path().toAbsolutePath().toString(),
                        input.mode(),
                        serviceCount
                );
            };
            Files.writeString(outputPath, json);
            getLog().info("Service analysis report written to: " + displayPath(paths, outputPath)
                    + " (format: " + exportFormat.value() + ")");
        } catch (Exception e) {
            throw new MojoExecutionException("Failed writing service analysis report to " + outputPath, e);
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
