package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeneratorExecutionEngineIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void runsEndToEndGenerationFlow() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");
        Path output = tempDir.resolve("generated-server");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create order
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        Files.writeString(config, """
                generator:
                  artifactId: order-mcp-server
                  basePackage: dev.markozivkovic.generated.orders
                mcp:
                  tools:
                    - operationId: createOrder
                      enabled: true
                      exposedName: create_order
                """);

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                config,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "generated-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated",
                        "Generated MCP Server",
                        "Generated server"
                )
        );

        new GeneratorExecutionEngine().generate(request);

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/CreateOrderToolHandler.java")));

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2"));
        assertEquals(0, buildExitCode, "Generated project build failed. See stderr/stdout in test logs.");
    }

    private int runMavenBuild(Path projectDir, Path localRepoDir) throws Exception {
        Files.createDirectories(localRepoDir);

        List<String> command = new ArrayList<>();
        command.add(isWindows() ? "mvn.cmd" : "mvn");
        command.add("-q");
        command.add("-DskipTests");
        command.add("package");
        command.add("-Dmaven.repo.local=" + localRepoDir.toAbsolutePath());

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(projectDir.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
            }
        }

        boolean finished = process.waitFor(Duration.ofMinutes(4).toSeconds(), TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new AssertionError("Generated project build timed out.");
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            throw new AssertionError("Generated project Maven build failed with exit code " + exitCode + ".\n" + output);
        }
        return exitCode;
    }

    private boolean isWindows() {
        return System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    }
}
