package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GenerateMojoMultiModuleTest {

    @TempDir
    Path tempDir;

    @Test
    void supportsOpenApiGenerationFromInputModuleToOutputModule() throws Exception {
        Path root = tempDir.resolve("repo");
        Path apiModule = root.resolve("api-module");
        Path generatedModule = root.resolve("generated-module");
        Files.createDirectories(apiModule);
        Files.createDirectories(generatedModule);
        writeReactorPom(root, List.of("api-module", "generated-module"));
        writeOpenApi(apiModule.resolve("openapi.yaml"));

        GenerateMojo mojo = configuredMojo(root, "api-module", "generated-module", false);
        mojo.execute();

        Path generatedRoot = generatedModule.resolve("target/generated-mcp-server");
        assertTrue(Files.exists(generatedRoot.resolve("pom.xml")));
        assertTrue(Files.exists(generatedRoot.resolve("README.md")));
        assertTrue(Files.exists(generatedRoot.resolve("src/main/resources/application.yml")));
        assertTrue(Files.exists(generatedRoot.resolve("src/main/resources/governance-manifest.json")));
    }

    @Test
    void keepsMergeSafeBehaviorWhenOutputIsModuleAware() throws Exception {
        Path root = tempDir.resolve("repo");
        Path apiModule = root.resolve("api-module");
        Path generatedModule = root.resolve("generated-module");
        Files.createDirectories(apiModule);
        Files.createDirectories(generatedModule);
        writeReactorPom(root, List.of("api-module", "generated-module"));
        writeOpenApi(apiModule.resolve("openapi.yaml"));

        GenerateMojo mojo = configuredMojo(root, "api-module", "generated-module", true);
        mojo.execute();

        Path readme = generatedModule.resolve("target/generated-mcp-server/README.md");
        Files.writeString(readme, "user-edited-readme");

        mojo.execute();

        assertTrue(Files.readString(readme).contains("user-edited-readme"));
    }

    @Test
    void preservesIncrementalNoRewriteBehaviorWithModuleAwareOutput() throws Exception {
        Path root = tempDir.resolve("repo-incremental");
        Path apiModule = root.resolve("api-module");
        Path generatedModule = root.resolve("generated-module");
        Files.createDirectories(apiModule);
        Files.createDirectories(generatedModule);
        writeReactorPom(root, List.of("api-module", "generated-module"));
        writeOpenApi(apiModule.resolve("openapi.yaml"));

        GenerateMojo mojo = configuredMojo(root, "api-module", "generated-module", false);
        mojo.execute();

        Path pom = generatedModule.resolve("target/generated-mcp-server/pom.xml");
        FileTime before = Files.getLastModifiedTime(pom);
        Thread.sleep(1200L);

        mojo.execute();

        FileTime after = Files.getLastModifiedTime(pom);
        assertTrue(before.equals(after));
    }

    @Test
    void preservesSingleModuleDefaultOutputLocation() throws Exception {
        Path project = tempDir.resolve("single-module");
        Files.createDirectories(project);
        writeOpenApi(project.resolve("openapi.yaml"));

        GenerateMojo mojo = configuredMojo(project, null, null, false);
        mojo.execute();

        Path generatedRoot = project.resolve("target/generated-mcp-server");
        assertTrue(Files.exists(generatedRoot.resolve("pom.xml")));
        assertTrue(Files.exists(generatedRoot.resolve("README.md")));
        assertTrue(Files.exists(generatedRoot.resolve("src/main/resources/governance-manifest.json")));
    }

    private GenerateMojo configuredMojo(
            Path executionDirectory,
            String inputModule,
            String outputModule,
            boolean mergeSafe
    ) throws Exception {
        GenerateMojo mojo = new GenerateMojo();
        setField(mojo, "inputModule", inputModule);
        setField(mojo, "outputModule", outputModule);
        setField(mojo, "inputSpec", new File("openapi.yaml"));
        setField(mojo, "generatorConfig", null);
        setField(mojo, "outputDirectory", null);
        setField(mojo, "executionRootDirectory", executionDirectory.toFile());
        setField(mojo, "projectBaseDirectory", executionDirectory.toFile());
        setField(mojo, "projectBuildDirectory", executionDirectory.resolve("target").toFile());
        setField(mojo, "overwriteChangedFiles", true);
        setField(mojo, "mergeSafe", mergeSafe);

        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "generated-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated");
        setField(mojo, "generatedProjectName", "Generated MCP Server");
        setField(mojo, "generatedDescription", "Generated Spring Boot MCP server");

        return mojo;
    }

    private void writeOpenApi(Path path) throws Exception {
        Files.createDirectories(path.getParent());
        Files.writeString(path, """
                openapi: 3.0.3
                info:
                  title: Orders API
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

    private void writeReactorPom(Path root, List<String> modules) throws Exception {
        String moduleXml = modules.stream()
                .map(module -> "        <module>" + module + "</module>")
                .reduce((left, right) -> left + System.lineSeparator() + right)
                .orElse("");

        Files.writeString(root.resolve("pom.xml"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                    <modelVersion>4.0.0</modelVersion>
                    <groupId>dev.markozivkovic</groupId>
                    <artifactId>multi-module-fixture</artifactId>
                    <version>1.0.0</version>
                    <packaging>pom</packaging>
                    <modules>
                """ + moduleXml + """
                    </modules>
                </project>
                """);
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
