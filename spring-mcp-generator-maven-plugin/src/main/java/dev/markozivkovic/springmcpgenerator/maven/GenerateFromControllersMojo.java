package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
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

            long supportedCount = report.operations().stream().filter(SpringControllerScanner.ControllerMethodAnalysis::supported).count();
            long unsupportedCount = report.operations().size() - supportedCount;
            int controllerCount = countControllers(report);

            getLog().info("Controller-driven generation analysis complete.");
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

            if (report.operations().isEmpty()) {
                throw new MojoFailureException("No request-mapped methods discovered in @RestController classes.");
            }
            if (unsupportedCount > 0 && failOnUnsupported) {
                String firstUnsupported = report.operations().stream()
                        .filter(operation -> !operation.supported())
                        .findFirst()
                        .map(operation -> operation.controllerClass() + "#"
                                + methodName(operation.methodSignature()) + ": " + operation.detail())
                        .orElse("Unknown unsupported controller pattern.");
                throw new MojoFailureException("Controller generation found unsupported patterns ("
                        + unsupportedCount + "). First issue: " + firstUnsupported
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

    private int countControllers(SpringControllerScanner.ControllerScanReport report) {
        Set<String> controllers = new LinkedHashSet<>();
        for (SpringControllerScanner.ControllerMethodAnalysis operation : report.operations()) {
            controllers.add(operation.controllerClass());
        }
        return controllers.size();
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
}
