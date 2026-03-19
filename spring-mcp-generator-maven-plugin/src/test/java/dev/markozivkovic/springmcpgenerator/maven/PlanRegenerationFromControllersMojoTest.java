package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanRegenerationFromControllersMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void plansControllerDrivenRegenerationWithoutWritingFiles() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersController {

                    @GetMapping
                    public String list() {
                        return "ok";
                    }
                }
                """);

        Path output = tempDir.resolve("generated");
        CapturingLog log = new CapturingLog();
        PlanRegenerationFromControllersMojo mojo = new PlanRegenerationFromControllersMojo();
        setField(mojo, "controllerScanPath", sourceRoot.toFile());
        setField(mojo, "controllerScanMode", "source");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "outputDirectory", output.toFile());
        setField(mojo, "executionRootDirectory", tempDir.toFile());
        setField(mojo, "projectBaseDirectory", tempDir.toFile());
        setField(mojo, "projectBuildDirectory", tempDir.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "controller-plan-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.controllerplan");
        setField(mojo, "generatedProjectName", "Controller Plan Server");
        setField(mojo, "generatedDescription", "Controller plan goal test");
        setField(mojo, "generatorConfig", (File) null);
        setField(mojo, "overwriteChangedFiles", true);
        setField(mojo, "mergeSafe", false);
        setField(mojo, "logUnchangedFiles", false);
        mojo.setLog(log);

        mojo.execute();

        assertTrue(Files.notExists(output.resolve("pom.xml")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Controller-driven regeneration plan complete.")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Planned regeneration summary:")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("[ADDED][")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("No files were written.")));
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
}

