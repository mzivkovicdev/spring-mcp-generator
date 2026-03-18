package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

class ServiceAnalysisExportMapperTest {

    @Test
    void mapsServiceAnalysisIntoDeterministicExportModel() {
        ServiceMethodScanner.ServiceMethodAnalysis unsupported = new ServiceMethodScanner.ServiceMethodAnalysis(
                "demo.BillingService",
                "public java.lang.String demo.BillingService.bad()",
                "BillingService.bad",
                "billing_service_bad",
                "POST",
                "/services/billing_service_bad",
                ServiceMethodScanner.MethodStatus.UNSUPPORTED,
                "Unsupported return shape",
                List.of(),
                null
        );
        ServiceMethodScanner.ServiceMethodAnalysis notExposed = new ServiceMethodScanner.ServiceMethodAnalysis(
                "demo.BillingService",
                "public java.lang.String demo.BillingService.helper()",
                "BillingService.helper",
                "billing_service_helper",
                "POST",
                "/services/billing_service_helper",
                ServiceMethodScanner.MethodStatus.NOT_EXPOSED,
                "Method is not annotated with @McpTool.",
                List.of(),
                null
        );
        ServiceMethodScanner.ServiceMethodAnalysis exposed = new ServiceMethodScanner.ServiceMethodAnalysis(
                "demo.AccountService",
                "public java.lang.String demo.AccountService.create(java.lang.String)",
                "AccountService.create",
                "account_service_create",
                "POST",
                "/services/account_service_create",
                ServiceMethodScanner.MethodStatus.EXPOSED,
                "Method is eligible for MCP exposure.",
                List.of(new SchemaField("request.name", "string", true, "", "argument")),
                new OutputSchema("application/json", "object", "ok", List.of(
                        new SchemaField("id", "string", true, "", "responseBody")
                ))
        );

        ToolDefinition exposedTool = new ToolDefinition(
                "AccountService.create",
                "account_service_create",
                "create",
                "POST",
                "/services/account_service_create",
                true,
                List.of("service", "write"),
                new InputSchema(List.of(new SchemaField("request.name", "string", true, "", "argument"))),
                new OutputSchema("application/json", "object", "ok", List.of(
                        new SchemaField("id", "string", true, "", "responseBody")
                )),
                new ExposurePolicy(true, "public"),
                new SecurityPolicy(true),
                new AuditPolicy(true, List.of("request.name")),
                new RateLimitPolicy(15)
        );

        ServiceMethodScanner.ServiceScanReport report = new ServiceMethodScanner.ServiceScanReport(
                List.of(unsupported, exposed, notExposed),
                List.of(exposedTool)
        );

        Map<String, Object> export = ServiceAnalysisExportMapper.map(report, "/input", "source", 2);

        assertEquals("analysis-export-v1", export.get("schemaVersion"));
        assertEquals("service", export.get("analysisType"));

        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) export.get("summary");
        assertEquals(1L, summary.get("exposed"));
        assertEquals(1L, summary.get("notExposed"));
        assertEquals(1L, summary.get("unsupported"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> methods = (List<Map<String, Object>>) export.get("methods");
        assertEquals("demo.AccountService", methods.get(0).get("serviceClass"));
        assertEquals("demo.BillingService", methods.get(1).get("serviceClass"));
        assertEquals("demo.BillingService", methods.get(2).get("serviceClass"));

        @SuppressWarnings("unchecked")
        Map<String, Object> governance = (Map<String, Object>) methods.get(0).get("governance");
        assertNotNull(governance);
        assertEquals(true, governance.get("authRequired"));
        @SuppressWarnings("unchecked")
        Map<String, Object> outputSchema = (Map<String, Object>) methods.get(0).get("outputSchema");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> outputFields = (List<Map<String, Object>>) outputSchema.get("fields");
        assertEquals(1, outputFields.size());
        assertEquals("id", outputFields.get(0).get("name"));
        assertNull(methods.get(1).get("governance"));
        assertNull(methods.get(2).get("governance"));
    }

    @Test
    void serializesServiceExportDeterministically() {
        ServiceMethodScanner.ServiceMethodAnalysis exposed = new ServiceMethodScanner.ServiceMethodAnalysis(
                "demo.Service",
                "public java.lang.String demo.Service.run()",
                "Service.run",
                "service_run",
                "POST",
                "/services/service_run",
                ServiceMethodScanner.MethodStatus.EXPOSED,
                "Method is eligible for MCP exposure.",
                List.of(),
                new OutputSchema("application/json", "object", "ok")
        );
        ServiceMethodScanner.ServiceScanReport report = new ServiceMethodScanner.ServiceScanReport(
                List.of(exposed),
                List.of(new ToolDefinition(
                        "Service.run",
                        "service_run",
                        "run",
                        "POST",
                        "/services/service_run",
                        new InputSchema(List.of()),
                        new OutputSchema("application/json", "object", "ok"),
                        null
                ))
        );

        Map<String, Object> model = ServiceAnalysisExportMapper.map(report, "/input", "source", 1);
        String first = DeterministicJsonWriter.writeObject(model);
        String second = DeterministicJsonWriter.writeObject(model);

        assertEquals(first, second);
        assertTrue(first.contains("\"analysisType\": \"service\""));
        assertTrue(first.contains("\"status\": \"EXPOSED\""));
    }
}
