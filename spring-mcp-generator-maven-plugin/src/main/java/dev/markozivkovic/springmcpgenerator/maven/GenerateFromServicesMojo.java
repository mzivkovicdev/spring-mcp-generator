package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;
import dev.markozivkovic.springmcpgenerator.scannerservice.SpringServiceCanonicalModelReader;

/**
 * Generates a Spring Boot MCP server skeleton from Spring {@code @Service} input.
 */
@Mojo(name = "generate-from-services")
public class GenerateFromServicesMojo extends AbstractGeneratorMojo {

    private final ServiceScanInputResolver scanInputResolver = new ServiceScanInputResolver();

    @Parameter(property = "springMcp.serviceScanPath")
    private File serviceScanPath;

    @Parameter(property = "springMcp.serviceScanMode", defaultValue = "auto")
    private String serviceScanMode;

    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private File projectBuildOutputDirectory;

    @Parameter(defaultValue = "${project.basedir}/src/main/java", readonly = true)
    private File projectSourceDirectory;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            ServiceMethodScanner scanner = new ServiceMethodScanner();
            ServiceScanInputResolver.ScanInput input = scanInputResolver.resolve(
                    serviceScanPath,
                    serviceScanMode,
                    projectBuildOutputDirectory,
                    projectSourceDirectory
            );
            ServiceMethodScanner.ServiceScanReport report = analyze(scanner, input);

            long exposedCount = report.methods().stream().filter(ServiceMethodScanner.ServiceMethodAnalysis::exposed).count();
            long unsupportedCount = report.methods().stream()
                    .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                    .count();
            long notExposedCount = report.methods().stream()
                    .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED)
                    .count();
            int serviceCount = countServices(report);

            getLog().info("Service-driven generation analysis complete.");
            getLog().info("Input path: " + input.path());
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

            if (report.methods().isEmpty()) {
                throw new MojoFailureException("No eligible public methods discovered in @Service classes.");
            }
            if (unsupportedCount > 0 && failOnUnsupported) {
                String firstUnsupported = report.methods().stream()
                        .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                        .findFirst()
                        .map(method -> method.serviceClass() + "#"
                                + methodName(method.methodSignature()) + ": " + method.detail())
                        .orElse("Unknown unsupported service pattern.");
                throw new MojoFailureException("Service generation found unsupported patterns ("
                        + unsupportedCount + "). First issue: " + firstUnsupported
                        + ". Re-run with -DspringMcp.failOnUnsupported=false to generate only exposed supported methods.");
            }

            GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                    new SpringServiceCanonicalModelReader(scanner, input.mode(), false),
                    new SpringBootMcpProjectGenerator()
            );
            GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                    input.path(),
                    generatorConfig == null ? null : generatorConfig.toPath(),
                    outputDirectory.toPath(),
                    defaults()
            );
            GenerationExecutionResult result = engine.generateIncremental(request, overwriteChangedFiles, mergeSafe);
            GeneratorSpec spec = result.spec();

            getLog().info("Service-driven MCP generation complete.");
            getLog().info("Included methods in generated project: " + spec.mcpServerSpec().tools().size());
            spec.mcpServerSpec().tools().stream()
                    .sorted(Comparator.comparing(ToolDefinition::operationId))
                    .forEach(tool -> getLog().info(" [GENERATED] " + tool.httpMethod() + " " + tool.path()
                            + " -> " + tool.toolName() + " (" + tool.operationId() + ")"));
            getLog().info("Generated MCP server project for " + spec.mcpServerSpec().tools().size() + " tool(s)");
            getLog().info("Overwrite changed files: " + overwriteChangedFiles);
            getLog().info("Merge-safe mode: " + mergeSafe);
            getLog().info("Output directory: " + outputDirectory);
            logRegenerationSummary(result.report(), false);
        } catch (MojoFailureException e) {
            throw e;
        } catch (GeneratorValidationException | IllegalArgumentException e) {
            throw new MojoFailureException(e.getMessage(), e);
        } catch (Exception e) {
            throw new MojoExecutionException("Unexpected service-driven generation failure", e);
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
        return outputSchema.schemaType();
    }
}
