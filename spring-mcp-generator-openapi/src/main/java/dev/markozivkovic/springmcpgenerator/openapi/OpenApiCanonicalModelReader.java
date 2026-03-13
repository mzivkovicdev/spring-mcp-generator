package dev.markozivkovic.springmcpgenerator.openapi;

import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorOverrides;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.openapi.config.GeneratorConfigParser;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * OpenAPI-first reader that maps an OpenAPI 3.x file into the canonical generator model.
 */
public class OpenApiCanonicalModelReader implements CanonicalModelReader {

    private final GeneratorConfigParser configParser;

    public OpenApiCanonicalModelReader() {
        this(new GeneratorConfigParser());
    }

    public OpenApiCanonicalModelReader(GeneratorConfigParser configParser) {
        this.configParser = Objects.requireNonNull(configParser, "configParser must not be null");
    }

    @Override
    public GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults) {
        if (primaryInput == null || !Files.exists(primaryInput)) {
            throw new GeneratorValidationException("OpenAPI file does not exist: " + primaryInput);
        }
        if (defaults == null) {
            throw new IllegalArgumentException("defaults must not be null");
        }

        GeneratorOverrides overrides = configParser.parse(optionalConfig);
        OpenAPI openApi = parseOpenApi(primaryInput);
        GeneratorProjectSpec projectSpec = mergeProjectSpec(defaults, overrides.generator());
        List<ToolDefinition> tools = mapTools(openApi, overrides);
        String serverName = pick(overrides.mcp().server().name(), projectSpec.artifactId());
        String serverVersion = pick(overrides.mcp().server().version(), projectSpec.version());

        return new GeneratorSpec(projectSpec, new McpServerSpec(serverName, serverVersion, tools));
    }

    private OpenAPI parseOpenApi(Path input) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);

        SwaggerParseResult parseResult = new OpenAPIParser().readLocation(input.toString(), null, options);
        OpenAPI openApi = parseResult.getOpenAPI();
        if (openApi == null) {
            String parserMessage = String.join("; ", parseResult.getMessages());
            String suffix = parserMessage.isBlank() ? "" : " Details: " + parserMessage;
            throw new GeneratorValidationException("Invalid OpenAPI input: " + input + "." + suffix);
        }

        String openApiVersion = openApi.getOpenapi();
        if (openApiVersion == null || !openApiVersion.startsWith("3.")) {
            throw new GeneratorValidationException("Unsupported OpenAPI version: " + openApiVersion + ". Only OpenAPI 3.x is supported.");
        }

        if (openApi.getPaths() == null || openApi.getPaths().isEmpty()) {
            throw new GeneratorValidationException("OpenAPI input does not define any paths/operations.");
        }

        return openApi;
    }

    private GeneratorProjectSpec mergeProjectSpec(
            GeneratorProjectSpec defaults,
            GeneratorOverrides.GeneratorProjectOverrides overrides
    ) {
        return new GeneratorProjectSpec(
                pick(overrides.groupId(), defaults.groupId()),
                pick(overrides.artifactId(), defaults.artifactId()),
                pick(overrides.version(), defaults.version()),
                pick(overrides.basePackage(), defaults.basePackage()),
                pick(overrides.projectName(), defaults.projectName()),
                pick(overrides.description(), defaults.description())
        );
    }

    private List<ToolDefinition> mapTools(OpenAPI openApi, GeneratorOverrides overrides) {
        Map<String, OperationRef> operations = collectOperations(openApi);
        validateOverrideReferences(operations, overrides);

        List<ToolDefinition> tools = new ArrayList<>();

        for (OperationRef operationRef : operations.values()) {
            Operation operation = operationRef.operation();
            String operationId = operation.getOperationId();
            if (operationId == null || operationId.isBlank()) {
                throw new GeneratorValidationException("Operation " + operationRef.method() + " " + operationRef.path()
                        + " is missing required operationId.");
            }

            Optional<GeneratorOverrides.ToolOverride> override = overrides.findToolOverride(operationId);
            boolean enabled = resolveEnabled(overrides, override);
            if (!enabled) {
                continue;
            }

            String toolName = override.map(o -> pick(o.exposedName(), operationId)).orElse(operationId);
            String description = override.map(o -> pick(o.description(), operation.getSummary())).orElseGet(() ->
                    pick(operation.getSummary(), operation.getDescription()));
            List<String> tags = override.map(o -> o.tags().isEmpty() ? normalizeTags(operation.getTags()) : o.tags())
                    .orElseGet(() -> normalizeTags(operation.getTags()));

            InputSchema inputSchema = buildInputSchema(operationRef);
            OutputSchema outputSchema = buildOutputSchema(operationRef);

            ToolDefinition tool = new ToolDefinition(
                    operationId,
                    toolName,
                    description == null ? "" : description,
                    operationRef.method(),
                    operationRef.path(),
                    true,
                    tags,
                    inputSchema,
                    outputSchema,
                    override.map(GeneratorOverrides.ToolOverride::securityPolicy).orElse(null),
                    override.map(GeneratorOverrides.ToolOverride::auditPolicy).orElse(null),
                    override.map(GeneratorOverrides.ToolOverride::rateLimitPolicy).orElse(null)
            );
            tools.add(tool);
        }

        if (tools.isEmpty()) {
            throw new GeneratorValidationException("No operations are eligible for generation after applying overrides.");
        }

        tools.sort(Comparator.comparing(ToolDefinition::toolName));
        validateDuplicateToolNames(tools);
        return tools;
    }

    private Map<String, OperationRef> collectOperations(OpenAPI openApi) {
        Map<String, OperationRef> operations = new LinkedHashMap<>();

        openApi.getPaths().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(pathEntry -> {
                    String path = pathEntry.getKey();
                    PathItem pathItem = pathEntry.getValue();
                    if (pathItem == null || pathItem.readOperationsMap() == null) {
                        return;
                    }

                    pathItem.readOperationsMap().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey(Comparator.comparing(Enum::name)))
                            .forEach(opEntry -> {
                                Operation operation = opEntry.getValue();
                                if (operation == null) {
                                    return;
                                }
                                String operationId = operation.getOperationId();
                                if (operationId == null || operationId.isBlank()) {
                                    throw new GeneratorValidationException("Operation " + opEntry.getKey().name()
                                            + " " + path + " is missing required operationId.");
                                }
                                if (operations.containsKey(operationId)) {
                                    throw new GeneratorValidationException("Duplicate operationId found in OpenAPI: " + operationId);
                                }
                                operations.put(operationId, new OperationRef(path, opEntry.getKey().name(), operation));
                            });
                });

        return operations;
    }

    private void validateOverrideReferences(Map<String, OperationRef> operations, GeneratorOverrides overrides) {
        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (!operations.containsKey(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unknown operationId: " + overrideOperationId);
            }
        }
    }

    private boolean resolveEnabled(
            GeneratorOverrides overrides,
            Optional<GeneratorOverrides.ToolOverride> override
    ) {
        if (overrides.hasToolOverrides()) {
            return override.isPresent() && Boolean.TRUE.equals(override.get().enabled());
        }
        return override.map(o -> !Boolean.FALSE.equals(o.enabled())).orElse(true);
    }

    private InputSchema buildInputSchema(OperationRef operationRef) {
        List<SchemaField> fields = new ArrayList<>();
        Set<String> usedNames = new HashSet<>();

        Operation operation = operationRef.operation();
        if (operation.getParameters() != null) {
            for (Parameter parameter : operation.getParameters()) {
                if (parameter == null || parameter.getName() == null || parameter.getName().isBlank()) {
                    continue;
                }
                String fieldName = parameter.getName().trim();
                if (!usedNames.add(fieldName)) {
                    throw new GeneratorValidationException("Duplicate input field name for operationId "
                            + operation.getOperationId() + ": " + fieldName);
                }
                String schemaType = schemaType(parameter.getSchema());
                fields.add(new SchemaField(
                        fieldName,
                        schemaType,
                        Boolean.TRUE.equals(parameter.getRequired()),
                        safe(parameter.getDescription()),
                        parameter.getIn() == null ? "parameter" : parameter.getIn()
                ));
            }
        }

        if (operation.getRequestBody() != null) {
            Content content = operation.getRequestBody().getContent();
            MediaType mediaType = pickPreferredMediaType(content, operation.getOperationId());
            if (mediaType == null || mediaType.getSchema() == null) {
                throw new GeneratorValidationException("Operation " + operation.getOperationId()
                        + " has requestBody without schema, which is unsupported.");
            }
            Schema<?> schema = mediaType.getSchema();
            String type = schemaType(schema);
            if (!"object".equals(type)) {
                throw new GeneratorValidationException("Operation " + operation.getOperationId()
                        + " has unsupported requestBody schema type: " + type + ". Only object is supported in v1.");
            }
            Map<String, Schema> properties = schema.getProperties() == null ? Map.of() : schema.getProperties();
            Set<String> required = new HashSet<>(schema.getRequired() == null ? List.of() : schema.getRequired());

            for (Map.Entry<String, Schema> entry : properties.entrySet()) {
                String fieldName = entry.getKey();
                if (!usedNames.add(fieldName)) {
                    throw new GeneratorValidationException("Duplicate input field name for operationId "
                            + operation.getOperationId() + ": " + fieldName);
                }
                Schema<?> propertySchema = entry.getValue();
                fields.add(new SchemaField(
                        fieldName,
                        schemaType(propertySchema),
                        required.contains(fieldName),
                        safe(propertySchema == null ? null : propertySchema.getDescription()),
                        "requestBody"
                ));
            }
        }

        fields.sort(Comparator.comparing(SchemaField::name));
        return new InputSchema(fields);
    }

    private OutputSchema buildOutputSchema(OperationRef operationRef) {
        Operation operation = operationRef.operation();
        if (operation.getResponses() == null || operation.getResponses().isEmpty()) {
            return new OutputSchema("application/json", "object", "No response schema declared");
        }

        return operation.getResponses().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .filter(entry -> entry.getKey() != null && entry.getKey().startsWith("2"))
                .findFirst()
                .map(entry -> {
                    Content content = entry.getValue().getContent();
                    if (content == null || content.isEmpty()) {
                        return new OutputSchema("application/json", "object", safe(entry.getValue().getDescription()));
                    }
                    Map.Entry<String, MediaType> preferred = chooseMediaTypeEntry(content);
                    String contentType = preferred.getKey();
                    Schema<?> schema = preferred.getValue() == null ? null : preferred.getValue().getSchema();
                    String schemaType = schemaType(schema);
                    String description = safe(schema == null ? entry.getValue().getDescription() : schema.getDescription());
                    return new OutputSchema(contentType, schemaType, description);
                })
                .orElseGet(() -> new OutputSchema("application/json", "object", "No successful response schema declared"));
    }

    private MediaType pickPreferredMediaType(Content content, String operationId) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        Map.Entry<String, MediaType> chosen = chooseMediaTypeEntry(content);
        if (chosen == null) {
            throw new GeneratorValidationException("Operation " + operationId + " has unsupported requestBody content.");
        }
        return chosen.getValue();
    }

    private Map.Entry<String, MediaType> chooseMediaTypeEntry(Content content) {
        if (content.containsKey("application/json")) {
            return Map.entry("application/json", content.get("application/json"));
        }

        return content.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .findFirst()
                .orElse(null);
    }

    private String schemaType(Schema<?> schema) {
        if (schema == null) {
            return "object";
        }
        if (schema.getType() != null) {
            return schema.getType();
        }
        if (schema.get$ref() != null) {
            return "object";
        }
        if (schema.getProperties() != null && !schema.getProperties().isEmpty()) {
            return "object";
        }
        return "object";
    }

    private void validateDuplicateToolNames(List<ToolDefinition> tools) {
        Map<String, Integer> counts = new HashMap<>();
        for (ToolDefinition tool : tools) {
            counts.merge(tool.toolName(), 1, Integer::sum);
        }

        List<String> duplicates = counts.entrySet().stream()
                .filter(entry -> entry.getValue() > 1)
                .map(Map.Entry::getKey)
                .sorted()
                .toList();

        if (!duplicates.isEmpty()) {
            throw new GeneratorValidationException("Duplicate tool names after override mapping: "
                    + String.join(", ", duplicates));
        }
    }

    private List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return List.of();
        }
        return tags.stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isBlank()).distinct().toList();
    }

    private String pick(String first, String fallback) {
        return (first == null || first.isBlank()) ? fallback : first.trim();
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private record OperationRef(String path, String method, Operation operation) {
    }
}
