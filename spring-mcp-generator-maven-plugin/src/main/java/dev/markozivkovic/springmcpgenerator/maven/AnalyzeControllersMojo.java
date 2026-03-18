package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

/**
 * Scans Spring MVC controllers and reports canonical mapping analysis.
 */
@Mojo(name = "analyze-controllers")
public class AnalyzeControllersMojo extends AbstractGeneratorMojo {

    private final ControllerScanInputResolver scanInputResolver = new ControllerScanInputResolver();

    @Parameter(property = "springMcp.controllerScanPath")
    private File controllerScanPath;

    @Parameter(property = "springMcp.controllerScanMode", defaultValue = "auto")
    private String controllerScanMode;

    @Parameter(property = "springMcp.writeControllerAnalysis", defaultValue = "true")
    private boolean writeControllerAnalysis;

    @Parameter(property = "springMcp.controllerAnalysisOutputFile", defaultValue = "${project.build.directory}/controller-analysis.json")
    private File controllerAnalysisOutputFile;

    @Parameter(property = "springMcp.controllerAnalysisExportFormat", defaultValue = "json")
    private String controllerAnalysisExportFormat;

    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private File projectBuildOutputDirectory;

    @Parameter(defaultValue = "${project.basedir}/src/main/java", readonly = true)
    private File projectSourceDirectory;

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

            long supportedCount = report.operations().stream().filter(SpringControllerScanner.ControllerMethodAnalysis::supported).count();
            long unsupportedCount = report.operations().size() - supportedCount;
            int controllerCount = countControllers(report);

            getLog().info("Controller analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Controllers discovered: " + controllerCount);
            getLog().info("Mapped operations: " + report.operations().size());
            getLog().info("Supported operations: " + supportedCount);
            getLog().info("Unsupported operations: " + unsupportedCount);

            report.operations().stream()
                    .sorted((left, right) -> {
                        int byController = left.controllerClass().compareTo(right.controllerClass());
                        if (byController != 0) {
                            return byController;
                        }
                        return left.methodSignature().compareTo(right.methodSignature());
                    })
                    .forEach(operation -> {
                        String methodName = methodName(operation.methodSignature());
                        if (operation.supported()) {
                            String parameterSummary = formatNonBodyParameters(operation.inputFields());
                            String requestBodySummary = formatRequestBody(operation.inputFields());
                            String responseSummary = formatResponse(operation.outputSchema());
                            getLog().info(" [SUPPORTED] " + operation.controllerClass() + "#" + methodName
                                    + " | " + operation.httpMethod() + " " + operation.path()
                                    + " | tool=" + operation.toolName() + " (" + operation.operationId() + ")"
                                    + " | params: " + parameterSummary
                                    + " | requestBody: " + requestBodySummary
                                    + " | response: " + responseSummary);
                        } else {
                            String endpoint = operation.httpMethod() == null || operation.path() == null
                                    ? "endpoint=unknown"
                                    : "endpoint=" + operation.httpMethod() + " " + operation.path();
                            getLog().warn(" [UNSUPPORTED] " + operation.controllerClass() + "#" + methodName
                                    + " | " + endpoint + " | reason: " + operation.detail());
                        }
                    });

            if (writeControllerAnalysis) {
                writeReport(report, input, controllerCount, exportFormat, resolvedAnalysisOutputPath, paths);
            }

            if (unsupportedCount > 0 && failOnUnsupported) {
                throw new MojoFailureException("Controller analysis found unsupported patterns ("
                        + unsupportedCount + "). Re-run with -DspringMcp.failOnUnsupported=false to continue.");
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
     * Counts distinct controller classes represented in the analysis report.
     *
     * @param report controller analysis report
     * @return number of unique controller class names
     */
    private int countControllers(SpringControllerScanner.ControllerScanReport report) {
        Set<String> controllers = new LinkedHashSet<>();
        for (SpringControllerScanner.ControllerMethodAnalysis operation : report.operations()) {
            controllers.add(operation.controllerClass());
        }
        return controllers.size();
    }

    /**
     * Extracts method name from method signature text.
     *
     * @param signature method signature, for example {@code demo.OrdersController.list(java.lang.String)}
     * @return extracted method name, or original signature when parsing fails
     */
    private String methodName(String signature) {
        int nameEnd = signature.indexOf('(');
        if (nameEnd < 0) {
            return signature;
        }
        int methodStart = signature.lastIndexOf('.', nameEnd);
        if (methodStart < 0) {
            return signature;
        }
        return signature.substring(methodStart + 1, nameEnd);
    }

    /**
     * Formats canonical input fields into a readable one-line parameter summary.
     *
     * @param inputFields canonical input fields mapped from controller method parameters
     * @return comma-separated parameter summary or {@code none} when there are no parameters
     */
    private String formatNonBodyParameters(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .filter(field -> !"requestBody".equals(field.source()))
                .sorted(Comparator
                        .comparing((SchemaField field) -> sourceSortOrder(field.source()))
                        .thenComparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.collectingAndThen(Collectors.joining(", "),
                        value -> value.isBlank() ? "none" : value));
    }

    /**
     * Formats request body fields from canonical input fields into a one-line summary.
     *
     * @param inputFields canonical input fields mapped from controller method parameters
     * @return comma-separated request body field summary or {@code none} when no request body is present
     */
    private String formatRequestBody(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .filter(field -> "requestBody".equals(field.source()))
                .sorted(Comparator.comparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.collectingAndThen(Collectors.joining(", "),
                        value -> value.isBlank() ? "none" : value));
    }

    private String formatResponse(OutputSchema outputSchema) {
        if (outputSchema == null) {
            return "unknown";
        }
        if ("none".equals(outputSchema.schemaType())) {
            return "void";
        }
        if (outputSchema.fields().isEmpty()) {
            return outputSchema.schemaType();
        }
        String summary = outputSchema.fields().stream()
                .map(field -> field.name() + ":" + field.type())
                .limit(3)
                .collect(Collectors.joining(", "));
        if (outputSchema.fields().size() > 3) {
            summary = summary + ", ...";
        }
        return outputSchema.schemaType() + " {" + summary + "}";
    }

    private int sourceSortOrder(String source) {
        return switch (source) {
            case "path" -> 0;
            case "query" -> 1;
            case "header" -> 2;
            default -> 9;
        };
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
