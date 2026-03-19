package dev.markozivkovic.springmcpgenerator.scannerservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;
import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpToolService;

class ServiceMethodScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void discoversServiceMethodsAndMapsCanonicalModel() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        List<ToolDefinition> tools = scanner.scanServiceClasses(List.of(OrdersService.class));

        assertEquals(3, tools.size());

        Map<String, ToolDefinition> byOperation = tools.stream()
                .collect(Collectors.toMap(ToolDefinition::operationId, Function.identity()));

        ToolDefinition getOrder = byOperation.get("OrdersService.getOrder");
        assertEquals("POST", getOrder.httpMethod());
        assertEquals("/services/orders_service_get_order", getOrder.path());
        assertEquals("orders_service_get_order", getOrder.toolName());

        Map<String, SchemaField> getFields = getOrder.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals(2, getFields.size());
        assertTrue(getFields.values().stream().anyMatch(field -> field.type().equals("string") && field.required()));
        assertTrue(getFields.values().stream().anyMatch(field -> field.type().equals("boolean") && field.required()));

        ToolDefinition createOrder = byOperation.get("OrdersService.createOrder");
        assertTrue(createOrder.inputSchema().fields().stream().anyMatch(field -> field.name().endsWith(".customerId")));
        assertTrue(createOrder.inputSchema().fields().stream().anyMatch(field -> field.name().endsWith(".metadata.channel")));
        assertTrue(createOrder.inputSchema().fields().stream()
                .anyMatch(field -> field.type().equals("string") && !field.required()));
        assertEquals("object", createOrder.outputSchema().schemaType());
        assertTrue(createOrder.outputSchema().fields().stream().anyMatch(field -> field.name().equals("id")));
        assertTrue(createOrder.outputSchema().fields().stream().anyMatch(field -> "responseBody".equals(field.source())));

        ToolDefinition archive = byOperation.get("OrdersService.archiveOrder");
        assertEquals("none", archive.outputSchema().schemaType());
        assertEquals("", archive.outputSchema().contentType());
    }

    @Test
    void supportsOverloadedMethodsWithDeterministicOperationIds() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        List<ToolDefinition> tools = scanner.scanServiceClasses(List.of(OverloadedService.class));
        assertEquals(2, tools.size());
        assertTrue(tools.stream().anyMatch(tool ->
                "OverloadedService.find__java_lang_string".equals(tool.operationId())
                        && "overloaded_service_find_java_lang_string".equals(tool.toolName())));
        assertTrue(tools.stream().anyMatch(tool ->
                "OverloadedService.find__long".equals(tool.operationId())
                        && "overloaded_service_find_long".equals(tool.toolName())));
    }

    @Test
    void failsClearlyForUnsupportedAsyncReturnType() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(UnsupportedAsyncService.class)));

        assertTrue(ex.getMessage().contains("Async/reactive return types are unsupported"));
    }

    @Test
    void analyzeReportContainsExposedNotExposedAndUnsupportedMethods() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        ServiceMethodScanner.ServiceScanReport report = scanner.analyzeServiceClasses(List.of(MixedSupportService.class));

        assertEquals(3, report.methods().size());
        assertEquals(1, report.supportedTools().size());
        assertEquals("MixedSupportService.ok", report.supportedTools().get(0).operationId());

        long unsupportedCount = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                .count();
        assertEquals(1, unsupportedCount);
        assertTrue(report.methods().stream()
                .anyMatch(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED
                        && method.detail().contains("Infrastructure parameter type")));
        assertTrue(report.methods().stream()
                .anyMatch(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED
                        && method.detail().contains("not annotated with @McpTool")));
        assertTrue(report.methods().stream()
                .anyMatch(method -> method.status() == ServiceMethodScanner.MethodStatus.EXPOSED));
    }

    @Test
    void mapsAnnotationMetadataIntoToolDefinition() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        List<ToolDefinition> tools = scanner.scanServiceClasses(List.of(AnnotatedMetadataService.class));

        assertEquals(1, tools.size());
        ToolDefinition tool = tools.get(0);
        assertEquals("create_invoice", tool.toolName());
        assertEquals("Create invoice operation", tool.description());
        assertEquals(List.of("AnnotatedMetadataService", "service", "billing", "internal", "write"), tool.tags());
    }

    @Test
    void failsForInvalidAnnotatedToolName() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(InvalidAnnotationNameService.class)));

        assertTrue(ex.getMessage().contains("Invalid @McpTool(name)"));
    }

    @Test
    void scansSourceDirectoryAndMapsIntoCanonicalReaderSpec() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("BillingService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class BillingService {

                    @McpTool
                    public Receipt charge(ChargeRequest request) {
                        return new Receipt();
                    }
                }

                class ChargeRequest {
                    String customerId;
                    Metadata metadata;
                }

                class Metadata {
                    String channel;
                }

                class Receipt {
                    String id;
                }
                """);

        ServiceMethodScanner scanner = new ServiceMethodScanner();
        List<ToolDefinition> tools = scanner.scanSourceDirectory(sourceRoot);

        assertEquals(1, tools.size());
        ToolDefinition charge = tools.get(0);
        assertEquals("BillingService.charge", charge.operationId());
        assertEquals("POST", charge.httpMethod());
        assertEquals("/services/billing_service_charge", charge.path());
        assertTrue(charge.inputSchema().fields().stream().anyMatch(field -> field.name().equals("request.customerId")));
        assertTrue(charge.inputSchema().fields().stream().anyMatch(field -> field.name().equals("request.metadata.channel")));

        SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader(scanner, "source", true);
        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());

        assertEquals(defaults(), spec.projectSpec());
        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("BillingService.charge", spec.mcpServerSpec().tools().get(0).operationId());
    }

    @Test
    void mapsNestedAndCollectionReturnTypesIntoOutputFields() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        List<ToolDefinition> tools = scanner.scanServiceClasses(List.of(RichOutputService.class));
        assertEquals(1, tools.size());

        ToolDefinition tool = tools.get(0);
        assertEquals("object", tool.outputSchema().schemaType());
        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(outputFields.containsKey("profile.nickname"));
        assertTrue(outputFields.containsKey("events"));
        assertEquals("array<object>", outputFields.get("events").type());
        assertTrue(outputFields.containsKey("events.item.code"));
    }

    @Test
    void failsClearlyForUnsupportedParameterizedResponseFieldType() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(UnsupportedGenericResponseFieldService.class)));

        assertTrue(ex.getMessage().contains("Unsupported parameterized response field type"));
        assertTrue(ex.getMessage().contains("payload"));
    }

    @Test
    void mapsNestedOptionalCollectionsAndMapsInServiceArguments() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        List<ToolDefinition> tools = scanner.scanServiceClasses(List.of(RichInputService.class));
        assertEquals(1, tools.size());

        ToolDefinition tool = tools.get(0);
        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        SchemaField counters = inputFields.values().stream()
                .filter(field -> field.name().endsWith(".counters"))
                .findFirst()
                .orElseThrow();
        SchemaField items = inputFields.values().stream()
                .filter(field -> field.name().endsWith(".items"))
                .findFirst()
                .orElseThrow();
        SchemaField grouped = inputFields.values().stream()
                .filter(field -> field.name().endsWith(".grouped"))
                .findFirst()
                .orElseThrow();
        SchemaField channel = inputFields.values().stream()
                .filter(field -> field.name().endsWith(".metadata.channel"))
                .findFirst()
                .orElseThrow();

        assertEquals("map<integer>", counters.type());
        assertTrue(counters.required());
        assertEquals("array<object>", items.type());
        assertEquals("map<array<object>>", grouped.type());
        assertEquals("string", channel.type());
        assertTrue(!channel.required());
    }

    @Test
    void failsClearlyForUnsupportedNonStringMapKeyInServiceArguments() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(UnsupportedMapKeyService.class))
        );

        assertTrue(ex.getMessage().contains("Unsupported map key type"));
        assertTrue(ex.getMessage().contains("Supported map keys: String"));
    }

    private GeneratorProjectSpec defaults() {
        return new GeneratorProjectSpec(
                "dev.markozivkovic",
                "generated-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated",
                "Generated MCP Server",
                "Generated project"
        );
    }

    @Service
    static class OrdersService {

        @McpTool
        public OrderResponse getOrder(String orderId, boolean includeHistory) {
            return new OrderResponse();
        }

        @McpTool
        public OrderResponse createOrder(CreateOrderRequest request, java.util.Optional<String> traceId) {
            return new OrderResponse();
        }

        @McpTool
        public void archiveOrder(String orderId) {
        }
    }

    @Service
    static class OverloadedService {

        @McpTool
        public String find(String id) {
            return id;
        }

        @McpTool
        public String find(long id) {
            return String.valueOf(id);
        }
    }

    @Service
    static class UnsupportedAsyncService {

        @McpTool
        public CompletionStage<String> fetch(String id) {
            return null;
        }
    }

    @Service
    static class MixedSupportService {

        @McpTool
        public String ok(String name) {
            return name;
        }

        @McpTool
        public String bad(ApplicationContext context) {
            return context.getApplicationName();
        }

        public String helper(String value) {
            return value;
        }
    }

    @Service
    @McpToolService(tags = {"billing", "internal"})
    static class AnnotatedMetadataService {

        @McpTool(name = "create_invoice", description = "Create invoice operation", tags = {"write"})
        public String create(String customerId) {
            return customerId;
        }
    }

    @Service
    static class InvalidAnnotationNameService {

        @McpTool(name = "Create Invoice")
        public String create(String customerId) {
            return customerId;
        }
    }

    @Service
    static class RichOutputService {

        @McpTool
        public RichOrderResponse read(String id) {
            return new RichOrderResponse();
        }
    }

    static class CreateOrderRequest {
        String customerId;
        Metadata metadata;
    }

    static class Metadata {
        String channel;
    }

    static class OrderResponse {
        String id;
    }

    static class RichOrderResponse {
        String id;
        Profile profile;
        List<AuditEvent> events;
    }

    static class Profile {
        String nickname;
    }

    static class AuditEvent {
        String code;
    }

    @Service
    static class UnsupportedGenericResponseFieldService {

        @McpTool
        public GenericServiceEnvelope read(String id) {
            return new GenericServiceEnvelope();
        }
    }

    static class GenericServiceEnvelope {
        GenericServiceWrapper<String> payload;
    }

    static class GenericServiceWrapper<T> {
        T value;
    }

    @Service
    static class RichInputService {

        @McpTool
        public String create(RichArgument payload) {
            return "ok";
        }
    }

    static class RichArgument {
        Map<String, Integer> counters;
        List<AuditEvent> items;
        Map<String, List<AuditEvent>> grouped;
        Optional<Metadata> metadata;
    }

    @Service
    static class UnsupportedMapKeyService {

        @McpTool
        public String create(Map<Integer, String> payload) {
            return "bad";
        }
    }
}
