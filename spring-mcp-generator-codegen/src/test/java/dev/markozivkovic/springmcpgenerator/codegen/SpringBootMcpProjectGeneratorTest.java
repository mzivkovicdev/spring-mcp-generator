package dev.markozivkovic.springmcpgenerator.codegen;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class SpringBootMcpProjectGeneratorTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesClientHandlersAndConfigurationForCrudOperations() throws Exception {
        
        final GeneratorSpec spec = specWithCrudTools();
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        final List<GenerationFile> plannedFiles = generator.plan(spec);
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().equals("pom.xml")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().equals("README.md")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().equals("src/main/resources/governance-manifest.json")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("client/UpstreamApiClient.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("tools/CreateOrderToolHandler.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("tools/ListOrdersToolHandler.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("tools/UpdateOrderToolHandler.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("tools/DeleteOrderToolHandler.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolInvocationGovernance.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolGovernanceException.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/AuditMasking.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolAuthorizer.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/DefaultToolAuthorizer.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolAuthorizationRequest.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/SpringSecurityAuthenticationResolver.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolAuditEvent.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolAuditSink.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/JsonLinesFileToolAuditSink.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/LoggingToolAuditHook.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolRateLimitRequest.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolRateLimitDecision.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/ToolRateLimiter.java")));
        assertTrue(plannedFiles.stream().anyMatch(f -> f.relativePath().endsWith("governance/InMemoryToolRateLimiter.java")));

        generator.generate(spec, tempDir);

        final Path client = tempDir.resolve("src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");
        final Path createHandler = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/CreateOrderToolHandler.java");
        final Path listHandler = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/ListOrdersToolHandler.java");
        final Path updateHandler = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/UpdateOrderToolHandler.java");
        final Path deleteHandler = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/DeleteOrderToolHandler.java");
        final Path toolRegistration = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/config/ToolRegistration.java");
        final Path governance = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolInvocationGovernance.java");
        final Path governanceException = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolGovernanceException.java");
        final Path auditMasking = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/AuditMasking.java");
        final Path auditEvent = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolAuditEvent.java");
        final Path auditSink = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolAuditSink.java");
        final Path fileAuditSink = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/JsonLinesFileToolAuditSink.java");
        final Path toolAuthorizer = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolAuthorizer.java");
        final Path authorizer = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/DefaultToolAuthorizer.java");
        final Path authorizationRequest = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolAuthorizationRequest.java");
        final Path springSecurityResolver = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/SpringSecurityAuthenticationResolver.java");
        final Path auditHook = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/LoggingToolAuditHook.java");
        final Path toolRateLimitRequest = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolRateLimitRequest.java");
        final Path toolRateLimitDecision = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolRateLimitDecision.java");
        final Path toolRateLimiter = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolRateLimiter.java");
        final Path rateLimiter = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/InMemoryToolRateLimiter.java");
        final Path mcpConfig = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/config/McpServerConfiguration.java");
        final Path appConfig = tempDir.resolve("src/main/resources/application.yml");
        final Path governanceManifest = tempDir.resolve("src/main/resources/governance-manifest.json");

        assertTrue(Files.exists(client));
        assertTrue(Files.exists(createHandler));
        assertTrue(Files.exists(listHandler));
        assertTrue(Files.exists(updateHandler));
        assertTrue(Files.exists(deleteHandler));
        assertTrue(Files.exists(toolRegistration));
        assertTrue(Files.exists(governance));
        assertTrue(Files.exists(governanceException));
        assertTrue(Files.exists(auditMasking));
        assertTrue(Files.exists(auditEvent));
        assertTrue(Files.exists(auditSink));
        assertTrue(Files.exists(fileAuditSink));
        assertTrue(Files.exists(toolAuthorizer));
        assertTrue(Files.exists(authorizer));
        assertTrue(Files.exists(authorizationRequest));
        assertTrue(Files.exists(springSecurityResolver));
        assertTrue(Files.exists(auditHook));
        assertTrue(Files.exists(toolRateLimitRequest));
        assertTrue(Files.exists(toolRateLimitDecision));
        assertTrue(Files.exists(toolRateLimiter));
        assertTrue(Files.exists(rateLimiter));
        assertTrue(Files.exists(mcpConfig));
        assertTrue(Files.exists(appConfig));
        assertTrue(Files.exists(governanceManifest));

        final String clientContent = Files.readString(client);
        final String createHandlerContent = Files.readString(createHandler);
        final String listHandlerContent = Files.readString(listHandler);
        final String updateHandlerContent = Files.readString(updateHandler);
        final String deleteHandlerContent = Files.readString(deleteHandler);
        final String toolRegistrationContent = Files.readString(toolRegistration);
        final String governanceContent = Files.readString(governance);
        final String governanceExceptionContent = Files.readString(governanceException);
        final String auditMaskingContent = Files.readString(auditMasking);
        final String auditEventContent = Files.readString(auditEvent);
        final String auditSinkContent = Files.readString(auditSink);
        final String fileAuditSinkContent = Files.readString(fileAuditSink);
        final String toolAuthorizerContent = Files.readString(toolAuthorizer);
        final String authorizerContent = Files.readString(authorizer);
        final String authorizationRequestContent = Files.readString(authorizationRequest);
        final String springSecurityResolverContent = Files.readString(springSecurityResolver);
        final String auditHookContent = Files.readString(auditHook);
        final String toolRateLimitRequestContent = Files.readString(toolRateLimitRequest);
        final String toolRateLimitDecisionContent = Files.readString(toolRateLimitDecision);
        final String toolRateLimiterContent = Files.readString(toolRateLimiter);
        final String rateLimiterContent = Files.readString(rateLimiter);
        final String mcpConfigContent = Files.readString(mcpConfig);
        final String appConfigContent = Files.readString(appConfig);
        final String governanceManifestContent = Files.readString(governanceManifest);

        assertTrue(clientContent.contains("case \"createOrder\" -> createOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"listOrders\" -> listOrders(safeInput);"));
        assertTrue(clientContent.contains("case \"updateOrder\" -> updateOrder(safeInput);"));
        assertTrue(clientContent.contains("case \"deleteOrder\" -> deleteOrder(safeInput);"));
        assertTrue(clientContent.contains("RestClient.RequestHeadersSpec<?> request = this.restClient.get().uri(uri);"));
        assertTrue(clientContent.contains("Object responseBody = request.retrieve().body(Object.class);"));
        assertTrue(clientContent.contains("this.restClient.post().uri(uri)"));
        assertTrue(clientContent.contains("this.restClient.put().uri(uri)"));
        assertTrue(clientContent.contains("request.retrieve().toBodilessEntity();"));
        assertTrue(clientContent.contains("new ParameterBinding(\"path.orderId\", \"orderId\", true)"));
        assertTrue(clientContent.contains("new ParameterBinding(\"query.status\", \"status\", false)"));
        assertTrue(clientContent.contains("new BodyField(\"metadata.channel\", false, false, false, false)"));
        assertTrue(clientContent.contains("new BodyField(\"notes\", false, false, false, false)"));
        assertTrue(clientContent.contains("response.put(\"status\", \"NO_CONTENT\")"));
        assertTrue(clientContent.contains("requestFactory.setConnectTimeout(properties.getConnectTimeoutMs())"));
        assertTrue(clientContent.contains("requestFactory.setReadTimeout(properties.getReadTimeoutMs())"));

        assertTrue(createHandlerContent.contains("private final UpstreamApiClient upstreamApiClient;"));
        assertTrue(createHandlerContent.contains("private final ToolInvocationGovernance governance;"));
        assertTrue(createHandlerContent.contains("Map<String, Object> governedInput = governance.beforeInvocation(registration, input);"));
        assertTrue(createHandlerContent.contains("governance.onInvocationSuccess(registration, governedInput, output);"));
        assertTrue(createHandlerContent.contains("governance.onInvocationFailure(registration, governedInput, ex);"));
        assertTrue(createHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"createOrder\", governedInput);"));
        assertTrue(createHandlerContent.contains("List.of(\"creditCardNumber\")"));
        assertTrue(createHandlerContent.contains("\"public\""));
        assertTrue(listHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"listOrders\", governedInput);"));
        assertTrue(updateHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"updateOrder\", governedInput);"));
        assertTrue(deleteHandlerContent.contains("Map<String, Object> output = upstreamApiClient.invoke(\"deleteOrder\", governedInput);"));
        assertTrue(mcpConfigContent.contains("registration.enabled() && registration.exposed()"));

        assertTrue(toolRegistrationContent.contains("boolean enabled"));
        assertTrue(toolRegistrationContent.contains("boolean exposed"));
        assertTrue(toolRegistrationContent.contains("String exposureLevel"));
        assertTrue(toolRegistrationContent.contains("boolean authRequired"));
        assertTrue(toolRegistrationContent.contains("List<String> auditMaskFields"));
        assertTrue(governanceContent.contains("ToolAuthorizationRequest.from(registration, safeInput);"));
        assertTrue(governanceContent.contains("governedInput = authorizationRequest.input();"));
        assertTrue(governanceContent.contains("authorizer.authorize(authorizationRequest);"));
        assertTrue(governanceContent.contains("ToolRateLimitRequest.from(registration, governedInput);"));
        assertTrue(governanceContent.contains("rateLimiter.evaluate(rateLimitRequest);"));
        assertTrue(governanceContent.contains("ToolGovernanceException.rateLimitExceeded("));
        assertTrue(governanceContent.contains("auditHook.onInvocationStart(registration, governedInput);"));
        assertTrue(governanceContent.contains("ToolGovernanceException.disabledOrNotExposed"));
        assertTrue(governanceContent.contains("auditFailureSafely"));
        assertTrue(governanceExceptionContent.contains("enum Reason"));
        assertTrue(governanceExceptionContent.contains("AUTH_REQUIRED"));
        assertTrue(toolAuthorizerContent.contains("default void authorize(ToolAuthorizationRequest request)"));
        assertTrue(toolAuthorizerContent.contains("authorize(request.registration(), request.input())"));
        assertTrue(authorizerContent.contains("ToolGovernanceException.authenticationRequired"));
        assertTrue(authorizerContent.contains("authorize(ToolAuthorizationRequest.from(registration, input))"));
        assertTrue(authorizerContent.contains("@ConditionalOnMissingBean(ToolAuthorizer.class)"));
        assertTrue(authorizationRequestContent.contains("SpringSecurityAuthenticationResolver.resolve()"));
        assertTrue(authorizationRequestContent.contains("normalizedInput.put(\"auth.subject\", resolvedAuthentication.subject())"));
        assertTrue(springSecurityResolverContent.contains("Class.forName(\"org.springframework.security.core.context.SecurityContextHolder\")"));
        assertTrue(springSecurityResolverContent.contains("record ResolvedAuthentication"));
        assertTrue(auditEventContent.contains("enum Outcome"));
        assertTrue(auditEventContent.contains("START"));
        assertTrue(auditSinkContent.contains("void write(ToolAuditEvent event);"));
        assertTrue(fileAuditSinkContent.contains("ConditionalOnMissingBean"));
        assertTrue(fileAuditSinkContent.contains("generated.mcp.governance.audit.sink.file-path"));
        assertTrue(fileAuditSinkContent.contains("Files.writeString"));
        assertTrue(auditHookContent.contains("AuditMasking.maskInput"));
        assertTrue(auditHookContent.contains("ToolAuditEvent.Outcome.FAILURE"));
        assertTrue(auditHookContent.contains("auditSink.write(event)"));
        assertTrue(auditHookContent.contains("@ConditionalOnMissingBean(ToolAuditHook.class)"));
        assertTrue(toolRateLimitRequestContent.contains("public static ToolRateLimitRequest from"));
        assertTrue(toolRateLimitRequestContent.contains("resolveSubject"));
        assertTrue(toolRateLimitDecisionContent.contains("ToolRateLimitDecision allow"));
        assertTrue(toolRateLimitDecisionContent.contains("ToolRateLimitDecision deny"));
        assertTrue(toolRateLimiterContent.contains("ToolRateLimitDecision evaluate(ToolRateLimitRequest request);"));
        assertTrue(toolRateLimiterContent.contains("ToolRateLimitRequest.from"));
        assertTrue(auditMaskingContent.contains("applyPathMask"));
        assertTrue(rateLimiterContent.contains("public ToolRateLimitDecision evaluate(ToolRateLimitRequest request)"));
        assertTrue(rateLimiterContent.contains("ToolRateLimitDecision.deny"));
        assertTrue(rateLimiterContent.contains("ToolRateLimitDecision.allow"));
        assertTrue(rateLimiterContent.contains("@ConditionalOnMissingBean(ToolRateLimiter.class)"));
        assertTrue(toolRateLimiterContent.contains("ToolGovernanceException.rateLimitExceeded"));

        assertTrue(appConfigContent.contains("generated:"));
        assertTrue(appConfigContent.contains("upstream:"));
        assertTrue(appConfigContent.contains("governance:"));
        assertTrue(appConfigContent.contains("enforcement-mode: basic-hooks"));
        assertTrue(appConfigContent.contains("audit:"));
        assertTrue(appConfigContent.contains("sink:"));
        assertTrue(appConfigContent.contains("file-path: target/generated-mcp-audit/audit-events.jsonl"));
        assertTrue(appConfigContent.contains("base-url: http://localhost:8080"));
        assertTrue(appConfigContent.contains("connect-timeout-ms: 1000"));
        assertTrue(appConfigContent.contains("read-timeout-ms: 3000"));
        assertTrue(governanceManifestContent.contains("\"schemaVersion\": \"governance-manifest-v1\""));
        assertTrue(governanceManifestContent.contains("\"sourceType\": \"openapi\""));
        assertTrue(governanceManifestContent.contains("\"operationId\": \"createOrder\""));
        assertTrue(governanceManifestContent.contains("\"toolName\": \"createOrder\""));
        assertTrue(governanceManifestContent.contains("\"exposedName\": \"createOrder\""));
        assertTrue(governanceManifestContent.contains("\"authRequired\": true"));
        assertTrue(governanceManifestContent.contains("\"maskFields\": [\"creditCardNumber\"]"));
        assertTrue(governanceManifestContent.contains("\"requestsPerMinute\": 30"));
        assertTrue(governanceManifestContent.contains("\"tags\": [\"orders\"]"));
        assertTrue(governanceManifestContent.contains("\"sources\": [\"requestBody\"]"));
        assertTrue(governanceManifestContent.contains("\"sources\": [\"path\", \"query\"]"));
        assertTrue(governanceManifestContent.indexOf("\"toolName\": \"deleteOrder\"")
                < governanceManifestContent.indexOf("\"toolName\": \"listOrders\""));
    }

    @Test
    void failsClearlyForUnsupportedHttpMethodInGeneratedRuntime() {
        
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        final GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> generator.plan(specWithSingleTool(new ToolDefinition(
                        "updateOrder",
                        "updateOrder",
                        "Update order",
                        "OPTIONS",
                        "/orders/{orderId}",
                        true,
                        List.of("orders"),
                        new InputSchema(List.of(
                                new SchemaField("path.orderId", "string", true, "", "path")
                        )),
                        new OutputSchema("application/json", "object", ""),
                        new ExposurePolicy(true, "public"),
                        new SecurityPolicy(false),
                        new AuditPolicy(false, List.of()),
                        new RateLimitPolicy(null)
                ))));

        assertTrue(ex.getMessage().contains("unsupported HTTP method"));
        assertTrue(ex.getMessage().contains("Supported in this iteration: GET, POST, PUT, PATCH, DELETE"));
    }

    @Test
    void failsClearlyForUnsupportedRequestBodyMethodInGeneratedRuntime() {
        
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        final GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> generator.plan(specWithSingleTool(new ToolDefinition(
                        "deleteOrder",
                        "deleteOrder",
                        "Delete order",
                        "DELETE",
                        "/orders/{orderId}",
                        true,
                        List.of("orders"),
                        new InputSchema(List.of(
                                new SchemaField("path.orderId", "string", true, "", "path"),
                                new SchemaField("reason", "string", false, "", "requestBody")
                        )),
                        new OutputSchema("", "none", ""),
                        new ExposurePolicy(true, "public"),
                        new SecurityPolicy(false),
                        new AuditPolicy(false, List.of()),
                        new RateLimitPolicy(null)
                ))));

        assertTrue(ex.getMessage().contains("uses requestBody with HTTP method DELETE"));
        assertTrue(ex.getMessage().contains("Supported requestBody HTTP methods: POST, PUT, PATCH"));
    }

    @Test
    void generatesHeaderBindingsUsingCanonicalFallbackWireName() throws Exception {
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        generator.generate(specWithSingleTool(new ToolDefinition(
                "listOrders",
                "listOrders",
                "List orders",
                "GET",
                "/orders",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("header.x_request_id", "string", false, "", "header")
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        )), tempDir);

        Path client = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");
        String clientContent = Files.readString(client);

        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_request_id\", \"x-request-id\", false)"));
        assertTrue(clientContent.contains("applyHeaders(request, outboundHeaders);"));
        assertTrue(clientContent.contains("request.headers(httpHeaders -> headerBindings.forEach(httpHeaders::set));"));
    }

    @Test
    void preservesExplicitHeaderWireNameInGeneratedClientBindings() throws Exception {
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        generator.generate(specWithSingleTool(new ToolDefinition(
                "getOrder",
                "getOrder",
                "Get order",
                "GET",
                "/orders/{id}",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("path.id", "string", true, "", "path"),
                        new SchemaField("header.x_request_id", "string", true, "", "header", "", "", "X-Request-Id")
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        )), tempDir);

        Path client = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");
        String clientContent = Files.readString(client);

        assertTrue(clientContent.contains("new HeaderBinding(\"header.x_request_id\", \"X-Request-Id\", true)"));
    }

    @Test
    void generatesRootBodyDelegationForTopLevelRequestPayload() throws Exception {
        final SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        generator.generate(specWithSingleTool(new ToolDefinition(
                "submitBatch",
                "submitBatch",
                "Submit batch",
                "POST",
                "/batch",
                true,
                List.of("batch"),
                new InputSchema(List.of(
                        new SchemaField("body", "array<string>", true, "", "requestBody", "", "", "", false, true)
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        )), tempDir);

        Path client = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");
        String clientContent = Files.readString(client);

        assertTrue(clientContent.contains("new BodyField(\"body\", true, false, true, false)"));
        assertTrue(clientContent.contains("BodyPayload bodyPayload = buildRequestBody("));
        assertTrue(clientContent.contains("if (!bodyPayload.hasBody()) {"));
        assertTrue(clientContent.contains("request.contentType(MediaType.APPLICATION_JSON).body(bodyPayload.value()).retrieve()"));
    }

    @Test
    void includesStructuredOutputFieldCommentsWhenOutputSchemaProvidesFields() throws Exception {
        SpringBootMcpProjectGenerator generator = new SpringBootMcpProjectGenerator();

        ToolDefinition tool = new ToolDefinition(
                "patchOrder",
                "patch_order",
                "Patch order",
                "PATCH",
                "/orders/{id}",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("path.id", "string", true, "", "path"),
                        new SchemaField("changes.status", "string", false, "", "requestBody")
                )),
                new OutputSchema(
                        "application/json",
                        "object",
                        "patched",
                        List.of(
                                new SchemaField("id", "string", true, "", "responseBody"),
                                new SchemaField("profile.nickname", "string", false, "", "responseBody"),
                                new SchemaField("events", "array<object>", false, "", "responseBody", "object", ""),
                                new SchemaField("events.item.code", "string", false, "", "responseBody")
                        )
                ),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        );

        GeneratorSpec spec = specWithSingleTool(tool);
        generator.generate(spec, tempDir);

        Path handler = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/PatchOrderToolHandler.java");
        Path client = tempDir.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java");
        String content = Files.readString(handler);
        String clientContent = Files.readString(client);

        assertTrue(content.contains("Output schema inferred from canonical mapping: object"));
        assertTrue(content.contains("id (string, source=responseBody"));
        assertTrue(content.contains("profile.nickname (string, source=responseBody"));
        assertTrue(content.contains("events.item.code (string, source=responseBody"));
        assertTrue(clientContent.contains("this.restClient.patch().uri(uri)"));
        assertTrue(clientContent.contains("new BodyField(\"changes.status\", false, false, false, true)"));
        assertTrue(clientContent.contains("if (field.partialUpdate() && provided) {"));
    }

    private GeneratorSpec specWithCrudTools() {
        final ToolDefinition createOrder = new ToolDefinition(
                "createOrder",
                "createOrder",
                "Create order",
                "POST",
                "/orders",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("customerId", "string", true, "", "requestBody"),
                        new SchemaField("metadata.channel", "string", false, "", "requestBody")
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(true),
                new AuditPolicy(true, List.of("creditCardNumber")),
                new RateLimitPolicy(30)
        );

        final ToolDefinition listOrders = new ToolDefinition(
                "listOrders",
                "listOrders",
                "List orders",
                "GET",
                "/orders/{orderId}",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("path.orderId", "string", true, "", "path"),
                        new SchemaField("query.status", "string", false, "", "query")
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        );

        final ToolDefinition updateOrder = new ToolDefinition(
                "updateOrder",
                "updateOrder",
                "Update order",
                "PUT",
                "/orders/{orderId}",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("path.orderId", "string", true, "", "path"),
                        new SchemaField("notes", "string", false, "", "requestBody")
                )),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        );

        final ToolDefinition deleteOrder = new ToolDefinition(
                "deleteOrder",
                "deleteOrder",
                "Delete order",
                "DELETE",
                "/orders/{orderId}",
                true,
                List.of("orders"),
                new InputSchema(List.of(
                        new SchemaField("path.orderId", "string", true, "", "path")
                )),
                new OutputSchema("", "none", ""),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(false),
                new AuditPolicy(false, List.of()),
                new RateLimitPolicy(null)
        );

        return specWithSingleTool(createOrder, listOrders, updateOrder, deleteOrder);
    }

    private GeneratorSpec specWithSingleTool(ToolDefinition... tools) {
        
        final GeneratorProjectSpec projectSpec = new GeneratorProjectSpec(
                "dev.markozivkovic",
                "order-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated.orders",
                "Order MCP Server",
                "Generated MCP server"
        );

        return new GeneratorSpec(projectSpec, new McpServerSpec("order-mcp-server", "0.1.0", List.of(tools)), "openapi");
    }
}
