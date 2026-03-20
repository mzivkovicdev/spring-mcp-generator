package dev.markozivkovic.springmcpgenerator.maven;

import java.util.List;
import java.util.Objects;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.api.ProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.openapi.OpenApiCanonicalModelReader;

/**
 * Orchestrates canonical read/validate/plan/write workflow for Maven goals.
 *
 * <p>This type is intentionally small and deterministic so each Mojo can compose the same
 * pipeline for OpenAPI, controller, and service flows.</p>
 *
 * <p>Plugin-internal API.</p>
 */
public class GeneratorExecutionEngine {

    private final CanonicalModelReader modelReader;
    private final ProjectGenerator projectGenerator;

    /**
     * Creates an engine with default OpenAPI reader and Spring Boot generator.
     */
    public GeneratorExecutionEngine() {
        this(new OpenApiCanonicalModelReader(), new SpringBootMcpProjectGenerator());
    }

    /**
     * Creates an engine with explicit reader and generator components.
     */
    public GeneratorExecutionEngine(CanonicalModelReader modelReader, ProjectGenerator projectGenerator) {
        this.modelReader = Objects.requireNonNull(modelReader, "modelReader must not be null");
        this.projectGenerator = Objects.requireNonNull(projectGenerator, "projectGenerator must not be null");
    }

    /**
     * Validates and maps input into canonical generation state.
     */
    public GeneratorSpec validate(GeneratorExecutionRequest request) {
        return modelReader.read(request.inputSpec(), request.generatorConfig(), request.defaults());
    }

    /**
     * Returns deterministic planned files without writing to disk.
     */
    public List<GenerationFile> dryRun(GeneratorExecutionRequest request) {
        GeneratorSpec spec = validate(request);
        return projectGenerator.plan(spec);
    }

    /**
     * Previews incremental regeneration using default overwrite policy ({@code true}).
     */
    public GenerationExecutionResult previewIncremental(GeneratorExecutionRequest request) {
        return previewIncremental(request, false);
    }

    /**
     * Previews incremental regeneration with explicit merge-safe mode.
     */
    public GenerationExecutionResult previewIncremental(
            GeneratorExecutionRequest request,
            boolean mergeSafe
    ) {
        return previewIncremental(request, true, mergeSafe);
    }

    /**
     * Previews incremental regeneration with explicit overwrite and merge-safe behavior.
     */
    public GenerationExecutionResult previewIncremental(
            GeneratorExecutionRequest request,
            boolean overwriteChangedFiles,
            boolean mergeSafe
    ) {
        GeneratorSpec spec = validate(request);
        List<GenerationFile> plannedFiles = projectGenerator.plan(spec);
        IncrementalGenerationReport report = mergeSafe
                ? IncrementalFileWriter.analyzeMergeSafe(plannedFiles, request.outputDirectory(), overwriteChangedFiles)
                : IncrementalFileWriter.analyze(plannedFiles, request.outputDirectory(), overwriteChangedFiles);
        return new GenerationExecutionResult(spec, report);
    }

    /**
     * Writes incremental generation output with explicit overwrite policy.
     */
    public GenerationExecutionResult generateIncremental(
            GeneratorExecutionRequest request,
            boolean overwriteChangedFiles
    ) {
        return generateIncremental(request, overwriteChangedFiles, false);
    }

    /**
     * Writes incremental generation output with explicit overwrite and merge-safe behavior.
     */
    public GenerationExecutionResult generateIncremental(
            GeneratorExecutionRequest request,
            boolean overwriteChangedFiles,
            boolean mergeSafe
    ) {
        GeneratorSpec spec = validate(request);
        List<GenerationFile> plannedFiles = projectGenerator.plan(spec);
        IncrementalGenerationReport report = mergeSafe
                ? IncrementalFileWriter.writeMergeSafe(
                        plannedFiles,
                        request.outputDirectory(),
                        overwriteChangedFiles
                )
                : IncrementalFileWriter.write(
                        plannedFiles,
                        request.outputDirectory(),
                        overwriteChangedFiles
                );
        return new GenerationExecutionResult(spec, report);
    }

    /**
     * Executes generation and returns the effective canonical spec.
     */
    public GeneratorSpec generate(GeneratorExecutionRequest request) {
        return generateIncremental(request, true, false).spec();
    }
}
