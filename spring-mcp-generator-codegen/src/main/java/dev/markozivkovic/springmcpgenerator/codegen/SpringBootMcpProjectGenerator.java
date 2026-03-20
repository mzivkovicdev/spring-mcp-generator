package dev.markozivkovic.springmcpgenerator.codegen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import dev.markozivkovic.springmcpgenerator.codegen.template.FreemarkerTemplateRenderer;
import dev.markozivkovic.springmcpgenerator.codegen.template.TemplateRenderer;
import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.api.ProjectGenerator;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
/**
 * Deterministic Spring Boot MCP project generator based on the canonical model.
 *
 * <p>The generator plans readable source/resource files first and can then write them to disk.
 * It validates unsupported runtime mapping combinations early so plugin goals fail fast.</p>
 *
 * <p>Public generation API.</p>
 */
public class SpringBootMcpProjectGenerator implements ProjectGenerator {

    private static final String GOVERNANCE_MANIFEST_SCHEMA_VERSION = "governance-manifest-v1";
    private static final Set<String> SUPPORTED_RUNTIME_HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> SUPPORTED_RUNTIME_REQUEST_BODY_METHODS = Set.of("POST", "PUT", "PATCH");
    private static final String SUPPORTED_RUNTIME_HTTP_METHODS_TEXT = "GET, POST, PUT, PATCH, DELETE";
    private static final String SUPPORTED_RUNTIME_REQUEST_BODY_METHODS_TEXT = "POST, PUT, PATCH";
    private static final Set<String> SUPPORTED_RUNTIME_INPUT_SOURCES = Set.of("path", "query", "header", "requestBody", "argument");
    private static final Pattern HEADER_NAME_PATTERN = Pattern.compile("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$");

    private final TemplateRenderer templateRenderer;

    /**
     * Creates a generator using the default FreeMarker-based template renderer.
     */
    public SpringBootMcpProjectGenerator() {
        this(new FreemarkerTemplateRenderer());
    }

    /**
     * Creates a generator with an explicit template renderer.
     *
     * @param templateRenderer renderer used for all text-based output templates
     */
    public SpringBootMcpProjectGenerator(final TemplateRenderer templateRenderer) {
        this.templateRenderer = templateRenderer;
    }
    
