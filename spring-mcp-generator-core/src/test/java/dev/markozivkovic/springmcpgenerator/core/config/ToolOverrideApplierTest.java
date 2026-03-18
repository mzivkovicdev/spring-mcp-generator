package dev.markozivkovic.springmcpgenerator.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class ToolOverrideApplierTest {

    @Test
    void appliesMetadataOverridesDeterministically() {
        ToolDefinition base = baseTool("createOrder", "create_order");
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        List.of(new GeneratorOverrides.ToolOverride(
                                "createOrder",
                                true,
                                "create_order_custom",
                                "Custom description",
                                List.of("custom", "orders"),
                                new ExposurePolicy(false, "internal"),
                                new SecurityPolicy(true),
                                new AuditPolicy(true, List.of("customerId")),
                                new RateLimitPolicy(25)
                        ))
                )
        );

        List<ToolDefinition> result = new ToolOverrideApplier().apply(List.of(base), overrides);

        assertEquals(1, result.size());
        ToolDefinition tool = result.get(0);
        assertEquals("create_order_custom", tool.toolName());
        assertEquals("Custom description", tool.description());
        assertEquals(List.of("custom", "orders"), tool.tags());
        assertTrue(tool.securityPolicy().authenticated());
        assertTrue(tool.auditPolicy().enabled());
        assertEquals(List.of("customerId"), tool.auditPolicy().maskFields());
        assertEquals(25, tool.rateLimitPolicy().requestsPerMinute());
        assertTrue(!tool.exposurePolicy().exposed());
        assertEquals("internal", tool.exposurePolicy().level());
    }

    @Test
    void failsOnInvalidAuditMaskFieldReference() {
        ToolDefinition base = baseTool("createOrder", "create_order");
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        List.of(new GeneratorOverrides.ToolOverride(
                                "createOrder",
                                true,
                                null,
                                null,
                                List.of(),
                                ExposurePolicy.defaultPolicy(),
                                SecurityPolicy.defaultPolicy(),
                                new AuditPolicy(true, List.of("doesNotExist")),
                                RateLimitPolicy.defaultPolicy()
                        ))
                )
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new ToolOverrideApplier().apply(List.of(base), overrides));
        assertTrue(ex.getMessage().contains("audit.maskFields"));
    }

    @Test
    void keepsBaseGovernanceMetadataWhenOverrideOnlyRenamesTool() {
        ToolDefinition base = new ToolDefinition(
                "createOrder",
                "create_order",
                "desc",
                "POST",
                "/orders",
                true,
                List.of("orders", "write"),
                new InputSchema(List.of(new SchemaField("customerId", "string", true, "", "requestBody"))),
                new OutputSchema("application/json", "object", ""),
                new ExposurePolicy(false, "internal"),
                new SecurityPolicy(true),
                new AuditPolicy(true, List.of("customerId")),
                new RateLimitPolicy(10)
        );
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        List.of(new GeneratorOverrides.ToolOverride(
                                "createOrder",
                                null,
                                "create_order_alias",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null
                        ))
                )
        );

        List<ToolDefinition> result = new ToolOverrideApplier().apply(List.of(base), overrides);

        assertEquals(1, result.size());
        ToolDefinition tool = result.get(0);
        assertEquals("create_order_alias", tool.toolName());
        assertEquals(List.of("orders", "write"), tool.tags());
        assertTrue(!tool.exposurePolicy().exposed());
        assertEquals("internal", tool.exposurePolicy().level());
        assertTrue(tool.authRequired());
        assertTrue(tool.auditPolicy().enabled());
        assertEquals(List.of("customerId"), tool.auditPolicy().maskFields());
        assertEquals(10, tool.rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void failsWhenOverridesProduceDuplicateEffectiveToolNames() {
        ToolDefinition create = baseTool("createOrder", "create_order");
        ToolDefinition delete = baseTool("deleteOrder", "delete_order");
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        List.of(
                                new GeneratorOverrides.ToolOverride(
                                        "createOrder",
                                        true,
                                        "orders_write",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null
                                ),
                                new GeneratorOverrides.ToolOverride(
                                        "deleteOrder",
                                        true,
                                        "orders_write",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null
                                )
                        )
                )
        );

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new ToolOverrideApplier().apply(List.of(create, delete), overrides)
        );
        assertTrue(ex.getMessage().contains("Duplicate tool names after overrides"));
    }

    @Test
    void validatesUnknownOverrideReferences() {
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        List.of(new GeneratorOverrides.ToolOverride(
                                "doesNotExist",
                                true,
                                null,
                                null,
                                List.of(),
                                ExposurePolicy.defaultPolicy(),
                                SecurityPolicy.defaultPolicy(),
                                AuditPolicy.defaultPolicy(),
                                RateLimitPolicy.defaultPolicy()
                        ))
                )
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new ToolOverrideApplier().validateOverrideReferences(Set.of("createOrder"), overrides));
        assertTrue(ex.getMessage().contains("unknown operationId"));
    }

    @Test
    void appliesDefaultsThenToolNameThenOperationIdOverrides() {
        ToolDefinition base = baseTool("createOrder", "create_order");
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        new GeneratorOverrides.ToolDefaults(
                                true,
                                List.of("global"),
                                new ExposurePolicy(false, "internal"),
                                new SecurityPolicy(true),
                                null,
                                null
                        ),
                        GeneratorOverrides.ToolSelection.empty(),
                        List.of(
                                new GeneratorOverrides.ToolOverride(
                                        null,
                                        "create_order",
                                        null,
                                        "create_order_from_name",
                                        null,
                                        List.of("tool-name"),
                                        null,
                                        null,
                                        null,
                                        new RateLimitPolicy(20)
                                ),
                                new GeneratorOverrides.ToolOverride(
                                        "createOrder",
                                        null,
                                        null,
                                        "create_order_from_operation",
                                        "operation override description",
                                        List.of("operation"),
                                        null,
                                        null,
                                        null,
                                        new RateLimitPolicy(30)
                                )
                        )
                )
        );

        List<ToolDefinition> result = new ToolOverrideApplier().apply(List.of(base), overrides);

        assertEquals(1, result.size());
        ToolDefinition resolved = result.get(0);
        assertEquals("create_order_from_operation", resolved.toolName());
        assertEquals("operation override description", resolved.description());
        assertEquals(List.of("operation"), resolved.tags());
        assertEquals("internal", resolved.exposurePolicy().level());
        assertTrue(resolved.authRequired());
        assertEquals(30, resolved.rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void appliesSelectionIncludeExcludeDeterministically() {
        ToolDefinition create = baseTool("createOrder", "create_order");
        ToolDefinition list = baseTool("listOrders", "list_orders");
        ToolDefinition delete = baseTool("deleteOrder", "delete_order");
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        GeneratorOverrides.ToolDefaults.empty(),
                        new GeneratorOverrides.ToolSelection(
                                List.of("createOrder"),
                                List.of("list_orders"),
                                List.of(),
                                List.of("create_order")
                        ),
                        List.of()
                )
        );

        List<ToolDefinition> result = new ToolOverrideApplier().apply(List.of(create, list, delete), overrides);

        assertEquals(1, result.size());
        assertEquals("listOrders", result.get(0).operationId());
    }

    @Test
    void validatesUnknownToolNameSelectors() {
        GeneratorOverrides overrides = new GeneratorOverrides(
                GeneratorOverrides.GeneratorProjectOverrides.empty(),
                new GeneratorOverrides.McpOverrides(
                        GeneratorOverrides.McpServerOverrides.empty(),
                        GeneratorOverrides.ToolDefaults.empty(),
                        GeneratorOverrides.ToolSelection.empty(),
                        List.of(new GeneratorOverrides.ToolOverride(
                                null,
                                "missing_tool",
                                true,
                                null,
                                null,
                                List.of(),
                                ExposurePolicy.defaultPolicy(),
                                SecurityPolicy.defaultPolicy(),
                                AuditPolicy.defaultPolicy(),
                                RateLimitPolicy.defaultPolicy()
                        ))
                )
        );

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new ToolOverrideApplier().validateOverrideReferences(
                        Set.of("createOrder"),
                        Set.of("create_order"),
                        overrides
                ));
        assertTrue(ex.getMessage().contains("unknown toolName"));
    }

    private ToolDefinition baseTool(String operationId, String toolName) {
        return new ToolDefinition(
                operationId,
                toolName,
                "desc",
                "POST",
                "/orders",
                true,
                List.of("orders"),
                new InputSchema(List.of(new SchemaField("customerId", "string", true, "", "requestBody"))),
                new OutputSchema("application/json", "object", ""),
                ExposurePolicy.defaultPolicy(),
                SecurityPolicy.defaultPolicy(),
                AuditPolicy.defaultPolicy(),
                RateLimitPolicy.defaultPolicy()
        );
    }
}
