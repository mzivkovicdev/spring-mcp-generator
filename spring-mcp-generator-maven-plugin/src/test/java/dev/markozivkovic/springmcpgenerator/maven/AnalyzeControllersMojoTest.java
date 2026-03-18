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

class AnalyzeControllersMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void writesControllerAnalysisReportForSupportedControllers() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RequestHeader;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class OrdersController {

                    @GetMapping(\"/orders\")
                    public String list(
                            @RequestParam(name = \"q\", required = false) String q,
                            @RequestHeader(name = \"X-Trace-Id\", required = false) String traceId
                    ) {
                        return \"ok\";
                    }
                }
                """);

        Path report = tempDir.resolve("controller-analysis.json");
        CapturingLog log = new CapturingLog();

        AnalyzeControllersMojo mojo = configuredMojo(sourceRoot, report, true, log);
        mojo.execute();

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"schemaVersion\": \"analysis-export-v1\""));
        assertTrue(content.contains("\"analysisType\": \"controller\""));
        assertTrue(content.contains("\"sources\": ["));
        assertTrue(content.contains("\"status\": \"SUPPORTED\""));
        assertTrue(content.contains("\"path\": \"/orders\""));
        assertTrue(content.contains("\"toolName\": \"orders_controller_list\""));
        assertTrue(content.contains("\"governance\": {"));
        assertTrue(content.contains("\"name\": \"query.q\""));
        assertTrue(content.contains("\"name\": \"header.x_trace_id\""));
        assertTrue(content.contains("\"type\": \"string\""));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[SUPPORTED] demo.OrdersController#list")
                        && line.contains("GET /orders")
                        && line.contains("tool=orders_controller_list (OrdersController.list)")
                        && line.contains("params: query.q:string(optional), header.x_trace_id:string(optional)")
                        && line.contains("requestBody: none")));
    }

    @Test
    void logsRequestBodySummaryForSupportedControllerMethods() throws Exception {
        Path sourceRoot = tempDir.resolve("src-body");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("CreateController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestBody;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class CreateController {

                    @PostMapping(\"/orders/{orderId}\")
                    public String create(@PathVariable(\"orderId\") String orderId, @RequestBody CreateRequest request) {
                        return \"ok\";
                    }
                }

                class CreateRequest {
                    String customerId;
                }
                """);

        Path report = tempDir.resolve("controller-analysis-body.json");
        CapturingLog log = new CapturingLog();

        AnalyzeControllersMojo mojo = configuredMojo(sourceRoot, report, true, log);
        mojo.execute();

        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[SUPPORTED] demo.CreateController#create")
                        && line.contains("POST /orders/{orderId}")
                        && line.contains("params: path.orderId:string(required)")
                        && line.contains("requestBody: customerId:string(required)")));
    }

    @Test
    void failsWhenUnsupportedControllersFoundAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("UploadController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestPart;
                import org.springframework.web.bind.annotation.RestController;
                import org.springframework.web.multipart.MultipartFile;

                @RestController
                public class UploadController {

                    @PostMapping(\"/upload\")
                    public String upload(@RequestPart(\"file\") MultipartFile file) {
                        return \"ok\";
                    }
                }
                """);

        Path report = tempDir.resolve("controller-analysis.json");
        AnalyzeControllersMojo mojo = configuredMojo(sourceRoot, report, true, null);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported patterns"));

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
        assertTrue(content.contains("@RequestPart"));
    }

    @Test
    void allowsUnsupportedControllersWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("MixedController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestPart;
                import org.springframework.web.bind.annotation.RestController;
                import org.springframework.web.multipart.MultipartFile;

                @RestController
                public class MixedController {

                    @GetMapping(\"/ok\")
                    public String ok() {
                        return \"ok\";
                    }

                    @PostMapping(\"/bad\")
                    public String bad(@RequestPart(\"file\") MultipartFile file) {
                        return \"bad\";
                    }
                }
                """);

        Path report = tempDir.resolve("controller-analysis.json");
        AnalyzeControllersMojo mojo = configuredMojo(sourceRoot, report, false, null);
        mojo.execute();

        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"SUPPORTED\""));
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
    }

    @Test
    void failsClearlyForUnsupportedControllerExportFormat() throws Exception {
        Path sourceRoot = tempDir.resolve("src-invalid-format");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class OrdersController {

                    @GetMapping("/orders")
                    public String list() {
                        return "ok";
                    }
                }
                """);

        Path report = tempDir.resolve("controller-analysis-invalid-format.out");
        AnalyzeControllersMojo mojo = configuredMojo(sourceRoot, report, true, null);
        setField(mojo, "controllerAnalysisExportFormat", "yaml");

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("Unsupported controller analysis export format"));
    }

    @Test
    void supportsModuleAwareControllerAnalysisInputAndReportOutput() throws Exception {
        Path root = tempDir.resolve("reactor");
        Path sourceModule = root.resolve("api-module");
        Path reportModule = root.resolve("generated-module");
        Path sourceRoot = sourceModule.resolve("src/main/java");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);
        Files.createDirectories(reportModule);
        writeReactorPom(root, "api-module", "generated-module");

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class OrdersController {

                    @GetMapping("/orders")
                    public String list() {
                        return "ok";
                    }
                }
                """);

        AnalyzeControllersMojo mojo = new AnalyzeControllersMojo();
        setField(mojo, "controllerScanPath", null);
        setField(mojo, "controllerScanMode", "source");
        setField(mojo, "writeControllerAnalysis", true);
        setField(mojo, "controllerAnalysisOutputFile", new java.io.File("target/reports/controller-analysis.json"));
        setField(mojo, "controllerAnalysisExportFormat", "json");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "projectBuildOutputDirectory", root.resolve("target/classes").toFile());
        setField(mojo, "projectSourceDirectory", root.resolve("src/main/java").toFile());
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", "api-module");
        setField(mojo, "outputModule", "generated-module");
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());

        mojo.execute();

        Path report = reportModule.resolve("target/reports/controller-analysis.json");
        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"analysisType\": \"controller\""));
    }

    private AnalyzeControllersMojo configuredMojo(
            Path sourceRoot,
            Path reportPath,
            boolean failOnUnsupported,
            CapturingLog log
    ) throws Exception {
        AnalyzeControllersMojo mojo = new AnalyzeControllersMojo();

        setField(mojo, "controllerScanPath", sourceRoot.toFile());
        setField(mojo, "controllerScanMode", "source");
        setField(mojo, "writeControllerAnalysis", true);
        setField(mojo, "controllerAnalysisOutputFile", reportPath.toFile());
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
        }

        @Override
        public void warn(CharSequence content, Throwable error) {
        }

        @Override
        public void warn(Throwable error) {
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
