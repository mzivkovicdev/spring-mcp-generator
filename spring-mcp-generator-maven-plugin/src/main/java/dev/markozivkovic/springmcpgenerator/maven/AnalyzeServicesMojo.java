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

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Scans Spring service-layer classes and reports canonical mapping analysis.
 */
@Mojo(name = "analyze-services")
public class AnalyzeServicesMojo extends AbstractGeneratorMojo {

    private final ServiceScanInputResolver scanInputResolver = new ServiceScanInputResolver();

    @Parameter(property = "springMcp.serviceScanPath")
    private File serviceScanPath;

    @Parameter(property = "springMcp.serviceScanMode", defaultValue = "auto")
    private String serviceScanMode;

    @Parameter(property = "springMcp.writeServiceAnalysis", defaultValue = "true")
    private boolean writeServiceAnalysis;

    @Parameter(property = "springMcp.serviceAnalysisOutputFile", defaultValue = "${project.build.directory}/service-analysis.json")
    private File serviceAnalysisOutputFile;

    @Parameter(property = "springMcp.serviceAnalysisExportFormat", defaultValue = "json")
    private String serviceAnalysisExportFormat;

    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private File projectBuildOutputDirectory;

    @Parameter(defaultValue = "${project.basedir}/src/main/java", readonly = true)
    private File projectSourceDirectory;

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

            long exposedCount = report.methods().stream().filter(ServiceMethodScanner.ServiceMethodAnalysis::exposed).count();
            long unsupportedCount = report.methods().stream()
                    .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                    .count();
            long notExposedCount = report.methods().stream()
                    .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED)
                    .count();
            int serviceCount = countServices(report);

            getLog().info("Service analysis complete.");
            getLog().info("Analyzed module: " + displayPath(paths, paths.inputModuleDirectory()));
            getLog().info("Input path: " + displayPath(paths, input.path()));
            getLog().info("Scan mode: " + input.mode());
            getLog().info("Services discovered: " + serviceCount);
            getLog().info("Mapped methods: " + report.methods().size());
            getLog().info("Exposed methods: " + exposedCount);
            getLog().info("Not exposed methods: " + notExposedCount);
            getLog().info("Unsupported methods: " + unsupportedCount);

            report.methods().stream()
                    .sorted((left, right) -> {
                        int byService = left.serviceClass().compareTo(right.serviceClass());
                        if (byService != 0) {
                            return byService;
                        }
                        return left.methodSignature().compareTo(right.methodSignature());
                    })
                    .forEach(method -> {
                        String methodName = methodName(method.methodSignature());
                        if (method.status() == ServiceMethodScanner.MethodStatus.EXPOSED) {
                            String parameterSummary = formatParameters(method.inputFields());
                            String returnSummary = formatReturnType(method.outputSchema());
                            getLog().info(" [EXPOSED] " + method.serviceClass() + "#" + methodName
                                    + " | tool=" + method.toolName() + " (" + method.operationId() + ")"
                                    + " | transport=" + method.httpMethod() + " " + method.path()
                                    + " | params: " + parameterSummary
                                    + " | return: " + returnSummary);
                        } else if (method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED) {
                            String candidate = method.operationId() == null || method.toolName() == null
                                    ? "candidate=unresolved"
                                    : "candidate=" + method.toolName() + " (" + method.operationId() + ")";
                            getLog().info(" [NOT_EXPOSED] " + method.serviceClass() + "#" + methodName
                                    + " | " + candidate + " | reason: " + method.detail());
                        } else {
                            String candidate = method.operationId() == null || method.toolName() == null
                                    ? "candidate=unresolved"
                                    : "candidate=" + method.toolName() + " (" + method.operationId() + ")";
                            getLog().warn(" [UNSUPPORTED] " + method.serviceClass() + "#" + methodName
                                    + " | " + candidate + " | reason: " + method.detail());
                        }
                    });

            if (writeServiceAnalysis) {
                writeReport(report, input, serviceCount, exportFormat, resolvedAnalysisOutputPath, paths);
            }

            if (unsupportedCount > 0 && failOnUnsupported) {
                String firstUnsupported = report.methods().stream()
                        .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                        .findFirst()
                        .map(method -> method.serviceClass() + "#" + methodName(method.methodSignature()) + ": " + method.detail())
                        .orElse("Unknown unsupported service pattern.");
                throw new MojoFailureException("Service analysis found unsupported patterns ("
                        + unsupportedCount + "). First issue: " + firstUnsupported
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

    private int countServices(ServiceMethodScanner.ServiceScanReport report) {
        Set<String> services = new LinkedHashSet<>();
        for (ServiceMethodScanner.ServiceMethodAnalysis method : report.methods()) {
            services.add(method.serviceClass());
        }
        return services.size();
    }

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

    private String formatParameters(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .sorted(Comparator.comparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.joining(", "));
    }

    private String formatReturnType(OutputSchema outputSchema) {
        if (outputSchema == null) {
            return "unknown";
        }
        if ("none".equals(outputSchema.schemaType())) {
            return "void";
        }
        String base = outputSchema.schemaType();
        if (outputSchema.fields().isEmpty()) {
            return base;
        }
        String summary = outputSchema.fields().stream()
                .map(field -> field.name() + ":" + field.type())
                .limit(3)
                .collect(Collectors.joining(", "));
        if (outputSchema.fields().size() > 3) {
            summary = summary + ", ...";
        }
        return base + " {" + summary + "}";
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