    /**
     * Builds a deterministic in-memory file plan for one canonical spec.
     *
     * @param spec canonical generation input after mapping and overrides
     * @return sorted list of generated files ready for preview/regeneration/write
     * @throws GeneratorValidationException when canonical input requests unsupported runtime mapping
     */
    @Override
    public List<GenerationFile> plan(final GeneratorSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");

        final GeneratorProjectSpec project = spec.projectSpec();
        final String basePackagePath = packageToPath(project.basePackage());
        final String applicationClassName = toClassName(project.artifactId()) + "Application";
        final String sourceType = spec.sourceType();

        final List<ToolTemplateModel> tools = spec.mcpServerSpec().tools().stream()
                .sorted(Comparator.comparing(ToolDefinition::toolName))
                .map(this::toToolTemplateModel)
                .toList();
        final List<GovernanceManifestToolModel> governanceManifestTools = spec.mcpServerSpec().tools().stream()
                .sorted(Comparator.comparing(ToolDefinition::toolName))
                .map(tool -> toGovernanceManifestToolModel(tool, sourceType))
                .toList();

        final Map<String, Object> baseModel = Map.of(
                "project", project,
                "server", spec.mcpServerSpec(),
                "applicationClassName", applicationClassName,
                "tools", tools,
                "governanceManifestSchemaVersion", GOVERNANCE_MANIFEST_SCHEMA_VERSION,
                "governanceSourceType", sourceType,
                "governanceManifestTools", governanceManifestTools
        );

        final List<GenerationFile> files = new ArrayList<>();
        files.add(new GenerationFile("pom.xml", templateRenderer.render("project/pom.xml.ftl", baseModel)));
        files.add(new GenerationFile("README.md", templateRenderer.render("project/README.md.ftl", baseModel)));
        files.add(new GenerationFile("src/main/resources/application.yml",
                templateRenderer.render("project/application.yml.ftl", baseModel)));
        files.add(new GenerationFile("src/main/resources/governance-manifest.json",
                templateRenderer.render("project/governance-manifest.json.ftl", baseModel)));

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
                "src/main/java/" + basePackagePath + "/governance/ToolGovernanceException.java",
                templateRenderer.render("java/governance/ToolGovernanceException.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/AuditMasking.java",
                templateRenderer.render("java/governance/AuditMasking.java.ftl", javaModel(project.basePackage()))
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
                "src/main/java/" + basePackagePath + "/governance/ToolAuthorizationRequest.java",
                templateRenderer.render("java/governance/ToolAuthorizationRequest.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/SpringSecurityAuthenticationResolver.java",
                templateRenderer.render("java/governance/SpringSecurityAuthenticationResolver.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolAuditHook.java",
                templateRenderer.render("java/governance/ToolAuditHook.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolAuditEvent.java",
                templateRenderer.render("java/governance/ToolAuditEvent.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolAuditSink.java",
                templateRenderer.render("java/governance/ToolAuditSink.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/JsonLinesFileToolAuditSink.java",
                templateRenderer.render("java/governance/JsonLinesFileToolAuditSink.java.ftl", javaModel(project.basePackage()))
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
                "src/main/java/" + basePackagePath + "/governance/ToolRateLimitRequest.java",
                templateRenderer.render("java/governance/ToolRateLimitRequest.java.ftl", javaModel(project.basePackage()))
        ));
        files.add(new GenerationFile(
                "src/main/java/" + basePackagePath + "/governance/ToolRateLimitDecision.java",
                templateRenderer.render("java/governance/ToolRateLimitDecision.java.ftl", javaModel(project.basePackage()))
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

    /**
     * Writes planned files for the provided spec into the target output directory.
     *
     * @param spec canonical generation input after mapping and overrides
     * @param outputDirectory target project directory
     * @throws GeneratorValidationException when writing any generated file fails
     */
    @Override
    public void generate(final GeneratorSpec spec, final Path outputDirectory) {
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");

        final List<GenerationFile> plannedFiles = plan(spec);

        plannedFiles.forEach(file -> {
            final Path targetPath = outputDirectory.resolve(file.relativePath()).normalize();
            try {
                final Path parent = targetPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(targetPath, file.content());
            } catch (final IOException e) {
                throw new GeneratorValidationException("Failed writing generated file: " + targetPath, e);
            }
        });
    }

    /**
     * A minimal Java model containing the base package path.
     *
     * @param basePackage the base package path
     * @return a minimal Java model containing the base package path
     */
    private Map<String, Object> javaModel(final String basePackage) {
        final Map<String, Object> model = new LinkedHashMap<>();
        model.put("basePackage", basePackage);
        return model;
    }

    /**
     * Returns a minimal Java model containing the base package path and the application class name.
     *
     * @param basePackage the base package path
     * @param applicationClassName the application class name
     * @return a minimal Java model containing the base package path and the application class name
     */
    private Map<String, Object> javaModel(final String basePackage, final String applicationClassName) {
        final Map<String, Object> model = javaModel(basePackage);
        model.put("applicationClassName", applicationClassName);
        return model;
    }

    /**
     * Returns a minimal Java model containing the base package path and the tool template model.
     *
     * @param basePackage the base package path
     * @param tool        the tool template model
     * @return a minimal Java model containing the base package path and the tool template model
     */
    private Map<String, Object> toolModel(final String basePackage, final ToolTemplateModel tool) {
        final Map<String, Object> model = javaModel(basePackage);
        model.put("tool", tool);
        return model;
    }

    /**
     * Returns a minimal Java model containing the base package path and the list of tool template models.
     * This model is used to generate the UpstreamApiClient.java file.
     *
     * @param basePackage the base package path
     * @param tools the list of tool template models
     * @return a minimal Java model containing the base package path and the list of tool template models
     */
    private Map<String, Object> clientModel(final String basePackage, final List<ToolTemplateModel> tools) {
        final Map<String, Object> model = javaModel(basePackage);
        model.put("tools", tools);
        return model;
    }

    /**
     * Transforms a ToolDefinition into a ToolTemplateModel for code generation purposes.
     *
     * @param tool the tool definition
     * @return a tool template model containing the transformed tool data
     */
    private ToolTemplateModel toToolTemplateModel(final ToolDefinition tool) {
        
        final String method = tool.httpMethod().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_RUNTIME_HTTP_METHODS.contains(method)) {
            throw new GeneratorValidationException("Operation " + tool.operationId()
                    + " uses unsupported HTTP method for generated runtime delegation: " + method
                    + ". Supported in this iteration: " + SUPPORTED_RUNTIME_HTTP_METHODS_TEXT + ".");
        }

        final String description = tool.description().isBlank() ? "Generated from operationId " + tool.operationId() : tool.description();
        final String className = toClassName(tool.toolName()) + "ToolHandler";
        final String clientMethodName = toMethodName(tool.operationId());

        final List<InputFieldTemplateModel> inputFields = tool.inputSchema().fields().stream()
                .map(this::toInputFieldTemplateModel)
                .toList();
        final List<OutputFieldTemplateModel> outputFields = tool.outputSchema().fields().stream()
                .map(this::toOutputFieldTemplateModel)
                .toList();

        final List<ClientParameterTemplateModel> pathFields = new ArrayList<>();
        final List<ClientParameterTemplateModel> queryFields = new ArrayList<>();
        final List<ClientHeaderTemplateModel> headerFields = new ArrayList<>();
        final List<ClientBodyFieldTemplateModel> bodyFields = new ArrayList<>();

        tool.inputSchema().fields().forEach(field -> {
            final String source = field.source();
            if (!SUPPORTED_RUNTIME_INPUT_SOURCES.contains(source)) {
                throw new GeneratorValidationException("Operation " + tool.operationId()
                        + " uses unsupported input source for generated runtime delegation: " + source
                        + ". Supported in this iteration: path, query, header, requestBody, argument.");
            }

            switch (source) {
                case "path" -> pathFields.add(toClientParameterField(field, "path", tool.operationId()));
                case "query" -> queryFields.add(toClientParameterField(field, "query", tool.operationId()));
                case "header" -> headerFields.add(toClientHeaderField(field, tool.operationId()));
                case "requestBody" -> {
                    if (!SUPPORTED_RUNTIME_REQUEST_BODY_METHODS.contains(method)) {
                        throw new GeneratorValidationException("Operation " + tool.operationId()
                                + " uses requestBody with HTTP method " + method
                                + ", which is not supported by generated runtime delegation in this iteration."
                                + " Supported requestBody HTTP methods: " + SUPPORTED_RUNTIME_REQUEST_BODY_METHODS_TEXT + ".");
                    }
                    bodyFields.add(toClientBodyField(field, method));
                }
                case "argument" -> {
                    if (!SUPPORTED_RUNTIME_REQUEST_BODY_METHODS.contains(method)) {
                        throw new GeneratorValidationException("Operation " + tool.operationId()
                                + " uses argument input with HTTP method " + method
                                + ", which is not supported by generated runtime delegation in this iteration."
                                + " Supported argument HTTP methods: " + SUPPORTED_RUNTIME_REQUEST_BODY_METHODS_TEXT + ".");
                    }
                    bodyFields.add(toClientBodyField(field, method));
                }
                default -> throw new GeneratorValidationException("Unexpected input source '" + source
                        + "' for operation " + tool.operationId() + ".");
            }
        });

        final boolean responseNoContent = "none".equalsIgnoreCase(tool.outputSchema().schemaType());

        return new ToolTemplateModel(
                className, tool.toolName(), description, method, tool.path(), tool.enabled(),
                tool.exposurePolicy().exposed(), tool.exposurePolicy().level(), tool.tags(),
                tool.authRequired(), tool.auditPolicy().enabled(),
                tool.auditPolicy().maskFields(), tool.rateLimitPolicy().requestsPerMinute(),
                tool.operationId(), clientMethodName, responseNoContent, tool.outputSchema().schemaType(), inputFields,
                outputFields,
                List.copyOf(pathFields), List.copyOf(queryFields), List.copyOf(headerFields), List.copyOf(bodyFields)
        );
    }

    private GovernanceManifestToolModel toGovernanceManifestToolModel(
            final ToolDefinition tool,
            final String sourceType
    ) {
        List<String> inputFieldNames = tool.inputSchema().fields().stream()
                .map(SchemaField::name)
                .toList();
        List<String> inputSources = distinctInputSources(tool.inputSchema().fields());

        return new GovernanceManifestToolModel(
                tool.operationId(),
                tool.toolName(),
                tool.exposedName(),
                sourceType,
                tool.operationId(),
                tool.httpMethod().toUpperCase(Locale.ROOT),
                tool.path(),
                tool.enabled(),
                tool.exposurePolicy().exposed(),
                tool.exposurePolicy().level(),
                tool.authRequired(),
                tool.auditPolicy().enabled(),
                tool.auditPolicy().maskFields(),
                tool.rateLimitPolicy().requestsPerMinute(),
                tool.tags(),
                inputFieldNames,
                inputSources
        );
    }

    private List<String> distinctInputSources(List<SchemaField> fields) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        fields.stream()
                .map(SchemaField::source)
                .filter(Objects::nonNull)
                .forEach(ordered::add);
        return List.copyOf(ordered);
    }

    /**
     * Transforms a canonical schema field into a FreeMarker template model.
     *
     * @param field the canonical schema field to transform
     * @return the transformed template model
     */
    private InputFieldTemplateModel toInputFieldTemplateModel(final SchemaField field) {
        
        return new InputFieldTemplateModel(
                field.name(),
                field.type(),
                field.source(),
                field.required(),
                field.itemType(),
                field.schemaRef()
        );
    }

    /**
     * Transforms a canonical schema field into a FreeMarker template model for code generation purposes.
     *
     * @param field the canonical schema field to transform
     * @return the transformed template model
     */
    private OutputFieldTemplateModel toOutputFieldTemplateModel(final SchemaField field) {
        return new OutputFieldTemplateModel(
                field.name(),
                field.type(),
                field.source(),
                field.required(),
                field.itemType(),
                field.schemaRef()
        );
    }

    /**
     * Transforms a base package path into a directory path.
     * This transformation is useful for generating project files with a standard directory structure.
     *
     * @param basePackage the base package path
     * @return the transformed directory path
     */
    private String packageToPath(final String basePackage) {
        return basePackage.replace('.', '/');
    }

    /**
     * Transforms a raw tool name into a valid Java class name.
     * The transformation rules are as follows:
     *  - Trims the input string
     *  - Replaces any non-alphanumeric characters with spaces
     *  - Splits the string into parts using spaces as separators
     *  - Capitalizes the first character of each part
     *  - Removes any blank parts
     *  - Appends the parts to form the final class name
     *  - If the final class name is empty, appends "Generated"
     *  - If the first character of the final class name is a digit, prepends "Tool"
     *
     * @param rawName the raw tool name to transform
     * @return the transformed Java class name
     */
    private String toClassName(String rawName) {
        
        final String cleaned = rawName == null ? "Generated" : rawName.trim();
        if (cleaned.isEmpty()) return "Generated";

        final String normalized = cleaned.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        final List<String> parts = Arrays.asList(normalized.split("[^A-Za-z0-9]+"));
        final StringBuilder builder = new StringBuilder();

        parts.stream()
                .filter(part -> !part.isBlank())
                .forEach(part -> {
                    builder.append(Character.toUpperCase(part.charAt(0)));
                    if (part.length() > 1) {
                        builder.append(part.substring(1));
                    }
        });

        if (builder.isEmpty()) {
            builder.append("Generated");
        }
        if (Character.isDigit(builder.charAt(0))) {
            builder.insert(0, "Tool");
        }
        return builder.toString();
    }

    /**
     * Transforms a raw tool name into a valid Java method name.
     * The transformation rules are as follows:
     *  - Uses the transformed class name from {@link #toClassName(String)}
     *  - Converts the first character of the class name to lowercase
     *  - Appends the rest of the class name to form the final method name
     *
     * @param rawName the raw tool name to transform
     * @return the transformed Java method name
     */
    private String toMethodName(final String rawName) {
        final String className = toClassName(rawName);
        return Character.toLowerCase(className.charAt(0)) + className.substring(1);
    }

    /**
     * Transforms a canonical schema field into a FreeMarker client parameter template model.
     * The transformation rules are as follows:
     *  - Checks if the input field name is null or does not start with the expected source prefix
     *  - Checks if the input field name length is less than or equal to the prefix length
     *  - Throws a GeneratorValidationException if the input field name is invalid
     *  - Substrings the input field name to extract the parameter name
     *  - Returns a new ClientParameterTemplateModel with the input name, parameter name, and required flag
     *
     * @param field the canonical schema field to transform
     * @param expectedSource the expected source prefix for the input field name
     * @param operationId the operation ID for the exception message
     * @return the transformed client parameter template model
     */
    private ClientParameterTemplateModel toClientParameterField(final SchemaField field,
                final String expectedSource, final String operationId) {
        
        final String prefix = expectedSource + ".";
        final String inputName = field.name();
        
        if (inputName == null || !inputName.startsWith(prefix) || inputName.length() <= prefix.length()) {
            throw new GeneratorValidationException("Operation " + operationId + " has invalid "
                    + expectedSource + " input field name '" + inputName + "'. Expected format: "
                    + expectedSource + ".<name>.");
        }
        
        final String parameterName = inputName.substring(prefix.length());
        
        return new ClientParameterTemplateModel(inputName, parameterName, field.required());
    }

    /**
     * Transforms a canonical schema field into a FreeMarker client body field template model.
     * The transformation rules are as follows:
     *  - Returns a new ClientBodyFieldTemplateModel with the input name and required flag
     *
     * @param field the canonical schema field to transform
     * @return the transformed client body field template model
     */
    private ClientBodyFieldTemplateModel toClientBodyField(final SchemaField field, final String method) {
        return new ClientBodyFieldTemplateModel(
                field.name(),
                field.required(),
                field.nullable(),
                field.rootValue(),
                "PATCH".equals(method)
        );
    }

    /**
     * Transforms a canonical schema field into a FreeMarker client header field template model.
     * The transformation rules are as follows:
     *  - Checks if the input field name is null or does not start with the expected source prefix
     *  - Checks if the input field name length is less than or equal to the prefix length
     *  - Throws a GeneratorValidationException if the input field name is invalid
     *  - Substrings the input field name to extract the parameter name
     *  - Returns a new ClientHeaderTemplateModel with the input name, header name, and required flag
     *
     * @param field       the canonical schema field to transform
     * @param operationId the operation ID for the exception message
     * @return the transformed client header field template model
     */
    private ClientHeaderTemplateModel toClientHeaderField(final SchemaField field, final String operationId) {
        final String prefix = "header.";
        final String inputName = field.name();
        if (inputName == null || !inputName.startsWith(prefix) || inputName.length() <= prefix.length()) {
            throw new GeneratorValidationException("Operation " + operationId + " has invalid header input field name '"
                    + inputName + "'. Expected format: header.<name>.");
        }

        String headerName = field.wireName();
        if (headerName == null || headerName.isBlank()) {
            headerName = inputName.substring(prefix.length()).replace('_', '-');
        }
        headerName = headerName.trim();

        if (headerName.isBlank()) {
            throw new GeneratorValidationException("Operation " + operationId
                    + " has header field '" + inputName + "' with blank outbound header name.");
        }
        if (!HEADER_NAME_PATTERN.matcher(headerName).matches()) {
            throw new GeneratorValidationException("Operation " + operationId
                    + " has header field '" + inputName + "' with invalid outbound header name: " + headerName
                    + ". Header names must match HTTP token syntax.");
        }

        return new ClientHeaderTemplateModel(inputName, headerName, field.required());
    }

    /**
     * Template model for one generated tool and its governance/runtime metadata.
     *
     * <p>Internal generator detail; not a stable external API contract.</p>
     */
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
            boolean authRequired,
            boolean auditEnabled,
            List<String> auditMaskFields,
            Integer requestsPerMinute,
            String operationId,
            String clientMethodName,
            boolean responseNoContent,
            String outputSchemaType,
            List<InputFieldTemplateModel> inputFields,
            List<OutputFieldTemplateModel> outputFields,
            List<ClientParameterTemplateModel> pathFields,
            List<ClientParameterTemplateModel> queryFields,
            List<ClientHeaderTemplateModel> headerFields,
            List<ClientBodyFieldTemplateModel> bodyFields
    ) {
    }

    /**
     * Template model for one governance manifest entry.
     *
     * <p>Internal generator detail; not a stable external API contract.</p>
     */
    public record GovernanceManifestToolModel(
            String operationId,
            String toolName,
            String exposedName,
            String sourceType,
            String sourceReference,
            String httpMethod,
            String path,
            boolean enabled,
            boolean exposed,
            String exposureLevel,
            boolean authRequired,
            boolean auditEnabled,
            List<String> auditMaskFields,
            Integer requestsPerMinute,
            List<String> tags,
            List<String> inputFieldNames,
            List<String> inputSources
    ) {
    }

    /**
     * Template model for one tool input field.
     *
     * <p>Internal generator detail; not a stable external API contract.</p>
     */
    public record InputFieldTemplateModel(
            String name,
            String type,
            String source,
            boolean required,
            String itemType,
            String schemaRef
    ) {
    }

    /**
     * Template model for one tool output field.
     *
     * <p>Internal generator detail; not a stable external API contract.</p>
     */
    public record OutputFieldTemplateModel(
            String name,
            String type,
            String source,
            boolean required,
            String itemType,
            String schemaRef
    ) {
    }

    /**
     * Template model for one delegated client path/query parameter.
     */
    public record ClientParameterTemplateModel(String inputName, String parameterName, boolean required) {
    }

    /**
     * Template model for one delegated client header parameter.
     */
    public record ClientHeaderTemplateModel(String inputName, String headerName, boolean required) {
    }

    /**
     * Template model for delegated request-body shaping.
     */
    public record ClientBodyFieldTemplateModel(
            String inputName,
            boolean required,
            boolean nullable,
            boolean rootValue,
            boolean partialUpdate
    ) {
    }
}
