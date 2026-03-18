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
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

class ControllerAnalysisExportMapperTest {

    @Test
    void mapsControllerAnalysisIntoDeterministicExportModel() {
        SpringControllerScanner.ControllerMethodAnalysis unsupported = new SpringControllerScanner.ControllerMethodAnalysis(
                "demo.BController",
                "public java.lang.String demo.BController.fail()",
                "BController.fail",
                "b_controller_fail",
                "GET",
                "/b/fail",
                false,
                "Unsupported test shape",
                List.of(),
                null
        );
        SpringControllerScanner.ControllerMethodAnalysis supported = new SpringControllerScanner.ControllerMethodAnalysis(
                "demo.AController",
                "public java.lang.String demo.AController.read(java.lang.String)",
                "AController.read",
                "a_controller_read",
                "GET",
                "/a/read",
                true,
                "SUPPORTED",
                List.of(new SchemaField("query.token", "string", true, "", "query")),
                new OutputSchema("application/json", "object", "ok", List.of(
                        new SchemaField("id", "string", true, "", "responseBody")
                ))
        );

        ToolDefinition supportedTool = new ToolDefinition(
                "AController.read",
                "a_controller_read",
                "read",
                "GET",
                "/a/read",
                true,
                List.of("api", "internal"),
                new InputSchema(List.of(new SchemaField("query.token", "string", true, "", "query"))),
                new OutputSchema("application/json", "object", "ok", List.of(
                        new SchemaField("id", "string", true, "", "responseBody")
                )),
                new ExposurePolicy(false, "internal"),
                new SecurityPolicy(true),
                new AuditPolicy(true, List.of("query.token")),
                new RateLimitPolicy(20)
        );

        SpringControllerScanner.ControllerScanReport report = new SpringControllerScanner.ControllerScanReport(
                List.of(unsupported, supported),
                List.of(supportedTool)
        );

        Map<String, Object> export = ControllerAnalysisExportMapper.map(report, "/input", "source", 2);

        assertEquals("analysis-export-v1", export.get("schemaVersion"));
        assertEquals("controller", export.get("analysisType"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sources = (List<Map<String, Object>>) export.get("sources");
        assertEquals("demo.AController", sources.get(0).get("className"));
        assertEquals("demo.BController", sources.get(1).get("className"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> operations = (List<Map<String, Object>>) export.get("operations");
        assertEquals("demo.AController", operations.get(0).get("controllerClass"));
        assertEquals("demo.BController", operations.get(1).get("controllerClass"));

        @SuppressWarnings("unchecked")
        Map<String, Object> governance = (Map<String, Object>) operations.get(0).get("governance");
        assertNotNull(governance);
        assertEquals(true, governance.get("authRequired"));
        @SuppressWarnings("unchecked")
        Map<String, Object> outputSchema = (Map<String, Object>) operations.get(0).get("outputSchema");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> outputFields = (List<Map<String, Object>>) outputSchema.get("fields");
        assertEquals(1, outputFields.size());
        assertEquals("id", outputFields.get(0).get("name"));
        assertNull(operations.get(1).get("governance"));
    }

    @Test
    void serializesControllerExportDeterministically() {
        SpringControllerScanner.ControllerMethodAnalysis operation = new SpringControllerScanner.ControllerMethodAnalysis(
                "demo.Controller",
                "public java.lang.String demo.Controller.list()",
                "Controller.list",
                "controller_list",
                "GET",
                "/list",
                true,
                "SUPPORTED",
                List.of(),
                new OutputSchema("application/json", "object", "ok")
        );
        SpringControllerScanner.ControllerScanReport report = new SpringControllerScanner.ControllerScanReport(
                List.of(operation),
                List.of(new ToolDefinition(
                        "Controller.list",
                        "controller_list",
                        "list",
                        "GET",
                        "/list",
                        new InputSchema(List.of()),
                        new OutputSchema("application/json", "object", "ok"),
                        null
                ))
        );

        Map<String, Object> model = ControllerAnalysisExportMapper.map(report, "/input", "source", 1);
        String first = DeterministicJsonWriter.writeObject(model);
        String second = DeterministicJsonWriter.writeObject(model);

        assertEquals(first, second);
        assertTrue(first.contains("\"analysisType\": \"controller\""));
        assertTrue(first.contains("\"governance\": {"));
    }
}
