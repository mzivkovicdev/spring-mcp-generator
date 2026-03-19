package dev.markozivkovic.springmcpgenerator.maven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

/**
 * Maps controller scanner analysis into deterministic export model.
 */
final class ControllerAnalysisExportMapper {

    private static final String SCHEMA_VERSION = "analysis-export-v1";

    private ControllerAnalysisExportMapper() {
    }

    static Map<String, Object> map(
            SpringControllerScanner.ControllerScanReport report,
            String inputPath,
            String mode,
            int controllerCount
    ) {
        long supported = report.operations().stream().filter(SpringControllerScanner.ControllerMethodAnalysis::supported).count();
        long unsupported = report.operations().size() - supported;

        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("analysisType", "controller");
        root.put("inputPath", inputPath);
        root.put("mode", mode);
        root.put("controllersDiscovered", controllerCount);
        root.put("summary", summary(report.operations().size(), supported, unsupported));
        root.put("sources", sources(report.operations()));
        root.put("operations", operations(report));
        return root;
    }

    private static Map<String, Object> summary(int operationsTotal, long supported, long unsupported) {
        LinkedHashMap<String, Object> summary = new LinkedHashMap<>();
        summary.put("operationsTotal", operationsTotal);
        summary.put("supported", supported);
        summary.put("unsupported", unsupported);
        return summary;
    }

    private static List<Map<String, Object>> sources(List<SpringControllerScanner.ControllerMethodAnalysis> operations) {
        Map<String, SourceCounter> counters = new LinkedHashMap<>();
        for (SpringControllerScanner.ControllerMethodAnalysis operation : operations) {
            SourceCounter counter = counters.computeIfAbsent(operation.controllerClass(), ignored -> new SourceCounter());
            counter.total++;
            if (operation.supported()) {
                counter.supported++;
            } else {
                counter.unsupported++;
            }
        }

        List<String> classes = new ArrayList<>(counters.keySet());
        classes.sort(String::compareTo);

        List<Map<String, Object>> sources = new ArrayList<>();
        for (String className : classes) {
            SourceCounter counter = counters.get(className);
            LinkedHashMap<String, Object> source = new LinkedHashMap<>();
            source.put("sourceType", "controller");
            source.put("className", className);
            source.put("operationsTotal", counter.total);
            source.put("supported", counter.supported);
            source.put("unsupported", counter.unsupported);
            sources.add(source);
        }
        return List.copyOf(sources);
    }

    private static List<Map<String, Object>> operations(SpringControllerScanner.ControllerScanReport report) {
        Map<String, ToolDefinition> toolsByOperationId = report.supportedTools().stream()
                .collect(java.util.stream.Collectors.toMap(ToolDefinition::operationId, tool -> tool));

        List<SpringControllerScanner.ControllerMethodAnalysis> sorted = new ArrayList<>(report.operations());
        sorted.sort(Comparator
                .comparing(SpringControllerScanner.ControllerMethodAnalysis::controllerClass)
                .thenComparing(SpringControllerScanner.ControllerMethodAnalysis::methodSignature));

        List<Map<String, Object>> operations = new ArrayList<>();
        for (SpringControllerScanner.ControllerMethodAnalysis operation : sorted) {
            LinkedHashMap<String, Object> mapped = new LinkedHashMap<>();
            mapped.put("originType", "controller");
            mapped.put("controllerClass", operation.controllerClass());
            mapped.put("methodSignature", operation.methodSignature());
            mapped.put("status", operation.supported() ? "SUPPORTED" : "UNSUPPORTED");
            mapped.put("detail", operation.detail());
            mapped.put("operationId", operation.operationId());
            mapped.put("toolName", operation.toolName());
            mapped.put("httpMethod", operation.httpMethod());
            mapped.put("path", operation.path());
            mapped.put("inputFields", mapFields(operation.inputFields()));
            mapped.put("outputSchema", mapOutput(operation.outputSchema()));

            ToolDefinition tool = operation.operationId() == null ? null : toolsByOperationId.get(operation.operationId());
            mapped.put("governance", tool == null ? null : AnalysisGovernanceExportMapper.map(tool));
            operations.add(mapped);
        }
        return List.copyOf(operations);
    }

    private static List<Map<String, Object>> mapFields(List<SchemaField> inputFields) {
        List<Map<String, Object>> fields = new ArrayList<>();
        for (SchemaField field : inputFields) {
            LinkedHashMap<String, Object> mapped = new LinkedHashMap<>();
            mapped.put("name", field.name());
            mapped.put("type", field.type());
            mapped.put("source", field.source());
            mapped.put("itemType", field.itemType());
            mapped.put("schemaRef", field.schemaRef());
            mapped.put("wireName", field.wireName());
            mapped.put("required", field.required());
            mapped.put("nullable", field.nullable());
            mapped.put("rootValue", field.rootValue());
            fields.add(mapped);
        }
        return List.copyOf(fields);
    }

    private static Map<String, Object> mapOutput(OutputSchema output) {
        if (output == null) {
            return null;
        }
        LinkedHashMap<String, Object> mapped = new LinkedHashMap<>();
        mapped.put("contentType", output.contentType());
        mapped.put("schemaType", output.schemaType());
        mapped.put("description", output.description());
        mapped.put("fields", mapFields(output.fields()));
        return mapped;
    }

    private static final class SourceCounter {
        private int total;
        private int supported;
        private int unsupported;
    }
}
