package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GenerateFromControllersMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesProjectFromSourceControllers() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.RequestBody;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersController {

                    @GetMapping("/{id}")
                    public String list(@PathVariable("id") String id, @RequestParam(name = "status", required = false) String status) {
                        return "ok";
                    }

                    @PostMapping
                    public CreatedOrder create(@RequestBody CreateOrder payload) {
                        return new CreatedOrder();
                    }
                }

                class CreateOrder {
                    String customerId;
                }

                class CreatedOrder {
                    String id;
                }
                """);

        Path output = tempDir.resolve("generated");
        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, output, true, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve("src/main/resources/application.yml")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersControllerCreateToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersControllerListToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[SUPPORTED] demo.OrdersController#create")
                        && line.contains("POST /orders")
                        && line.contains("tool=orders_controller_create (OrdersController.create)")
                        && line.contains("requestBody: customerId:string(required)")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[SUPPORTED] demo.OrdersController#list")
                        && line.contains("GET /orders/{id}")
                        && line.contains("params: path.id:string(required), query.status:string(optional)")
                        && line.contains("requestBody: none")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /orders -> orders_controller_create (OrdersController.create)")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] GET /orders/{id} -> orders_controller_list (OrdersController.list)")));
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

                    @PostMapping("/upload")
                    public String upload(@RequestPart("file") MultipartFile file) {
                        return "ok";
                    }
                }
                """);

        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, tempDir.resolve("generated"), true, log);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported patterns"));
        assertTrue(ex.getMessage().contains("@RequestPart"));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.UploadController#upload")
                        && line.contains("endpoint=POST /upload")
                        && line.contains("@RequestPart")));
    }

    @Test
    void generatesUsingSupportedControllersWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src-mixed");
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

                    @GetMapping("/ok")
                    public String ok() {
                        return "ok";
                    }

                    @PostMapping("/upload")
                    public String upload(@RequestPart("file") MultipartFile file) {
                        return "bad";
                    }
                }
                """);

        Path output = tempDir.resolve("generated-mixed");
        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, output, false, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/MixedControllerOkToolHandler.java")));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.MixedController#upload")
                        && line.contains("@RequestPart")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] GET /ok -> mixed_controller_ok (MixedController.ok)")));
    }

    private GenerateFromControllersMojo configuredMojo(
            Path sourceRoot,
            Path outputDirectory,
            boolean failOnUnsupported,
            CapturingLog log
    ) throws Exception {
        GenerateFromControllersMojo mojo = new GenerateFromControllersMojo();

        setField(mojo, "controllerScanPath", sourceRoot.toFile());
        setField(mojo, "controllerScanMode", "source");
        setField(mojo, "failOnUnsupported", failOnUnsupported);
        setField(mojo, "projectBuildOutputDirectory", tempDir.resolve("classes").toFile());
        setField(mojo, "projectSourceDirectory", sourceRoot.toFile());

        setField(mojo, "outputDirectory", outputDirectory.toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from controllers");
        setField(mojo, "generatorConfig", (File) null);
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
}
