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
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * OpenAPI-first reader that maps an OpenAPI 3.x file into the canonical generator model.
 */
public class OpenApiCanonicalModelReader implements CanonicalModelReader {

    private static final Set<String> SUPPORTED_HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> SUPPORTED_PARAMETER_LOCATIONS = Set.of("path", "query", "header");
    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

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
            Optional<GeneratorOverrides.ToolOverride> override = overrides.findToolOverride(operationId);

            if (!resolveEnabled(overrides, override)) {
                continue;
            }

            String toolName = deriveToolName(operationId, override.map(GeneratorOverrides.ToolOverride::exposedName).orElse(null));
            String defaultDescription = pick(operation.getSummary(), operation.getDescription());
            String description = override.map(o -> pick(o.description(), defaultDescription)).orElse(defaultDescription);
            List<String> tags = override.map(o -> o.tags().isEmpty() ? normalizeTags(operation.getTags()) : o.tags())
                    .orElseGet(() -> normalizeTags(operation.getTags()));

            ToolDefinition tool = new ToolDefinition(
                    operationId,
                    toolName,
                    description == null ? "" : description,
                    operationRef.method(),
                    operationRef.path(),
                    true,
                    tags,
                    buildInputSchema(operationRef),
                    buildOutputSchema(operationRef),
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
                                String method = opEntry.getKey().name().toUpperCase(Locale.ROOT);
                                if (!SUPPORTED_HTTP_METHODS.contains(method)) {
                                    throw new GeneratorValidationException("Operation " + method + " " + path
                                            + " is not supported in v1. Supported methods: "
                                            + String.join(", ", SUPPORTED_HTTP_METHODS));
                                }

                                Operation operation = opEntry.getValue();
                                if (operation == null) {
                                    return;
                                }
                                String operationId = operation.getOperationId();
                                if (operationId == null || operationId.isBlank()) {
                                    throw new GeneratorValidationException("Operation " + method + " " + path
                                            + " is missing required operationId.");
                                }
                                if (operations.containsKey(operationId)) {
                                    throw new GeneratorValidationException("Duplicate operationId found in OpenAPI: " + operationId);
                                }

                                operations.put(operationId, new OperationRef(
                                        path,
                                        method,
                                        operation,
                                        mergePathAndOperationParameters(pathItem, operation)
                                ));
                            });
                });

        return operations;
    }

    private List<Parameter> mergePathAndOperationParameters(PathItem pathItem, Operation operation) {
        Map<String, Parameter> merged = new LinkedHashMap<>();

        if (pathItem.getParameters() != null) {
            for (Parameter parameter : pathItem.getParameters()) {
                if (parameter == null || parameter.getName() == null || parameter.getIn() == null) {
                    continue;
                }
                merged.put(parameter.getIn() + ":" + parameter.getName(), parameter);
            }
        }

        if (operation.getParameters() != null) {
            for (Parameter parameter : operation.getParameters()) {
                if (parameter == null || parameter.getName() == null || parameter.getIn() == null) {
                    continue;
                }
                // Operation-level parameters override path-level parameters.
                merged.put(parameter.getIn() + ":" + parameter.getName(), parameter);
            }
        }

        return merged.values().stream()
                .sorted(Comparator
                        .comparing((Parameter p) -> safe(p.getIn()))
                        .thenComparing(p -> safe(p.getName())))
                .toList();
    }

    private void validateOverrideReferences(Map<String, OperationRef> operations, GeneratorOverrides overrides) {
        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (!operations.containsKey(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unknown operationId: " + overrideOperationId);
            }
        }
    }

    private boolean resolveEnabled(GeneratorOverrides overrides, Optional<GeneratorOverrides.ToolOverride> override) {
        if (overrides.hasToolOverrides()) {
            if (override.isEmpty()) {
                return false;
            }
            return !Boolean.FALSE.equals(override.get().enabled());
        }
        return override.map(o -> !Boolean.FALSE.equals(o.enabled())).orElse(true);
    }

    private String deriveToolName(String operationId, String exposedNameOverride) {
        if (exposedNameOverride != null && !exposedNameOverride.isBlank()) {
            String override = exposedNameOverride.trim();
            if (!TOOL_NAME_PATTERN.matcher(override).matches()) {
                throw new GeneratorValidationException("Invalid exposedName override '" + override
                        + "'. Tool names must match pattern: " + TOOL_NAME_PATTERN.pattern());
            }
            return override;
        }

        String normalized = operationId.trim()
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .replaceAll("[^A-Za-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "")
                .toLowerCase(Locale.ROOT);

        if (normalized.isBlank()) {
            throw new GeneratorValidationException("OperationId '" + operationId + "' cannot be converted to a valid tool name.");
        }
        if (Character.isDigit(normalized.charAt(0))) {
            normalized = "tool_" + normalized;
        }
        if (!TOOL_NAME_PATTERN.matcher(normalized).matches()) {
            throw new GeneratorValidationException("Derived tool name '" + normalized + "' from operationId '"
                    + operationId + "' is invalid.");
        }
        return normalized;
    }

    private InputSchema buildInputSchema(OperationRef operationRef) {
        List<SchemaField> fields = new ArrayList<>();
        Set<String> usedNames = new LinkedHashSet<>();

        for (Parameter parameter : operationRef.parameters()) {
            String location = safe(parameter.getIn()).toLowerCase(Locale.ROOT);
            if (!SUPPORTED_PARAMETER_LOCATIONS.contains(location)) {
                throw new GeneratorValidationException("Operation " + operationRef.operation().getOperationId()
                        + " uses unsupported parameter location '" + location + "'. Supported: "
                        + String.join(", ", SUPPORTED_PARAMETER_LOCATIONS));
            }

            String fieldName = mapParameterFieldName(parameter.getName(), location);
            if (!usedNames.add(fieldName)) {
                throw new GeneratorValidationException("Duplicate input field name for operationId "
                        + operationRef.operation().getOperationId() + ": " + fieldName);
            }

            Schema<?> schema = parameter.getSchema();
            if (schema == null) {
                throw new GeneratorValidationException("Parameter '" + parameter.getName() + "' in operation "
                        + operationRef.operation().getOperationId() + " must declare a schema.");
            }

            String schemaType = resolveSchemaType(
                    schema,
                    "parameter '" + parameter.getName() + "' in operation " + operationRef.operation().getOperationId(),
                    false,
                    false
            );
            boolean required = "path".equals(location) || Boolean.TRUE.equals(parameter.getRequired());

            fields.add(new SchemaField(
                    fieldName,
                    schemaType,
                    required,
                    safe(parameter.getDescription()),
                    location
            ));
        }

        addRequestBodyFields(operationRef, fields, usedNames);

        fields.sort(Comparator
                .comparing((SchemaField f) -> sourceSortOrder(f.source()))
                .thenComparing(SchemaField::name));

        return new InputSchema(fields);
    }

    private void addRequestBodyFields(OperationRef operationRef, List<SchemaField> fields, Set<String> usedNames) {
        RequestBody requestBody = operationRef.operation().getRequestBody();
        if (requestBody == null) {
            return;
        }

        Content content = requestBody.getContent();
        Map.Entry<String, MediaType> mediaTypeEntry = pickJsonMediaType(content, operationRef.operation().getOperationId());
        if (mediaTypeEntry == null || mediaTypeEntry.getValue() == null || mediaTypeEntry.getValue().getSchema() == null) {
            throw new GeneratorValidationException("Operation " + operationRef.operation().getOperationId()
                    + " has requestBody without supported JSON schema.");
        }

        Schema<?> bodySchema = mediaTypeEntry.getValue().getSchema();
        String bodyType = resolveSchemaType(bodySchema,
                "requestBody in operation " + operationRef.operation().getOperationId(), true, false);
        if (!"object".equals(bodyType)) {
            throw new GeneratorValidationException("Operation " + operationRef.operation().getOperationId()
                    + " has unsupported requestBody schema type: " + bodyType
                    + ". Top-level requestBody must be object in v1.");
        }

        boolean bodyRequired = Boolean.TRUE.equals(requestBody.getRequired());
        flattenObjectSchema(
                operationRef.operation().getOperationId(),
                "requestBody",
                "",
                bodySchema,
                bodyRequired,
                fields,
                usedNames
        );
    }

    private void flattenObjectSchema(
            String operationId,
            String source,
            String prefix,
            Schema<?> schema,
            boolean parentRequired,
            List<SchemaField> fields,
            Set<String> usedNames
    ) {
        if (schema == null) {
            throw new GeneratorValidationException("Operation " + operationId + " has null object schema at: " + prefix);
        }
        validateUnsupportedSchemaCompositions(schema, "requestBody field '" + (prefix.isBlank() ? "$" : prefix)
                + "' in operation " + operationId);

        if (schema.getAdditionalProperties() != null) {
            throw new GeneratorValidationException("Operation " + operationId + " uses additionalProperties at '"
                    + (prefix.isBlank() ? "$" : prefix) + "', which is not supported in v1.");
        }

        Map<String, Schema<?>> properties = extractProperties(schema);
        if (properties.isEmpty()) {
            throw new GeneratorValidationException("Operation " + operationId + " has object schema at '"
                    + (prefix.isBlank() ? "$" : prefix) + "' without properties, which is unsupported in v1.");
        }

        Set<String> requiredChildren = new HashSet<>(schema.getRequired() == null ? List.of() : schema.getRequired());

        for (Map.Entry<String, Schema<?>> entry : properties.entrySet()) {
            String propertyName = entry.getKey();
            Schema<?> propertySchema = entry.getValue();
            String fieldName = prefix.isBlank() ? propertyName : prefix + "." + propertyName;
            boolean required = parentRequired && requiredChildren.contains(propertyName);

            String schemaType = resolveSchemaType(
                    propertySchema,
                    "requestBody field '" + fieldName + "' in operation " + operationId,
                    true,
                    false
            );

            if ("object".equals(schemaType)) {
                flattenObjectSchema(operationId, source, fieldName, propertySchema, required, fields, usedNames);
                continue;
            }

            if (!usedNames.add(fieldName)) {
                throw new GeneratorValidationException("Duplicate input field name for operationId "
                        + operationId + ": " + fieldName);
            }

            fields.add(new SchemaField(
                    fieldName,
                    schemaType,
                    required,
                    safe(propertySchema.getDescription()),
                    source
            ));
        }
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
                        return new OutputSchema("", "none", safe(entry.getValue().getDescription()));
                    }
                    Map.Entry<String, MediaType> preferred = chooseMediaTypeEntry(content);
                    if (preferred == null) {
                        return new OutputSchema("", "none", safe(entry.getValue().getDescription()));
                    }
                    String contentType = preferred.getKey();
                    Schema<?> schema = preferred.getValue() == null ? null : preferred.getValue().getSchema();
                    String schemaType = schema == null
                            ? "object"
                            : resolveSchemaType(schema,
                            "response schema in operation " + operation.getOperationId(), true, true);
                    String description = safe(schema == null ? entry.getValue().getDescription() : schema.getDescription());
                    return new OutputSchema(contentType, schemaType, description);
                })
                .orElseGet(() -> new OutputSchema("application/json", "object", "No successful response schema declared"));
    }

    private Map.Entry<String, MediaType> pickJsonMediaType(Content content, String operationId) {
        if (content == null || content.isEmpty()) {
            return null;
        }

        if (content.containsKey("application/json")) {
            return Map.entry("application/json", content.get("application/json"));
        }

        Optional<Map.Entry<String, MediaType>> jsonLike = content.entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).endsWith("+json"))
                .sorted(Map.Entry.comparingByKey())
                .findFirst();

        if (jsonLike.isPresent()) {
            return jsonLike.get();
        }

        throw new GeneratorValidationException("Operation " + operationId
                + " uses unsupported requestBody content types: " + String.join(", ", content.keySet())
                + ". Supported: application/json or application/*+json.");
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

    private String resolveSchemaType(Schema<?> schema, String context, boolean allowObject, boolean allowArrayOfObject) {
        if (schema == null) {
            throw new GeneratorValidationException("Schema missing for " + context + ".");
        }

        validateUnsupportedSchemaCompositions(schema, context);

        String type = schema.getType();
        if (type == null && schema.getProperties() != null && !schema.getProperties().isEmpty()) {
            type = "object";
        }

        if (type == null && schema.get$ref() != null) {
            throw new GeneratorValidationException("Unresolved $ref schema is unsupported for " + context + ".");
        }

        if ("array".equals(type)) {
            Schema<?> items = schema.getItems();
            if (items == null) {
                throw new GeneratorValidationException("Array schema without items is unsupported for " + context + ".");
            }
            String itemType = resolveSchemaType(items, context + " item", allowArrayOfObject, allowArrayOfObject);
            if ("object".equals(itemType)) {
                if (!allowArrayOfObject) {
                    throw new GeneratorValidationException("Arrays of object are unsupported for " + context + " in v1.");
                }
                return "array<object>";
            }
            return "array<" + itemType + ">";
        }

        if ("object".equals(type)) {
            if (!allowObject) {
                throw new GeneratorValidationException("Object schema is unsupported for " + context + " in v1.");
            }
            return "object";
        }

        if (type == null) {
            throw new GeneratorValidationException("Unable to determine schema type for " + context + ".");
        }

        return switch (type) {
            case "string", "integer", "number", "boolean" -> type;
            default -> throw new GeneratorValidationException("Unsupported schema type '" + type + "' for " + context + " in v1.");
        };
    }

    private void validateUnsupportedSchemaCompositions(Schema<?> schema, String context) {
        if (schema.getOneOf() != null && !schema.getOneOf().isEmpty()) {
            throw new GeneratorValidationException("oneOf is unsupported for " + context + " in v1.");
        }
        if (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()) {
            throw new GeneratorValidationException("anyOf is unsupported for " + context + " in v1.");
        }
        if (schema.getAllOf() != null && !schema.getAllOf().isEmpty()) {
            throw new GeneratorValidationException("allOf is unsupported for " + context + " in v1.");
        }
        if (schema.getNot() != null) {
            throw new GeneratorValidationException("not schema is unsupported for " + context + " in v1.");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Schema<?>> extractProperties(Schema<?> schema) {
        if (schema.getProperties() == null || schema.getProperties().isEmpty()) {
            return Map.of();
        }

        Map<String, Schema<?>> properties = new LinkedHashMap<>();
        schema.getProperties().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> properties.put(entry.getKey(), (Schema<?>) entry.getValue()));
        return properties;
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

    private String mapParameterFieldName(String rawName, String location) {
        String name = safe(rawName);
        if (name.isBlank()) {
            throw new GeneratorValidationException("Parameter name must not be blank.");
        }

        if ("header".equals(location)) {
            String normalized = name
                    .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                    .replaceAll("[^A-Za-z0-9]+", "_")
                    .replaceAll("_+", "_")
                    .replaceAll("^_+|_+$", "")
                    .toLowerCase(Locale.ROOT);
            if (normalized.isBlank()) {
                throw new GeneratorValidationException("Header parameter name '" + name + "' cannot be mapped to input field name.");
            }
            return "header." + normalized;
        }

        return location + "." + name;
    }

    private int sourceSortOrder(String source) {
        return switch (source) {
            case "path" -> 0;
            case "query" -> 1;
            case "header" -> 2;
            case "requestBody" -> 3;
            default -> 9;
        };
    }

    private String pick(String first, String fallback) {
        return (first == null || first.isBlank()) ? fallback : first.trim();
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private record OperationRef(String path, String method, Operation operation, List<Parameter> parameters) {
    }
}
