package dev.markozivkovic.springmcpgenerator.maven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;
/**
 * Deterministic JSON writer for controller analysis reports.
 */
final class ControllerAnalysisReportWriter {

    /**
     * Utility class.
     */
    private ControllerAnalysisReportWriter() {
    }

    /**
     * Serializes controller analysis report into deterministic JSON.
     *
     * @param report controller analysis report
     * @param inputPath scanned input directory path
     * @param mode active scan mode
     * @param controllerCount number of discovered controllers
     * @return deterministic JSON text
     */
    static String toJson(
            SpringControllerScanner.ControllerScanReport report,
            String inputPath,
            String mode,
            int controllerCount
    ) {
        long supported = report.operations().stream().filter(SpringControllerScanner.ControllerMethodAnalysis::supported).count();
        long unsupported = report.operations().size() - supported;

        StringBuilder builder = new StringBuilder();
        builder.append("{\n");
        appendLine(builder, 1, "\"inputPath\": \"" + escape(inputPath) + "\",");
        appendLine(builder, 1, "\"mode\": \"" + escape(mode) + "\",");
        appendLine(builder, 1, "\"controllersDiscovered\": " + controllerCount + ",");
        appendLine(builder, 1, "\"summary\": {");
        appendLine(builder, 2, "\"operationsTotal\": " + report.operations().size() + ",");
        appendLine(builder, 2, "\"supported\": " + supported + ",");
        appendLine(builder, 2, "\"unsupported\": " + unsupported);
        appendLine(builder, 1, "},");
        appendLine(builder, 1, "\"operations\": [");

        List<SpringControllerScanner.ControllerMethodAnalysis> operations = new ArrayList<>(report.operations());
        operations.sort(Comparator
                .comparing(SpringControllerScanner.ControllerMethodAnalysis::controllerClass)
                .thenComparing(SpringControllerScanner.ControllerMethodAnalysis::methodSignature));

        for (int i = 0; i < operations.size(); i++) {
            SpringControllerScanner.ControllerMethodAnalysis operation = operations.get(i);
            boolean lastOperation = i == operations.size() - 1;
            appendLine(builder, 2, "{");
            appendLine(builder, 3, "\"controllerClass\": \"" + escape(operation.controllerClass()) + "\",");
            appendLine(builder, 3, "\"methodSignature\": \"" + escape(operation.methodSignature()) + "\",");
            appendLine(builder, 3, "\"status\": \"" + (operation.supported() ? "SUPPORTED" : "UNSUPPORTED") + "\",");
            appendLine(builder, 3, "\"detail\": \"" + escape(operation.detail()) + "\",");
            appendNullable(builder, 3, "operationId", operation.operationId(), true);
            appendNullable(builder, 3, "toolName", operation.toolName(), true);
            appendNullable(builder, 3, "httpMethod", operation.httpMethod(), true);
            appendNullable(builder, 3, "path", operation.path(), true);

            appendLine(builder, 3, "\"inputFields\": [");
            List<SchemaField> inputFields = operation.inputFields();
            for (int fieldIndex = 0; fieldIndex < inputFields.size(); fieldIndex++) {
                SchemaField field = inputFields.get(fieldIndex);
                boolean lastField = fieldIndex == inputFields.size() - 1;
                appendLine(builder, 4, "{");
                appendLine(builder, 5, "\"name\": \"" + escape(field.name()) + "\",");
                appendLine(builder, 5, "\"type\": \"" + escape(field.type()) + "\",");
                appendLine(builder, 5, "\"source\": \"" + escape(field.source()) + "\",");
                appendLine(builder, 5, "\"itemType\": \"" + escape(field.itemType()) + "\",");
                appendLine(builder, 5, "\"schemaRef\": \"" + escape(field.schemaRef()) + "\",");
                appendLine(builder, 5, "\"required\": " + field.required());
                appendLine(builder, 4, "}" + (lastField ? "" : ","));
            }
            appendLine(builder, 3, "],");

            OutputSchema output = operation.outputSchema();
            if (output == null) {
                appendLine(builder, 3, "\"outputSchema\": null");
            } else {
                appendLine(builder, 3, "\"outputSchema\": {");
                appendLine(builder, 4, "\"contentType\": \"" + escape(output.contentType()) + "\",");
                appendLine(builder, 4, "\"schemaType\": \"" + escape(output.schemaType()) + "\",");
                appendLine(builder, 4, "\"description\": \"" + escape(output.description()) + "\"");
                appendLine(builder, 3, "}");
            }

            appendLine(builder, 2, "}" + (lastOperation ? "" : ","));
        }

        appendLine(builder, 1, "]");
        builder.append("}\n");
        return builder.toString();
    }

    /**
     * Appends a JSON field where {@code null} values are rendered as JSON {@code null}.
     *
     * @param builder target JSON builder
     * @param indent indentation level
     * @param key JSON field key
     * @param value JSON field value
     * @param trailingComma whether to append trailing comma
     */
    private static void appendNullable(StringBuilder builder, int indent, String key, String value, boolean trailingComma) {
        if (value == null) {
            appendLine(builder, indent, "\"" + key + "\": null" + (trailingComma ? "," : ""));
            return;
        }
        appendLine(builder, indent, "\"" + key + "\": \"" + escape(value) + "\"" + (trailingComma ? "," : ""));
    }

    /**
     * Appends one line with configured indentation.
     *
     * @param builder target JSON builder
     * @param indent indentation level
     * @param line raw line content
     */
    private static void appendLine(StringBuilder builder, int indent, String line) {
        builder.append("  ".repeat(Math.max(0, indent))).append(line).append('\n');
    }

    /**
     * Escapes a value for safe JSON string literal output.
     *
     * @param value raw value
     * @return escaped JSON-safe string
     */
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
