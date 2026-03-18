package dev.markozivkovic.springmcpgenerator.maven;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Sidecar manifest for previous generated-content hashes used by merge-safe mode.
 */
final class MergeSafeManifestStore {

    private static final String HEADER = "# spring-mcp-generator-merge-safe-manifest-v1";
    private static final String DELIMITER = "\t";
    private static final Path MANIFEST_RELATIVE_PATH = Path.of(".spring-mcp-generator", "manifest.tsv");

    Map<String, ManifestEntry> load(Path outputDirectory) {
        Path manifestPath = manifestPath(outputDirectory);
        if (!Files.exists(manifestPath)) {
            return Map.of();
        }

        try {
            List<String> lines = Files.readAllLines(manifestPath, StandardCharsets.UTF_8);
            Map<String, ManifestEntry> entries = new LinkedHashMap<>();
            for (String line : lines) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split(DELIMITER, -1);
                if (parts.length != 3) {
                    throw new GeneratorValidationException("Invalid merge-safe manifest line: " + line);
                }
                String relativePath = parts[0];
                GenerationFileOwnership ownership = parseOwnership(parts[1], line);
                String hash = parts[2];
                entries.put(relativePath, new ManifestEntry(hash, ownership));
            }
            return Map.copyOf(entries);
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed reading merge-safe manifest from " + manifestPath, e);
        }
    }

    void save(Path outputDirectory, Map<String, ManifestEntry> entries) {
        Path manifestPath = manifestPath(outputDirectory);
        TreeMap<String, ManifestEntry> ordered = new TreeMap<>(entries);

        StringBuilder content = new StringBuilder();
        content.append(HEADER).append(System.lineSeparator());
        for (Map.Entry<String, ManifestEntry> entry : ordered.entrySet()) {
            content.append(entry.getKey())
                    .append(DELIMITER)
                    .append(entry.getValue().ownership().name())
                    .append(DELIMITER)
                    .append(entry.getValue().hash())
                    .append(System.lineSeparator());
        }

        try {
            Path parent = manifestPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(manifestPath, content.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed writing merge-safe manifest to " + manifestPath, e);
        }
    }

    private GenerationFileOwnership parseOwnership(String value, String line) {
        try {
            return GenerationFileOwnership.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new GeneratorValidationException("Invalid ownership in merge-safe manifest line: " + line, e);
        }
    }

    private Path manifestPath(Path outputDirectory) {
        return outputDirectory.resolve(MANIFEST_RELATIVE_PATH).normalize();
    }

    record ManifestEntry(String hash, GenerationFileOwnership ownership) {
    }
}
