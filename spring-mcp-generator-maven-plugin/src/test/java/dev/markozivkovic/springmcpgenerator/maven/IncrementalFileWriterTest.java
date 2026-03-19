package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;

class IncrementalFileWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void classifiesAddedChangedAndUnchangedFilesDeterministically() throws Exception {
        Path output = tempDir.resolve("generated");
        Files.createDirectories(output);
        Files.writeString(output.resolve("alpha.txt"), "same");
        Files.writeString(output.resolve("beta.txt"), "old");

        List<GenerationFile> planned = List.of(
                new GenerationFile("gamma.txt", "new"),
                new GenerationFile("beta.txt", "new-content"),
                new GenerationFile("alpha.txt", "same")
        );

        IncrementalGenerationReport report = IncrementalFileWriter.analyze(planned, output);

        assertEquals(List.of("alpha.txt", "beta.txt", "gamma.txt"),
                report.files().stream().map(GenerationFileChange::relativePath).toList());
        assertEquals(1, report.addedCount());
        assertEquals(1, report.changedCount());
        assertEquals(1, report.unchangedCount());
        assertEquals(0, report.skippedCount());
        assertEquals(0, report.conflictCount());
    }

    @Test
    void doesNotRewriteUnchangedFilesWhenApplying() throws Exception {
        Path output = tempDir.resolve("generated");
        Files.createDirectories(output);
        Path file = output.resolve("stable.txt");
        Files.writeString(file, "stable-content");
        FileTime before = Files.getLastModifiedTime(file);

        Thread.sleep(1200L);

        IncrementalGenerationReport report = IncrementalFileWriter.write(
                List.of(new GenerationFile("stable.txt", "stable-content")),
                output,
                true
        );
        FileTime after = Files.getLastModifiedTime(file);

        assertEquals(0, report.addedCount());
        assertEquals(0, report.changedCount());
        assertEquals(1, report.unchangedCount());
        assertEquals(before, after);
    }

    @Test
    void skipsChangedFilesWhenOverwriteDisabled() throws Exception {
        Path output = tempDir.resolve("generated");
        Files.createDirectories(output);
        Path file = output.resolve("config.txt");
        Files.writeString(file, "existing");

        IncrementalGenerationReport report = IncrementalFileWriter.write(
                List.of(new GenerationFile("config.txt", "new-value")),
                output,
                false
        );

        assertEquals(0, report.addedCount());
        assertEquals(0, report.changedCount());
        assertEquals(0, report.unchangedCount());
        assertEquals(1, report.skippedCount());
        assertEquals("existing", Files.readString(file));
    }

    @Test
    void analyzePreviewMarksChangedFilesAsSkippedWhenOverwriteDisabled() throws Exception {
        Path output = tempDir.resolve("generated-preview");
        Files.createDirectories(output);
        Files.writeString(output.resolve("alpha.txt"), "same");
        Files.writeString(output.resolve("beta.txt"), "old");

        List<GenerationFile> planned = List.of(
                new GenerationFile("gamma.txt", "new"),
                new GenerationFile("beta.txt", "new-content"),
                new GenerationFile("alpha.txt", "same")
        );

        IncrementalGenerationReport report = IncrementalFileWriter.analyze(planned, output, false);

        assertEquals(1, report.addedCount());
        assertEquals(0, report.changedCount());
        assertEquals(1, report.unchangedCount());
        assertEquals(1, report.skippedCount());
        assertEquals(0, report.conflictCount());
    }

    @Test
    void reportsConflictAndPreservesProtectedUserEditedFilesInMergeSafeMode() throws Exception {
        Path output = tempDir.resolve("generated");
        Files.createDirectories(output);
        String relativePath = "src/main/java/dev/demo/tools/CreateOrderToolHandler.java";

        IncrementalFileWriter.writeMergeSafe(
                List.of(new GenerationFile(relativePath, "generated-v1")),
                output,
                true
        );

        Path target = output.resolve(relativePath);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "user-edited-content");

        IncrementalGenerationReport report = IncrementalFileWriter.writeMergeSafe(
                List.of(new GenerationFile(relativePath, "generated-v1")),
                output,
                true
        );

        assertEquals(1, report.conflictCount());
        assertEquals(GenerationFileOwnership.PROTECTED, report.files().get(0).ownership());
        assertEquals(GenerationFileChangeStatus.CONFLICT, report.files().get(0).status());
        assertEquals("user-edited-content", Files.readString(target));
    }

    @Test
    void safelyReplacesProtectedFileWhenNoLocalEditsDetected() throws Exception {
        Path output = tempDir.resolve("generated");
        Files.createDirectories(output);
        String relativePath = "src/main/resources/application.yml";

        IncrementalFileWriter.writeMergeSafe(
                List.of(new GenerationFile(relativePath, "generated-v1")),
                output,
                true
        );

        IncrementalGenerationReport report = IncrementalFileWriter.writeMergeSafe(
                List.of(new GenerationFile(relativePath, "generated-v2")),
                output,
                true
        );

        Path target = output.resolve(relativePath);
        assertEquals(1, report.changedCount());
        assertEquals(0, report.conflictCount());
        assertEquals("generated-v2", Files.readString(target));
    }
}
