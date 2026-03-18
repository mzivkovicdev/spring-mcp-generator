package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.maven.plugin.logging.Log;

import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Shared formatting and summary logic for service analysis output in Maven goals.
 */
final class ServiceAnalysisLogSupport {

    private ServiceAnalysisLogSupport() {
    }

    static Summary summarize(ServiceMethodScanner.ServiceScanReport report) {
        long exposedCount = report.methods().stream()
                .filter(ServiceMethodScanner.ServiceMethodAnalysis::exposed)
                .count();
        long unsupportedCount = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.UNSUPPORTED)
                .count();
        long notExposedCount = report.methods().stream()
                .filter(method -> method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED)
                .count();

        return new Summary(
                countServices(report),
                report.methods().size(),
                exposedCount,
                notExposedCount,
                unsupportedCount
        );
    }

    static void logMethods(
            Log log,
            ServiceMethodScanner.ServiceScanReport report
    ) {
        report.methods().stream()
                .sorted((left, right) -> {
                    int byService = left.serviceClass().compareTo(right.serviceClass());
                    if (byService != 0) {
                        return byService;
                    }
                    return left.methodSignature().compareTo(right.methodSignature());
                })
                .forEach(method -> {
                    String methodName = methodName(method.methodSignature());
                    if (method.status() == ServiceMethodScanner.MethodStatus.EXPOSED) {
                        String parameterSummary = formatParameters(method.inputFields());
                        String returnSummary = formatReturnType(method.outputSchema());
                        log.info(" [EXPOSED] " + method.serviceClass() + "#" + methodName
                                + " | tool=" + method.toolName() + " (" + method.operationId() + ")"
                                + " | transport=" + method.httpMethod() + " " + method.path()
                                + " | params: " + parameterSummary
                                + " | return: " + returnSummary);
                    } else if (method.status() == ServiceMethodScanner.MethodStatus.NOT_EXPOSED) {
                        String candidate = method.operationId() == null || method.toolName() == null
                                ? "candidate=unresolved"
                                : "candidate=" + method.toolName() + " (" + method.operationId() + ")";
                        log.info(" [NOT_EXPOSED] " + method.serviceClass() + "#" + methodName
                                + " | " + candidate + " | reason: " + method.detail());
                    } else {
                        String candidate = method.operationId() == null || method.toolName() == null
                                ? "candidate=unresolved"
                                : "candidate=" + method.toolName() + " (" + method.operationId() + ")";
                        log.warn(" [UNSUPPORTED] " + method.serviceClass() + "#" + methodName
                                + " | " + candidate + " | reason: " + method.detail());
                    }
                });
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

    private static int countServices(ServiceMethodScanner.ServiceScanReport report) {
        Set<String> services = new LinkedHashSet<>();
        for (ServiceMethodScanner.ServiceMethodAnalysis method : report.methods()) {
            services.add(method.serviceClass());
        }
        return services.size();
    }

    private static String formatParameters(List<SchemaField> inputFields) {
        if (inputFields == null || inputFields.isEmpty()) {
            return "none";
        }
        return inputFields.stream()
                .sorted(Comparator.comparing(SchemaField::name))
                .map(field -> field.name() + ":" + field.type()
                        + "(" + (field.required() ? "required" : "optional") + ")")
                .collect(Collectors.joining(", "));
    }

    private static String formatReturnType(OutputSchema outputSchema) {
        if (outputSchema == null) {
            return "unknown";
        }
        if ("none".equals(outputSchema.schemaType())) {
            return "void";
        }
        String base = outputSchema.schemaType();
        if (outputSchema.fields().isEmpty()) {
            return base;
        }
        String summary = outputSchema.fields().stream()
                .map(field -> field.name() + ":" + field.type())
                .limit(3)
                .collect(Collectors.joining(", "));
        if (outputSchema.fields().size() > 3) {
            summary = summary + ", ...";
        }
        return base + " {" + summary + "}";
    }

    record Summary(
            int serviceCount,
            int methodsCount,
            long exposedCount,
            long notExposedCount,
            long unsupportedCount
    ) {
    }
}
