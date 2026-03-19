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
 * Orchestrates read/validate/map/generate flow for Maven goals.
 */
public class GeneratorExecutionEngine {

    private final CanonicalModelReader modelReader;
    private final ProjectGenerator projectGenerator;

    public GeneratorExecutionEngine() {
        this(new OpenApiCanonicalModelReader(), new SpringBootMcpProjectGenerator());
    }

    public GeneratorExecutionEngine(CanonicalModelReader modelReader, ProjectGenerator projectGenerator) {
        this.modelReader = Objects.requireNonNull(modelReader, "modelReader must not be null");
        this.projectGenerator = Objects.requireNonNull(projectGenerator, "projectGenerator must not be null");
    }

    public GeneratorSpec validate(GeneratorExecutionRequest request) {
        return modelReader.read(request.inputSpec(), request.generatorConfig(), request.defaults());
    }

    public List<GenerationFile> dryRun(GeneratorExecutionRequest request) {
        GeneratorSpec spec = validate(request);
        return projectGenerator.plan(spec);
    }

    public GenerationExecutionResult previewIncremental(GeneratorExecutionRequest request) {
        return previewIncremental(request, false);
    }

    public GenerationExecutionResult previewIncremental(
            GeneratorExecutionRequest request,
            boolean mergeSafe
    ) {
        return previewIncremental(request, true, mergeSafe);
    }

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

    public GenerationExecutionResult generateIncremental(
            GeneratorExecutionRequest request,
            boolean overwriteChangedFiles
    ) {
        return generateIncremental(request, overwriteChangedFiles, false);
    }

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

    public GeneratorSpec generate(GeneratorExecutionRequest request) {
        return generateIncremental(request, true, false).spec();
    }
}
