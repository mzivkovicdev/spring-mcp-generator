package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Map;

import dev.markozivkovic.springmcpgenerator.scannerservice.ServiceMethodScanner;

/**
 * Deterministic JSON writer for service analysis exports.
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
        Map<String, Object> model = ServiceAnalysisExportMapper.map(report, inputPath, mode, serviceCount);
        return DeterministicJsonWriter.writeObject(model);
    }
}
