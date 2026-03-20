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
                import org.springframework.web.bind.annotation.RequestHeader;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersController {

                    @GetMapping("/{id}")
                    public String list(
                            @PathVariable("id") String id,
                            @RequestParam(name = "status", required = false) String status,
                            @RequestHeader(name = "X-Trace-Id", required = false) String traceId
                    ) {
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
        assertTrue(Files.exists(output.resolve("src/main/resources/governance-manifest.json")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolGovernanceException.java")));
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
                        && line.contains("params: path.id:string(required), query.status:string(optional), header.x_trace_id:string(optional)")
                        && line.contains("requestBody: none")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /orders -> orders_controller_create (OrdersController.create)")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] GET /orders/{id} -> orders_controller_list (OrdersController.list)")));
    }

    @Test
    void generatesProjectFromPatchControllerMappings() throws Exception {
        Path sourceRoot = tempDir.resolve("src-patch");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersPatchController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.PatchMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.RequestBody;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersPatchController {

                    @PatchMapping("/{id}")
                    public PatchResult patch(
                            @PathVariable("id") String id,
                            @RequestBody PatchRequest request
                    ) {
                        return new PatchResult();
                    }
                }

                class PatchRequest {
                    Changes changes;
                }

                class Changes {
                    String status;
                }

                class PatchResult {
                    String id;
                }
                """);

        Path output = tempDir.resolve("generated-patch");
        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, output, true, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersPatchControllerPatchToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[SUPPORTED] demo.OrdersPatchController#patch")
                        && line.contains("PATCH /orders/{id}")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] PATCH /orders/{id} -> orders_patch_controller_patch (OrdersPatchController.patch)")));
    }

    @Test
    void generatesProjectForOverloadedControllerMethodsUsingDeterministicOperationIds() throws Exception {
        Path sourceRoot = tempDir.resolve("src-overloaded");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OverloadedOrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OverloadedOrdersController {

                    @GetMapping("/{id}")
                    public String find(@PathVariable("id") String id) {
                        return id;
                    }

                    @GetMapping("/numeric/{id}")
                    public String find(@PathVariable("id") long id) {
                        return String.valueOf(id);
                    }
                }
                """);

        Path output = tempDir.resolve("generated-overloaded");
        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, output, true, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OverloadedOrdersControllerFindJavaLangStringToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OverloadedOrdersControllerFindLongToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] GET /orders/{id} -> overloaded_orders_controller_find_java_lang_string")
                        && line.contains("OverloadedOrdersController.find__java_lang_string")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] GET /orders/numeric/{id} -> overloaded_orders_controller_find_long")
                        && line.contains("OverloadedOrdersController.find__long")));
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

    @Test
    void supportsModuleAwareControllerInputAndOutput() throws Exception {
        Path root = tempDir.resolve("reactor");
        Path sourceModule = root.resolve("api-module");
        Path generatedModule = root.resolve("generated-module");
        Path sourceRoot = sourceModule.resolve("src/main/java");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);
        Files.createDirectories(generatedModule);
        writeReactorPom(root);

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

        CapturingLog log = new CapturingLog();
        GenerateFromControllersMojo mojo = new GenerateFromControllersMojo();
        setField(mojo, "controllerScanPath", null);
        setField(mojo, "controllerScanMode", "source");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", "api-module");
        setField(mojo, "outputModule", "generated-module");
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from controllers");
        setField(mojo, "generatorConfig", (File) null);
        mojo.setLog(log);
        mojo.execute();

        Path output = generatedModule.resolve("target/generated-mcp-server");
        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersControllerListToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Analyzed module: api-module")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Output directory: generated-module/target/generated-mcp-server")));
    }

    @Test
    void failsClearlyForAmbiguousControllerScanFromReactorRootWithoutInputModule() throws Exception {
        Path root = tempDir.resolve("reactor-ambiguous");
        Path firstModule = root.resolve("orders-api");
        Path secondModule = root.resolve("billing-api");
        Files.createDirectories(firstModule.resolve("src/main/java/demo"));
        Files.createDirectories(secondModule.resolve("src/main/java/demo"));
        writeReactorPom(root, "orders-api", "billing-api");

        GenerateFromControllersMojo mojo = new GenerateFromControllersMojo();
        setField(mojo, "controllerScanPath", null);
        setField(mojo, "controllerScanMode", "auto");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", null);
        setField(mojo, "outputModule", null);
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from controllers");
        setField(mojo, "generatorConfig", (File) null);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("Ambiguous module resolution"));
        assertTrue(ex.getMessage().contains("springMcp.inputModule"));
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

    private void writeReactorPom(Path root, String... modules) throws Exception {
        Files.createDirectories(root);
        StringBuilder moduleXml = new StringBuilder();
        for (String module : modules.length == 0 ? new String[] {"api-module", "generated-module"} : modules) {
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
