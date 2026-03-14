package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.MojoFailureException;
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
        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, output, true);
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

        GenerateFromControllersMojo mojo = configuredMojo(sourceRoot, tempDir.resolve("generated"), true);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported operation"));
        assertTrue(ex.getMessage().contains("@RequestPart"));
    }

    private GenerateFromControllersMojo configuredMojo(
            Path sourceRoot,
            Path outputDirectory,
            boolean failOnUnsupported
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

        return mojo;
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
