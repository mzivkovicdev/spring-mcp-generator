package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;
import dev.markozivkovic.springmcpgenerator.scannerservice.SpringServiceCanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;

class GeneratedProjectSmokeFixturesIntegrationTest {

    private static final String FIXTURE_ROOT = "fixtures/smoke";

    @TempDir
    Path tempDir;

    @Test
    void openApiFixtureGeneratesBuildableProject() throws Exception {
        Path fixture = fixturePath("openapi");
        Path output = tempDir.resolve("generated-openapi-smoke");
        String basePackage = "dev.markozivkovic.generated.smoke.openapi";

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("openapi.yaml"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("smoke-openapi-server", basePackage, "OpenAPI Smoke MCP Server", "Generated from OpenAPI fixture")
        );

        new GeneratorExecutionEngine().generate(request);

        assertGeneratedProjectStructure(
                "openapi",
                output,
                basePackage,
                "SmokeOpenapiServerApplication",
                List.of("CreateOrderToolHandler", "GetOrderToolHandler", "ListOrdersToolHandler")
        );

        String createHandler = Files.readString(javaFile(output, basePackage, "tools/CreateOrderToolHandler.java"));
        String manifest = Files.readString(output.resolve("src/main/resources/governance-manifest.json"));
        assertTrue(createHandler.contains("\"internal\""), "OpenAPI smoke fixture did not propagate exposure metadata.");
        assertTrue(createHandler.contains("List.of(\"customerId\")"),
                "OpenAPI smoke fixture did not propagate audit mask fields.");
        assertTrue(manifest.contains("\"schemaVersion\": \"governance-manifest-v1\""));
        assertTrue(manifest.contains("\"sourceType\": \"openapi\""));
        assertTrue(manifest.contains("\"toolCount\": 3"));

        assertGeneratedProjectBuilds("openapi", output);
    }

