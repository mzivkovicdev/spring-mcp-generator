package dev.markozivkovic.springmcpgenerator.openapi;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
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

import dev.markozivkovic.springmcpgenerator.core.api.CanonicalModelReader;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorConfigParser;
import dev.markozivkovic.springmcpgenerator.core.config.GeneratorOverrides;
import dev.markozivkovic.springmcpgenerator.core.config.ToolOverrideApplier;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.McpServerSpec;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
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

/**
 * OpenAPI-first reader that maps an OpenAPI 3.x file into the canonical generator model.
 */
public class OpenApiCanonicalModelReader implements CanonicalModelReader {

    private static final Set<String> SUPPORTED_HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> SUPPORTED_PARAMETER_LOCATIONS = Set.of("path", "query", "header");
    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final ToolOverrideApplier TOOL_OVERRIDE_APPLIER = new ToolOverrideApplier();

    private final GeneratorConfigParser configParser;

    /**
     * Creates a reader with the default {@link GeneratorConfigParser}.
     */
    public OpenApiCanonicalModelReader() {
        this(new GeneratorConfigParser());
    }

    /**
     * Creates a reader with an explicit config parser.
     *
     * @param configParser parser used for {@code mcp-generator.yaml}
     */
    public OpenApiCanonicalModelReader(GeneratorConfigParser configParser) {
        this.configParser = Objects.requireNonNull(configParser, "configParser must not be null");
    }

    /**
     * Reads an OpenAPI 3.x document and maps it into effective canonical generation state.
     *
     * <p>Fails fast for missing files, unsupported OpenAPI shapes, invalid overrides,
     * duplicate operation identities, and unsupported schema/runtime mappings.</p>
     */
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

