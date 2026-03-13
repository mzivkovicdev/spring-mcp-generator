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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic Spring Boot code generator for the first MCP server skeleton.
 *
 * Generated text files are rendered with FreeMarker templates by default.
 */
public class SpringBootMcpProjectGenerator implements ProjectGenerator {

    private static final Set<String> SUPPORTED_RUNTIME_HTTP_METHODS = Set.of("GET", "POST");
    private static final Set<String> SUPPORTED_RUNTIME_INPUT_SOURCES = Set.of("path", "query", "requestBody");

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
                "src/main/java/" + basePackagePath + "/governance/ToolInvocationGovernance.java",
                templateRenderer.render("java/governance/ToolInvocationGovernance.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolAuthorizer.java",
                templateRenderer.render("java/governance/ToolAuthorizer.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/DefaultToolAuthorizer.java",
                templateRenderer.render("java/governance/DefaultToolAuthorizer.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolAuditHook.java",
                templateRenderer.render("java/governance/ToolAuditHook.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/LoggingToolAuditHook.java",
                templateRenderer.render("java/governance/LoggingToolAuditHook.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolRateLimiter.java",
                templateRenderer.render("java/governance/ToolRateLimiter.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/InMemoryToolRateLimiter.java",
                templateRenderer.render("java/governance/InMemoryToolRateLimiter.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/tools/ToolHandler.java",
                templateRenderer.render("java/tools/ToolHandler.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/client/UpstreamApiClient.java",
                templateRenderer.render("java/client/UpstreamApiClient.java.ftl", clientModel(project.basePackage(), tools))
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

    private Map<String, Object> clientModel(String basePackage, List<ToolTemplateModel> tools) {
        Map<String, Object> model = javaModel(basePackage);
        model.put("tools", tools);
        return model;
    }

    private ToolTemplateModel toToolTemplateModel(ToolDefinition tool) {
        String method = tool.httpMethod().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_RUNTIME_HTTP_METHODS.contains(method)) {
            throw new GeneratorValidationException("Operation " + tool.operationId()
                    + " uses unsupported HTTP method for generated runtime delegation: " + method
                    + ". Supported in this iteration: GET, POST.");
        }

        String description = tool.description().isBlank() ? "Generated from operationId " + tool.operationId() : tool.description();
        String className = toClassName(tool.toolName()) + "ToolHandler";
        String clientMethodName = toMethodName(tool.operationId());

        List<InputFieldTemplateModel> inputFields = tool.inputSchema().fields().stream()
                .map(this::toInputFieldTemplateModel)
                .toList();

        List<ClientParameterTemplateModel> pathFields = new ArrayList<>();
        List<ClientParameterTemplateModel> queryFields = new ArrayList<>();
        List<ClientBodyFieldTemplateModel> bodyFields = new ArrayList<>();

        for (SchemaField field : tool.inputSchema().fields()) {
            String source = field.source();
            if (!SUPPORTED_RUNTIME_INPUT_SOURCES.contains(source)) {
                throw new GeneratorValidationException("Operation " + tool.operationId()
                        + " uses unsupported input source for generated runtime delegation: " + source
                        + ". Supported in this iteration: path, query, requestBody.");
            }

            switch (source) {
                case "path" -> pathFields.add(toClientParameterField(field, "path", tool.operationId()));
                case "query" -> queryFields.add(toClientParameterField(field, "query", tool.operationId()));
                case "requestBody" -> {
                    if (!"POST".equals(method)) {
                        throw new GeneratorValidationException("Operation " + tool.operationId()
                                + " uses requestBody with HTTP method " + method
                                + ", which is not supported by generated runtime delegation in this iteration. "
                                + "Supported requestBody pattern: POST with JSON body.");
                    }
                    bodyFields.add(toClientBodyField(field));
                }
                default -> throw new GeneratorValidationException("Unexpected input source '" + source
                        + "' for operation " + tool.operationId() + ".");
            }
        }

        boolean responseNoContent = "none".equalsIgnoreCase(tool.outputSchema().schemaType());

        return new ToolTemplateModel(
                className,
                tool.toolName(),
                description,
                method,
                tool.path(),
                tool.enabled(),
                tool.exposurePolicy().exposed(),
                tool.exposurePolicy().level(),
                tool.tags(),
                tool.securityPolicy().authenticated(),
                tool.auditPolicy().enabled(),
                tool.auditPolicy().maskFields(),
                tool.rateLimitPolicy().requestsPerMinute(),
                tool.operationId(),
                clientMethodName,
                responseNoContent,
                inputFields,
                List.copyOf(pathFields),
                List.copyOf(queryFields),
                List.copyOf(bodyFields)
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

    private String toMethodName(String rawName) {
        String className = toClassName(rawName);
        return Character.toLowerCase(className.charAt(0)) + className.substring(1);
    }

    private ClientParameterTemplateModel toClientParameterField(SchemaField field, String expectedSource, String operationId) {
        String prefix = expectedSource + ".";
        String inputName = field.name();
        if (inputName == null || !inputName.startsWith(prefix) || inputName.length() <= prefix.length()) {
            throw new GeneratorValidationException("Operation " + operationId + " has invalid "
                    + expectedSource + " input field name '" + inputName + "'. Expected format: "
                    + expectedSource + ".<name>.");
        }
        String parameterName = inputName.substring(prefix.length());
        return new ClientParameterTemplateModel(inputName, parameterName, field.required());
    }

    private ClientBodyFieldTemplateModel toClientBodyField(SchemaField field) {
        return new ClientBodyFieldTemplateModel(field.name(), field.required());
    }

    public record ToolTemplateModel(
            String className,
            String toolName,
            String description,
            String httpMethod,
            String path,
            boolean enabled,
            boolean exposed,
            String exposureLevel,
            List<String> tags,
            boolean requiresAuthentication,
            boolean auditEnabled,
            List<String> auditMaskFields,
            Integer requestsPerMinute,
            String operationId,
            String clientMethodName,
            boolean responseNoContent,
            List<InputFieldTemplateModel> inputFields,
            List<ClientParameterTemplateModel> pathFields,
            List<ClientParameterTemplateModel> queryFields,
            List<ClientBodyFieldTemplateModel> bodyFields
    ) {
    }

    public record InputFieldTemplateModel(String name, String type, String source, boolean required) {
    }

    public record ClientParameterTemplateModel(String inputName, String parameterName, boolean required) {
    }

    public record ClientBodyFieldTemplateModel(String inputName, boolean required) {
    }
}
