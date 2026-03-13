package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Scans Spring MVC controllers and reports canonical mapping analysis.
 */
@Mojo(name = "analyze-controllers")
public class AnalyzeControllersMojo extends AbstractGeneratorMojo {

    @Parameter(property = "springMcp.controllerScanPath")
    private File controllerScanPath;

    @Parameter(property = "springMcp.controllerScanMode", defaultValue = "auto")
    private String controllerScanMode;

    @Parameter(property = "springMcp.writeControllerAnalysis", defaultValue = "true")
    private boolean writeControllerAnalysis;

    @Parameter(property = "springMcp.controllerAnalysisOutputFile", defaultValue = "${project.build.directory}/controller-analysis.json")
    private File controllerAnalysisOutputFile;

    @Parameter(property = "springMcp.failOnUnsupported", defaultValue = "true")
    private boolean failOnUnsupported;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private File projectBuildOutputDirectory;

    @Parameter(defaultValue = "${project.basedir}/src/main/java", readonly = true)
    private File projectSourceDirectory;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            SpringControllerScanner scanner = new SpringControllerScanner();
            ScanInput input = resolveInput();
            SpringControllerScanner.ControllerScanReport report = analyze(scanner, input);

            long supportedCount = report.operations().stream().filter(SpringControllerScanner.ControllerMethodAnalysis::supported).count();
            long unsupportedCount = report.operations().size() - supportedCount;
            int controllerCount = countControllers(report);

            getLog().info("Controller analysis complete.");
            getLog().info("Input path: " + input.path());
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
                        if (operation.supported()) {
                            getLog().info(" [SUPPORTED] " + operation.httpMethod() + " " + operation.path()
                                    + " -> " + operation.toolName() + " (" + operation.operationId() + ")");
                        } else {
                            getLog().warn(" [UNSUPPORTED] " + operation.controllerClass() + "#"
                                    + methodName(operation.methodSignature()) + " -> " + operation.detail());
                        }
                    });

            if (writeControllerAnalysis) {
                writeReport(report, input, controllerCount);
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

    private SpringControllerScanner.ControllerScanReport analyze(SpringControllerScanner scanner, ScanInput input) {
        return switch (input.mode()) {
            case "compiled" -> scanner.analyzeCompiledClasses(input.path());
            case "source" -> scanner.analyzeSourceDirectory(input.path());
            default -> throw new IllegalArgumentException("Unexpected scan mode: " + input.mode());
        };
    }

    private void writeReport(
            SpringControllerScanner.ControllerScanReport report,
            ScanInput input,
            int controllerCount
    ) throws MojoExecutionException {
        Path outputPath = controllerAnalysisOutputFile.toPath();
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }

            String json = ControllerAnalysisReportWriter.toJson(
                    report,
                    input.path().toAbsolutePath().toString(),
                    input.mode(),
                    controllerCount
            );
            Files.writeString(outputPath, json);
            getLog().info("Controller analysis report written to: " + outputPath.toAbsolutePath());
        } catch (Exception e) {
            throw new MojoExecutionException("Failed writing controller analysis report to " + outputPath, e);
        }
    }

    private ScanInput resolveInput() throws MojoFailureException {
        String mode = normalizeMode(controllerScanMode);

        if (controllerScanPath != null) {
            Path path = controllerScanPath.toPath();
            if (!Files.exists(path)) {
                throw new MojoFailureException("controllerScanPath does not exist: " + path);
            }

            if ("auto".equals(mode)) {
                return autoDetect(path);
            }
            return new ScanInput(mode, path);
        }

        if ("source".equals(mode)) {
            return new ScanInput("source", projectSourceDirectory.toPath());
        }
        if ("compiled".equals(mode)) {
            return new ScanInput("compiled", projectBuildOutputDirectory.toPath());
        }

        Path buildPath = projectBuildOutputDirectory.toPath();
        if (Files.exists(buildPath) && containsFiles(buildPath, ".class")) {
            return new ScanInput("compiled", buildPath);
        }

        Path sourcePath = projectSourceDirectory.toPath();
        if (Files.exists(sourcePath) && containsFiles(sourcePath, ".java")) {
            return new ScanInput("source", sourcePath);
        }

        throw new MojoFailureException("Auto scan mode could not detect usable input. "
                + "Expected .class files under " + buildPath + " or .java files under " + sourcePath + ".");
    }

    private ScanInput autoDetect(Path path) throws MojoFailureException {
        if (!Files.isDirectory(path)) {
            throw new MojoFailureException("controllerScanPath must be a directory: " + path);
        }
        if (containsFiles(path, ".class")) {
            return new ScanInput("compiled", path);
        }
        if (containsFiles(path, ".java")) {
            return new ScanInput("source", path);
        }
        throw new MojoFailureException("controllerScanPath does not contain .class or .java files: " + path);
    }

    private String normalizeMode(String rawMode) throws MojoFailureException {
        String mode = rawMode == null ? "auto" : rawMode.trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("compiled") && !mode.equals("source")) {
            throw new MojoFailureException("Unsupported controllerScanMode '" + rawMode
                    + "'. Supported values: auto, compiled, source.");
        }
        return mode;
    }

    private boolean containsFiles(Path root, String suffix) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .anyMatch(path -> path.getFileName().toString().endsWith(suffix));
        } catch (Exception e) {
            return false;
        }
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

    private record ScanInput(String mode, Path path) {
    }
}
