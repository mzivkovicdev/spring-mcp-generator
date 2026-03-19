package dev.markozivkovic.springmcpgenerator.maven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Maps service scanner analysis into deterministic export model.
 */
final class ServiceAnalysisExportMapper {

    private static final String SCHEMA_VERSION = "analysis-export-v1";

    private ServiceAnalysisExportMapper() {
    }

    static Map<String, Object> map(
            ServiceMethodScanner.ServiceScanReport report,
            String inputPath,
            String mode,
            int serviceCount
    ) {
        long exposed = report.methods().stream().filter(ServiceMethodScanner.ServiceMethodAnalysis::exposed).count();
        long notExposed = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED)
                .count();
        long unsupported = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                .count();

        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("analysisType", "service");
        root.put("inputPath", inputPath);
        root.put("mode", mode);
        root.put("servicesDiscovered", serviceCount);
        root.put("summary", summary(report.methods().size(), exposed, notExposed, unsupported));
        root.put("sources", sources(report.methods()));
        root.put("methods", methods(report));
        return root;
    }

    private static Map<String, Object> summary(int methodsTotal, long exposed, long notExposed, long unsupported) {
        LinkedHashMap<String, Object> summary = new LinkedHashMap<>();
        summary.put("methodsTotal", methodsTotal);
        summary.put("exposed", exposed);
        summary.put("notExposed", notExposed);
        summary.put("unsupported", unsupported);
        return summary;
    }

    private static List<Map<String, Object>> sources(List<ServiceMethodScanner.ServiceMethodAnalysis> methods) {
        Map<String, SourceCounter> counters = new LinkedHashMap<>();
        for (ServiceMethodScanner.ServiceMethodAnalysis method : methods) {
            SourceCounter counter = counters.computeIfAbsent(method.serviceClass(), ignored -> new SourceCounter());
            counter.total++;
            switch (method.status()) {
                case EXPOSED -> counter.exposed++;
                case NOT_EXPOSED -> counter.notExposed++;
                case UNSUPPORTED -> counter.unsupported++;
            }
        }

        List<String> classes = new ArrayList<>(counters.keySet());
        classes.sort(String::compareTo);

        List<Map<String, Object>> sources = new ArrayList<>();
        for (String className : classes) {
            SourceCounter counter = counters.get(className);
            LinkedHashMap<String, Object> source = new LinkedHashMap<>();
            source.put("sourceType", "service");
            source.put("className", className);
            source.put("methodsTotal", counter.total);
            source.put("exposed", counter.exposed);
            source.put("notExposed", counter.notExposed);
            source.put("unsupported", counter.unsupported);
            sources.add(source);
        }
        return List.copyOf(sources);
    }

    private static List<Map<String, Object>> methods(ServiceMethodScanner.ServiceScanReport report) {
        Map<String, ToolDefinition> toolsByOperationId = report.supportedTools().stream()
                .collect(java.util.stream.Collectors.toMap(ToolDefinition::operationId, tool -> tool));

        List<ServiceMethodScanner.ServiceMethodAnalysis> sorted = new ArrayList<>(report.methods());
        sorted.sort(Comparator
                .comparing(ServiceMethodScanner.ServiceMethodAnalysis::serviceClass)
                .thenComparing(ServiceMethodScanner.ServiceMethodAnalysis::methodSignature));

        List<Map<String, Object>> methods = new ArrayList<>();
        for (ServiceMethodScanner.ServiceMethodAnalysis method : sorted) {
            LinkedHashMap<String, Object> mapped = new LinkedHashMap<>();
            mapped.put("originType", "service");
            mapped.put("serviceClass", method.serviceClass());
            mapped.put("methodSignature", method.methodSignature());
            mapped.put("status", method.status().name());
            mapped.put("detail", method.detail());
            mapped.put("operationId", method.operationId());
            mapped.put("toolName", method.toolName());
            mapped.put("httpMethod", method.httpMethod());
            mapped.put("path", method.path());
            mapped.put("inputFields", mapFields(method.inputFields()));
            mapped.put("outputSchema", mapOutput(method.outputSchema()));

            ToolDefinition tool = method.operationId() == null ? null : toolsByOperationId.get(method.operationId());
            mapped.put("governance", tool == null ? null : AnalysisGovernanceExportMapper.map(tool));
            methods.add(mapped);
        }
        return List.copyOf(methods);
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
        private int exposed;
        private int notExposed;
        private int unsupported;
    }
}
