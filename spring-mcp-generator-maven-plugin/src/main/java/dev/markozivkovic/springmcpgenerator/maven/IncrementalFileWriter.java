package dev.markozivkovic.springmcpgenerator.maven;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Deterministic file-level regeneration with content comparison.
 */
final class IncrementalFileWriter {

    private static final MergeSafeOwnershipPolicy MERGE_SAFE_OWNERSHIP_POLICY = new MergeSafeOwnershipPolicy();
    private static final MergeSafeManifestStore MERGE_SAFE_MANIFEST_STORE = new MergeSafeManifestStore();

    private IncrementalFileWriter() {
    }

    static IncrementalGenerationReport analyze(List<GenerationFile> plannedFiles, Path outputDirectory) {
        return analyze(plannedFiles, outputDirectory, true);
    }

    static IncrementalGenerationReport analyze(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean overwriteChangedFiles
    ) {
        return process(plannedFiles, outputDirectory, false, overwriteChangedFiles, false);
    }

    static IncrementalGenerationReport write(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean overwriteChangedFiles
    ) {
        return process(plannedFiles, outputDirectory, true, overwriteChangedFiles, false);
    }

    static IncrementalGenerationReport analyzeMergeSafe(List<GenerationFile> plannedFiles, Path outputDirectory) {
        return analyzeMergeSafe(plannedFiles, outputDirectory, true);
    }

    static IncrementalGenerationReport analyzeMergeSafe(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean overwriteChangedFiles
    ) {
        return process(plannedFiles, outputDirectory, false, overwriteChangedFiles, true);
    }

    static IncrementalGenerationReport writeMergeSafe(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean overwriteChangedFiles
    ) {
        return process(plannedFiles, outputDirectory, true, overwriteChangedFiles, true);
    }

    private static IncrementalGenerationReport process(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean writeFiles,
            boolean overwriteChangedFiles,
            boolean mergeSafe
    ) {
        Objects.requireNonNull(plannedFiles, "plannedFiles must not be null");
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");

        List<GenerationFile> orderedFiles = plannedFiles.stream()
                .sorted(Comparator.comparing(GenerationFile::relativePath))
                .toList();
        validateUniqueRelativePaths(orderedFiles);

        Map<String, MergeSafeManifestStore.ManifestEntry> previousManifest = mergeSafe
                ? MERGE_SAFE_MANIFEST_STORE.load(outputDirectory)
                : Map.of();
        Map<String, MergeSafeManifestStore.ManifestEntry> nextManifest = mergeSafe
                ? new LinkedHashMap<>()
                : Map.of();

        List<GenerationFileChange> changes = new ArrayList<>();
        for (GenerationFile file : orderedFiles) {
            GenerationFileOwnership ownership = mergeSafe
                    ? MERGE_SAFE_OWNERSHIP_POLICY.classify(file.relativePath())
                    : GenerationFileOwnership.MANAGED;
            Path targetPath = outputDirectory.resolve(file.relativePath()).normalize();
            MergeSafeManifestStore.ManifestEntry previousEntry = previousManifest.get(file.relativePath());
            GenerationFileChange change = classifyAndApply(
                    file,
                    targetPath,
                    writeFiles,
                    overwriteChangedFiles,
                    mergeSafe,
                    ownership,
                    previousEntry
            );
            changes.add(change);

            if (mergeSafe) {
                updateManifest(nextManifest, file, change, previousEntry);
            }
        }

        if (mergeSafe && writeFiles) {
            MERGE_SAFE_MANIFEST_STORE.save(outputDirectory, nextManifest);
        }
        return new IncrementalGenerationReport(changes);
    }

    private static GenerationFileChange classifyAndApply(
            GenerationFile file,
            Path targetPath,
            boolean writeFiles,
            boolean overwriteChangedFiles,
            boolean mergeSafe,
            GenerationFileOwnership ownership,
            MergeSafeManifestStore.ManifestEntry previousEntry
    ) {
        try {
            if (!Files.exists(targetPath)) {
                if (writeFiles) {
                    writeFile(targetPath, file.content());
                }
                return new GenerationFileChange(file.relativePath(), GenerationFileChangeStatus.ADDED, ownership, "");
            }

            if (!Files.isRegularFile(targetPath)) {
                throw new GeneratorValidationException("Generated output path exists but is not a regular file: " + targetPath);
            }

            String currentContent = Files.readString(targetPath);
            if (currentContent.equals(file.content())) {
                return new GenerationFileChange(file.relativePath(), GenerationFileChangeStatus.UNCHANGED, ownership, "");
            }

            if (mergeSafe && ownership == GenerationFileOwnership.PROTECTED) {
                String currentHash = sha256(currentContent);
                if (previousEntry == null) {
                    return new GenerationFileChange(
                            file.relativePath(),
                            GenerationFileChangeStatus.CONFLICT,
                            ownership,
                            "Protected file has no previous generated baseline."
                    );
                }
                if (!currentHash.equals(previousEntry.hash())) {
                    return new GenerationFileChange(
                            file.relativePath(),
                            GenerationFileChangeStatus.CONFLICT,
                            ownership,
                            "Protected file differs from last generated content."
                    );
                }
            }

            if (!overwriteChangedFiles) {
                return new GenerationFileChange(file.relativePath(), GenerationFileChangeStatus.SKIPPED, ownership, "");
            }

            if (writeFiles) {
                writeFile(targetPath, file.content());
            }
            return new GenerationFileChange(file.relativePath(), GenerationFileChangeStatus.CHANGED, ownership, "");
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed processing generated file: " + targetPath, e);
        }
    }

    private static void updateManifest(
            Map<String, MergeSafeManifestStore.ManifestEntry> manifest,
            GenerationFile file,
            GenerationFileChange change,
            MergeSafeManifestStore.ManifestEntry previousEntry
    ) {
        switch (change.status()) {
            case ADDED, CHANGED, UNCHANGED -> manifest.put(
                    file.relativePath(),
                    new MergeSafeManifestStore.ManifestEntry(sha256(file.content()), change.ownership())
            );
            case SKIPPED, CONFLICT -> {
                if (previousEntry != null) {
                    manifest.put(file.relativePath(),
                            new MergeSafeManifestStore.ManifestEntry(previousEntry.hash(), change.ownership()));
                }
            }
            default -> throw new IllegalStateException("Unexpected generation status: " + change.status());
        }
    }

    private static void writeFile(Path targetPath, String content) throws IOException {
        Path parent = targetPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(targetPath, content);
    }

    private static void validateUniqueRelativePaths(List<GenerationFile> plannedFiles) {
        Set<String> seen = new HashSet<>();
        for (GenerationFile file : plannedFiles) {
            if (!seen.add(file.relativePath())) {
                throw new GeneratorValidationException("Duplicate generated relative path detected: " + file.relativePath());
            }
        }
    }

    private static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            return toHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new GeneratorValidationException("SHA-256 algorithm is not available for merge-safe hashing.", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            int asInt = value & 0xff;
            if (asInt < 0x10) {
                builder.append('0');
            }
            builder.append(Integer.toHexString(asInt));
        }
        return builder.toString();
    }
}
