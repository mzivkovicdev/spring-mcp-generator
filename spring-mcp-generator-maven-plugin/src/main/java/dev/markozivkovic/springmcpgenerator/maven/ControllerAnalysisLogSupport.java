package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.maven.plugin.logging.Log;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

/**
 * Shared formatting and summary logic for controller analysis output in Maven goals.
 */
final class ControllerAnalysisLogSupport {

    private ControllerAnalysisLogSupport() {
    }

    static Summary summarize(SpringControllerScanner.ControllerScanReport report) {
        long supportedCount = report.operations().stream()
                .filter(SpringControllerScanner.ControllerMethodAnalysis::supported)
                .count();
        long unsupportedCount = report.operations().size() - supportedCount;
        return new Summary(
                countControllers(report),
                report.operations().size(),
                supportedCount,
                unsupportedCount
        );
    }

    static void logOperations(
            Log log,
            SpringControllerScanner.ControllerScanReport report
    ) {
        report.operations().stream()
                .sorted((left, right) -> {
                    int byController = left.controllerClass().compareTo(right.controllerClass());
                    if (byController != 0) {
                        return byController;
                    }
                    return left.methodSignature().compareTo(right.methodSignature());
                })
                .forEach(operation -> {
                    String methodName = methodName(operation.methodSignature());
                    if (operation.supported()) {
                        String parameterSummary = formatNonBodyParameters(operation.inputFields());
                        String requestBodySummary = formatRequestBody(operation.inputFields());
                        String responseSummary = formatResponse(operation.outputSchema());
                        log.info(" [SUPPORTED] " + operation.controllerClass() + "#" + methodName
                                + " | " + operation.httpMethod() + " " + operation.path()
                                + " | tool=" + operation.toolName() + " (" + operation.operationId() + ")"
                                + " | params: " + parameterSummary
                                + " | requestBody: " + requestBodySummary
                                + " | response: " + responseSummary);
                    } else {
                        String endpoint = operation.httpMethod() == null || operation.path() == null
                                ? "endpoint=unknown"
                                : "endpoint=" + operation.httpMethod() + " " + operation.path();
                        log.warn(" [UNSUPPORTED] " + operation.controllerClass() + "#" + methodName
                                + " | " + endpoint + " | reason: " + operation.detail());
                    }
                });
    }

    private static int countControllers(SpringControllerScanner.ControllerScanReport report) {
        Set<String> controllers = new LinkedHashSet<>();
        for (SpringControllerScanner.ControllerMethodAnalysis operation : report.operations()) {
            controllers.add(operation.controllerClass());
        }
        return controllers.size();
    }

    static String methodName(String signature) {
        int nameEnd = signature.indexOf('(');
        if (nameEnd < 0) {
            return signature;
        }
        int methodStart = signature.lastIndexOf('.', nameEnd);
        if (methodStart < 0) {
            return signature;
        }
        return signature.substring(methodStart + 1, nameEnd);
    }

    private static String formatNonBodyParameters(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .filter(field -> !"requestBody".equals(field.source()))
                .sorted(Comparator
                        .comparing((SchemaField field) -> sourceSortOrder(field.source()))
                        .thenComparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.collectingAndThen(Collectors.joining(", "),
                        value -> value.isBlank() ? "none" : value));
    }

    private static String formatRequestBody(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .filter(field -> "requestBody".equals(field.source()))
                .sorted(Comparator.comparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.collectingAndThen(Collectors.joining(", "),
                        value -> value.isBlank() ? "none" : value));
    }

    private static String formatResponse(OutputSchema outputSchema) {
        if (outputSchema == null) {
            return "unknown";
        }
        if ("none".equals(outputSchema.schemaType())) {
            return "void";
        }
        if (outputSchema.fields().isEmpty()) {
            return outputSchema.schemaType();
        }
        String summary = outputSchema.fields().stream()
                .map(field -> field.name() + ":" + field.type())
                .limit(3)
                .collect(Collectors.joining(", "));
        if (outputSchema.fields().size() > 3) {
            summary = summary + ", ...";
        }
        return outputSchema.schemaType() + " {" + summary + "}";
    }

    private static int sourceSortOrder(String source) {
        return switch (source) {
            case "path" -> 0;
            case "query" -> 1;
            case "header" -> 2;
            default -> 9;
        };
    }

    record Summary(
            int controllerCount,
            int operationsCount,
            long supportedCount,
            long unsupportedCount
    ) {
    }
}
