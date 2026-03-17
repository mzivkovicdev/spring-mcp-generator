package dev.markozivkovic.springmcpgenerator.maven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Deterministic file-level regeneration with content comparison.
 */
final class IncrementalFileWriter {

    private IncrementalFileWriter() {
    }

    static IncrementalGenerationReport analyze(List<GenerationFile> plannedFiles, Path outputDirectory) {
        return process(plannedFiles, outputDirectory, false, true);
    }

    static IncrementalGenerationReport write(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean overwriteChangedFiles
    ) {
        return process(plannedFiles, outputDirectory, true, overwriteChangedFiles);
    }

    private static IncrementalGenerationReport process(
            List<GenerationFile> plannedFiles,
            Path outputDirectory,
            boolean writeFiles,
            boolean overwriteChangedFiles
    ) {
        Objects.requireNonNull(plannedFiles, "plannedFiles must not be null");
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");

        List<GenerationFile> orderedFiles = plannedFiles.stream()
                .sorted(Comparator.comparing(GenerationFile::relativePath))
                .toList();
        validateUniqueRelativePaths(orderedFiles);

        List<GenerationFileChange> changes = new ArrayList<>();
        for (GenerationFile file : orderedFiles) {
            Path targetPath = outputDirectory.resolve(file.relativePath()).normalize();
            GenerationFileChangeStatus status = classifyAndApply(file, targetPath, writeFiles, overwriteChangedFiles);
            changes.add(new GenerationFileChange(file.relativePath(), status));
        }
        return new IncrementalGenerationReport(changes);
    }

    private static GenerationFileChangeStatus classifyAndApply(
            GenerationFile file,
            Path targetPath,
            boolean writeFiles,
            boolean overwriteChangedFiles
    ) {
        try {
            if (!Files.exists(targetPath)) {
                if (writeFiles) {
                    writeFile(targetPath, file.content());
                }
                return GenerationFileChangeStatus.ADDED;
            }

            if (!Files.isRegularFile(targetPath)) {
                throw new GeneratorValidationException("Generated output path exists but is not a regular file: " + targetPath);
            }

            String currentContent = Files.readString(targetPath);
            if (currentContent.equals(file.content())) {
                return GenerationFileChangeStatus.UNCHANGED;
            }

            if (writeFiles && !overwriteChangedFiles) {
                return GenerationFileChangeStatus.SKIPPED;
            }

            if (writeFiles) {
                writeFile(targetPath, file.content());
            }
            return GenerationFileChangeStatus.CHANGED;
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed processing generated file: " + targetPath, e);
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
}
