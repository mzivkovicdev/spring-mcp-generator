package dev.markozivkovic.springmcpgenerator.maven;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;

/**
 * Maps canonical governance metadata into deterministic export shape.
 */
final class AnalysisGovernanceExportMapper {

    private AnalysisGovernanceExportMapper() {
    }

    static Map<String, Object> map(ToolDefinition tool) {
        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("enabled", tool.enabled());
        root.put("exposedName", tool.exposedName());
        root.put("authRequired", tool.authRequired());
        root.put("tags", List.copyOf(tool.tags()));

        LinkedHashMap<String, Object> exposure = new LinkedHashMap<>();
        exposure.put("exposed", tool.exposurePolicy().exposed());
        exposure.put("level", tool.exposurePolicy().level());
        root.put("exposure", exposure);

        LinkedHashMap<String, Object> audit = new LinkedHashMap<>();
        audit.put("enabled", tool.auditPolicy().enabled());
        audit.put("maskFields", List.copyOf(tool.auditPolicy().maskFields()));
        root.put("audit", audit);

        LinkedHashMap<String, Object> rateLimit = new LinkedHashMap<>();
        rateLimit.put("requestsPerMinute", tool.rateLimitPolicy().requestsPerMinute());
        root.put("rateLimit", rateLimit);

        return root;
    }
}
