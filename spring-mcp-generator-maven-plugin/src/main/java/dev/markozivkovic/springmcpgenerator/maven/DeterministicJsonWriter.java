package dev.markozivkovic.springmcpgenerator.maven;

import java.util.List;
import java.util.Map;

/**
 * Small deterministic JSON serializer for analysis export payloads.
 */
final class DeterministicJsonWriter {

    private DeterministicJsonWriter() {
    }

    static String writeObject(Map<String, Object> root) {
        StringBuilder builder = new StringBuilder();
        appendObject(builder, root, 0);
        builder.append('\n');
        return builder.toString();
    }

    private static void appendObject(StringBuilder builder, Map<String, Object> value, int indent) {
        builder.append("{\n");
        int index = 0;
        for (Map.Entry<String, Object> entry : value.entrySet()) {
            appendIndent(builder, indent + 1);
            builder.append("\"").append(escape(entry.getKey())).append("\": ");
            appendValue(builder, entry.getValue(), indent + 1);
            if (index < value.size() - 1) {
                builder.append(",");
            }
            builder.append('\n');
            index++;
        }
        appendIndent(builder, indent);
        builder.append("}");
    }

    private static void appendArray(StringBuilder builder, List<?> values, int indent) {
        builder.append("[");
        if (!values.isEmpty()) {
            builder.append('\n');
            for (int i = 0; i < values.size(); i++) {
                appendIndent(builder, indent + 1);
                appendValue(builder, values.get(i), indent + 1);
                if (i < values.size() - 1) {
                    builder.append(",");
                }
                builder.append('\n');
            }
            appendIndent(builder, indent);
        }
        builder.append("]");
    }

    @SuppressWarnings("unchecked")
    private static void appendValue(StringBuilder builder, Object value, int indent) {
        if (value == null) {
            builder.append("null");
            return;
        }
        if (value instanceof String stringValue) {
            builder.append("\"").append(escape(stringValue)).append("\"");
            return;
        }
        if (value instanceof Number || value instanceof Boolean) {
            builder.append(value);
            return;
        }
        if (value instanceof Map<?, ?> mapValue) {
            appendObject(builder, (Map<String, Object>) mapValue, indent);
            return;
        }
        if (value instanceof List<?> listValue) {
            appendArray(builder, listValue, indent);
            return;
        }
        builder.append("\"").append(escape(String.valueOf(value))).append("\"");
    }

    private static void appendIndent(StringBuilder builder, int indent) {
        builder.append("  ".repeat(Math.max(0, indent)));
    }

    private static String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
