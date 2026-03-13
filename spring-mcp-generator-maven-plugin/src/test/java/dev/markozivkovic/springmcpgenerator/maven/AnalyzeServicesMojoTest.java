package dev.markozivkovic.springmcpgenerator.maven;

import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

                @Service
                public class OrdersService {

                    public String list(String status) {
                        return "ok";
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");

        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, true);
        mojo.execute();

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"SUPPORTED\""));
        assertTrue(content.contains("\"operationId\": \"OrdersService.list\""));
        assertTrue(content.contains("\"toolName\": \"orders_service_list\""));
    }

    @Test
    void failsWhenUnsupportedServicesFoundAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("AsyncService.java"), """
                package demo;

                import org.springframework.stereotype.Service;

                import java.util.concurrent.CompletionStage;

                @Service
                public class AsyncService {

                    public CompletionStage<String> fetch(String id) {
                        return null;
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, true);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported patterns"));

        assertTrue(Files.exists(report));
        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
        assertTrue(content.contains("Async/reactive"));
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

                @Service
                public class MixedService {

                    public String ok(String status) {
                        return "ok";
                    }

                    public String bad(ApplicationContext context) {
                        return context.getApplicationName();
                    }
                }
                """);

        Path report = tempDir.resolve("service-analysis.json");
        AnalyzeServicesMojo mojo = configuredMojo(sourceRoot, report, false);
        mojo.execute();

        String content = Files.readString(report);
        assertTrue(content.contains("\"status\": \"SUPPORTED\""));
        assertTrue(content.contains("\"status\": \"UNSUPPORTED\""));
    }

    private AnalyzeServicesMojo configuredMojo(Path sourceRoot, Path reportPath, boolean failOnUnsupported) throws Exception {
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