        return new GeneratorSpec(projectSpec, new McpServerSpec(serverName, serverVersion, tools), "openapi");
    }

    private OpenAPI parseOpenApi(Path input) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(false);

        Path normalizedInput = input.toAbsolutePath().normalize();
        String parserLocation = normalizedInput.toUri().toString();

        final SwaggerParseResult parseResult;
        try {
            parseResult = new OpenAPIParser().readLocation(parserLocation, null, options);
        } catch (RuntimeException ex) {
            throw new GeneratorValidationException("Failed to read OpenAPI input: " + input
                    + ". Ensure the path is valid and external $ref files are reachable relative to this file."
                    + " Parser location: " + parserLocation, ex);
        }

        OpenAPI openApi = parseResult.getOpenAPI();
        if (openApi == null) {
            String parserMessage = String.join("; ", parseResult.getMessages());
            String suffix = parserMessage.isBlank() ? "" : " Details: " + parserMessage;
            throw new GeneratorValidationException("Invalid OpenAPI input: " + input
                    + ". Failed to parse the file or resolve external $ref references."
                    + " Parser location: " + parserLocation + "." + suffix);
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
        Map<String, Schema<?>> componentSchemas = extractComponentSchemas(openApi);
        TOOL_OVERRIDE_APPLIER.validateOperationSelectors(operations.keySet(), overrides);

        List<ToolDefinition> baseTools = new ArrayList<>();
        for (OperationRef operationRef : operations.values()) {
            Operation operation = operationRef.operation();
            String operationId = operation.getOperationId();
            ToolDefinition baseTool = new ToolDefinition(
                    operationId,
                    deriveToolName(operationId),
                    safe(pick(operation.getSummary(), operation.getDescription())),
                    operationRef.method(),
                    operationRef.path(),
                    true,
                    normalizeTags(operation.getTags()),
                    buildInputSchema(operationRef, componentSchemas),
                    buildOutputSchema(operationRef, componentSchemas),
                    ExposurePolicy.defaultPolicy(),
                    null,
                    null,
                    null
            );
            baseTools.add(baseTool);
        }
        Set<String> knownToolNames = baseTools.stream()
                .map(ToolDefinition::toolName)
                .collect(java.util.stream.Collectors.toSet());
        TOOL_OVERRIDE_APPLIER.validateOverrideReferences(operations.keySet(), knownToolNames, overrides);
        return TOOL_OVERRIDE_APPLIER.apply(baseTools, overrides);
    }

    private Map<String, Schema<?>> extractComponentSchemas(OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return Map.of();
        }

        Map<String, Schema<?>> schemas = new LinkedHashMap<>();
        openApi.getComponents().getSchemas().forEach((name, schema) -> {
            if (name != null && schema != null) {
                schemas.put(name, (Schema<?>) schema);
            }
        });
        return schemas;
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

    private String deriveToolName(String operationId) {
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

    private InputSchema buildInputSchema(OperationRef operationRef, Map<String, Schema<?>> componentSchemas) {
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
                if (parameter.getContent() != null && !parameter.getContent().isEmpty()) {
                    throw new GeneratorValidationException("Parameter '" + parameter.getName() + "' in operation "
                            + operationRef.operation().getOperationId()
                            + " uses content-based parameter encoding, which is unsupported in v1."
                            + " Use schema-based parameters for path/query/header.");
                }
                throw new GeneratorValidationException("Parameter '" + parameter.getName() + "' in operation "
                        + operationRef.operation().getOperationId() + " must declare a schema.");
            }

            String schemaType = resolveSchemaType(
                    schema,
                    "parameter '" + parameter.getName() + "' in operation " + operationRef.operation().getOperationId(),
                    false,
                    false,
                    componentSchemas
            );
            String itemType = extractArrayItemType(schemaType);
            String schemaRef = resolveSchemaRefName(schema, schemaType);
            boolean required = "path".equals(location) || Boolean.TRUE.equals(parameter.getRequired());
            String wireName = "header".equals(location) ? safe(parameter.getName()) : "";
            Schema<?> resolvedParameterSchema = resolveSchemaForMapping(
                    schema,
                    componentSchemas,
                    "parameter '" + parameter.getName() + "' in operation " + operationRef.operation().getOperationId()
            );
            String description = appendSchemaFormat(safe(parameter.getDescription()), safe(resolvedParameterSchema.getFormat()));
            boolean nullable = isNullableSchema(resolvedParameterSchema);

            fields.add(new SchemaField(
                    fieldName,
                    schemaType,
                    required,
                    description,
                    location,
                    itemType,
                    schemaRef,
                    wireName,
                    nullable,
                    false
            ));
        }

        addRequestBodyFields(operationRef, fields, usedNames, componentSchemas);

        fields.sort(Comparator
                .comparing((SchemaField f) -> sourceSortOrder(f.source()))
                .thenComparing(SchemaField::name));

        return new InputSchema(fields);
    }

    private void addRequestBodyFields(
            OperationRef operationRef,
            List<SchemaField> fields,
            Set<String> usedNames,
            Map<String, Schema<?>> componentSchemas
    ) {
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
                "requestBody in operation " + operationRef.operation().getOperationId(), true, true, componentSchemas);
        boolean bodyRequired = Boolean.TRUE.equals(requestBody.getRequired());
        boolean patchOperation = "PATCH".equalsIgnoreCase(operationRef.method());
        boolean bodyNullable = isNullableSchema(
                resolveSchemaForMapping(
                        bodySchema,
                        componentSchemas,
                        "requestBody in operation " + operationRef.operation().getOperationId()
                )
        );
        if (patchOperation && !"object".equals(bodyType)) {
            throw new GeneratorValidationException("PATCH requestBody in operation "
                    + operationRef.operation().getOperationId()
                    + " must be an object schema for partial-update DTO mapping in this iteration."
                    + " Non-object PATCH bodies (for example JSON Patch arrays or primitive payloads)"
                    + " are unsupported.");
        }
        if (!"object".equals(bodyType)) {
            if (!usedNames.add("body")) {
                throw new GeneratorValidationException("Duplicate input field name for operationId "
                        + operationRef.operation().getOperationId() + ": body");
            }
            fields.add(new SchemaField(
                    "body",
                    bodyType,
                    bodyRequired,
                    safe(bodySchema.getDescription()),
                    "requestBody",
                    extractArrayItemType(bodyType),
                    resolveSchemaRefName(bodySchema, bodyType),
                    "",
                    bodyNullable,
                    true
            ));
            return;
        }
        boolean effectiveParentRequired = patchOperation ? false : bodyRequired;

        flattenObjectSchema(
                operationRef.operation().getOperationId(),
                "requestBody",
                "",
                bodySchema,
                effectiveParentRequired,
                fields,
                usedNames,
                componentSchemas
        );
    }

    private void flattenObjectSchema(
            String operationId,
            String source,
            String prefix,
            Schema<?> schema,
            boolean parentRequired,
            List<SchemaField> fields,
            Set<String> usedNames,
            Map<String, Schema<?>> componentSchemas
    ) {
        if (schema == null) {
            throw new GeneratorValidationException("Operation " + operationId + " has null object schema at: " + prefix);
        }
        Schema<?> resolvedSchema = resolveSchemaForMapping(
                schema,
                componentSchemas,
                "requestBody field '" + (prefix.isBlank() ? "$" : prefix) + "' in operation " + operationId
        );

        Map<String, Schema<?>> properties = extractProperties(resolvedSchema);
        if (properties.isEmpty()) {
            throw new GeneratorValidationException("Operation " + operationId + " has object schema at '"
                    + (prefix.isBlank() ? "$" : prefix) + "' without properties, which is unsupported in v1.");
        }

        Set<String> requiredChildren = new HashSet<>(resolvedSchema.getRequired() == null ? List.of() : resolvedSchema.getRequired());

        for (Map.Entry<String, Schema<?>> entry : properties.entrySet()) {
            String propertyName = entry.getKey();
            Schema<?> propertySchema = entry.getValue();
            Schema<?> resolvedPropertySchema = resolveSchemaForMapping(
                    propertySchema,
                    componentSchemas,
                    "requestBody field '" + fieldName(prefix, propertyName) + "' in operation " + operationId
            );
            String fieldName = prefix.isBlank() ? propertyName : prefix + "." + propertyName;
            boolean required = parentRequired && requiredChildren.contains(propertyName);
            boolean nullable = isNullableSchema(resolvedPropertySchema);

            String schemaType = resolveSchemaType(
                    propertySchema,
                    "requestBody field '" + fieldName + "' in operation " + operationId,
                    true,
                    true,
                    componentSchemas
            );

            if ("object".equals(schemaType)) {
                flattenObjectSchema(operationId, source, fieldName, propertySchema, required, fields, usedNames, componentSchemas);
                continue;
            }

            String itemType = extractArrayItemType(schemaType);
            String schemaRef = resolveSchemaRefName(propertySchema, schemaType);

            if (!usedNames.add(fieldName)) {
                throw new GeneratorValidationException("Duplicate input field name for operationId "
                        + operationId + ": " + fieldName);
            }

            fields.add(new SchemaField(
                    fieldName,
                    schemaType,
                    required,
                    appendSchemaFormat(safe(propertySchema.getDescription()), safe(resolvedPropertySchema.getFormat())),
                    source,
                    itemType,
                    schemaRef,
                    "",
                    nullable,
                    false
            ));
        }
    }

    private OutputSchema buildOutputSchema(OperationRef operationRef, Map<String, Schema<?>> componentSchemas) {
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
                            "response schema in operation " + operation.getOperationId(), true, true, componentSchemas);
                    String description = safe(schema == null ? entry.getValue().getDescription() : schema.getDescription());
                    List<SchemaField> outputFields = buildOutputFields(
                            operation.getOperationId(),
                            schemaType,
                            schema,
                            componentSchemas
                    );
                    return new OutputSchema(contentType, schemaType, description, outputFields);
                })
                .orElseGet(() -> new OutputSchema("application/json", "object", "No successful response schema declared"));
    }

    private List<SchemaField> buildOutputFields(
            String operationId,
            String schemaType,
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas
    ) {
        if (schema == null || schemaType == null || schemaType.isBlank()) {
            return List.of();
        }
        if ("none".equals(schemaType)) {
            return List.of();
        }
        if ("object".equals(schemaType)) {
            List<SchemaField> fields = new ArrayList<>();
            flattenResponseObjectSchema(
                    operationId,
                    "",
                    schema,
                    true,
                    fields,
                    new LinkedHashSet<>(),
                    componentSchemas
            );
            fields.sort(Comparator.comparing(SchemaField::name));
            return List.copyOf(fields);
        }
        if ("array<object>".equals(schemaType)) {
            Schema<?> resolvedSchema = resolveSchemaReferenceSchema(
                    schema,
                    componentSchemas,
                    "response schema in operation " + operationId
            );
            Schema<?> items = resolvedSchema.getItems();
            if (items == null) {
                return List.of();
            }

            String itemType = resolveSchemaType(
                    items,
                    "response schema item in operation " + operationId,
                    true,
                    true,
                    componentSchemas
            );
            if (!"object".equals(itemType)) {
                return List.of();
            }

            List<SchemaField> fields = new ArrayList<>();
            flattenResponseObjectSchema(
                    operationId,
                    "item",
                    items,
                    true,
                    fields,
                    new LinkedHashSet<>(),
                    componentSchemas
            );
            fields.sort(Comparator.comparing(SchemaField::name));
            return List.copyOf(fields);
        }
        return List.of();
    }

    private void flattenResponseObjectSchema(
            String operationId,
            String prefix,
            Schema<?> schema,
            boolean parentRequired,
            List<SchemaField> fields,
            Set<String> usedNames,
            Map<String, Schema<?>> componentSchemas
    ) {
        if (schema == null) {
            return;
        }

        Schema<?> resolvedSchema = resolveSchemaForMapping(
                schema,
                componentSchemas,
                "response schema field '" + (prefix.isBlank() ? "$" : prefix) + "' in operation " + operationId
        );

        Map<String, Schema<?>> properties = extractProperties(resolvedSchema);
        if (properties.isEmpty()) {
            return;
        }

        Set<String> requiredChildren = new HashSet<>(
                resolvedSchema.getRequired() == null ? List.of() : resolvedSchema.getRequired()
        );

        for (Map.Entry<String, Schema<?>> entry : properties.entrySet()) {
            String propertyName = entry.getKey();
            Schema<?> propertySchema = entry.getValue();
            String fieldName = prefix.isBlank() ? propertyName : prefix + "." + propertyName;
            Schema<?> resolvedPropertySchema = resolveSchemaForMapping(
                    propertySchema,
                    componentSchemas,
                    "response schema field '" + fieldName + "' in operation " + operationId
            );
            boolean nullable = isNullableSchema(resolvedPropertySchema);
            boolean required = parentRequired
                    && requiredChildren.contains(propertyName);

            String propertyType = resolveSchemaType(
                    propertySchema,
                    "response schema field '" + fieldName + "' in operation " + operationId,
                    true,
                    true,
                    componentSchemas
            );

            if ("object".equals(propertyType)) {
                flattenResponseObjectSchema(
                        operationId,
                        fieldName,
                        propertySchema,
                        required,
                        fields,
                        usedNames,
                        componentSchemas
                );
                continue;
            }
            if ("array<object>".equals(propertyType)) {
                Schema<?> items = resolvedPropertySchema.getItems();
                if (items != null) {
                    flattenResponseObjectSchema(
                            operationId,
                            fieldName + ".item",
                            items,
                            required,
                            fields,
                            usedNames,
                            componentSchemas
                    );
                }
            }

            if (!usedNames.add(fieldName)) {
                throw new GeneratorValidationException("Duplicate output field name for operationId "
                        + operationId + ": " + fieldName);
            }

            String itemType = extractArrayItemType(propertyType);
            String schemaRef = resolveSchemaRefName(propertySchema, propertyType);
            fields.add(new SchemaField(
                    fieldName,
                    propertyType,
                    required,
                    appendSchemaFormat(safe(propertySchema.getDescription()), safe(resolvedPropertySchema.getFormat())),
                    "responseBody",
                    itemType,
                    schemaRef,
                    "",
                    nullable,
                    false
            ));
        }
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

    private String resolveSchemaType(
            Schema<?> schema,
            String context,
            boolean allowObject,
            boolean allowArrayOfObject,
            Map<String, Schema<?>> componentSchemas
    ) {
        if (schema == null) {
            throw new GeneratorValidationException("Schema missing for " + context + ".");
        }

        Schema<?> resolvedSchema = resolveSchemaForMapping(schema, componentSchemas, context);

        String type = safe(resolvedSchema.getType()).toLowerCase(Locale.ROOT);
        if (type.isBlank()) {
            type = null;
        }

        if (type == null && resolvedSchema.getTypes() != null && !resolvedSchema.getTypes().isEmpty()) {
            Set<String> resolvedTypes = resolvedSchema.getTypes().stream()
                    .filter(Objects::nonNull)
                    .map(value -> value.trim().toLowerCase(Locale.ROOT))
                    .filter(value -> !value.isBlank())
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
            resolvedTypes.remove("null");

            if (resolvedTypes.size() > 1) {
                throw new GeneratorValidationException("Unsupported union schema types " + resolvedTypes
                        + " for " + context + " in v1. Use a single primitive/object/array type.");
            }
            if (resolvedTypes.size() == 1) {
                type = resolvedTypes.iterator().next();
            }
        }

        if (type == null && resolvedSchema.getProperties() != null && !resolvedSchema.getProperties().isEmpty()) {
            type = "object";
        }
        if (type == null && resolvedSchema.getAdditionalProperties() != null) {
            type = "object";
        }

        if (type == null && resolvedSchema.get$ref() != null) {
            throw new GeneratorValidationException("Unresolved $ref schema is unsupported for " + context + ".");
        }

        if ("array".equals(type)) {
            Schema<?> items = resolvedSchema.getItems();
            if (items == null) {
                throw new GeneratorValidationException("Array schema without items is unsupported for " + context + ".");
            }
            String itemType = resolveSchemaType(
                    items,
                    context + " item",
                    allowArrayOfObject,
                    allowArrayOfObject,
                    componentSchemas
            );
            if ("object".equals(itemType)) {
                if (!allowArrayOfObject) {
                    throw new GeneratorValidationException("Arrays of object are unsupported for " + context + " in v1.");
                }
                return "array<object>";
            }
            return "array<" + itemType + ">";
        }

        if ("object".equals(type)) {
            boolean hasProperties = resolvedSchema.getProperties() != null && !resolvedSchema.getProperties().isEmpty();
            Object additionalProperties = resolvedSchema.getAdditionalProperties();
            if (additionalProperties != null) {
                if (hasProperties) {
                    throw new GeneratorValidationException("Object schema with both properties and additionalProperties is unsupported for "
                            + context + " in this iteration.");
                }
                if (additionalProperties instanceof Boolean additionalEnabled) {
                    if (Boolean.TRUE.equals(additionalEnabled)) {
                        throw new GeneratorValidationException("Untyped additionalProperties=true is unsupported for "
                                + context + " in this iteration. Define additionalProperties schema explicitly.");
                    }
                    if (!allowObject) {
                        throw new GeneratorValidationException("Object schema is unsupported for " + context + " in v1.");
                    }
                    return "object";
                }
                if (additionalProperties instanceof Schema<?> additionalSchema) {
                    String valueType = resolveSchemaType(
                            additionalSchema,
                            context + " map value",
                            true,
                            allowArrayOfObject,
                            componentSchemas
                    );
                    return "map<" + valueType + ">";
                }
                throw new GeneratorValidationException("Unsupported additionalProperties shape for "
                        + context + ": " + additionalProperties.getClass().getName());
            }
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

    private String appendSchemaFormat(String description, String format) {
        if (format.isBlank()) {
            return description;
        }
        if (description.isBlank()) {
            return "format: " + format;
        }
        return description + " (format: " + format + ")";
    }

    private String extractArrayItemType(String schemaType) {
        if (schemaType == null) {
            return "";
        }
        if (!schemaType.startsWith("array<") || !schemaType.endsWith(">")) {
            return "";
        }
        return schemaType.substring("array<".length(), schemaType.length() - 1);
    }

    private String resolveSchemaRefName(Schema<?> schema, String schemaType) {
        if (schema == null) {
            return "";
        }

        if (schemaType != null && schemaType.startsWith("array<")) {
            return normalizeSchemaReference(schema.getItems());
        }
        if (schemaType != null && schemaType.startsWith("map<")) {
            Object additionalProperties = schema.getAdditionalProperties();
            if (additionalProperties instanceof Schema<?> additionalSchema) {
                return normalizeSchemaReference(additionalSchema);
            }
        }
        return normalizeSchemaReference(schema);
    }

    private boolean isNullableSchema(Schema<?> schema) {
        if (schema == null) {
            return false;
        }
        if (Boolean.TRUE.equals(schema.getNullable())) {
            return true;
        }
        if (schema.getTypes() == null || schema.getTypes().isEmpty()) {
            return false;
        }
        return schema.getTypes().stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .anyMatch(type -> "null".equalsIgnoreCase(type));
    }

    private String fieldName(String prefix, String propertyName) {
        return prefix.isBlank() ? propertyName : prefix + "." + propertyName;
    }

    private String normalizeSchemaReference(Schema<?> schema) {
        if (schema == null) {
            return "";
        }

        String ref = safe(schema.get$ref());
        if (!ref.isBlank()) {
            return normalizeReferenceText(ref);
        }

        String title = safe(schema.getTitle());
        if (!title.isBlank()) {
            return title;
        }

        String name = safe(schema.getName());
        if (!name.isBlank()) {
            return name;
        }

        return "";
    }

    private String normalizeReferenceText(String rawReference) {
        String reference = safe(rawReference);
        if (reference.isBlank()) {
            return "";
        }

        int hashIndex = reference.indexOf('#');
        String fragment = hashIndex >= 0 ? reference.substring(hashIndex + 1) : "";
        if (!fragment.isBlank()) {
            String normalizedFragment = fragment.startsWith("/") ? fragment.substring(1) : fragment;
            if (!normalizedFragment.isBlank()) {
                int slashIndex = normalizedFragment.lastIndexOf('/');
                return slashIndex >= 0 ? normalizedFragment.substring(slashIndex + 1) : normalizedFragment;
            }
        }

        int slashIndex = reference.lastIndexOf('/');
        String leaf = slashIndex >= 0 ? reference.substring(slashIndex + 1) : reference;
        return leaf.replaceAll("(?i)\\.ya?ml$", "");
    }

    private Schema<?> resolveSchemaReferenceSchema(
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        Schema<?> current = schema;
        Set<String> visitedReferences = new LinkedHashSet<>();

        while (current != null && current.get$ref() != null && !current.get$ref().isBlank()) {
            String reference = safe(current.get$ref());
            if (!visitedReferences.add(reference)) {
                throw new GeneratorValidationException("Circular $ref schema is unsupported for " + context
                        + ": " + reference);
            }

            String schemaKey = extractSchemaKeyFromRef(reference);
            Schema<?> referencedSchema = componentSchemas.get(schemaKey);
            if (referencedSchema == null) {
                throw new GeneratorValidationException("Unresolved $ref schema '" + reference + "' for " + context + ".");
            }
            current = referencedSchema;
        }

        if (current == null) {
            throw new GeneratorValidationException("Schema missing for " + context + ".");
        }

        return current;
    }

    private Schema<?> resolveSchemaForMapping(
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        Schema<?> resolvedSchema = resolveSchemaReferenceSchema(schema, componentSchemas, context);
        Schema<?> normalizedSchema = normalizeSupportedSchemaCompositions(resolvedSchema, componentSchemas, context);
        validateUnsupportedSchemaCompositions(normalizedSchema, context);
        if (normalizedSchema.getAllOf() == null || normalizedSchema.getAllOf().isEmpty()) {
            return normalizedSchema;
        }
        return flattenSupportedAllOfSchema(normalizedSchema, componentSchemas, context);
    }

    private Schema<?> normalizeSupportedSchemaCompositions(
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        if (schema == null) {
            return null;
        }
        boolean hasOneOf = schema.getOneOf() != null && !schema.getOneOf().isEmpty();
        boolean hasAnyOf = schema.getAnyOf() != null && !schema.getAnyOf().isEmpty();

        if (hasOneOf && hasAnyOf) {
            throw new GeneratorValidationException("Schema for " + context
                    + " uses both oneOf and anyOf, which is unsupported in this iteration.");
        }

        if (hasOneOf) {
            return unwrapSingleBranchComposition(
                    schema,
                    schema.getOneOf(),
                    "oneOf",
                    componentSchemas,
                    context
            );
        }

        if (hasAnyOf) {
            return unwrapSingleBranchComposition(
                    schema,
                    schema.getAnyOf(),
                    "anyOf",
                    componentSchemas,
                    context
            );
        }

        return schema;
    }

    private Schema<?> unwrapSingleBranchComposition(
            Schema<?> parentSchema,
            List<?> branches,
            String keyword,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        if (parentSchema.getDiscriminator() != null) {
            throw new GeneratorValidationException("discriminator-based schema composition is unsupported for "
                    + context + " in this iteration.");
        }

        List<Schema<?>> nonNullBranches = new ArrayList<>();
        boolean hasNullBranch = false;

        for (int index = 0; index < branches.size(); index++) {
            Object branchValue = branches.get(index);
            if (!(branchValue instanceof Schema<?> branchSchema)) {
                throw new GeneratorValidationException(keyword + " contains null entry for " + context + ".");
            }

            String branchContext = context + " " + keyword + "[" + index + "]";
            Schema<?> resolvedBranch = resolveSchemaReferenceSchema(branchSchema, componentSchemas, branchContext);
            Schema<?> normalizedBranch = normalizeSupportedSchemaCompositions(resolvedBranch, componentSchemas, branchContext);
            if (isExplicitNullSchema(normalizedBranch)) {
                hasNullBranch = true;
                continue;
            }
            nonNullBranches.add(normalizedBranch);
        }

        if (nonNullBranches.size() != 1) {
            throw new GeneratorValidationException(keyword + " is unsupported for " + context
                    + " in this iteration unless it contains exactly one non-null branch"
                    + " (optionally with a null branch for nullable semantics).");
        }

        Schema<?> branch = nonNullBranches.get(0);
        Schema<?> merged = copySchema(branch);
        if (hasNullBranch || Boolean.TRUE.equals(parentSchema.getNullable())) {
            merged.setNullable(true);
        }
        if (!safe(parentSchema.getDescription()).isBlank() && safe(merged.getDescription()).isBlank()) {
            merged.setDescription(safe(parentSchema.getDescription()));
        }
        return merged;
    }

    private boolean isExplicitNullSchema(Schema<?> schema) {
        if (schema == null) {
            return false;
        }

        String type = safe(schema.getType()).toLowerCase(Locale.ROOT);
        if ("null".equals(type)) {
            return true;
        }
        if (schema.getTypes() == null || schema.getTypes().isEmpty()) {
            return false;
        }

        Set<String> normalizedTypes = schema.getTypes().stream()
                .filter(Objects::nonNull)
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(value -> !value.isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        return normalizedTypes.size() == 1 && normalizedTypes.contains("null");
    }

    private Schema<?> copySchema(Schema<?> source) {
        Schema<Object> copy = new Schema<>();
        copy.setType(source.getType());
        if (source.getTypes() != null) {
            copy.setTypes(new LinkedHashSet<>(source.getTypes()));
        }
        copy.setDescription(source.getDescription());
        copy.setFormat(source.getFormat());
        copy.setNullable(source.getNullable());
        copy.setTitle(source.getTitle());
        copy.setName(source.getName());
        copy.set$ref(source.get$ref());
        copy.setDefault(source.getDefault());
        copy.setExample(source.getExample());
        copy.setDeprecated(source.getDeprecated());
        copy.setReadOnly(source.getReadOnly());
        copy.setWriteOnly(source.getWriteOnly());
        copy.setXml(source.getXml());
        copy.setExternalDocs(source.getExternalDocs());
        copy.setAdditionalProperties(source.getAdditionalProperties());
        copy.setDiscriminator(source.getDiscriminator());
        copy.setNot(source.getNot());
        if (source.getProperties() != null) {
            copy.setProperties(new LinkedHashMap<>(source.getProperties()));
        }
        if (source.getRequired() != null) {
            copy.setRequired(new ArrayList<>(source.getRequired()));
        }
        copy.setItems(source.getItems());
        if (source.getAllOf() != null) {
            copy.setAllOf(new ArrayList<>(source.getAllOf()));
        }
        if (source.getOneOf() != null) {
            copy.setOneOf(new ArrayList<>(source.getOneOf()));
        }
        if (source.getAnyOf() != null) {
            copy.setAnyOf(new ArrayList<>(source.getAnyOf()));
        }
        return copy;
    }

    private Schema<?> flattenSupportedAllOfSchema(
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        String parentType = inferSchemaTypeForComposition(schema, context);
        if (!parentType.isBlank() && !"object".equals(parentType)) {
            throw new GeneratorValidationException("allOf is supported only for object schemas in this iteration, but "
                    + context + " resolves to type '" + parentType + "'.");
        }
        if (schema.getAdditionalProperties() != null) {
            throw new GeneratorValidationException("allOf with additionalProperties is unsupported for "
                    + context + " in this iteration.");
        }

        Map<String, Schema<?>> mergedProperties = new LinkedHashMap<>();
        mergeAllOfProperties(
                mergedProperties,
                extractProperties(schema),
                componentSchemas,
                context,
                "allOf parent"
        );
        Set<String> mergedRequired = new LinkedHashSet<>();
        if (schema.getRequired() != null) {
            mergedRequired.addAll(schema.getRequired());
        }

        List<?> allOfEntries = schema.getAllOf();
        for (int index = 0; index < allOfEntries.size(); index++) {
            String entryContext = context + " allOf[" + index + "]";
            Object entryValue = allOfEntries.get(index);
            if (!(entryValue instanceof Schema<?> allOfEntry)) {
                throw new GeneratorValidationException("allOf contains null entry for " + context + ".");
            }

            Schema<?> resolvedEntry = resolveSchemaReferenceSchema(allOfEntry, componentSchemas, entryContext);
            Schema<?> normalizedEntry = normalizeSupportedSchemaCompositions(resolvedEntry, componentSchemas, entryContext);
            validateUnsupportedSchemaCompositions(normalizedEntry, entryContext);
            Schema<?> flattenedEntry = (normalizedEntry.getAllOf() == null || normalizedEntry.getAllOf().isEmpty())
                    ? normalizedEntry
                    : flattenSupportedAllOfSchema(normalizedEntry, componentSchemas, entryContext);

            String entryType = inferSchemaTypeForComposition(flattenedEntry, entryContext);
            if (!"object".equals(entryType)) {
                String displayType = entryType.isBlank() ? "<unknown>" : entryType;
                throw new GeneratorValidationException("allOf is supported only when every branch is an object schema. "
                        + "Unsupported branch type '" + displayType + "' in " + entryContext + ".");
            }
            if (flattenedEntry.getAdditionalProperties() != null) {
                throw new GeneratorValidationException("allOf branch with additionalProperties is unsupported for "
                        + entryContext + " in this iteration.");
            }

            mergeAllOfProperties(
                    mergedProperties,
                    extractProperties(flattenedEntry),
                    componentSchemas,
                    context,
                    "allOf[" + index + "]"
            );
            if (flattenedEntry.getRequired() != null) {
                mergedRequired.addAll(flattenedEntry.getRequired());
            }
        }

        Schema<Object> merged = new Schema<>();
        merged.setType("object");
        if (!mergedProperties.isEmpty()) {
            merged.setProperties(new LinkedHashMap<>(mergedProperties));
        }
        if (!mergedRequired.isEmpty()) {
            merged.setRequired(new ArrayList<>(mergedRequired));
        }
        if (!safe(schema.getDescription()).isBlank()) {
            merged.setDescription(safe(schema.getDescription()));
        }
        if (Boolean.TRUE.equals(schema.getNullable())) {
            merged.setNullable(true);
        }
        return merged;
    }

    private void mergeAllOfProperties(
            Map<String, Schema<?>> mergedProperties,
            Map<String, Schema<?>> propertiesToMerge,
            Map<String, Schema<?>> componentSchemas,
            String context,
            String branchLabel
    ) {
        for (Map.Entry<String, Schema<?>> entry : propertiesToMerge.entrySet()) {
            String propertyName = entry.getKey();
            if (mergedProperties.containsKey(propertyName)) {
                Schema<?> existing = mergedProperties.get(propertyName);
                Schema<?> candidate = entry.getValue();
                if (isCompatibleAllOfDuplicateProperty(existing, candidate, componentSchemas, context, propertyName)) {
                    continue;
                }
                throw new GeneratorValidationException("allOf property '" + propertyName + "' is defined multiple times for "
                        + context + " (" + branchLabel + ") with conflicting definitions, which is unsupported in this iteration.");
            }
            mergedProperties.put(propertyName, entry.getValue());
        }
    }

    private boolean isCompatibleAllOfDuplicateProperty(
            Schema<?> existing,
            Schema<?> candidate,
            Map<String, Schema<?>> componentSchemas,
            String context,
            String propertyName
    ) {
        String propertyContext = context + " duplicate property '" + propertyName + "'";
        Schema<?> normalizedExisting = normalizePropertySchemaForAllOfComparison(
                existing,
                componentSchemas,
                propertyContext + " existing"
        );
        Schema<?> normalizedCandidate = normalizePropertySchemaForAllOfComparison(
                candidate,
                componentSchemas,
                propertyContext + " candidate"
        );

        String existingType = resolveSchemaType(
                normalizedExisting,
                propertyContext + " existing",
                true,
                true,
                componentSchemas
        );
        String candidateType = resolveSchemaType(
                normalizedCandidate,
                propertyContext + " candidate",
                true,
                true,
                componentSchemas
        );
        if (!existingType.equals(candidateType)) {
            return false;
        }

        if (existingType.contains("object")) {
            // Keep this slice conservative: only simple duplicate shapes are auto-merged.
            return false;
        }

        if (isNullableSchema(normalizedExisting) != isNullableSchema(normalizedCandidate)) {
            return false;
        }
        if (!safe(normalizedExisting.getFormat()).equals(safe(normalizedCandidate.getFormat()))) {
            return false;
        }
        if (!normalizedEnumValues(normalizedExisting).equals(normalizedEnumValues(normalizedCandidate))) {
            return false;
        }

        String existingRef = normalizeSchemaReference(normalizedExisting);
        String candidateRef = normalizeSchemaReference(normalizedCandidate);
        if (!existingRef.isBlank() && !candidateRef.isBlank() && !existingRef.equals(candidateRef)) {
            return false;
        }

        return true;
    }

    private Schema<?> normalizePropertySchemaForAllOfComparison(
            Schema<?> schema,
            Map<String, Schema<?>> componentSchemas,
            String context
    ) {
        Schema<?> resolved = resolveSchemaReferenceSchema(schema, componentSchemas, context);
        Schema<?> normalized = normalizeSupportedSchemaCompositions(resolved, componentSchemas, context);
        validateUnsupportedSchemaCompositions(normalized, context);
        if (normalized.getAllOf() == null || normalized.getAllOf().isEmpty()) {
            return normalized;
        }
        return flattenSupportedAllOfSchema(normalized, componentSchemas, context);
    }

    private List<String> normalizedEnumValues(Schema<?> schema) {
        List<?> enumValues = schema.getEnum();
        if (enumValues == null || enumValues.isEmpty()) {
            return List.of();
        }
        return enumValues.stream()
                .map(String::valueOf)
                .toList();
    }

    private String inferSchemaTypeForComposition(Schema<?> schema, String context) {
        String type = safe(schema.getType()).toLowerCase(Locale.ROOT);
        if (!type.isBlank()) {
            return type;
        }

        if (schema.getTypes() != null && !schema.getTypes().isEmpty()) {
            Set<String> resolvedTypes = schema.getTypes().stream()
                    .filter(Objects::nonNull)
                    .map(value -> value.trim().toLowerCase(Locale.ROOT))
                    .filter(value -> !value.isBlank())
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
            resolvedTypes.remove("null");
            if (resolvedTypes.size() > 1) {
                throw new GeneratorValidationException("Unsupported union schema types " + resolvedTypes
                        + " for " + context + " in allOf branch. Use a single object type.");
            }
            if (resolvedTypes.size() == 1) {
                return resolvedTypes.iterator().next();
            }
        }

        if (schema.getProperties() != null && !schema.getProperties().isEmpty()) {
            return "object";
        }
        if (schema.getAdditionalProperties() != null) {
            return "object";
        }
        return "";
    }

    private String extractSchemaKeyFromRef(String reference) {
        String normalized = safe(reference);
        if (normalized.isBlank()) {
            return normalized;
        }
        int slashIndex = normalized.lastIndexOf('/');
        return slashIndex >= 0 ? normalized.substring(slashIndex + 1) : normalized;
    }

    private void validateUnsupportedSchemaCompositions(Schema<?> schema, String context) {
        if (schema.getDiscriminator() != null) {
            throw new GeneratorValidationException("discriminator-based schema composition is unsupported for "
                    + context + " in this iteration.");
        }
        if (schema.getOneOf() != null && !schema.getOneOf().isEmpty()) {
            throw new GeneratorValidationException("oneOf is unsupported for " + context
                    + " in this iteration unless it can be reduced to one non-null branch.");
        }
        if (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()) {
            throw new GeneratorValidationException("anyOf is unsupported for " + context
                    + " in this iteration unless it can be reduced to one non-null branch.");
        }
        if (schema.getNot() != null) {
            throw new GeneratorValidationException("not schema is unsupported for " + context + " in v1.");
        }
    }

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
