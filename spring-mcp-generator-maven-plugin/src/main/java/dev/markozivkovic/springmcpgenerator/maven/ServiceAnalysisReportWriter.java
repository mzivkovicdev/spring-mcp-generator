package dev.markozivkovic.springmcpgenerator.maven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Deterministic JSON writer for service analysis reports.
 */
final class ServiceAnalysisReportWriter {

    private ServiceAnalysisReportWriter() {
    }

    static String toJson(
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

        StringBuilder builder = new StringBuilder();
        builder.append("{\n");
        appendLine(builder, 1, "\"inputPath\": \"" + escape(inputPath) + "\",");
        appendLine(builder, 1, "\"mode\": \"" + escape(mode) + "\",");
        appendLine(builder, 1, "\"servicesDiscovered\": " + serviceCount + ",");
        appendLine(builder, 1, "\"summary\": {");
        appendLine(builder, 2, "\"methodsTotal\": " + report.methods().size() + ",");
        appendLine(builder, 2, "\"exposed\": " + exposed + ",");
        appendLine(builder, 2, "\"notExposed\": " + notExposed + ",");
        appendLine(builder, 2, "\"unsupported\": " + unsupported);
        appendLine(builder, 1, "},");
        appendLine(builder, 1, "\"methods\": [");

        List<ServiceMethodScanner.ServiceMethodAnalysis> methods = new ArrayList<>(report.methods());
        methods.sort(Comparator
                .comparing(ServiceMethodScanner.ServiceMethodAnalysis::serviceClass)
                .thenComparing(ServiceMethodScanner.ServiceMethodAnalysis::methodSignature));

        for (int i = 0; i < methods.size(); i++) {
            ServiceMethodScanner.ServiceMethodAnalysis method = methods.get(i);
            boolean lastMethod = i == methods.size() - 1;
            appendLine(builder, 2, "{");
            appendLine(builder, 3, "\"serviceClass\": \"" + escape(method.serviceClass()) + "\",");
            appendLine(builder, 3, "\"methodSignature\": \"" + escape(method.methodSignature()) + "\",");
            appendLine(builder, 3, "\"status\": \"" + method.status().name() + "\",");
            appendLine(builder, 3, "\"detail\": \"" + escape(method.detail()) + "\",");
            appendNullable(builder, 3, "operationId", method.operationId(), true);
            appendNullable(builder, 3, "toolName", method.toolName(), true);
            appendNullable(builder, 3, "httpMethod", method.httpMethod(), true);
            appendNullable(builder, 3, "path", method.path(), true);

            appendLine(builder, 3, "\"inputFields\": [");
            List<SchemaField> inputFields = method.inputFields();
            for (int fieldIndex = 0; fieldIndex < inputFields.size(); fieldIndex++) {
                SchemaField field = inputFields.get(fieldIndex);
                boolean lastField = fieldIndex == inputFields.size() - 1;
                appendLine(builder, 4, "{");
                appendLine(builder, 5, "\"name\": \"" + escape(field.name()) + "\",");
                appendLine(builder, 5, "\"type\": \"" + escape(field.type()) + "\",");
                appendLine(builder, 5, "\"source\": \"" + escape(field.source()) + "\",");
                appendLine(builder, 5, "\"required\": " + field.required());
                appendLine(builder, 4, "}" + (lastField ? "" : ","));
            }
            appendLine(builder, 3, "],");

            OutputSchema output = method.outputSchema();
            if (output == null) {
                appendLine(builder, 3, "\"outputSchema\": null");
            } else {
                appendLine(builder, 3, "\"outputSchema\": {");
                appendLine(builder, 4, "\"contentType\": \"" + escape(output.contentType()) + "\",");
                appendLine(builder, 4, "\"schemaType\": \"" + escape(output.schemaType()) + "\",");
                appendLine(builder, 4, "\"description\": \"" + escape(output.description()) + "\"");
                appendLine(builder, 3, "}");
            }

            appendLine(builder, 2, "}" + (lastMethod ? "" : ","));
        }

        appendLine(builder, 1, "]");
        builder.append("}\n");
        return builder.toString();
    }

    private static void appendNullable(StringBuilder builder, int indent, String key, String value, boolean trailingComma) {
        if (value == null) {
            appendLine(builder, indent, "\"" + key + "\": null" + (trailingComma ? "," : ""));
            return;
        }
        appendLine(builder, indent, "\"" + key + "\": \"" + escape(value) + "\"" + (trailingComma ? "," : ""));
    }

    private static void appendLine(StringBuilder builder, int indent, String line) {
        builder.append("  ".repeat(Math.max(0, indent))).append(line).append('\n');
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
