package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanRegenerationMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void plansAddedChangedAndUnchangedFilesWithoutWriting() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path output = tempDir.resolve("generated");

        writeOpenApiV1(openApi);
        configuredGenerateMojo(openApi, output, true, false, false, null).execute();

        Path client = output.resolve(
                "src/main/java/dev/markozivkovic/generated/plan/client/UpstreamApiClient.java");
        String beforeClient = Files.readString(client);

        writeOpenApiV2(openApi);

        CapturingLog log = new CapturingLog();
        configuredPlanMojo(openApi, output, true, false, true, log).execute();

        assertEquals(beforeClient, Files.readString(client));
        assertTrue(Files.notExists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/plan/tools/GetOrderToolHandler.java")));
        assertTrue(Files.notExists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/plan/tools/ListCustomersToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Planned regeneration summary:")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("No files were written.")));

        List<String> addedPaths = log.infoLines.stream()
                .filter(line -> line.contains("[ADDED]["))
                .map(this::extractRelativePath)
                .collect(Collectors.toCollection(ArrayList::new));
        List<String> sorted = addedPaths.stream().sorted(Comparator.naturalOrder()).toList();
        assertEquals(sorted, addedPaths);
    }

    @Test
    void plansSkippedFilesWhenOverwriteChangedFilesIsDisabled() throws Exception {
        Path openApi = tempDir.resolve("openapi-skipped.yaml");
        Path output = tempDir.resolve("generated-skipped");

        writeOpenApiV1(openApi);
        configuredGenerateMojo(openApi, output, true, false, false, null).execute();

        writeOpenApiV2(openApi);

        CapturingLog log = new CapturingLog();
        configuredPlanMojo(openApi, output, false, false, false, log).execute();

        assertTrue(log.warnLines.stream().anyMatch(line -> line.contains("[SKIPPED][")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("skipped=") && !line.contains("skipped=0")));
        assertTrue(Files.notExists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/plan/tools/GetOrderToolHandler.java")));
    }

    @Test
    void plansMergeSafeConflictWithoutWriting() throws Exception {
        Path openApi = tempDir.resolve("openapi-merge-safe.yaml");
        Path output = tempDir.resolve("generated-merge-safe");

        writeOpenApiV1(openApi);
        configuredGenerateMojo(openApi, output, true, true, false, null).execute();

        Path readme = output.resolve("README.md");
        Files.writeString(readme, "user-edited-readme");

        CapturingLog log = new CapturingLog();
        configuredPlanMojo(openApi, output, true, true, false, log).execute();

        assertTrue(log.warnLines.stream().anyMatch(line -> line.contains("[CONFLICT][PROTECTED] README.md")));
        assertEquals("user-edited-readme", Files.readString(readme));
    }

    private PlanRegenerationMojo configuredPlanMojo(
            Path openApi,
            Path outputDirectory,
            boolean overwriteChangedFiles,
            boolean mergeSafe,
            boolean logUnchangedFiles,
            CapturingLog log
    ) throws Exception {
        PlanRegenerationMojo mojo = new PlanRegenerationMojo();
        setCommonFields(mojo, openApi, outputDirectory, overwriteChangedFiles, mergeSafe, logUnchangedFiles, log);
        return mojo;
    }

    private GenerateMojo configuredGenerateMojo(
            Path openApi,
            Path outputDirectory,
            boolean overwriteChangedFiles,
            boolean mergeSafe,
            boolean logUnchangedFiles,
            CapturingLog log
    ) throws Exception {
        GenerateMojo mojo = new GenerateMojo();
        setCommonFields(mojo, openApi, outputDirectory, overwriteChangedFiles, mergeSafe, logUnchangedFiles, log);
        return mojo;
    }

    private void setCommonFields(
            AbstractGeneratorMojo mojo,
            Path openApi,
            Path outputDirectory,
            boolean overwriteChangedFiles,
            boolean mergeSafe,
            boolean logUnchangedFiles,
            CapturingLog log
    ) throws Exception {
        setField(mojo, "inputSpec", openApi.toFile());
        setField(mojo, "generatorConfig", (File) null);
        setField(mojo, "outputDirectory", outputDirectory.toFile());
        setField(mojo, "executionRootDirectory", tempDir.toFile());
        setField(mojo, "projectBaseDirectory", tempDir.toFile());
        setField(mojo, "projectBuildDirectory", tempDir.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "plan-regeneration-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.plan");
        setField(mojo, "generatedProjectName", "Plan Regeneration Server");
        setField(mojo, "generatedDescription", "Generated for plan-regeneration testing");
        setField(mojo, "overwriteChangedFiles", overwriteChangedFiles);
        setField(mojo, "mergeSafe", mergeSafe);
        setField(mojo, "logUnchangedFiles", logUnchangedFiles);
        if (log != null) {
            mojo.setLog(log);
        }
    }

    private String extractRelativePath(String line) {
        int secondBracket = line.indexOf(']', line.indexOf(']') + 1);
        int pathStart = secondBracket + 2;
        int detailSeparator = line.indexOf(" | ", pathStart);
        if (detailSeparator >= 0) {
            return line.substring(pathStart, detailSeparator);
        }
        return line.substring(pathStart);
    }

    private void writeOpenApiV1(Path target) throws Exception {
        Files.writeString(target, """
                openapi: 3.0.3
                info:
                  title: Plan API
                  version: 1.0.0
                paths:
                  /orders:
                    get:
                      operationId: listOrders
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                """);
    }

    private void writeOpenApiV2(Path target) throws Exception {
        Files.writeString(target, """
                openapi: 3.0.3
                info:
                  title: Plan API
                  version: 1.1.0
                paths:
                  /orders:
                    get:
                      operationId: listOrders
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                  /orders/{id}:
                    get:
                      operationId: getOrder
                      parameters:
                        - in: path
                          name: id
                          required: true
                          schema:
                            type: string
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                  /customers:
                    get:
                      operationId: listCustomers
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                """);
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
