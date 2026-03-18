package ${basePackage}.governance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility for applying audit masking deterministically.
 */
public final class AuditMasking {

    private static final String MASKED_VALUE = "***";

    private AuditMasking() {
    }

    public static Map<String, Object> maskInput(Map<String, Object> input, List<String> maskFields) {
        Map<String, Object> masked = deepCopyMap(input == null ? Map.of() : input);
        if (maskFields == null || maskFields.isEmpty()) {
            return masked;
        }

        for (String rawMaskField : maskFields) {
            if (rawMaskField == null || rawMaskField.isBlank()) {
                continue;
            }
            String maskField = rawMaskField.trim();
            if (masked.containsKey(maskField)) {
                masked.put(maskField, MASKED_VALUE);
                continue;
            }
            applyPathMask(masked, maskField.split("\\."), 0);
        }
        return masked;
    }

    private static void applyPathMask(Object current, String[] segments, int index) {
        if (current == null || index >= segments.length) {
            return;
        }

        String segment = segments[index];
        if (segment == null || segment.isBlank()) {
            return;
        }

        if (current instanceof Map<?, ?> rawMap) {
            Object next = rawMap.get(segment);
            if (next == null) {
                return;
            }
            if (index == segments.length - 1) {
                asMutableStringObjectMap(rawMap).put(segment, MASKED_VALUE);
                return;
            }
            applyPathMask(next, segments, index + 1);
            return;
        }

        if (current instanceof List<?> list) {
            for (Object item : list) {
                applyPathMask(item, segments, index);
            }
        }
    }

    private static Map<String, Object> deepCopyMap(Map<String, Object> source) {
        Map<String, Object> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, deepCopy(value)));
        return copy;
    }

    private static List<Object> deepCopyList(List<?> source) {
        List<Object> copy = new ArrayList<>(source.size());
        for (Object item : source) {
            copy.add(deepCopy(item));
        }
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static Object deepCopy(Object value) {
        if (value instanceof Map<?, ?> map) {
            return deepCopyMap(asMutableStringObjectMap(map));
        }
        if (value instanceof List<?> list) {
            return deepCopyList(list);
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMutableStringObjectMap(Map<?, ?> rawMap) {
        return (Map<String, Object>) rawMap;
    }
}