    @Test
    void controllerFixtureGeneratesBuildableProject() throws Exception {
        Path fixture = fixturePath("controller");
        Path output = tempDir.resolve("generated-controller-smoke");
        String basePackage = "dev.markozivkovic.generated.smoke.controllers";

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("smoke-controller-server", basePackage, "Controller Smoke MCP Server", "Generated from controller fixture")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringMvcCanonicalModelReader(new SpringControllerScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generate(request);

        assertGeneratedProjectStructure(
                "controller",
                output,
                basePackage,
                "SmokeControllerServerApplication",
                List.of("OrdersControllerCreateOrderToolHandler", "OrdersControllerGetOrderToolHandler")
        );

        String createHandler = Files.readString(
                javaFile(output, basePackage, "tools/OrdersControllerCreateOrderToolHandler.java"));
        String manifest = Files.readString(output.resolve("src/main/resources/governance-manifest.json"));
        assertTrue(createHandler.contains("\"internal\""),
                "Controller smoke fixture did not propagate exposure metadata.");
        assertTrue(createHandler.contains("List.of(\"customerId\")"),
                "Controller smoke fixture did not propagate audit mask fields.");
        assertTrue(manifest.contains("\"sourceType\": \"controller\""));
        assertTrue(manifest.contains("\"toolCount\": 2"));

        assertGeneratedProjectBuilds("controller", output);
    }

    @Test
    void serviceFixtureGeneratesBuildableProject() throws Exception {
        Path fixture = fixturePath("service");
        Path output = tempDir.resolve("generated-service-smoke");
        String basePackage = "dev.markozivkovic.generated.smoke.services";

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                fixture.resolve("src"),
                fixture.resolve("mcp-generator.yaml"),
                output,
                defaults("smoke-service-server", basePackage, "Service Smoke MCP Server", "Generated from service fixture")
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringServiceCanonicalModelReader(new ServiceMethodScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generate(request);

        assertGeneratedProjectStructure(
                "service",
                output,
                basePackage,
                "SmokeServiceServerApplication",
                List.of("OrdersServiceCreateOrderToolHandler", "OrdersServiceGetOrderToolHandler")
        );

        String createHandler = Files.readString(
                javaFile(output, basePackage, "tools/OrdersServiceCreateOrderToolHandler.java"));
        String manifest = Files.readString(output.resolve("src/main/resources/governance-manifest.json"));
        assertTrue(createHandler.contains("\"internal\""),
                "Service smoke fixture did not propagate exposure metadata.");
        assertTrue(createHandler.contains("List.of(\"request.customerId\")"),
                "Service smoke fixture did not propagate audit mask fields.");
        assertTrue(manifest.contains("\"sourceType\": \"service\""));
        assertTrue(manifest.contains("\"toolCount\": 2"));

        assertGeneratedProjectBuilds("service", output);
    }

    @Test
    void minimalOrderExampleGeneratesDeterministicProjectOutput() throws Exception {
        Path repositoryRoot = resolveRepositoryRoot();
        Path openApi = repositoryRoot.resolve("examples/minimal-order-api/openapi.yaml");
        Path config = repositoryRoot.resolve("examples/minimal-order-api/mcp-generator.yaml");

        assertTrue(Files.exists(openApi), "Missing OpenAPI example at " + openApi.toAbsolutePath());
        assertTrue(Files.exists(config), "Missing generator config example at " + config.toAbsolutePath());
        String configContent = Files.readString(config);
        assertTrue(configContent.contains("maskFields: [customerId]"),
                "Example config at " + config.toAbsolutePath()
                        + " is expected to contain maskFields: [customerId].");

        String basePackage = "dev.markozivkovic.generated.orders";
        Path outputA = tempDir.resolve("generated-example-a");
        Path outputB = tempDir.resolve("generated-example-b");

        GeneratorExecutionRequest requestA = new GeneratorExecutionRequest(
                openApi,
                config,
                outputA,
                defaults(
                        "generated-example",
                        basePackage,
                        "Generated Example MCP Server",
                        "Generated from repository OpenAPI example"
                )
        );
        GeneratorExecutionRequest requestB = new GeneratorExecutionRequest(
                openApi,
                config,
                outputB,
                defaults(
                        "generated-example",
                        basePackage,
                        "Generated Example MCP Server",
                        "Generated from repository OpenAPI example"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        engine.generate(requestA);
        engine.generate(requestB);

        assertGeneratedProjectStructure(
                "minimal-order-api",
                outputA,
                basePackage,
                "OrderMcpServerApplication",
                List.of("CreateOrderToolHandler", "GetOrderToolHandler")
        );
        String manifest = Files.readString(outputA.resolve("src/main/resources/governance-manifest.json"));
        assertTrue(manifest.contains("\"sourceType\": \"openapi\""));
        assertTrue(manifest.contains("\"toolCount\": 2"));

        assertDirectoryContentEquals(outputA, outputB);
    }

    private GeneratorProjectSpec defaults(
            String artifactId,
            String basePackage,
            String projectName,
            String description
    ) {
        return new GeneratorProjectSpec(
                "dev.markozivkovic",
                artifactId,
                "1.0.0",
                basePackage,
                projectName,
                description
        );
    }

    private void assertGeneratedProjectStructure(
            String fixtureName,
            Path output,
            String basePackage,
            String applicationClassName,
            List<String> handlerClasses
    ) {
        assertTrue(Files.exists(output.resolve("pom.xml")),
                "Fixture '" + fixtureName + "' did not generate pom.xml at " + output + ".");
        assertTrue(Files.exists(output.resolve("README.md")),
                "Fixture '" + fixtureName + "' did not generate README.md at " + output + ".");
        assertTrue(Files.exists(output.resolve("src/main/resources/application.yml")),
                "Fixture '" + fixtureName + "' did not generate application.yml at " + output + ".");
        assertTrue(Files.exists(output.resolve("src/main/resources/governance-manifest.json")),
                "Fixture '" + fixtureName + "' did not generate governance manifest at " + output + ".");

        assertTrue(Files.exists(javaFile(output, basePackage, applicationClassName + ".java")),
                "Fixture '" + fixtureName + "' did not generate application class '" + applicationClassName + "'.");
        assertTrue(Files.exists(javaFile(output, basePackage, "config/McpServerConfiguration.java")),
                "Fixture '" + fixtureName + "' did not generate MCP configuration class.");
        assertTrue(Files.exists(javaFile(output, basePackage, "config/ToolRegistration.java")),
                "Fixture '" + fixtureName + "' did not generate ToolRegistration class.");
        assertTrue(Files.exists(javaFile(output, basePackage, "client/UpstreamApiClient.java")),
                "Fixture '" + fixtureName + "' did not generate UpstreamApiClient class.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolInvocationGovernance.java")),
                "Fixture '" + fixtureName + "' did not generate ToolInvocationGovernance class.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolGovernanceException.java")),
                "Fixture '" + fixtureName + "' did not generate ToolGovernanceException class.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/AuditMasking.java")),
                "Fixture '" + fixtureName + "' did not generate AuditMasking helper.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolAuthorizationRequest.java")),
                "Fixture '" + fixtureName + "' did not generate ToolAuthorizationRequest model.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/SpringSecurityAuthenticationResolver.java")),
                "Fixture '" + fixtureName + "' did not generate Spring Security authentication resolver.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolAuditEvent.java")),
                "Fixture '" + fixtureName + "' did not generate ToolAuditEvent model.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolAuditSink.java")),
                "Fixture '" + fixtureName + "' did not generate ToolAuditSink contract.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/JsonLinesFileToolAuditSink.java")),
                "Fixture '" + fixtureName + "' did not generate default persistent audit sink.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolRateLimitRequest.java")),
                "Fixture '" + fixtureName + "' did not generate ToolRateLimitRequest model.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolRateLimitDecision.java")),
                "Fixture '" + fixtureName + "' did not generate ToolRateLimitDecision model.");
        assertTrue(Files.exists(javaFile(output, basePackage, "governance/ToolRateLimiter.java")),
                "Fixture '" + fixtureName + "' did not generate ToolRateLimiter contract.");

        for (String handlerClass : handlerClasses) {
            assertTrue(Files.exists(javaFile(output, basePackage, "tools/" + handlerClass + ".java")),
                    "Fixture '" + fixtureName + "' did not generate expected handler '" + handlerClass + "'.");
        }
    }

    private Path fixturePath(String relativePath) throws Exception {
        String fixtureResourcePath = FIXTURE_ROOT + "/" + relativePath;
        URL resource = Thread.currentThread().getContextClassLoader().getResource(fixtureResourcePath);
        assertNotNull(resource, "Missing smoke fixture resource: " + fixtureResourcePath);
        return Path.of(resource.toURI());
    }

    private Path javaFile(Path outputDirectory, String basePackage, String relativeJavaPath) {
        return outputDirectory.resolve("src/main/java")
                .resolve(basePackage.replace('.', '/'))
                .resolve(relativeJavaPath);
    }

    private Path resolveRepositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        for (Path cursor = current; cursor != null; cursor = cursor.getParent()) {
            if (Files.exists(cursor.resolve("examples/minimal-order-api/openapi.yaml"))
                    && Files.exists(cursor.resolve("examples/minimal-order-api/mcp-generator.yaml"))
                    && Files.exists(cursor.resolve("pom.xml"))) {
                return cursor;
            }
        }
        fail("Failed to resolve repository root from working directory: " + current);
        return current;
    }

    private void assertDirectoryContentEquals(Path left, Path right) throws Exception {
        List<Path> leftFiles = relativeFiles(left);
        List<Path> rightFiles = relativeFiles(right);
        assertEquals(leftFiles, rightFiles, "Generated file sets differ between deterministic runs.");

        for (Path relativePath : leftFiles) {
            Path leftFile = left.resolve(relativePath);
            Path rightFile = right.resolve(relativePath);
            assertEquals(
                    Files.readString(leftFile),
                    Files.readString(rightFile),
                    "Generated file content differs for " + relativePath
            );
        }
    }

    private List<Path> relativeFiles(Path root) throws Exception {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(path -> root.relativize(path))
                    .sorted(Comparator.naturalOrder())
                    .toList();
        }
    }

    private void assertGeneratedProjectBuilds(String fixtureName, Path projectDir) throws Exception {
        Path localRepoDir = tempDir.resolve("generated-m2").resolve(fixtureName);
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
            fail("Smoke fixture '" + fixtureName + "' timed out while building generated project at "
                    + projectDir.toAbsolutePath() + ". Command: " + String.join(" ", command));
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            fail("Smoke fixture '" + fixtureName + "' failed to build generated project at "
                    + projectDir.toAbsolutePath() + ". Command: " + String.join(" ", command)
                    + System.lineSeparator()
                    + output);
        }
    }

    private boolean isWindows() {
        return System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    }
}
