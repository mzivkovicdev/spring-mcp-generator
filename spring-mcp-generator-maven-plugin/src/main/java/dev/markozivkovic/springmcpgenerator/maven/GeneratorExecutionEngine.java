package dev.markozivkovic.springmcpgenerator.maven;

import dev.markozivkovic.springmcpgenerator.codegen.SpringBootMcpProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.api.ProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.openapi.OpenApiCanonicalModelReader;

import java.util.List;
import java.util.Objects;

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

    public GeneratorSpec generate(GeneratorExecutionRequest request) {
        GeneratorSpec spec = validate(request);
        projectGenerator.generate(spec, request.outputDirectory());
        return spec;
    }
}
