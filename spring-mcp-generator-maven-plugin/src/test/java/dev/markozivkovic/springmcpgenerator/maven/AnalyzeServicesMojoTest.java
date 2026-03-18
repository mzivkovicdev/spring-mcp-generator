package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnalyzeServicesMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void writesServiceAnalysisReportForSupportedServices() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list(String status) {
                        return "ok";
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");
        CapturingLog log = new CapturingLog();

        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, true, log);
        mojo.execute();

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"schemaVersion\": \"analysis-export-v1\""));
        assertTrue(content.contains("\"analysisType\": \"service\""));
        assertTrue(content.contains("\"sources\": ["));
        assertTrue(content.contains("\"status\": \"EXPOSED\""));
        assertTrue(content.contains("\"operationId\": \"OrdersService.list\""));
        assertTrue(content.contains("\"toolName\": \"orders_service_list\""));
        assertTrue(content.contains("\"governance\": {"));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[EXPOSED] demo.OrdersService#list")
                        && line.contains("tool=orders_service_list (OrdersService.list)")
                        && line.contains("transport=POST /services/orders_service_list")
                        && line.contains("params: status:string(required)")
                        && line.contains("return: string")));
    }

    @Test
    void failsWhenUnsupportedServicesFoundAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("AsyncService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                import java.util.concurrent.CompletionStage;

                @Service
                public class AsyncService {

                    @McpTool
                    public CompletionStage<String> fetch(String id) {
                        return null;
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");
        CapturingLog log = new CapturingLog();
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, true, log);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported patterns"));
        assertTrue(ex.getMessage().contains("Async/reactive"));

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
        assertTrue(content.contains("Async/reactive"));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.AsyncService#fetch")
                        && line.contains("candidate=async_service_fetch (AsyncService.fetch)")
                        && line.contains("Async/reactive")));
    }

    @Test
    void allowsUnsupportedServicesWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("MixedService.java"), """
                package demo;

                import org.springframework.context.ApplicationContext;
                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class MixedService {

                    @McpTool
                    public String ok(String status) {
                        return "ok";
                    }

                    @McpTool
                    public String bad(ApplicationContext context) {
                        return context.getApplicationName();
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");
        CapturingLog log = new CapturingLog();
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, false, log);
        mojo.execute();

        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"EXPOSED\""));
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[EXPOSED] demo.MixedService#ok")
                        && line.contains("return: string")));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.MixedService#bad")
                        && line.contains("Infrastructure parameter type")));
    }

    @Test
    void reportsNotExposedMethodsWhenNoMcpToolAnnotationPresent() throws Exception {
        Path sourceRoot = tempDir.resolve("src-no-exposed");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("PlainService.java"), """
                package demo;

                import org.springframework.stereotype.Service;

                @Service
                public class PlainService {

                    public String helper(String status) {
                        return status;
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis-no-exposed.json");
        CapturingLog log = new CapturingLog();
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, false, log);
        mojo.execute();

        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"NOT_EXPOSED\""));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[NOT_EXPOSED] demo.PlainService#helper")
                        && line.contains("not annotated with @McpTool")));
    }

    @Test
    void failsClearlyForUnsupportedServiceExportFormat() throws Exception {
        Path sourceRoot = tempDir.resolve("src-invalid-format");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list() {
                        return "ok";
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis-invalid-format.out");
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, true, null);
        setField(mojo, "serviceAnalysisExportFormat", "yaml");

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("Unsupported service analysis export format"));
    }

    @Test
    void supportsModuleAwareServiceAnalysisInputAndReportOutput() throws Exception {
        Path root = tempDir.resolve("reactor");
        Path sourceModule = root.resolve("service-module");
        Path reportModule = root.resolve("generated-module");
        Path sourceRoot = sourceModule.resolve("src/main/java");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);
        Files.createDirectories(reportModule);
        writeReactorPom(root, "service-module", "generated-module");

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list(String status) {
                        return status;
                    }
                }
                """);

        AnalyzeServicesMojo mojo = new AnalyzeServicesMojo();
        setField(mojo, "serviceScanPath", null);
        setField(mojo, "serviceScanMode", "source");
        setField(mojo, "writeServiceAnalysis", true);
        setField(mojo, "serviceAnalysisOutputFile", new java.io.File("target/reports/service-analysis.json"));
        setField(mojo, "serviceAnalysisExportFormat", "json");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "projectBuildOutputDirectory", root.resolve("target/classes").toFile());
        setField(mojo, "projectSourceDirectory", root.resolve("src/main/java").toFile());
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", "service-module");
        setField(mojo, "outputModule", "generated-module");
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());

        mojo.execute();

        Path report = reportModule.resolve("target/reports/service-analysis.json");
        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"analysisType\": \"service\""));
    }

    private AnalyzeServicesMojo configuredMojo(
            Path sourceRoot,
            Path reportPath,
            boolean failOnUnsupported,
            CapturingLog log
    ) throws Exception {
        AnalyzeServicesMojo mojo = new AnalyzeServicesMojo();

        setField(mojo, "serviceScanPath", sourceRoot.toFile());
        setField(mojo, "serviceScanMode", "source");
        setField(mojo, "writeServiceAnalysis", true);
        setField(mojo, "serviceAnalysisOutputFile", reportPath.toFile());
        setField(mojo, "failOnUnsupported", failOnUnsupported);
        setField(mojo, "projectBuildOutputDirectory", tempDir.resolve("classes").toFile());
        setField(mojo, "projectSourceDirectory", sourceRoot.toFile());

        // Keep defaults for unrelated OpenAPI generation parameters.
        setField(mojo, "outputDirectory", tempDir.resolve("generated").toFile());
        if (log != null) {
            mojo.setLog(log);
        }

        return mojo;
    }

    private static final class CapturingLog implements Log {
        private final List<String> infoLines = new ArrayList<>();
        private final List<String> warnLines = new ArrayList<>();

        @Override
        public boolean isDebugEnabled() {
            return false;
        }

        @Override
        public void debug(CharSequence content) {
        }

        @Override
        public void debug(CharSequence content, Throwable error) {
        }

        @Override
        public void debug(Throwable error) {
        }

        @Override
        public boolean isInfoEnabled() {
            return true;
        }

        @Override
        public void info(CharSequence content) {
            infoLines.add(String.valueOf(content));
        }

        @Override
        public void info(CharSequence content, Throwable error) {
            infoLines.add(String.valueOf(content));
        }

        @Override
        public void info(Throwable error) {
            infoLines.add(String.valueOf(error));
        }

        @Override
        public boolean isWarnEnabled() {
            return true;
        }

        @Override
        public void warn(CharSequence content) {
            warnLines.add(String.valueOf(content));
        }

        @Override
        public void warn(CharSequence content, Throwable error) {
            warnLines.add(String.valueOf(content));
        }

        @Override
        public void warn(Throwable error) {
            warnLines.add(String.valueOf(error));
        }

        @Override
        public boolean isErrorEnabled() {
            return true;
        }

        @Override
        public void error(CharSequence content) {
        }

        @Override
        public void error(CharSequence content, Throwable error) {
        }

        @Override
        public void error(Throwable error) {
        }
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new IllegalArgumentException("Field not found: " + fieldName + " on " + target.getClass().getName());
    }

    private void writeReactorPom(Path root, String... modules) throws Exception {
        Files.createDirectories(root);
        StringBuilder moduleXml = new StringBuilder();
        for (String module : modules) {
            moduleXml.append("        <module>").append(module).append("</module>").append(System.lineSeparator());
        }

        Files.writeString(root.resolve("pom.xml"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                    <modelVersion>4.0.0</modelVersion>
                    <groupId>dev.markozivkovic</groupId>
                    <artifactId>reactor</artifactId>
                    <version>1.0.0</version>
                    <packaging>pom</packaging>
                    <modules>
                """ + moduleXml + """
                    </modules>
                </project>
                """);
    }
}
