package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;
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
    void runsEndToEndGenerationFlowIncludingRuntimeDelegationVerification() throws Exception {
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
                              required: [customerId]
                              properties:
                                customerId:
                                  type: string
                                amount:
                                  type: number
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                  /orders/{orderId}:
                    get:
                      operationId: getOrder
                      summary: Get order by id
                      parameters:
                        - name: orderId
                          in: path
                          required: true
                          schema:
                            type: string
                        - name: includeHistory
                          in: query
                          schema:
                            type: boolean
                      responses:
                        '200':
                          description: OK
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
                      exposedName: create_order_custom
                      exposure:
                        exposed: false
                        level: internal
                      security:
                        authenticated: true
                      audit:
                        enabled: true
                        maskFields: [customerId]
                      rateLimit:
                        requestsPerMinute: 30
                    - operationId: getOrder
                      enabled: true
                      exposedName: get_order_custom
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

        Path createHandler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/CreateOrderCustomToolHandler.java");
        Path getHandler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/GetOrderCustomToolHandler.java");
        Path client = output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");

        assertTrue(Files.exists(createHandler));
        assertTrue(Files.exists(getHandler));
        assertTrue(Files.exists(client));

        String createHandlerContent = Files.readString(createHandler);
        String getHandlerContent = Files.readString(getHandler);
        String clientContent = Files.readString(client);

        assertTrue(createHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"createOrder\", input);"));
        assertTrue(getHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"getOrder\", input);"));
        assertTrue(createHandlerContent.contains("governance.beforeInvocation(registration, input);"));
        assertTrue(createHandlerContent.contains("\"internal\""));
        assertTrue(createHandlerContent.contains("List.of(\"customerId\")"));
        assertTrue(clientContent.contains("case \"createOrder\" -> createOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"getOrder\" -> getOrder(safeInput);"));
        assertTrue(clientContent.contains("this.restClient.post().uri(uri)"));
        assertTrue(clientContent.contains("this.restClient.get().uri(uri)"));

        writeGeneratedRuntimeFlowTest(output, "dev.markozivkovic.generated.orders");

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2"));
        assertEquals(0, buildExitCode, "Generated project build failed. See stderr/stdout in test logs.");
    }

    @Test
    void runsControllerDrivenGenerationFlowAndBuildsGeneratedProject() throws Exception {
        Path sourceRoot = tempDir.resolve("controller-sources");
        Path config = tempDir.resolve("controller-overrides.yaml");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.http.ResponseEntity;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.PostMapping;
                import org.springframework.web.bind.annotation.RequestBody;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersController {

                    @GetMapping("/{orderId}")
                    public ResponseEntity<OrderResponse> getOrder(
                            @PathVariable("orderId") String orderId,
                            @RequestParam(name = "includeHistory", required = false) boolean includeHistory
                    ) {
                        return ResponseEntity.ok(new OrderResponse());
                    }

                    @PostMapping
                    public ResponseEntity<OrderResponse> createOrder(@RequestBody CreateOrderRequest request) {
                        return ResponseEntity.ok(new OrderResponse());
                    }
                }

                class CreateOrderRequest {
                    String customerId;
                    Metadata metadata;
                }

                class Metadata {
                    String channel;
                }

                class OrderResponse {
                    String id;
                }
                """);
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: OrdersController.createOrder
                      exposure:
                        exposed: false
                        level: internal
                      security:
                        authenticated: true
                      audit:
                        enabled: true
                        maskFields: [customerId]
                    - operationId: OrdersController.getOrder
                      enabled: true
                """);

        Path output = tempDir.resolve("generated-from-controllers");
        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                sourceRoot,
                config,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "controller-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.controllers",
                        "Controller MCP Server",
                        "Generated from Spring MVC controllers"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringMvcCanonicalModelReader(new SpringControllerScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generate(request);

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/controllers/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/controllers/tools/OrdersControllerCreateOrderToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/controllers/tools/OrdersControllerGetOrderToolHandler.java")));

        String clientContent = Files.readString(output.resolve(
                "src/main/java/dev/markozivkovic/generated/controllers/client/UpstreamApiClient.java"));
        String createHandlerContent = Files.readString(output.resolve(
                "src/main/java/dev/markozivkovic/generated/controllers/tools/OrdersControllerCreateOrderToolHandler.java"));
        assertTrue(clientContent.contains("case \"OrdersController.createOrder\" -> ordersControllerCreateOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"OrdersController.getOrder\" -> ordersControllerGetOrder(safeInput);"));
        assertTrue(createHandlerContent.contains("\"internal\""));
        assertTrue(createHandlerContent.contains("List.of(\"customerId\")"));

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-controllers"));
        assertEquals(0, buildExitCode, "Controller-generated project build failed. See stderr/stdout in test logs.");
    }

    private void writeGeneratedRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedRuntimeFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.tools.CreateOrderCustomToolHandler;
                import %1$s.tools.GetOrderCustomToolHandler;
                import com.sun.net.httpserver.HttpServer;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.Test;
                import org.springframework.web.client.RestClient;

                import java.io.OutputStream;
                import java.net.InetSocketAddress;
                import java.nio.charset.StandardCharsets;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicReference;

                import static org.junit.jupiter.api.Assertions.assertEquals;
                import static org.junit.jupiter.api.Assertions.assertNotNull;
                import static org.junit.jupiter.api.Assertions.assertNull;
                import static org.junit.jupiter.api.Assertions.assertThrows;
                import static org.junit.jupiter.api.Assertions.assertTrue;

                class GeneratedRuntimeFlowTest {

                    private final AtomicReference<CapturedRequest> lastRequest = new AtomicReference<>();
                    private HttpServer server;
                    private UpstreamApiClient client;
                    private ToolInvocationGovernance governance;

                    @BeforeEach
                    void setUp() throws Exception {
                        server = HttpServer.create(new InetSocketAddress(0), 0);
                        server.createContext("/", exchange -> {
                            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            lastRequest.set(new CapturedRequest(
                                    exchange.getRequestMethod(),
                                    exchange.getRequestURI().toString(),
                                    body
                            ));

                            byte[] response = "{\\"status\\":\\"ok\\"}".getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(200, response.length);
                            try (OutputStream outputStream = exchange.getResponseBody()) {
                                outputStream.write(response);
                            }
                        });
                        server.start();

                        UpstreamApiProperties properties = new UpstreamApiProperties();
                        properties.setBaseUrl("http://localhost:" + server.getAddress().getPort());
                        properties.setConnectTimeoutMs(1000);
                        properties.setReadTimeoutMs(3000);
                        client = new UpstreamApiClient(RestClient.builder(), properties);
                        governance = new ToolInvocationGovernance(
                                new DefaultToolAuthorizer(),
                                new InMemoryToolRateLimiter(),
                                new LoggingToolAuditHook()
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void nonExposedToolHandlerIsBlockedByGovernance() {
                        CreateOrderCustomToolHandler handler = new CreateOrderCustomToolHandler(client, governance);

                        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> handler.handle(Map.of(
                                "customerId", "cust-1",
                                "amount", 42,
                                "auth.subject", "alice"
                        )));

                        assertTrue(ex.getMessage().contains("disabled or not exposed"));
                        assertNull(lastRequest.get());
                    }

                    @Test
                    void getToolHandlerDelegatesAndBuildsPathAndQuery() {
                        GetOrderCustomToolHandler handler = new GetOrderCustomToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "path.orderId", "ord-9",
                                "query.includeHistory", true
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("GET", request.method());
                        assertEquals("/orders/ord-9?includeHistory=true", request.pathAndQuery());
                        assertEquals("", request.body());
                        assertEquals("ok", result.get("status"));
                    }

                    private record CapturedRequest(String method, String pathAndQuery, String body) {
                    }
                }
                """.formatted(basePackage));
    }

    private int runMavenBuild(Path projectDir, Path localRepoDir) throws Exception {
        Files.createDirectories(localRepoDir);

        List<String> command = new ArrayList<>();
        command.add(isWindows() ? "mvn.cmd" : "mvn");
        command.add("-q");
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
