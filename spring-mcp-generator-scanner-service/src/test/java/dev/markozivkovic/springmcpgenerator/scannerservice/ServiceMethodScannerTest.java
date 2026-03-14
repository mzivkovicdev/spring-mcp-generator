package dev.markozivkovic.springmcpgenerator.scannerservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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

        ToolDefinition archive = byOperation.get("OrdersService.archiveOrder");
        assertEquals("none", archive.outputSchema().schemaType());
        assertEquals("", archive.outputSchema().contentType());
    }

    @Test
    void detectsOverloadedMethodsAsAmbiguousToolIdentities() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(OverloadedService.class)));

        assertTrue(ex.getMessage().contains("Duplicate operation identity"));
        assertTrue(ex.getMessage().contains("OverloadedService.find"));
    }

    @Test
    void failsClearlyForUnsupportedAsyncReturnType() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanServiceClasses(List.of(UnsupportedAsyncService.class)));

        assertTrue(ex.getMessage().contains("Async/reactive return types are unsupported"));
    }

    @Test
    void analyzeReportContainsSupportedAndUnsupportedMethods() {
        ServiceMethodScanner scanner = new ServiceMethodScanner();

        ServiceMethodScanner.ServiceScanReport report = scanner.analyzeServiceClasses(List.of(MixedSupportService.class));

        assertEquals(2, report.methods().size());
        assertEquals(1, report.supportedTools().size());
        assertEquals("MixedSupportService.ok", report.supportedTools().get(0).operationId());

        long unsupportedCount = report.methods().stream().filter(method -> !method.supported()).count();
        assertEquals(1, unsupportedCount);
        assertTrue(report.methods().stream()
                .anyMatch(method -> !method.supported() && method.detail().contains("Infrastructure parameter type")));
    }

    @Test
    void scansSourceDirectoryAndMapsIntoCanonicalReaderSpec() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("BillingService.java"), """
                package demo;

                import org.springframework.stereotype.Service;

                @Service
                public class BillingService {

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

        public OrderResponse getOrder(String orderId, boolean includeHistory) {
            return new OrderResponse();
        }

        public OrderResponse createOrder(CreateOrderRequest request, java.util.Optional<String> traceId) {
            return new OrderResponse();
        }

        public void archiveOrder(String orderId) {
        }
    }

    @Service
    static class OverloadedService {

        public String find(String id) {
            return id;
        }

        public String find(long id) {
            return String.valueOf(id);
        }
    }

    @Service
    static class UnsupportedAsyncService {

        public CompletionStage<String> fetch(String id) {
            return null;
        }
    }

    @Service
    static class MixedSupportService {

        public String ok(String name) {
            return name;
        }

        public String bad(ApplicationContext context) {
            return context.getApplicationName();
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
}
