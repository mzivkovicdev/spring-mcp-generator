package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class SpringControllerScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void discoversControllerMethodsAndMapsCanonicalModel() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        List<ToolDefinition> tools = scanner.scanControllerClasses(List.of(OrdersController.class));

        assertEquals(2, tools.size());

        Map<String, ToolDefinition> byOperation = tools.stream()
                .collect(Collectors.toMap(ToolDefinition::operationId, Function.identity()));

        ToolDefinition getOrder = byOperation.get("OrdersController.getOrder");
        assertEquals("GET", getOrder.httpMethod());
        assertEquals("/orders/{orderId}", getOrder.path());
        assertEquals("orders_controller_get_order", getOrder.toolName());

        Map<String, SchemaField> getFields = getOrder.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(getFields.containsKey("path.orderId"));
        assertTrue(getFields.containsKey("query.includeHistory"));
        assertTrue(getFields.containsKey("header.x_trace_id"));
        assertEquals("string", getFields.get("path.orderId").type());
        assertEquals("boolean", getFields.get("query.includeHistory").type());
        assertEquals("string", getFields.get("header.x_trace_id").type());
        assertEquals("X-Trace-Id", getFields.get("header.x_trace_id").wireName());
        assertTrue(getFields.get("path.orderId").required());
        assertTrue(!getFields.get("query.includeHistory").required());
        assertTrue(!getFields.get("header.x_trace_id").required());

        ToolDefinition createOrder = byOperation.get("OrdersController.createOrder");
        assertEquals("POST", createOrder.httpMethod());
        assertEquals("/orders", createOrder.path());
        assertEquals("object", createOrder.outputSchema().schemaType());

        Map<String, SchemaField> bodyFields = createOrder.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(bodyFields.containsKey("customerId"));
        assertTrue(bodyFields.containsKey("metadata.channel"));
        assertEquals("requestBody", bodyFields.get("customerId").source());
        assertEquals("requestBody", bodyFields.get("metadata.channel").source());
    }

    @Test
    void detectsDuplicateMappedRoutesAsAmbiguous() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(DuplicateOneController.class, DuplicateTwoController.class)));

        assertTrue(ex.getMessage().contains("Duplicate mapping detected"));
        assertTrue(ex.getMessage().contains("GET /orders/{id}"));
    }

    @Test
    void supportsOverloadedMappedMethodsWithDeterministicOperationIds() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        List<ToolDefinition> tools = scanner.scanControllerClasses(List.of(OverloadedOrdersController.class));
        assertEquals(2, tools.size());
        assertTrue(tools.stream().anyMatch(tool ->
                "OverloadedOrdersController.find__java_lang_string".equals(tool.operationId())
                        && "overloaded_orders_controller_find_java_lang_string".equals(tool.toolName())));
        assertTrue(tools.stream().anyMatch(tool ->
                "OverloadedOrdersController.find__long".equals(tool.operationId())
                        && "overloaded_orders_controller_find_long".equals(tool.toolName())));
    }

    @Test
    void failsClearlyForUnsupportedMultipartPatterns() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(UnsupportedMultipartController.class)));

        assertTrue(ex.getMessage().contains("@RequestPart is unsupported"));
    }

    @Test
    void failsClearlyForAmbiguousMappingAnnotationsOnMethod() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(AmbiguousMappingController.class)));

        assertTrue(ex.getMessage().contains("Ambiguous mapping"));
    }

    @Test
    void failsClearlyForUnsupportedGenericWildcardRequestBody() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(UnsupportedGenericController.class)));

        assertTrue(ex.getMessage().contains("Unsupported generic"));
    }

    @Test
    void analyzeReportContainsSupportedAndUnsupportedOperations() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        SpringControllerScanner.ControllerScanReport report = scanner.analyzeControllerClasses(List.of(MixedSupportController.class));

        assertEquals(2, report.operations().size());
        assertEquals(1, report.supportedTools().size());
        assertEquals("MixedSupportController.list", report.supportedTools().get(0).operationId());

        long unsupportedCount = report.operations().stream().filter(operation -> !operation.supported()).count();
        assertEquals(1, unsupportedCount);
        assertTrue(report.operations().stream()
                .anyMatch(operation -> !operation.supported() && operation.detail().contains("@RequestPart")));
    }

    @Test
    void scansSourceDirectoryAndMapsIntoCanonicalReaderSpec() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("PingController.java"), """
                package demo;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RequestParam;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class PingController {

                    @GetMapping(\"/ping\")
                    public String ping(@RequestParam(name = \"name\", required = false) String name) {
                        return \"ok\";
                    }
                }
                """);

        SpringControllerScanner scanner = new SpringControllerScanner();
        List<ToolDefinition> tools = scanner.scanSourceDirectory(sourceRoot);

        assertEquals(1, tools.size());
        ToolDefinition ping = tools.get(0);
        assertEquals("PingController.ping", ping.operationId());
        assertEquals("GET", ping.httpMethod());
        assertEquals("/ping", ping.path());
        assertEquals("query.name", ping.inputSchema().fields().get(0).name());

        SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader(scanner);
        GeneratorSpec spec = reader.read(sourceRoot, null, defaults());

        assertEquals(defaults(), spec.projectSpec());
        assertEquals(1, spec.mcpServerSpec().tools().size());
        assertEquals("PingController.ping", spec.mcpServerSpec().tools().get(0).operationId());
    }

    @Test
    void supportsPatchMappingWithNestedRequestAndResponseModeling() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        List<ToolDefinition> tools = scanner.scanControllerClasses(List.of(PatchOrdersController.class));

        assertEquals(1, tools.size());
        ToolDefinition patch = tools.get(0);
        assertEquals("PATCH", patch.httpMethod());
        assertEquals("/orders/{id}", patch.path());

        Map<String, SchemaField> inputFields = patch.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(inputFields.containsKey("path.id"));
        assertTrue(inputFields.containsKey("changes.status"));
        assertTrue(!inputFields.get("changes.status").required());

        Map<String, SchemaField> outputFields = patch.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("object", patch.outputSchema().schemaType());
        assertTrue(outputFields.containsKey("id"));
        assertTrue(outputFields.containsKey("profile.nickname"));
        assertEquals("array<object>", outputFields.get("events").type());
    }

    @Test
    void treatsPatchRequestBodyAsPartialUpdateEvenWhenRequestBodyIsMarkedRequired() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        List<ToolDefinition> tools = scanner.scanControllerClasses(List.of(PatchRequiredBodyController.class));
        assertEquals(1, tools.size());

        ToolDefinition patch = tools.get(0);
        Map<String, SchemaField> inputFields = patch.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals("PATCH", patch.httpMethod());
        assertTrue(inputFields.get("path.id").required());
        assertTrue(!inputFields.get("changes.status").required());
        assertTrue(!inputFields.get("changes.reason").required());
    }

    @Test
    void failsClearlyForUnsupportedPatchMapRequestBodyShape() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(UnsupportedPatchMapBodyController.class))
        );

        assertTrue(ex.getMessage().contains("PATCH request body must be an object DTO"));
        assertTrue(ex.getMessage().contains("JSON Patch arrays/maps"));
    }

    @Test
    void failsClearlyForUnsupportedParameterizedResponseFieldType() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(UnsupportedGenericResponseFieldController.class)));

        assertTrue(ex.getMessage().contains("Unsupported parameterized response field type"));
        assertTrue(ex.getMessage().contains("payload"));
    }

    @Test
    void mapsNestedOptionalCollectionsAndMapsInRequestBody() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        List<ToolDefinition> tools = scanner.scanControllerClasses(List.of(RichRequestController.class));
        assertEquals(1, tools.size());

        ToolDefinition tool = tools.get(0);
        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals("map<integer>", fields.get("counters").type());
        assertTrue(fields.get("counters").required());
        assertEquals("array<object>", fields.get("items").type());
        assertTrue(fields.get("items").required());
        assertEquals("map<array<object>>", fields.get("grouped").type());
        assertTrue(fields.get("grouped").required());
        assertEquals("string", fields.get("profile.nickname").type());
        assertTrue(!fields.get("profile.nickname").required());
    }

    @Test
    void failsClearlyForUnsupportedNonStringMapKeyInRequestBody() {
        SpringControllerScanner scanner = new SpringControllerScanner();

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> scanner.scanControllerClasses(List.of(UnsupportedMapKeyController.class))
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

    @RestController
    @RequestMapping("/orders")
    static class OrdersController {

        @GetMapping("/{orderId}")
        public ResponseEntity<OrderResponse> getOrder(
                @PathVariable("orderId") String orderId,
                @RequestParam(name = "includeHistory", required = false) boolean includeHistory,
                @RequestHeader(name = "X-Trace-Id", required = false) String traceId
        ) {
            return ResponseEntity.ok(new OrderResponse());
        }

        @PostMapping
        public ResponseEntity<OrderResponse> createOrder(@RequestBody CreateOrderRequest request) {
            return ResponseEntity.ok(new OrderResponse());
        }
    }

    @RestController
    static class DuplicateOneController {

        @GetMapping("/orders/{id}")
        public String first(@PathVariable("id") String id) {
            return id;
        }
    }

    @RestController
    static class DuplicateTwoController {

        @GetMapping("/orders/{id}")
        public String second(@PathVariable("id") String id) {
            return id;
        }
    }

    @RestController
    @RequestMapping("/overloaded-orders")
    static class OverloadedOrdersController {

        @GetMapping("/{id}")
        public String find(@PathVariable("id") String id) {
            return id;
        }

        @GetMapping("/numeric/{id}")
        public String find(@PathVariable("id") long id) {
            return String.valueOf(id);
        }
    }

    @RestController
    static class UnsupportedMultipartController {

        @PostMapping("/upload")
        public String upload(@RequestPart("file") MultipartFile file) {
            return "ok";
        }
    }

    @RestController
    static class AmbiguousMappingController {

        @GetMapping("/ambiguous")
        @RequestMapping(path = "/ambiguous", method = RequestMethod.GET)
        public String bad() {
            return "bad";
        }
    }

    @RestController
    static class UnsupportedGenericController {

        @PostMapping("/generic")
        public String bad(@RequestBody List<? extends Number> payload) {
            return "bad";
        }
    }

    @RestController
    static class MixedSupportController {

        @GetMapping("/ok")
        public String list(@RequestParam(name = "q", required = false) String q) {
            return "ok";
        }

        @PostMapping("/bad")
        public String upload(@RequestPart("file") MultipartFile file) {
            return "bad";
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

    @RestController
    @RequestMapping("/orders")
    static class PatchOrdersController {

        @PatchMapping("/{id}")
        public ResponseEntity<PatchOrderResponse> patch(
                @PathVariable("id") String id,
                @RequestBody PatchOrderRequest request
        ) {
            return ResponseEntity.ok(new PatchOrderResponse());
        }
    }

    static class PatchOrderRequest {
        Changes changes;
    }

    static class Changes {
        String status;
    }

    static class PatchOrderResponse {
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

    @RestController
    @RequestMapping("/orders")
    static class PatchRequiredBodyController {

        @PatchMapping("/{id}")
        public String patch(
                @PathVariable("id") String id,
                @RequestBody(required = true) RequiredPatchRequest request
        ) {
            return "ok";
        }
    }

    static class RequiredPatchRequest {
        RequiredChanges changes;
    }

    static class RequiredChanges {
        String status;
        String reason;
    }

    @RestController
    @RequestMapping("/orders")
    static class UnsupportedPatchMapBodyController {

        @PatchMapping("/{id}")
        public String patch(
                @PathVariable("id") String id,
                @RequestBody Map<String, Object> patch
        ) {
            return "bad";
        }
    }

    @RestController
    static class UnsupportedGenericResponseFieldController {

        @GetMapping("/generic-response")
        public GenericResponseEnvelope read() {
            return new GenericResponseEnvelope();
        }
    }

    static class GenericResponseEnvelope {
        GenericWrapper<String> payload;
    }

    static class GenericWrapper<T> {
        T value;
    }

    @RestController
    static class RichRequestController {

        @PostMapping("/rich")
        public ResponseEntity<OrderResponse> create(@RequestBody RichRequest payload) {
            return ResponseEntity.ok(new OrderResponse());
        }
    }

    static class RichRequest {
        Map<String, Integer> counters;
        List<AuditEvent> items;
        Map<String, List<AuditEvent>> grouped;
        Optional<Profile> profile;
    }

    @RestController
    static class UnsupportedMapKeyController {

        @PostMapping("/invalid-map")
        public String create(@RequestBody Map<Integer, String> payload) {
            return "bad";
        }
    }
}
