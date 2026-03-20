package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;
import dev.markozivkovic.springmcpgenerator.scannerservice.SpringServiceCanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringMvcCanonicalModelReader;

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
                        - name: X-Request-Id
                          in: header
                          required: true
                          schema:
                            type: string
                        - name: X-Trace-Id
                          in: header
                          schema:
                            type: string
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

        assertTrue(createHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"createOrder\", governedInput);"));
        assertTrue(getHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"getOrder\", governedInput);"));
        assertTrue(createHandlerContent.contains("Map<String, Object> governedInput = governance.beforeInvocation(registration, input);"));
        assertTrue(createHandlerContent.contains("\"internal\""));
        assertTrue(createHandlerContent.contains("List.of(\"customerId\")"));
        assertTrue(clientContent.contains("case \"createOrder\" -> createOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"getOrder\" -> getOrder(safeInput);"));
        assertTrue(clientContent.contains("this.restClient.post().uri(uri)"));
        assertTrue(clientContent.contains("this.restClient.get().uri(uri)"));
        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_request_id\", \"X-Request-Id\", true)"));
        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_trace_id\", \"X-Trace-Id\", false)"));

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
                import org.springframework.web.bind.annotation.RequestHeader;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping("/orders")
                public class OrdersController {

                    @GetMapping("/{orderId}")
                    public ResponseEntity<OrderResponse> getOrder(
                            @PathVariable("orderId") String orderId,
                            @RequestParam(name = "includeHistory", required = false) boolean includeHistory,
                            @RequestHeader(name = "X-Tenant-Id") String tenantId,
                            @RequestHeader(name = "X-Trace-Id", required = false) String traceId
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
        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_tenant_id\", \"X-Tenant-Id\", true)"));
        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_trace_id\", \"X-Trace-Id\", false)"));
        assertTrue(createHandlerContent.contains("\"internal\""));
        assertTrue(createHandlerContent.contains("List.of(\"customerId\")"));

        writeGeneratedControllerRuntimeFlowTest(output, "dev.markozivkovic.generated.controllers");

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-controllers"));
        assertEquals(0, buildExitCode, "Controller-generated project build failed. See stderr/stdout in test logs.");
    }

    @Test
    void runsServiceDrivenGenerationFlowAndBuildsGeneratedProject() throws Exception {
        Path sourceRoot = tempDir.resolve("service-sources");
        Path config = tempDir.resolve("service-overrides.yaml");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public OrderResponse getOrder(String orderId, boolean includeHistory) {
                        return new OrderResponse();
                    }

                    @McpTool
                    public OrderResponse createOrder(CreateOrderRequest request) {
                        return new OrderResponse();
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
                    - operationId: OrdersService.createOrder
                      exposure:
                        exposed: false
                        level: internal
                      authRequired: true
                      audit:
                        enabled: true
                        maskFields: [request.customerId]
                    - operationId: OrdersService.getOrder
                      enabled: true
                """);

        Path output = tempDir.resolve("generated-from-services");
        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                sourceRoot,
                config,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "service-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.services",
                        "Service MCP Server",
                        "Generated from Spring service methods"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine(
                new SpringServiceCanonicalModelReader(new ServiceMethodScanner(), "source", true),
                new SpringBootMcpProjectGenerator()
        );
        engine.generate(request);

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/services/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/services/tools/OrdersServiceCreateOrderToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/services/tools/OrdersServiceGetOrderToolHandler.java")));

        String clientContent = Files.readString(output.resolve(
                "src/main/java/dev/markozivkovic/generated/services/client/UpstreamApiClient.java"));
        String createHandlerContent = Files.readString(output.resolve(
                "src/main/java/dev/markozivkovic/generated/services/tools/OrdersServiceCreateOrderToolHandler.java"));
        assertTrue(clientContent.contains("case \"OrdersService.createOrder\" -> ordersServiceCreateOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"OrdersService.getOrder\" -> ordersServiceGetOrder(safeInput);"));
        assertTrue(createHandlerContent.contains("\"internal\""));
        assertTrue(createHandlerContent.contains("List.of(\"request.customerId\")"));

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-services"));
        assertEquals(0, buildExitCode, "Service-generated project build failed. See stderr/stdout in test logs.");
    }

    @Test
    void validatesDryRunsGeneratesCrudOpenApiAndBuildsGeneratedProject() throws Exception {
        Path openApi = tempDir.resolve("crud-openapi.yaml");
        Path output = tempDir.resolve("generated-crud-server");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: User API
                  version: 1.0.0
                paths:
                  /users:
                    get:
                      operationId: listUsers
                      summary: List users
                      parameters:
                        - name: status
                          in: query
                          schema:
                            type: string
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: array
                                items:
                                  type: object
                    post:
                      operationId: createUser
                      summary: Create user
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [name]
                              properties:
                                name:
                                  type: string
                                email:
                                  type: string
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                  /users/{id}:
                    get:
                      operationId: getUser
                      summary: Get user
                      parameters:
                        - name: id
                          in: path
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
                    put:
                      operationId: updateUser
                      summary: Update user
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                name:
                                  type: string
                                email:
                                  type: string
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                type: object
                    delete:
                      operationId: deleteUser
                      summary: Delete user
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      responses:
                        '204':
                          description: Deleted
                """);

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "crud-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.crud",
                        "CRUD MCP Server",
                        "Generated from CRUD OpenAPI"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        assertEquals(5, engine.validate(request).mcpServerSpec().tools().size());

        List<GenerationFile> dryRunFiles = engine.dryRun(request);
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().equals("pom.xml")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("client/UpstreamApiClient.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/ListUsersToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/CreateUserToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/GetUserToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/UpdateUserToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/DeleteUserToolHandler.java")));

        engine.generate(request);

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        Path client = output.resolve("src/main/java/dev/markozivkovic/generated/crud/client/UpstreamApiClient.java");
        assertTrue(Files.exists(client));

        String clientContent = Files.readString(client);
        assertTrue(clientContent.contains("case \"listUsers\" -> listUsers(safeInput);"));
        assertTrue(clientContent.contains("case \"createUser\" -> createUser(safeInput);"));
        assertTrue(clientContent.contains("case \"getUser\" -> getUser(safeInput);"));
        assertTrue(clientContent.contains("case \"updateUser\" -> updateUser(safeInput);"));
        assertTrue(clientContent.contains("case \"deleteUser\" -> deleteUser(safeInput);"));
        assertTrue(clientContent.contains("this.restClient.get().uri(uri)"));
        assertTrue(clientContent.contains("this.restClient.post().uri(uri)"));
        assertTrue(clientContent.contains("this.restClient.put().uri(uri)"));
        assertTrue(clientContent.contains("RestClient.RequestHeadersSpec<?> request = this.restClient.delete().uri(uri);"));
        assertTrue(clientContent.contains("request.retrieve().toBodilessEntity()"));

        writeGeneratedCrudRuntimeFlowTest(output, "dev.markozivkovic.generated.crud");
        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-crud"));
        assertEquals(0, buildExitCode, "CRUD generated project build failed. See stderr/stdout in test logs.");
    }

    @Test
    void validatesDryRunsAndGeneratesMultiFileOpenApiWithRelativeRefsInSpacedPath() throws Exception {
        Path fixtureRoot = tempDir
                .resolve("Blog Projects")
                .resolve("Obradjeni projekti")
                .resolve("user api");
        Path openApi = writeMultiFileUserApiFixture(fixtureRoot);
        Path output = tempDir.resolve("generated-multifile-user-server");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "multifile-user-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.multifile",
                        "Multifile User MCP Server",
                        "Generated from local multifile OpenAPI"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        assertEquals(2, engine.validate(request).mcpServerSpec().tools().size());

        List<GenerationFile> dryRunFiles = engine.dryRun(request);
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().equals("pom.xml")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/CreateUserToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/UpdateUserToolHandler.java")));

        engine.generate(request);

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/multifile/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/multifile/tools/CreateUserToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/multifile/tools/UpdateUserToolHandler.java")));
    }

    @Test
    void validatesDryRunsAndGeneratesInlineIntegerQueryParameters() throws Exception {
        Path openApi = tempDir.resolve("query-params-openapi-31.yaml");
        Path output = tempDir.resolve("generated-query-params-server");

        Files.writeString(openApi, """
                openapi: 3.1.0
                info:
                  title: Users API
                  version: 1.0.0
                paths:
                  /orgs/{orgId}/users:
                    get:
                      operationId: usersGet
                      parameters:
                        - name: orgId
                          in: path
                          required: true
                          schema:
                            type: string
                        - name: pageNumber
                          in: query
                          required: true
                          schema:
                            type: integer
                            format: int32
                        - name: pageSize
                          in: query
                          required: true
                          schema:
                            type: integer
                            format: int32
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "query-params-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.queryparams",
                        "Query Params MCP Server",
                        "Generated from OpenAPI inline query parameters"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        assertEquals(1, engine.validate(request).mcpServerSpec().tools().size());

        List<GenerationFile> dryRunFiles = engine.dryRun(request);
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().equals("pom.xml")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/UsersGetToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("client/UpstreamApiClient.java")));

        engine.generate(request);

        Path client = output.resolve(
                "src/main/java/dev/markozivkovic/generated/queryparams/client/UpstreamApiClient.java");
        assertTrue(Files.exists(client));
        String clientContent = Files.readString(client);
        assertTrue(clientContent.contains("case \"usersGet\" -> usersGet(safeInput);"));
        assertTrue(clientContent.contains("new ParameterBinding(\"path.orgId\", \"orgId\", true)"));
        assertTrue(clientContent.contains("new ParameterBinding(\"query.pageNumber\", \"pageNumber\", true)"));
        assertTrue(clientContent.contains("new ParameterBinding(\"query.pageSize\", \"pageSize\", true)"));
    }

    @Test
    void validatesDryRunsGeneratesNestedRequestBodyOpenApiAndBuildsGeneratedProject() throws Exception {
        Path fixtureRoot = tempDir.resolve("nested-product-api");
        Path openApi = writeMultiFileProductApiFixture(fixtureRoot);
        Path output = tempDir.resolve("generated-nested-product-server");

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "nested-product-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.nestedproduct",
                        "Nested Product MCP Server",
                        "Generated from OpenAPI with nested request body refs"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        assertEquals(1, engine.validate(request).mcpServerSpec().tools().size());

        List<GenerationFile> dryRunFiles = engine.dryRun(request);
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().equals("pom.xml")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("tools/ProductsPostToolHandler.java")));
        assertTrue(dryRunFiles.stream().anyMatch(file -> file.relativePath().endsWith("client/UpstreamApiClient.java")));

        engine.generate(request);

        Path client = output.resolve(
                "src/main/java/dev/markozivkovic/generated/nestedproduct/client/UpstreamApiClient.java");
        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/nestedproduct/tools/ProductsPostToolHandler.java");
        assertTrue(Files.exists(client));
        assertTrue(Files.exists(handler));

        String clientContent = Files.readString(client);
        String handlerContent = Files.readString(handler);
        assertTrue(clientContent.contains("new BodyField(\"details\", true, false, false, false)"));
        assertTrue(clientContent.contains("new BodyField(\"users\", true, false, false, false)"));
        assertTrue(clientContent.contains("new BodyField(\"profile.manufacturer.contact.email\", true, false, false, false)"));
        assertTrue(handlerContent.contains("details (array<object>, source=requestBody, required=true, itemType=object"));
        assertTrue(handlerContent.contains("users (array<object>, source=requestBody, required=true, itemType=object"));

        writeGeneratedNestedRequestBodyRuntimeFlowTest(output, "dev.markozivkovic.generated.nestedproduct");

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-nested-product"));
        assertEquals(0, buildExitCode, "Nested request-body generated project build failed. See stderr/stdout in test logs.");
    }

    @Test
    void supportsTopLevelArrayRequestBodyDelegationInGeneratedRuntime() throws Exception {
        Path openApi = tempDir.resolve("top-level-array-openapi.yaml");
        Path output = tempDir.resolve("generated-top-level-array-server");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Bulk Events API
                  version: 1.0.0
                paths:
                  /bulk-events:
                    post:
                      operationId: bulkEventsPost
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: array
                              items:
                                type: object
                                required: [code]
                                properties:
                                  code:
                                    type: string
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                                properties:
                                  status:
                                    type: string
                """);

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                output,
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "bulk-events-mcp-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.bulkevents",
                        "Bulk Events MCP Server",
                        "Generated from OpenAPI with top-level array request body"
                )
        );

        GeneratorExecutionEngine engine = new GeneratorExecutionEngine();
        assertEquals(1, engine.validate(request).mcpServerSpec().tools().size());
        engine.generate(request);

        Path client = output.resolve(
                "src/main/java/dev/markozivkovic/generated/bulkevents/client/UpstreamApiClient.java");
        assertTrue(Files.exists(client));
        String clientContent = Files.readString(client);
        assertTrue(clientContent.contains("new BodyField(\"body\", true, false, true, false)"));

        writeGeneratedTopLevelArrayRequestBodyRuntimeFlowTest(output, "dev.markozivkovic.generated.bulkevents");

        int buildExitCode = runMavenBuild(output, tempDir.resolve("generated-m2-top-level-array"));
        assertEquals(0, buildExitCode, "Top-level-array generated project build failed. See stderr/stdout in test logs.");
    }

    private void writeGeneratedRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedRuntimeFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.ToolRegistration;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.AuditMasking;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolAuditEvent;
                import %1$s.governance.ToolAuditHook;
                import %1$s.governance.ToolAuditSink;
                import %1$s.governance.ToolAuthorizationRequest;
                import %1$s.governance.ToolAuthorizer;
                import %1$s.governance.ToolGovernanceException;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.governance.ToolRateLimitDecision;
                import %1$s.governance.ToolRateLimitRequest;
                import %1$s.governance.ToolRateLimiter;
                import %1$s.tools.CreateOrderCustomToolHandler;
                import %1$s.tools.GetOrderCustomToolHandler;
                import com.sun.net.httpserver.HttpServer;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.Test;
                import org.springframework.context.annotation.AnnotationConfigApplicationContext;
                import org.springframework.context.annotation.Bean;
                import org.springframework.context.annotation.Configuration;
                import org.springframework.security.core.Authentication;
                import org.springframework.security.core.SimpleGrantedAuthority;
                import org.springframework.security.core.context.SecurityContext;
                import org.springframework.security.core.context.SecurityContextHolder;
                import org.springframework.web.client.RestClient;

                import java.io.OutputStream;
                import java.net.InetSocketAddress;
                import java.nio.charset.StandardCharsets;
                import java.util.ArrayList;
                import java.util.LinkedHashMap;
                import java.util.List;
                import java.util.Locale;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicInteger;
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
                        SecurityContextHolder.clearContext();
                        server = HttpServer.create(new InetSocketAddress(0), 0);
                        server.createContext("/", exchange -> {
                            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            Map<String, List<String>> headers = new LinkedHashMap<>();
                            exchange.getRequestHeaders().forEach((name, values) ->
                                    headers.put(name.toLowerCase(Locale.ROOT), List.copyOf(values)));
                            lastRequest.set(new CapturedRequest(
                                    exchange.getRequestMethod(),
                                    exchange.getRequestURI().toString(),
                                    body,
                                    headers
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
                                new LoggingToolAuditHook(event -> { })
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        SecurityContextHolder.clearContext();
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void nonExposedToolHandlerIsBlockedByGovernance() {
                        CreateOrderCustomToolHandler handler = new CreateOrderCustomToolHandler(client, governance);

                        ToolGovernanceException ex = assertThrows(ToolGovernanceException.class, () -> handler.handle(Map.of(
                                "customerId", "cust-1",
                                "amount", 42,
                                "auth.subject", "alice"
                        )));

                        assertEquals(ToolGovernanceException.Reason.DISABLED_OR_NOT_EXPOSED, ex.reason());
                        assertNull(lastRequest.get());
                    }

                    @Test
                    void getToolHandlerDelegatesAndBuildsPathQueryAndRequiredHeader() {
                        GetOrderCustomToolHandler handler = new GetOrderCustomToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "path.orderId", "ord-9",
                                "query.includeHistory", true,
                                "header.x_request_id", "req-9"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("GET", request.method());
                        assertEquals("/orders/ord-9?includeHistory=true", request.pathAndQuery());
                        assertEquals("", request.body());
                        assertEquals("req-9", request.headers().get("x-request-id").get(0));
                        assertNull(request.headers().get("x-trace-id"));
                        assertEquals("ok", result.get("status"));
                    }

                    @Test
                    void getToolHandlerForwardsOptionalHeaderWhenProvided() {
                        GetOrderCustomToolHandler handler = new GetOrderCustomToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "path.orderId", "ord-7",
                                "query.includeHistory", false,
                                "header.x_request_id", "req-7",
                                "header.x_trace_id", "trace-7"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("trace-7", request.headers().get("x-trace-id").get(0));
                        assertEquals("ok", result.get("status"));
                    }

                    @Test
                    void getToolHandlerFailsWhenRequiredHeaderMissing() {
                        GetOrderCustomToolHandler handler = new GetOrderCustomToolHandler(client, governance);

                        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                                () -> handler.handle(Map.of(
                                        "path.orderId", "ord-9",
                                        "query.includeHistory", true
                                )));

                        assertTrue(ex.getMessage().contains("header.x_request_id"));
                        assertNull(lastRequest.get());
                    }

                    @Test
                    void governanceAuditsAuthFailureDuringPreInvocationChecks() {
                        CapturingAuditHook auditHook = new CapturingAuditHook();
                        ToolInvocationGovernance localGovernance = new ToolInvocationGovernance(
                                new DefaultToolAuthorizer(),
                                noOpRateLimiter(),
                                auditHook
                        );
                        ToolRegistration registration = securedRegistration();

                        ToolGovernanceException ex = assertThrows(ToolGovernanceException.class,
                                () -> localGovernance.beforeInvocation(registration, Map.of(
                                        "credentials.password", "secret"
                                )));

                        assertEquals(ToolGovernanceException.Reason.AUTH_REQUIRED, ex.reason());
                        assertEquals(0, auditHook.startCount.get());
                        assertEquals(1, auditHook.failureCount.get());
                        assertEquals("secret", auditHook.lastFailureInput.get("credentials.password"));
                    }

                    @Test
                    void governanceUsesSpringSecurityAuthenticationWhenAvailable() {
                        CapturingAuditHook auditHook = new CapturingAuditHook();
                        ToolInvocationGovernance localGovernance = new ToolInvocationGovernance(
                                new DefaultToolAuthorizer(),
                                noOpRateLimiter(),
                                auditHook
                        );
                        ToolRegistration registration = securedRegistration();
                        SecurityContextHolder.setContext(new SecurityContext(new Authentication(
                                "security-user",
                                true,
                                List.of(new SimpleGrantedAuthority("ROLE_USER"))
                        )));

                        Map<String, Object> governedInput = localGovernance.beforeInvocation(registration, Map.of(
                                "credentials.password", "secret"
                        ));

                        assertEquals("security-user", governedInput.get("auth.subject"));
                        assertTrue(((List<?>) governedInput.get("auth.authorities")).contains("ROLE_USER"));
                        assertEquals(1, auditHook.startCount.get());
                        assertEquals(0, auditHook.failureCount.get());
                    }

                    @Test
                    void toolAuthorizationRequestPrefersExplicitSubjectOverSpringSecurity() {
                        ToolRegistration registration = securedRegistration();
                        SecurityContextHolder.setContext(new SecurityContext(new Authentication(
                                "security-user",
                                true,
                                List.of(new SimpleGrantedAuthority("ROLE_USER"))
                        )));

                        ToolAuthorizationRequest request = ToolAuthorizationRequest.from(registration, Map.of(
                                "auth.subject", "input-user"
                        ));

                        assertEquals("input-user", request.subject());
                        assertEquals("input.auth.subject", request.subjectSource());
                    }

                    @Test
                    void governanceEnforcesRateLimitAndAuditsFailure() {
                        CapturingAuditHook auditHook = new CapturingAuditHook();
                        ToolInvocationGovernance localGovernance = new ToolInvocationGovernance(
                                noOpAuthorizer(),
                                new InMemoryToolRateLimiter(),
                                auditHook
                        );
                        ToolRegistration registration = new ToolRegistration(
                                "rate_limited_tool",
                                "Rate limited tool",
                                "POST",
                                "/limited",
                                true,
                                true,
                                "public",
                                List.of("throttle"),
                                false,
                                true,
                                List.of(),
                                1
                        );

                        localGovernance.beforeInvocation(registration, Map.of("auth.subject", "alice"));
                        ToolGovernanceException ex = assertThrows(ToolGovernanceException.class,
                                () -> localGovernance.beforeInvocation(registration, Map.of("auth.subject", "alice")));

                        assertEquals(ToolGovernanceException.Reason.RATE_LIMIT_EXCEEDED, ex.reason());
                        assertEquals(1, auditHook.startCount.get());
                        assertEquals(1, auditHook.failureCount.get());
                    }

                    @Test
                    void inMemoryRateLimiterEvaluatesAllowAndDenyWithToolContext() {
                        InMemoryToolRateLimiter limiter = new InMemoryToolRateLimiter();

                        ToolRegistration unlimited = new ToolRegistration(
                                "unlimited_tool",
                                "Unlimited tool",
                                "GET",
                                "/unlimited",
                                true,
                                true,
                                "public",
                                List.of("baseline"),
                                false,
                                false,
                                List.of(),
                                null
                        );
                        ToolRateLimitDecision unlimitedDecision = limiter.evaluate(
                                ToolRateLimitRequest.from(unlimited, Map.of("auth.subject", "alice"))
                        );
                        assertTrue(unlimitedDecision.allowed());

                        ToolRegistration limited = new ToolRegistration(
                                "limited_tool",
                                "Limited tool",
                                "POST",
                                "/limited",
                                true,
                                true,
                                "public",
                                List.of("throttle"),
                                false,
                                false,
                                List.of(),
                                1
                        );

                        ToolRateLimitDecision first = limiter.evaluate(
                                ToolRateLimitRequest.from(limited, Map.of("auth.subject", "alice"))
                        );
                        ToolRateLimitDecision second = limiter.evaluate(
                                ToolRateLimitRequest.from(limited, Map.of("auth.subject", "alice"))
                        );
                        ToolRateLimitDecision otherTool = limiter.evaluate(
                                ToolRateLimitRequest.from(
                                        new ToolRegistration(
                                                "different_tool",
                                                "Different tool",
                                                "POST",
                                                "/different",
                                                true,
                                                true,
                                                "public",
                                                List.of("throttle"),
                                                false,
                                                false,
                                                List.of(),
                                                1
                                        ),
                                        Map.of("auth.subject", "alice")
                                )
                        );

                        assertTrue(first.allowed());
                        assertTrue(!second.allowed());
                        assertTrue(second.diagnostic().contains("alice"));
                        assertTrue(otherTool.allowed());
                    }

                    @Test
                    void auditMaskingSupportsLiteralAndNestedMaskFields() {
                        Map<String, Object> nestedItem = new LinkedHashMap<>();
                        nestedItem.put("secret", "item-secret");
                        nestedItem.put("name", "first");

                        Map<String, Object> profile = new LinkedHashMap<>();
                        profile.put("email", "owner@example.test");

                        Map<String, Object> input = new LinkedHashMap<>();
                        input.put("creditCardNumber", "4111111111111111");
                        input.put("profile", profile);
                        input.put("items", List.of(nestedItem));
                        input.put("auth.subject", "alice");

                        Map<String, Object> masked = AuditMasking.maskInput(input, List.of(
                                "creditCardNumber",
                                "profile.email",
                                "items.secret",
                                "auth.subject"
                        ));

                        assertEquals("***", masked.get("creditCardNumber"));
                        Map<?, ?> maskedProfile = (Map<?, ?>) masked.get("profile");
                        assertEquals("***", maskedProfile.get("email"));
                        List<?> maskedItems = (List<?>) masked.get("items");
                        Map<?, ?> maskedFirstItem = (Map<?, ?>) maskedItems.get(0);
                        assertEquals("***", maskedFirstItem.get("secret"));
                        assertEquals("***", masked.get("auth.subject"));
                        assertEquals("4111111111111111", input.get("creditCardNumber"));
                    }

                    @Test
                    void loggingAuditHookEmitsMaskedEventsToSink() {
                        CapturingAuditSink sink = new CapturingAuditSink();
                        LoggingToolAuditHook hook = new LoggingToolAuditHook(sink);
                        ToolRegistration registration = new ToolRegistration(
                                "orders_create",
                                "Create order",
                                "POST",
                                "/orders",
                                true,
                                true,
                                "public",
                                List.of("orders"),
                                false,
                                true,
                                List.of("credentials.password"),
                                null
                        );
                        Map<String, Object> input = Map.of(
                                "credentials.password", "secret",
                                "customerId", "cust-1"
                        );

                        hook.onInvocationStart(registration, input);
                        hook.onInvocationSuccess(registration, input, Map.of("id", "ord-1", "status", "CREATED"));
                        hook.onInvocationFailure(registration, input, new IllegalStateException("boom"));

                        assertEquals(3, sink.events.size());

                        ToolAuditEvent startEvent = sink.events.get(0);
                        ToolAuditEvent successEvent = sink.events.get(1);
                        ToolAuditEvent failureEvent = sink.events.get(2);

                        assertEquals(ToolAuditEvent.Outcome.START, startEvent.outcome());
                        assertEquals("***", startEvent.maskedInput().get("credentials.password"));

                        assertEquals(ToolAuditEvent.Outcome.SUCCESS, successEvent.outcome());
                        assertTrue(successEvent.outputKeys().contains("id"));
                        assertTrue(successEvent.outputKeys().contains("status"));

                        assertEquals(ToolAuditEvent.Outcome.FAILURE, failureEvent.outcome());
                        assertEquals("IllegalStateException", failureEvent.errorType());
                        assertEquals("boom", failureEvent.errorMessage());
                    }

                    @Test
                    void loggingAuditHookSkipsAuditWhenToolAuditDisabled() {
                        CapturingAuditSink sink = new CapturingAuditSink();
                        LoggingToolAuditHook hook = new LoggingToolAuditHook(sink);
                        ToolRegistration registration = new ToolRegistration(
                                "orders_list",
                                "List orders",
                                "GET",
                                "/orders",
                                true,
                                true,
                                "public",
                                List.of("orders"),
                                false,
                                false,
                                List.of(),
                                null
                        );
                        Map<String, Object> input = Map.of("query.status", "OPEN");

                        hook.onInvocationStart(registration, input);
                        hook.onInvocationSuccess(registration, input, Map.of("status", "ok"));
                        hook.onInvocationFailure(registration, input, new IllegalStateException("ignored"));

                        assertEquals(0, sink.events.size());
                    }

                    @Test
                    void springContextAllowsReplacingDefaultGovernanceBeans() {
                        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
                            context.register(CustomGovernanceBeans.class);
                            context.scan("%1$s.governance");
                            context.refresh();

                            Map<String, ToolAuthorizer> authorizers = context.getBeansOfType(ToolAuthorizer.class);
                            Map<String, ToolRateLimiter> rateLimiters = context.getBeansOfType(ToolRateLimiter.class);
                            Map<String, ToolAuditHook> auditHooks = context.getBeansOfType(ToolAuditHook.class);
                            Map<String, ToolAuditSink> auditSinks = context.getBeansOfType(ToolAuditSink.class);

                            assertEquals(1, authorizers.size());
                            assertEquals(1, rateLimiters.size());
                            assertEquals(1, auditHooks.size());
                            assertEquals(1, auditSinks.size());
                            assertTrue(authorizers.values().iterator().next() instanceof CustomToolAuthorizer);
                            assertTrue(rateLimiters.values().iterator().next() instanceof CustomToolRateLimiter);
                            assertTrue(auditHooks.values().iterator().next() instanceof CustomToolAuditHook);

                            ToolInvocationGovernance contextGovernance = context.getBean(ToolInvocationGovernance.class);
                            ToolRegistration registration = new ToolRegistration(
                                    "context_tool",
                                    "Context tool",
                                    "POST",
                                    "/context",
                                    true,
                                    true,
                                    "public",
                                    List.of("context"),
                                    false,
                                    false,
                                    List.of(),
                                    null
                            );
                            Map<String, Object> governedInput = contextGovernance.beforeInvocation(
                                    registration,
                                    Map.of("payload", "ok")
                            );
                            assertEquals("ok", governedInput.get("payload"));
                        }
                    }

                    private ToolRegistration securedRegistration() {
                        return new ToolRegistration(
                                "secured_tool",
                                "Secured tool",
                                "POST",
                                "/secured",
                                true,
                                true,
                                "internal",
                                List.of("security", "internal"),
                                true,
                                true,
                                List.of("credentials.password"),
                                null
                        );
                    }

                    private ToolAuthorizer noOpAuthorizer() {
                        return (registration, input) -> {
                        };
                    }

                    private ToolRateLimiter noOpRateLimiter() {
                        return request -> ToolRateLimitDecision.allow("no-op");
                    }

                    @Configuration(proxyBeanMethods = false)
                    static class CustomGovernanceBeans {
                        @Bean
                        ToolAuthorizer toolAuthorizer() {
                            return new CustomToolAuthorizer();
                        }

                        @Bean
                        ToolRateLimiter toolRateLimiter() {
                            return new CustomToolRateLimiter();
                        }

                        @Bean
                        ToolAuditHook toolAuditHook() {
                            return new CustomToolAuditHook();
                        }

                        @Bean
                        ToolAuditSink toolAuditSink() {
                            return event -> { };
                        }
                    }

                    private static final class CustomToolAuthorizer implements ToolAuthorizer {
                        @Override
                        public void authorize(ToolRegistration registration, Map<String, Object> input) {
                        }
                    }

                    private static final class CustomToolRateLimiter implements ToolRateLimiter {
                        @Override
                        public ToolRateLimitDecision evaluate(ToolRateLimitRequest request) {
                            return ToolRateLimitDecision.allow("custom");
                        }
                    }

                    private static final class CustomToolAuditHook implements ToolAuditHook {
                        @Override
                        public void onInvocationStart(ToolRegistration registration, Map<String, Object> input) {
                        }

                        @Override
                        public void onInvocationSuccess(
                                ToolRegistration registration,
                                Map<String, Object> input,
                                Map<String, Object> output
                        ) {
                        }

                        @Override
                        public void onInvocationFailure(
                                ToolRegistration registration,
                                Map<String, Object> input,
                                RuntimeException error
                        ) {
                        }
                    }

                    private static final class CapturingAuditHook implements ToolAuditHook {
                        private final AtomicInteger startCount = new AtomicInteger();
                        private final AtomicInteger failureCount = new AtomicInteger();
                        private final Map<String, Object> lastFailureInput = new LinkedHashMap<>();

                        @Override
                        public void onInvocationStart(ToolRegistration registration, Map<String, Object> input) {
                            startCount.incrementAndGet();
                        }

                        @Override
                        public void onInvocationSuccess(
                                ToolRegistration registration,
                                Map<String, Object> input,
                                Map<String, Object> output
                        ) {
                        }

                        @Override
                        public void onInvocationFailure(
                                ToolRegistration registration,
                                Map<String, Object> input,
                                RuntimeException error
                        ) {
                            failureCount.incrementAndGet();
                            lastFailureInput.clear();
                            lastFailureInput.putAll(input);
                        }
                    }

                    private static final class CapturingAuditSink implements ToolAuditSink {
                        private final List<ToolAuditEvent> events = new ArrayList<>();

                        @Override
                        public void write(ToolAuditEvent event) {
                            events.add(event);
                        }
                    }

                    private record CapturedRequest(
                            String method,
                            String pathAndQuery,
                            String body,
                            Map<String, List<String>> headers
                    ) {
                    }
                }
                """.formatted(basePackage));
        writeSpringSecurityTestStubs(generatedProject);
    }

    private void writeGeneratedControllerRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedControllerRuntimeHeaderFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.tools.OrdersControllerGetOrderToolHandler;
                import com.sun.net.httpserver.HttpServer;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.Test;
                import org.springframework.web.client.RestClient;

                import java.io.OutputStream;
                import java.net.InetSocketAddress;
                import java.nio.charset.StandardCharsets;
                import java.util.LinkedHashMap;
                import java.util.List;
                import java.util.Locale;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicReference;

                import static org.junit.jupiter.api.Assertions.assertEquals;
                import static org.junit.jupiter.api.Assertions.assertNotNull;
                import static org.junit.jupiter.api.Assertions.assertNull;
                import static org.junit.jupiter.api.Assertions.assertThrows;
                import static org.junit.jupiter.api.Assertions.assertTrue;

                class GeneratedControllerRuntimeHeaderFlowTest {

                    private final AtomicReference<CapturedRequest> lastRequest = new AtomicReference<>();
                    private HttpServer server;
                    private UpstreamApiClient client;
                    private ToolInvocationGovernance governance;

                    @BeforeEach
                    void setUp() throws Exception {
                        server = HttpServer.create(new InetSocketAddress(0), 0);
                        server.createContext("/", exchange -> {
                            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            Map<String, List<String>> headers = new LinkedHashMap<>();
                            exchange.getRequestHeaders().forEach((name, values) ->
                                    headers.put(name.toLowerCase(Locale.ROOT), List.copyOf(values)));
                            lastRequest.set(new CapturedRequest(
                                    exchange.getRequestMethod(),
                                    exchange.getRequestURI().toString(),
                                    body,
                                    headers
                            ));

                            byte[] response = "{\\"id\\":\\"ord-1\\"}".getBytes(StandardCharsets.UTF_8);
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
                                new LoggingToolAuditHook(event -> { })
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void getToolHandlerDelegatesHeadersPathAndQuery() {
                        OrdersControllerGetOrderToolHandler handler = new OrdersControllerGetOrderToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "path.orderId", "ord-1",
                                "query.includeHistory", true,
                                "header.x_tenant_id", "tenant-a",
                                "header.x_trace_id", "trace-1"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("GET", request.method());
                        assertEquals("/orders/ord-1?includeHistory=true", request.pathAndQuery());
                        assertEquals("", request.body());
                        assertEquals("tenant-a", request.headers().get("x-tenant-id").get(0));
                        assertEquals("trace-1", request.headers().get("x-trace-id").get(0));
                        assertEquals("ord-1", result.get("id"));
                    }

                    @Test
                    void getToolHandlerFailsWhenRequiredHeaderIsMissing() {
                        OrdersControllerGetOrderToolHandler handler = new OrdersControllerGetOrderToolHandler(client, governance);

                        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                                () -> handler.handle(Map.of(
                                        "path.orderId", "ord-1",
                                        "query.includeHistory", false
                                )));

                        assertTrue(ex.getMessage().contains("header.x_tenant_id"));
                        assertNull(lastRequest.get());
                    }

                    private record CapturedRequest(
                            String method,
                            String pathAndQuery,
                            String body,
                            Map<String, List<String>> headers
                    ) {
                    }
                }
                """.formatted(basePackage));
    }

    private void writeSpringSecurityTestStubs(Path generatedProject) throws Exception {
        Path grantedAuthority = generatedProject.resolve(
                "src/test/java/org/springframework/security/core/GrantedAuthority.java");
        Files.createDirectories(grantedAuthority.getParent());
        Files.writeString(grantedAuthority, """
                package org.springframework.security.core;

                public interface GrantedAuthority {

                    String getAuthority();
                }
                """);

        Path simpleGrantedAuthority = generatedProject.resolve(
                "src/test/java/org/springframework/security/core/SimpleGrantedAuthority.java");
        Files.createDirectories(simpleGrantedAuthority.getParent());
        Files.writeString(simpleGrantedAuthority, """
                package org.springframework.security.core;

                public class SimpleGrantedAuthority implements GrantedAuthority {

                    private final String authority;

                    public SimpleGrantedAuthority(String authority) {
                        this.authority = authority;
                    }

                    @Override
                    public String getAuthority() {
                        return authority;
                    }
                }
                """);

        Path authentication = generatedProject.resolve(
                "src/test/java/org/springframework/security/core/Authentication.java");
        Files.createDirectories(authentication.getParent());
        Files.writeString(authentication, """
                package org.springframework.security.core;

                import java.util.List;

                public class Authentication {

                    private final String name;
                    private final boolean authenticated;
                    private final List<GrantedAuthority> authorities;
                    private final Object principal;

                    public Authentication(String name, boolean authenticated, List<GrantedAuthority> authorities) {
                        this(name, authenticated, authorities, name);
                    }

                    public Authentication(
                            String name,
                            boolean authenticated,
                            List<GrantedAuthority> authorities,
                            Object principal
                    ) {
                        this.name = name;
                        this.authenticated = authenticated;
                        this.authorities = authorities == null ? List.of() : List.copyOf(authorities);
                        this.principal = principal;
                    }

                    public boolean isAuthenticated() {
                        return authenticated;
                    }

                    public String getName() {
                        return name;
                    }

                    public Object getPrincipal() {
                        return principal;
                    }

                    public List<GrantedAuthority> getAuthorities() {
                        return authorities;
                    }
                }
                """);

        Path securityContext = generatedProject.resolve(
                "src/test/java/org/springframework/security/core/context/SecurityContext.java");
        Files.createDirectories(securityContext.getParent());
        Files.writeString(securityContext, """
                package org.springframework.security.core.context;

                import org.springframework.security.core.Authentication;

                public class SecurityContext {

                    private Authentication authentication;

                    public SecurityContext() {
                    }

                    public SecurityContext(Authentication authentication) {
                        this.authentication = authentication;
                    }

                    public Authentication getAuthentication() {
                        return authentication;
                    }

                    public void setAuthentication(Authentication authentication) {
                        this.authentication = authentication;
                    }
                }
                """);

        Path securityContextHolder = generatedProject.resolve(
                "src/test/java/org/springframework/security/core/context/SecurityContextHolder.java");
        Files.createDirectories(securityContextHolder.getParent());
        Files.writeString(securityContextHolder, """
                package org.springframework.security.core.context;

                public final class SecurityContextHolder {

                    private static final ThreadLocal<SecurityContext> CONTEXT =
                            ThreadLocal.withInitial(SecurityContext::new);

                    private SecurityContextHolder() {
                    }

                    public static SecurityContext getContext() {
                        return CONTEXT.get();
                    }

                    public static void setContext(SecurityContext context) {
                        if (context == null) {
                            CONTEXT.remove();
                            return;
                        }
                        CONTEXT.set(context);
                    }

                    public static void clearContext() {
                        CONTEXT.remove();
                    }
                }
                """);
    }

    private Path writeMultiFileUserApiFixture(Path rootDir) throws Exception {
        Path schemaDir = rootDir.resolve("components").resolve("schemas");
        Files.createDirectories(schemaDir);

        Path openApi = rootDir.resolve("user-api.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: User API
                  version: 1.0.0
                paths:
                  /users:
                    post:
                      operationId: createUser
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: './components/schemas/userCreatePayload.yaml'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                $ref: './components/schemas/userPayload.yaml'
                  /users/{id}:
                    put:
                      operationId: updateUser
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              $ref: './components/schemas/userUpdatePayload.yaml'
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                $ref: './components/schemas/userPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("userPayload.yaml"), """
                type: object
                required: [id, name]
                properties:
                  id:
                    type: string
                  name:
                    type: string
                  email:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("userCreatePayload.yaml"), """
                type: object
                required: [name]
                properties:
                  name:
                    type: string
                  email:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("userUpdatePayload.yaml"), """
                type: object
                properties:
                  name:
                    type: string
                  email:
                    type: string
                """);

        return openApi;
    }

    private Path writeMultiFileProductApiFixture(Path rootDir) throws Exception {
        Path schemaDir = rootDir.resolve("schemas");
        Files.createDirectories(schemaDir);

        Path openApi = rootDir.resolve("product-api.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Product API
                  version: 1.0.0
                paths:
                  /products:
                    post:
                      operationId: productsPost
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: './schemas/productCreatePayload.yaml'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        Files.writeString(schemaDir.resolve("productCreatePayload.yaml"), """
                type: object
                required: [name, price, users, details, profile, status]
                properties:
                  name:
                    type: string
                  price:
                    type: integer
                  users:
                    type: array
                    items:
                      $ref: './userInput.yaml'
                  details:
                    type: array
                    items:
                      $ref: './productDetailsPayload.yaml'
                  profile:
                    $ref: './profilePayload.yaml'
                  status:
                    type: string
                    enum: [ACTIVE, DISABLED]
                """);

        Files.writeString(schemaDir.resolve("userInput.yaml"), """
                type: object
                required: [id]
                properties:
                  id:
                    type: string
                  role:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("productDetailsPayload.yaml"), """
                type: object
                properties:
                  description:
                    type: string
                  weight:
                    type: number
                  option:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("profilePayload.yaml"), """
                type: object
                required: [manufacturer]
                properties:
                  manufacturer:
                    $ref: './manufacturerPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("manufacturerPayload.yaml"), """
                type: object
                required: [contact]
                properties:
                  name:
                    type: string
                  contact:
                    $ref: './contactPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("contactPayload.yaml"), """
                type: object
                required: [email]
                properties:
                  email:
                    type: string
                """);

        return openApi;
    }

    private void writeGeneratedTopLevelArrayRequestBodyRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedTopLevelArrayRequestBodyRuntimeFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.tools.BulkEventsPostToolHandler;
                import com.sun.net.httpserver.HttpServer;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.Test;
                import org.springframework.web.client.RestClient;

                import java.io.OutputStream;
                import java.net.InetSocketAddress;
                import java.nio.charset.StandardCharsets;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicReference;

                import static org.junit.jupiter.api.Assertions.assertEquals;
                import static org.junit.jupiter.api.Assertions.assertNotNull;
                import static org.junit.jupiter.api.Assertions.assertTrue;

                class GeneratedTopLevelArrayRequestBodyRuntimeFlowTest {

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
                                new LoggingToolAuditHook(event -> { })
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void topLevelArrayBodyIsDelegatedAsRootJsonArray() {
                        BulkEventsPostToolHandler handler = new BulkEventsPostToolHandler(client, governance);

                        Map<String, Object> result = handler.handle(Map.of(
                                "body", List.of(Map.of("code", "evt-1"))
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("POST", request.method());
                        assertEquals("/bulk-events", request.pathAndQuery());
                        assertTrue(request.body().startsWith("["));
                        assertTrue(request.body().contains("\\"code\\":\\"evt-1\\""));
                        assertEquals("ok", result.get("status"));
                    }

                    private record CapturedRequest(String method, String pathAndQuery, String body) {
                    }
                }
                """.formatted(basePackage));
    }

    private void writeGeneratedNestedRequestBodyRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedNestedRequestBodyRuntimeFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.tools.ProductsPostToolHandler;
                import com.sun.net.httpserver.HttpServer;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.Test;
                import org.springframework.web.client.RestClient;

                import java.io.OutputStream;
                import java.net.InetSocketAddress;
                import java.nio.charset.StandardCharsets;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicReference;

                import static org.junit.jupiter.api.Assertions.assertEquals;
                import static org.junit.jupiter.api.Assertions.assertNotNull;
                import static org.junit.jupiter.api.Assertions.assertTrue;

                class GeneratedNestedRequestBodyRuntimeFlowTest {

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

                            byte[] response = "{\\"status\\":\\"created\\"}".getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(201, response.length);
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
                                new LoggingToolAuditHook(event -> { })
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void nestedRequestBodyInputsAreDelegatedAsJsonObjectAndArrays() {
                        ProductsPostToolHandler handler = new ProductsPostToolHandler(client, governance);

                        Map<String, Object> result = handler.handle(Map.of(
                                "name", "Keyboard",
                                "price", 79,
                                "users", List.of(Map.of("id", "u-1", "role", "owner")),
                                "details", List.of(Map.of("description", "compact", "weight", 0.7, "option", "A")),
                                "profile.manufacturer.name", "ACME",
                                "profile.manufacturer.contact.email", "ops@acme.test",
                                "status", "ACTIVE"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("POST", request.method());
                        assertEquals("/products", request.pathAndQuery());
                        assertTrue(request.body().contains("\\"name\\":\\"Keyboard\\""));
                        assertTrue(request.body().contains("\\"users\\":["));
                        assertTrue(request.body().contains("\\"id\\":\\"u-1\\""));
                        assertTrue(request.body().contains("\\"details\\":["));
                        assertTrue(request.body().contains("\\"description\\":\\"compact\\""));
                        assertTrue(request.body().contains("\\"profile\\":"));
                        assertTrue(request.body().contains("\\"manufacturer\\":"));
                        assertTrue(request.body().contains("\\"email\\":\\"ops@acme.test\\""));
                        assertEquals("created", result.get("status"));
                    }

                    private record CapturedRequest(String method, String pathAndQuery, String body) {
                    }
                }
                """.formatted(basePackage));
    }

    private void writeGeneratedCrudRuntimeFlowTest(Path generatedProject, String basePackage) throws Exception {
        String packagePath = basePackage.replace('.', '/');
        Path testFile = generatedProject.resolve(
                "src/test/java/" + packagePath + "/runtime/GeneratedCrudRuntimeFlowTest.java");
        Files.createDirectories(testFile.getParent());

        Files.writeString(testFile, """
                package %1$s.runtime;

                import %1$s.client.UpstreamApiClient;
                import %1$s.config.UpstreamApiProperties;
                import %1$s.governance.DefaultToolAuthorizer;
                import %1$s.governance.InMemoryToolRateLimiter;
                import %1$s.governance.LoggingToolAuditHook;
                import %1$s.governance.ToolInvocationGovernance;
                import %1$s.tools.CreateUserToolHandler;
                import %1$s.tools.DeleteUserToolHandler;
                import %1$s.tools.GetUserToolHandler;
                import %1$s.tools.ListUsersToolHandler;
                import %1$s.tools.UpdateUserToolHandler;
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
                import static org.junit.jupiter.api.Assertions.assertFalse;
                import static org.junit.jupiter.api.Assertions.assertNotNull;
                import static org.junit.jupiter.api.Assertions.assertTrue;

                class GeneratedCrudRuntimeFlowTest {

                    private final AtomicReference<CapturedRequest> lastRequest = new AtomicReference<>();
                    private HttpServer server;
                    private UpstreamApiClient client;
                    private ToolInvocationGovernance governance;

                    @BeforeEach
                    void setUp() throws Exception {
                        server = HttpServer.create(new InetSocketAddress(0), 0);
                        server.createContext("/", exchange -> {
                            String method = exchange.getRequestMethod();
                            String path = exchange.getRequestURI().getPath();
                            String pathAndQuery = exchange.getRequestURI().toString();
                            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            lastRequest.set(new CapturedRequest(method, pathAndQuery, body));

                            if ("DELETE".equals(method) && path.startsWith("/users/")) {
                                exchange.sendResponseHeaders(204, -1);
                                exchange.close();
                                return;
                            }

                            byte[] response = switch (method + " " + path) {
                                case "GET /users" -> "[{\\"id\\":\\"u-1\\"}]".getBytes(StandardCharsets.UTF_8);
                                case "GET /users/u-1" -> "{\\"id\\":\\"u-1\\",\\"name\\":\\"Ada\\"}".getBytes(StandardCharsets.UTF_8);
                                case "POST /users" -> "{\\"id\\":\\"created\\"}".getBytes(StandardCharsets.UTF_8);
                                case "PUT /users/u-1" -> "{\\"id\\":\\"u-1\\",\\"updated\\":true}".getBytes(StandardCharsets.UTF_8);
                                default -> "{\\"status\\":\\"ok\\"}".getBytes(StandardCharsets.UTF_8);
                            };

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
                                new LoggingToolAuditHook(event -> { })
                        );
                    }

                    @AfterEach
                    void tearDown() {
                        if (server != null) {
                            server.stop(0);
                        }
                    }

                    @Test
                    void listUsersDelegatesGetWithQueryParameter() {
                        ListUsersToolHandler handler = new ListUsersToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of("query.status", "active"));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("GET", request.method());
                        assertEquals("/users?status=active", request.pathAndQuery());
                        assertTrue(request.body().isEmpty());
                        assertTrue(result.containsKey("result"));
                    }

                    @Test
                    void createUserDelegatesPostWithJsonBody() {
                        CreateUserToolHandler handler = new CreateUserToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "name", "Ada",
                                "email", "ada@example.com"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("POST", request.method());
                        assertEquals("/users", request.pathAndQuery());
                        assertTrue(request.body().contains("\\"name\\":\\"Ada\\""));
                        assertTrue(request.body().contains("\\"email\\":\\"ada@example.com\\""));
                        assertEquals("created", result.get("id"));
                    }

                    @Test
                    void getUserDelegatesGetWithPathParameter() {
                        GetUserToolHandler handler = new GetUserToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of("path.id", "u-1"));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("GET", request.method());
                        assertEquals("/users/u-1", request.pathAndQuery());
                        assertTrue(request.body().isEmpty());
                        assertEquals("u-1", result.get("id"));
                    }

                    @Test
                    void updateUserDelegatesPutWithOptionalRequestBody() {
                        UpdateUserToolHandler handler = new UpdateUserToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of(
                                "path.id", "u-1",
                                "name", "Updated Ada"
                        ));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("PUT", request.method());
                        assertEquals("/users/u-1", request.pathAndQuery());
                        assertTrue(request.body().contains("\\"name\\":\\"Updated Ada\\""));
                        assertFalse(request.body().contains("email"));
                        assertEquals("u-1", result.get("id"));
                    }

                    @Test
                    void deleteUserDelegatesDeleteAndMapsNoContent() {
                        DeleteUserToolHandler handler = new DeleteUserToolHandler(client, governance);
                        Map<String, Object> result = handler.handle(Map.of("path.id", "u-1"));

                        CapturedRequest request = lastRequest.get();
                        assertNotNull(request);
                        assertEquals("DELETE", request.method());
                        assertEquals("/users/u-1", request.pathAndQuery());
                        assertTrue(request.body().isEmpty());
                        assertEquals("NO_CONTENT", result.get("status"));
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
