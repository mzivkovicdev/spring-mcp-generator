package dev.markozivkovic.springmcpgenerator.codegen;

import dev.markozivkovic.springmcpgenerator.codegen.template.FreemarkerTemplateRenderer;
import dev.markozivkovic.springmcpgenerator.codegen.template.TemplateRenderer;
import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.api.ProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic Spring Boot code generator for the first MCP server skeleton.
 *
 * Generated text files are rendered with FreeMarker templates by default.
 */
public class SpringBootMcpProjectGenerator implements ProjectGenerator {

    private final TemplateRenderer templateRenderer;

    public SpringBootMcpProjectGenerator() {
        this(new FreemarkerTemplateRenderer());
    }

    public SpringBootMcpProjectGenerator(TemplateRenderer templateRenderer) {
        this.templateRenderer = Objects.requireNonNull(templateRenderer, "templateRenderer must not be null");
    }

    @Override
    public List<GenerationFile> plan(GeneratorSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");

        GeneratorProjectSpec project = spec.projectSpec();
        String basePackagePath = packageToPath(project.basePackage());
        String applicationClassName = toClassName(project.artifactId()) + "Application";

        List<ToolTemplateModel> tools = spec.mcpServerSpec().tools().stream()
                .sorted(Comparator.comparing(ToolDefinition::toolName))
                .map(this::toToolTemplateModel)
                .toList();

        Map<String, Object> baseModel = new LinkedHashMap<>();
        baseModel.put("project", project);
        baseModel.put("server", spec.mcpServerSpec());
        baseModel.put("applicationClassName", applicationClassName);
        baseModel.put("tools", tools);

        List<GenerationFile> files = new ArrayList<>();
        files.add(new GenerationFile("pom.xml", templateRenderer.render("project/pom.xml.ftl", baseModel)));
        files.add(new GenerationFile("README.md", templateRenderer.render("project/README.md.ftl", baseModel)));
        files.add(new GenerationFile("src/main/resources/application.yml",
                templateRenderer.render("project/application.yml.ftl", baseModel)));

        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/" + applicationClassName + ".java",
                templateRenderer.render("java/Application.java.ftl", javaModel(project.basePackage(), applicationClassName))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/McpServerConfiguration.java",
                templateRenderer.render("java/config/McpServerConfiguration.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/ToolRegistration.java",
                templateRenderer.render("java/config/ToolRegistration.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/config/UpstreamApiProperties.java",
                templateRenderer.render("java/config/UpstreamApiProperties.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/tools/ToolHandler.java",
                templateRenderer.render("java/tools/ToolHandler.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/client/UpstreamApiClient.java",
                templateRenderer.render("java/client/UpstreamApiClient.java.ftl", javaModel(project.basePackage()))
        ));

        tools.forEach(tool -> files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/tools/" + tool.className() + ".java",
                templateRenderer.render("java/tools/ToolHandlerImpl.java.ftl", toolModel(project.basePackage(), tool))
        )));

        files.sort(Comparator.comparing(GenerationFile::relativePath));
        return files;
    }

    @Override
    public void generate(GeneratorSpec spec, Path outputDirectory) {
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");

        List<GenerationFile> plannedFiles = plan(spec);

        for (GenerationFile file : plannedFiles) {
            Path targetPath = outputDirectory.resolve(file.relativePath()).normalize();
            try {
                Path parent = targetPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(targetPath, file.content());
            } catch (IOException e) {
                throw new GeneratorValidationException("Failed writing generated file: " + targetPath, e);
            }
        }
    }

    private Map<String, Object> javaModel(String basePackage) {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("basePackage", basePackage);
        return model;
    }

    private Map<String, Object> javaModel(String basePackage, String applicationClassName) {
        Map<String, Object> model = javaModel(basePackage);
        model.put("applicationClassName", applicationClassName);
        return model;
    }

    private Map<String, Object> toolModel(String basePackage, ToolTemplateModel tool) {
        Map<String, Object> model = javaModel(basePackage);
        model.put("tool", tool);
        return model;
    }

    private ToolTemplateModel toToolTemplateModel(ToolDefinition tool) {
        String description = tool.description().isBlank() ? "Generated from operationId " + tool.operationId() : tool.description();
        String className = toClassName(tool.toolName()) + "ToolHandler";

        List<InputFieldTemplateModel> inputFields = tool.inputSchema().fields().stream()
                .map(this::toInputFieldTemplateModel)
                .toList();

        return new ToolTemplateModel(
                className,
                tool.toolName(),
                description,
                tool.httpMethod(),
                tool.path(),
                tool.tags(),
                tool.securityPolicy().authenticated(),
                tool.auditPolicy().enabled(),
                tool.rateLimitPolicy().requestsPerMinute(),
                tool.operationId(),
                inputFields
        );
    }

    private InputFieldTemplateModel toInputFieldTemplateModel(SchemaField field) {
        return new InputFieldTemplateModel(
                field.name(),
                field.type(),
                field.source(),
                field.required()
        );
    }

    private String packageToPath(String basePackage) {
        return basePackage.replace('.', '/');
    }

    private String toClassName(String rawName) {
        String cleaned = rawName == null ? "Generated" : rawName.trim();
        if (cleaned.isEmpty()) {
            return "Generated";
        }

        String normalized = cleaned.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        String[] parts = normalized.split("[^A-Za-z0-9]+");
        StringBuilder builder = new StringBuilder();

        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
        }

        if (builder.isEmpty()) {
            builder.append("Generated");
        }
        if (Character.isDigit(builder.charAt(0))) {
            builder.insert(0, "Tool");
        }
        return builder.toString();
    }

    public record ToolTemplateModel(
            String className,
            String toolName,
            String description,
            String httpMethod,
            String path,
            List<String> tags,
            boolean requiresAuthentication,
            boolean auditEnabled,
            Integer requestsPerMinute,
            String operationId,
            List<InputFieldTemplateModel> inputFields
    ) {
    }

    public record InputFieldTemplateModel(String name, String type, String source, boolean required) {
    }
}
