package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReactorModulePathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesDeclaredReactorModulesAndModuleRelativePaths() throws Exception {
        Path root = tempDir.resolve("repo");
        Path apiModule = root.resolve("api-module");
        Path generatedModule = root.resolve("generated-module");
        Files.createDirectories(apiModule);
        Files.createDirectories(generatedModule);
        writeReactorPom(root, List.of("api-module", "generated-module"));

        ReactorModulePathResolver resolver = new ReactorModulePathResolver(root, root);

        Path resolvedInputModule = resolver.resolveModuleDirectory("api-module", "springMcp.inputModule");
        Path resolvedOutputModule = resolver.resolveModuleDirectory("generated-module", "springMcp.outputModule");
        Path resolvedSpec = resolver.resolvePathInModule(new File("openapi.yaml"), resolvedInputModule);
        Path resolvedOutput = resolver.resolveOutputDirectory(
                null,
                resolvedOutputModule,
                true,
                resolvedOutputModule.resolve("target/generated-mcp-server")
        );

        assertEquals(apiModule, resolvedInputModule);
        assertEquals(generatedModule, resolvedOutputModule);
        assertEquals(apiModule.resolve("openapi.yaml"), resolvedSpec);
        assertEquals(generatedModule.resolve("target/generated-mcp-server"), resolvedOutput);
    }

    @Test
    void failsClearlyWhenModuleSelectorIsAmbiguous() throws Exception {
        Path root = tempDir.resolve("repo");
        Files.createDirectories(root.resolve("orders/api"));
        Files.createDirectories(root.resolve("billing/api"));
        writeReactorPom(root, List.of("orders/api", "billing/api"));

        ReactorModulePathResolver resolver = new ReactorModulePathResolver(root, root);
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveModuleDirectory("api", "springMcp.inputModule")
        );
        assertTrue(exception.getMessage().contains("Ambiguous module selector"));
    }

    @Test
    void failsClearlyWhenOutputDirectoryEscapesConfiguredOutputModule() throws Exception {
        Path root = tempDir.resolve("repo");
        Path generatedModule = root.resolve("generated-module");
        Files.createDirectories(root.resolve("api-module"));
        Files.createDirectories(generatedModule);
        writeReactorPom(root, List.of("api-module", "generated-module"));

        ReactorModulePathResolver resolver = new ReactorModulePathResolver(root, root);
        Path resolvedOutputModule = resolver.resolveModuleDirectory("generated-module", "springMcp.outputModule");

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveOutputDirectory(
                        new File("../outside"),
                        resolvedOutputModule,
                        true,
                        resolvedOutputModule.resolve("target/generated-mcp-server")
                )
        );
        assertTrue(exception.getMessage().contains("outside outputModule"));
    }

    @Test
    void failsWhenSelectedModuleIsNotDeclaredInReactor() throws Exception {
        Path root = tempDir.resolve("repo");
        Files.createDirectories(root.resolve("api-module"));
        Files.createDirectories(root.resolve("not-declared"));
        writeReactorPom(root, List.of("api-module"));

        ReactorModulePathResolver resolver = new ReactorModulePathResolver(root, root);
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveModuleDirectory("not-declared", "springMcp.inputModule")
        );
        assertTrue(exception.getMessage().contains("not declared in reactor modules"));
    }

    private void writeReactorPom(Path root, List<String> modules) throws Exception {
        Files.createDirectories(root);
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
}
