package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Map;

import dev.markozivkovic.springmcpgenerator.scannerspringmvc.SpringControllerScanner;

/**
 * Deterministic JSON writer for controller analysis exports.
 */
final class ControllerAnalysisReportWriter {

    private ControllerAnalysisReportWriter() {
    }

    static String toJson(
            SpringControllerScanner.ControllerScanReport report,
            String inputPath,
            String mode,
            int controllerCount
    ) {
        Map<String, Object> model = ControllerAnalysisExportMapper.map(report, inputPath, mode, controllerCount);
        return DeterministicJsonWriter.writeObject(model);
    }
}
