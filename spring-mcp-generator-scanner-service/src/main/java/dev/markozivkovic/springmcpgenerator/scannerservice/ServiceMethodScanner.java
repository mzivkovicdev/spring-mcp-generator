package dev.markozivkovic.springmcpgenerator.scannerservice;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.net.URL;
import java.net.URLClassLoader;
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
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.springframework.stereotype.Service;

import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;
import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpToolService;

/**
 * Foundation scanner for discovering Spring {@code @Service} methods and mapping
 * eligible methods into canonical {@link ToolDefinition} records.
 */
public class ServiceMethodScanner {

    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final String VIRTUAL_HTTP_METHOD = "POST";

    /**
     * Scans Java source input and returns only exposed supported service tools.
     *
     * <p>Fails fast when unsupported exposed patterns are discovered.</p>
     *
     * @param sourceDirectory root source directory to scan
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanSourceDirectory(Path sourceDirectory) {
        ServiceScanReport report = analyzeSourceDirectory(sourceDirectory);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes Java source input and returns full exposed/not-exposed/unsupported diagnostics.
     *
     * @param sourceDirectory root source directory to scan
     * @return service analysis report
     */
    public ServiceScanReport analyzeSourceDirectory(Path sourceDirectory) {
        validateDirectory(sourceDirectory, "Service source directory");

        List<Path> sourceFiles = listFiles(sourceDirectory, ".java");
        if (sourceFiles.isEmpty()) {
            throw new GeneratorValidationException("No Java source files found in: " + sourceDirectory);
        }

        Path tempOutput;
        try {
            tempOutput = Files.createTempDirectory("spring-mcp-generator-service-scanner-");
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed creating temporary output directory for service source scan.", e);
        }

        try {
            compileSourceFiles(sourceFiles, tempOutput);
            return analyzeCompiledClasses(tempOutput);
        } finally {
            deleteRecursively(tempOutput);
        }
    }

    /**
     * Scans compiled class input and returns only exposed supported service tools.
     *
     * <p>Fails fast when unsupported exposed patterns are discovered.</p>
     *
     * @param classesDirectory compiled classes root directory
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanCompiledClasses(Path classesDirectory) {
        ServiceScanReport report = analyzeCompiledClasses(classesDirectory);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes compiled class input and returns full exposed/not-exposed/unsupported diagnostics.
     *
     * @param classesDirectory compiled classes root directory
     * @return service analysis report
     */
    public ServiceScanReport analyzeCompiledClasses(Path classesDirectory) {
        validateDirectory(classesDirectory, "Service compiled classes directory");

        List<Path> classFiles = listFiles(classesDirectory, ".class").stream()
                .filter(path -> !path.getFileName().toString().contains("$"))
                .toList();

        if (classFiles.isEmpty()) {
            throw new GeneratorValidationException("No .class files found in: " + classesDirectory);
        }

        List<Class<?>> classes = loadClasses(classesDirectory, classFiles);
        return analyzeServiceClasses(classes);
    }

    /**
     * Scans in-memory candidate classes and returns only exposed supported tools.
     *
     * @param candidateClasses candidate classes that may contain {@code @Service} methods
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanServiceClasses(List<Class<?>> candidateClasses) {
        ServiceScanReport report = analyzeServiceClasses(candidateClasses);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes in-memory candidate classes and returns per-method support diagnostics.
     *
     * @param candidateClasses candidate classes that may contain {@code @Service} methods
     * @return analysis report containing supported tools and unsupported reasons
     */
    public ServiceScanReport analyzeServiceClasses(List<Class<?>> candidateClasses) {
        Objects.requireNonNull(candidateClasses, "candidateClasses must not be null");

        List<Class<?>> services = candidateClasses.stream()
                .filter(Objects::nonNull)
                .filter(clazz -> clazz.isAnnotationPresent(Service.class))
                .sorted(Comparator.comparing(Class::getName))
                .toList();

        if (services.isEmpty()) {
            throw new GeneratorValidationException("No @Service classes found among provided candidates.");
        }

        List<OperationCandidate> candidates = new ArrayList<>();
        List<ServiceMethodAnalysis> methods = new ArrayList<>();

        for (Class<?> serviceClass : services) {
            McpToolService classAnnotation = serviceClass.getAnnotation(McpToolService.class);
            List<Method> publicMethods = Arrays.stream(serviceClass.getDeclaredMethods())
                    .filter(method -> Modifier.isPublic(method.getModifiers()))
                    .filter(method -> !Modifier.isStatic(method.getModifiers()))
                    .filter(method -> !method.isBridge())
                    .filter(method -> !method.isSynthetic())
                    .sorted(Comparator.comparing(Method::getName)
                            .thenComparingInt(Method::getParameterCount)
                            .thenComparing(Method::toGenericString))
                    .toList();
            Set<String> overloadedMethodNames = resolveOverloadedMethodNames(publicMethods);

            for (Method method : publicMethods) {
                String operationId = deriveOperationId(
                        serviceClass,
                        method,
                        overloadedMethodNames.contains(method.getName())
                );
                String defaultToolName = deriveToolName(operationId);
                String defaultPath = "/services/" + defaultToolName;
                McpTool methodAnnotation = method.getAnnotation(McpTool.class);

                if (methodAnnotation == null) {
                    methods.add(notExposedMethod(
                            serviceClass,
                            method,
                            operationId,
                            defaultToolName,
                            VIRTUAL_HTTP_METHOD,
                            defaultPath,
                            "Method is not annotated with @McpTool."
                    ));
                    continue;
                }

                if (!methodAnnotation.enabled()) {
                    methods.add(notExposedMethod(
                            serviceClass,
                            method,
                            operationId,
                            defaultToolName,
                            VIRTUAL_HTTP_METHOD,
                            defaultPath,
                            "Method is annotated with @McpTool but disabled via enabled=false."
                    ));
                    continue;
                }

                String candidateToolName = defaultToolName;
                String candidatePath = defaultPath;
                try {
                    String toolName = resolveToolName(operationId, methodAnnotation, serviceClass, method);
                    String path = "/services/" + toolName;
                    candidateToolName = toolName;
                    candidatePath = path;
                    List<SchemaField> inputFields = mapInputSchema(method, serviceClass);
                    OutputSchema outputSchema = mapOutputSchema(method, serviceClass);
                    String description = resolveDescription(serviceClass, method, methodAnnotation);
                    List<String> tags = resolveTags(serviceClass, classAnnotation, methodAnnotation, method);

                    ToolDefinition tool = new ToolDefinition(
                            operationId,
                            toolName,
                            description,
                            VIRTUAL_HTTP_METHOD,
                            path,
                            true,
                            tags,
                            new InputSchema(inputFields),
                            outputSchema,
                            null,
                            null,
                            null,
                            null
                    );

                    candidates.add(new OperationCandidate(
                            serviceClass,
                            method,
                            operationId,
                            toolName,
                            VIRTUAL_HTTP_METHOD,
                            path,
                            inputFields,
                            outputSchema,
                            tool
                    ));
                } catch (GeneratorValidationException e) {
                    methods.add(unsupportedMethod(
                            serviceClass,
                            method,
                            operationId,
                            candidateToolName,
                            VIRTUAL_HTTP_METHOD,
                            candidatePath,
                            e.getMessage()
                    ));
                }
            }
        }

        markDuplicateErrors(candidates, OperationCandidate::operationId,
                "Duplicate operation identity derived from service methods: ");
        markDuplicateErrors(candidates, OperationCandidate::toolName,
                "Duplicate derived tool name from exposed service methods: ");

        List<ToolDefinition> supportedTools = new ArrayList<>();
        for (OperationCandidate candidate : candidates) {
            if (candidate.errors().isEmpty()) {
                supportedTools.add(candidate.tool());
                methods.add(exposedMethod(candidate));
            } else {
                methods.add(unsupportedMethod(
                        candidate.serviceClass(),
                        candidate.method(),
                        candidate.operationId(),
                        candidate.toolName(),
                        candidate.httpMethod(),
                        candidate.path(),
                        String.join(" | ", candidate.errors())
                ));
            }
        }

        methods.sort(Comparator
                .comparing(ServiceMethodAnalysis::serviceClass)
                .thenComparing(ServiceMethodAnalysis::methodSignature));
        supportedTools.sort(Comparator.comparing(ToolDefinition::toolName));

        return new ServiceScanReport(List.copyOf(methods), List.copyOf(supportedTools));
    }

    private String resolveToolName(
            String operationId,
            McpTool annotation,
            Class<?> serviceClass,
            Method method
    ) {
        String configuredName = annotation.name();
        if (configuredName == null || configuredName.isBlank()) {
            return deriveToolName(operationId);
        }
        String normalized = configuredName.trim();
        if (!TOOL_NAME_PATTERN.matcher(normalized).matches()) {
            throw unsupported(serviceClass, method,
                    "Invalid @McpTool(name) value '" + configuredName + "'. Tool names must match pattern: "
                            + TOOL_NAME_PATTERN.pattern());
        }
        return normalized;
    }

    private String resolveDescription(Class<?> serviceClass, Method method, McpTool annotation) {
        String configuredDescription = annotation.description();
        if (configuredDescription != null && !configuredDescription.isBlank()) {
            return configuredDescription.trim();
        }
        return "Discovered from service " + serviceClass.getName() + "#" + method.getName();
    }

    private List<String> resolveTags(
            Class<?> serviceClass,
            McpToolService classAnnotation,
            McpTool methodAnnotation,
            Method method
    ) {
        LinkedHashSet<String> orderedTags = new LinkedHashSet<>();
        orderedTags.add(serviceClass.getSimpleName());
        orderedTags.add("service");

        if (classAnnotation != null) {
            for (String tag : normalizeTags(classAnnotation.tags(), serviceClass, method, "@McpToolService(tags)")) {
                orderedTags.add(tag);
            }
        }
        for (String tag : normalizeTags(methodAnnotation.tags(), serviceClass, method, "@McpTool(tags)")) {
            orderedTags.add(tag);
        }

        return List.copyOf(orderedTags);
    }

    private List<String> normalizeTags(
            String[] rawTags,
            Class<?> serviceClass,
            Method method,
            String source
    ) {
        if (rawTags == null || rawTags.length == 0) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>();
        for (String tag : rawTags) {
            if (tag == null || tag.isBlank()) {
                throw unsupported(serviceClass, method, source + " must not contain blank values.");
            }
            normalized.add(tag.trim());
        }
        return List.copyOf(normalized);
    }

    private void compileSourceFiles(List<Path> sourceFiles, Path outputDirectory) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new GeneratorValidationException("No system Java compiler available. Source scanning requires a JDK runtime.");
        }

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
            Iterable<? extends JavaFileObject> compilationUnits = fileManager.getJavaFileObjectsFromPaths(sourceFiles);
            List<String> options = List.of(
                    "--release", "17",
                    "-parameters",
                    "-classpath", System.getProperty("java.class.path"),
                    "-d", outputDirectory.toString()
            );

            JavaCompiler.CompilationTask task = compiler.getTask(
                    null,
                    fileManager,
                    diagnostics,
                    options,
                    null,
                    compilationUnits
            );

            Boolean success = task.call();
            if (!Boolean.TRUE.equals(success)) {
                StringBuilder message = new StringBuilder("Failed to compile service sources for scanning.");
                for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
                    message.append(" [")
                            .append(diagnostic.getKind())
                            .append("] line ")
                            .append(diagnostic.getLineNumber())
                            .append(": ")
                            .append(diagnostic.getMessage(Locale.ROOT));
                }
                throw new GeneratorValidationException(message.toString());
            }
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed preparing source compilation for service scan.", e);
        }
    }

    private List<Class<?>> loadClasses(Path classesDirectory, List<Path> classFiles) {
        try (URLClassLoader classLoader = new URLClassLoader(
                new URL[]{classesDirectory.toUri().toURL()},
                Thread.currentThread().getContextClassLoader())) {

            List<Class<?>> classes = new ArrayList<>();
            for (Path classFile : classFiles) {
                String className = toClassName(classesDirectory, classFile);
                try {
                    classes.add(Class.forName(className, false, classLoader));
                } catch (ReflectiveOperationException | LinkageError e) {
                    throw new GeneratorValidationException("Failed loading compiled service class: " + className, e);
                }
            }
            return classes;
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed creating classloader for directory: " + classesDirectory, e);
        }
    }

    private List<SchemaField> mapInputSchema(Method method, Class<?> serviceClass) {
        List<SchemaField> fields = new ArrayList<>();
        Parameter[] parameters = method.getParameters();

        for (int index = 0; index < parameters.length; index++) {
            Parameter parameter = parameters[index];
            Class<?> parameterClass = parameter.getType();

            if (isUnsupportedInfrastructureParameter(parameterClass)) {
                throw unsupported(serviceClass, method,
                        "Infrastructure parameter type is unsupported for service tool exposure: "
                                + parameterClass.getName());
            }

            String parameterName = resolveParameterName(parameter, index);
            fields.addAll(mapParameterFields(parameterName, parameter.getParameterizedType(), true, serviceClass, method));
        }

        fields.sort(Comparator.comparing(SchemaField::name));
        return List.copyOf(fields);
    }

    private List<SchemaField> mapParameterFields(
            String parameterName,
            Type parameterType,
            boolean required,
            Class<?> serviceClass,
            Method method
    ) {
        if (parameterType instanceof TypeVariable<?> || parameterType instanceof WildcardType || parameterType instanceof GenericArrayType) {
            throw unsupported(serviceClass, method,
                    "Unsupported generic parameter type for '" + parameterName + "': " + parameterType.getTypeName());
        }

        if (parameterType instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw unsupported(serviceClass, method,
                        "Unsupported parameterized parameter type for '" + parameterName + "': " + parameterType.getTypeName());
            }

            if (isUnsupportedAsyncOrReactiveType(rawClass)) {
                throw unsupported(serviceClass, method,
                        "Async/reactive parameter types are unsupported in this iteration: " + parameterType.getTypeName());
            }

            if (Optional.class.isAssignableFrom(rawClass)) {
                return mapParameterFields(parameterName, parameterizedType.getActualTypeArguments()[0], false, serviceClass, method);
            }

            if (List.class.isAssignableFrom(rawClass)) {
                String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0],
                        context(serviceClass, method, "parameter '" + parameterName + "' list item"), serviceClass, method);
                return List.of(new SchemaField(parameterName, "array<" + itemType + ">", required, "", "argument"));
            }

            if (Map.class.isAssignableFrom(rawClass)) {
                String mapValueType = toMapValueType(
                        parameterizedType.getActualTypeArguments()[0],
                        parameterizedType.getActualTypeArguments()[1],
                        context(serviceClass, method, "parameter '" + parameterName + "' map value"),
                        serviceClass,
                        method
                );
                return List.of(new SchemaField(parameterName, "map<" + mapValueType + ">", required, "", "argument"));
            }

            throw unsupported(serviceClass, method,
                    "Unsupported generic parameter type for '" + parameterName + "': " + parameterType.getTypeName());
        }

        if (parameterType instanceof Class<?> parameterClass) {
            if (isUnsupportedAsyncOrReactiveType(parameterClass)) {
                throw unsupported(serviceClass, method,
                        "Async/reactive parameter types are unsupported in this iteration: " + parameterClass.getName());
            }

            String primitiveType = tryPrimitiveSchemaType(parameterClass);
            if (primitiveType != null) {
                return List.of(new SchemaField(parameterName, primitiveType, required, "", "argument"));
            }

            if (parameterClass.isArray()) {
                String itemType = toArrayItemType(parameterClass.getComponentType(),
                        context(serviceClass, method, "parameter '" + parameterName + "' array item"), serviceClass, method);
                return List.of(new SchemaField(parameterName, "array<" + itemType + ">", required, "", "argument"));
            }

            if (Map.class.isAssignableFrom(parameterClass)) {
                return List.of(new SchemaField(parameterName, "map<object>", required, "", "argument"));
            }

            if (List.class.isAssignableFrom(parameterClass)) {
                return List.of(new SchemaField(parameterName, "array<object>", required, "", "argument"));
            }

            if (parameterClass.getName().startsWith("java.")) {
                return List.of(new SchemaField(parameterName, "object", required, "", "argument"));
            }

            List<SchemaField> flattened = new ArrayList<>();
            flattenObjectType(parameterClass, parameterName, required, flattened, new LinkedHashSet<>(), serviceClass, method);
            if (flattened.isEmpty()) {
                throw unsupported(serviceClass, method,
                        "Parameter type has no discoverable fields for '" + parameterName + "': " + parameterClass.getName());
            }
            return List.copyOf(flattened);
        }

        throw unsupported(serviceClass, method,
                "Unsupported parameter type shape for '" + parameterName + "': " + parameterType.getTypeName());
    }

    private void flattenObjectType(
            Class<?> objectClass,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> serviceClass,
            Method method
    ) {
        if (!visited.add(objectClass)) {
            throw unsupported(serviceClass, method,
                    "Cyclic parameter object graph detected: " + objectClass.getName());
        }

        List<Field> declaredFields = Arrays.stream(objectClass.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .filter(field -> !field.isSynthetic())
                .sorted(Comparator.comparing(Field::getName))
                .toList();

        for (Field field : declaredFields) {
            String fieldName = prefix.isBlank() ? field.getName() : prefix + "." + field.getName();
            Type fieldType = field.getGenericType();

            if (fieldType instanceof TypeVariable<?> || fieldType instanceof WildcardType || fieldType instanceof GenericArrayType) {
                throw unsupported(serviceClass, method,
                        "Unsupported generic field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            if (fieldType instanceof ParameterizedType parameterizedType) {
                Type raw = parameterizedType.getRawType();
                if (!(raw instanceof Class<?> rawClass)) {
                    throw unsupported(serviceClass, method,
                            "Unsupported parameterized field type at '" + fieldName + "': " + fieldType.getTypeName());
                }

                if (isUnsupportedAsyncOrReactiveType(rawClass)) {
                    throw unsupported(serviceClass, method,
                            "Async/reactive field type is unsupported at '" + fieldName + "': " + fieldType.getTypeName());
                }

                if (Optional.class.isAssignableFrom(rawClass)) {
                    output.addAll(mapParameterFields(fieldName, parameterizedType.getActualTypeArguments()[0], false, serviceClass, method));
                    continue;
                }

                if (List.class.isAssignableFrom(rawClass)) {
                    String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0],
                            context(serviceClass, method, "field '" + fieldName + "' list item"), serviceClass, method);
                    output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "argument"));
                    continue;
                }

                if (Map.class.isAssignableFrom(rawClass)) {
                    String mapValueType = toMapValueType(
                            parameterizedType.getActualTypeArguments()[0],
                            parameterizedType.getActualTypeArguments()[1],
                            context(serviceClass, method, "field '" + fieldName + "' map value"),
                            serviceClass,
                            method
                    );
                    output.add(new SchemaField(fieldName, "map<" + mapValueType + ">", required, "", "argument"));
                    continue;
                }

                throw unsupported(serviceClass, method,
                        "Unsupported generic field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            if (fieldType instanceof Class<?> fieldClass) {
                if (isUnsupportedAsyncOrReactiveType(fieldClass)) {
                    throw unsupported(serviceClass, method,
                            "Async/reactive field type is unsupported at '" + fieldName + "': " + fieldClass.getName());
                }

                String primitiveType = tryPrimitiveSchemaType(fieldClass);
                if (primitiveType != null) {
                    output.add(new SchemaField(fieldName, primitiveType, required, "", "argument"));
                    continue;
                }

                if (fieldClass.isArray()) {
                    String itemType = toArrayItemType(fieldClass.getComponentType(),
                            context(serviceClass, method, "field '" + fieldName + "' array item"), serviceClass, method);
                    output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "argument"));
                    continue;
                }

                if (Map.class.isAssignableFrom(fieldClass)) {
                    output.add(new SchemaField(fieldName, "map<object>", required, "", "argument"));
                    continue;
                }

                if (List.class.isAssignableFrom(fieldClass)) {
                    output.add(new SchemaField(fieldName, "array<object>", required, "", "argument"));
                    continue;
                }

                if (fieldClass.getName().startsWith("java.")) {
                    output.add(new SchemaField(fieldName, "object", required, "", "argument"));
                    continue;
                }

                flattenObjectType(fieldClass, fieldName, required, output, visited, serviceClass, method);
                continue;
            }

            throw unsupported(serviceClass, method,
                    "Unsupported field type at '" + fieldName + "': " + fieldType.getTypeName());
        }

        visited.remove(objectClass);
    }

    private OutputSchema mapOutputSchema(Method method, Class<?> serviceClass) {
        Type returnType = method.getGenericReturnType();
        String schemaType = toOutputSchemaType(returnType, context(serviceClass, method, "return type"), serviceClass, method);
        List<SchemaField> outputFields = mapOutputFields(returnType, serviceClass, method);

        if ("none".equals(schemaType)) {
            return new OutputSchema("", "none", "Derived from " + returnType.getTypeName(), outputFields);
        }

        return new OutputSchema("application/json", schemaType, "Derived from " + returnType.getTypeName(), outputFields);
    }

    private List<SchemaField> mapOutputFields(Type returnType, Class<?> serviceClass, Method method) {
        String schemaType = toOutputSchemaType(returnType, context(serviceClass, method, "return type"), serviceClass, method);
        if ("none".equals(schemaType)
                || "string".equals(schemaType)
                || "integer".equals(schemaType)
                || "number".equals(schemaType)
                || "boolean".equals(schemaType)) {
            return List.of();
        }

        List<SchemaField> fields = new ArrayList<>();
        collectOutputFields(returnType, "", false, fields, new LinkedHashSet<>(), serviceClass, method);
        fields.sort(Comparator.comparing(SchemaField::name));
        return List.copyOf(fields);
    }

    private void collectOutputFields(
            Type type,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> serviceClass,
            Method method
    ) {
        if (type instanceof TypeVariable<?> || type instanceof WildcardType || type instanceof GenericArrayType) {
            throw unsupported(serviceClass, method,
                    "Unsupported generic response type at '" + (prefix.isBlank() ? "$" : prefix)
                            + "': " + type.getTypeName());
        }

        if (type instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw unsupported(serviceClass, method,
                        "Unsupported parameterized response type at '" + (prefix.isBlank() ? "$" : prefix)
                                + "': " + type.getTypeName());
            }

            if (Optional.class.isAssignableFrom(rawClass)) {
                collectOutputFields(
                        parameterizedType.getActualTypeArguments()[0],
                        prefix,
                        false,
                        output,
                        visited,
                        serviceClass,
                        method
                );
                return;
            }

            if (List.class.isAssignableFrom(rawClass)) {
                Type itemType = parameterizedType.getActualTypeArguments()[0];
                String itemSchemaType = toOutputSchemaType(itemType, context(serviceClass, method, "return list item"), serviceClass, method);
                if (!prefix.isBlank()) {
                    output.add(new SchemaField(prefix, "array<" + itemSchemaType + ">", required, "", "responseBody",
                            itemSchemaType, ""));
                }
                if ("object".equals(itemSchemaType)) {
                    String itemPrefix = prefix.isBlank() ? "item" : prefix + ".item";
                    collectOutputFields(itemType, itemPrefix, required, output, visited, serviceClass, method);
                }
                return;
            }

            if (Map.class.isAssignableFrom(rawClass)) {
                if (!prefix.isBlank()) {
                    String mapSchemaType = toOutputSchemaType(type, context(serviceClass, method, "return map"), serviceClass, method);
                    output.add(new SchemaField(prefix, mapSchemaType, required, "", "responseBody"));
                }
                return;
            }

            throw unsupported(serviceClass, method,
                    "Unsupported parameterized response type at '" + (prefix.isBlank() ? "$" : prefix)
                            + "': " + type.getTypeName());
        }

        if (!(type instanceof Class<?> clazz)) {
            throw unsupported(serviceClass, method,
                    "Unsupported response type at '" + (prefix.isBlank() ? "$" : prefix)
                            + "': " + type.getTypeName());
        }
        if (Void.TYPE.equals(clazz) || Void.class.equals(clazz)) {
            return;
        }

        String primitive = tryPrimitiveSchemaType(clazz);
        if (primitive != null) {
            if (!prefix.isBlank()) {
                output.add(new SchemaField(prefix, primitive, required, "", "responseBody"));
            }
            return;
        }

        if (clazz.isArray()) {
            String itemType = toArrayItemType(clazz.getComponentType(), context(serviceClass, method, "return array item"), serviceClass, method);
            if (!prefix.isBlank()) {
                output.add(new SchemaField(prefix, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
            }
            if ("object".equals(itemType)) {
                String itemPrefix = prefix.isBlank() ? "item" : prefix + ".item";
                collectOutputFields(clazz.getComponentType(), itemPrefix, required, output, visited, serviceClass, method);
            }
            return;
        }

        if (Map.class.isAssignableFrom(clazz) || List.class.isAssignableFrom(clazz) || clazz.getName().startsWith("java.")) {
            if (!prefix.isBlank()) {
                String typeName = Map.class.isAssignableFrom(clazz) ? "map<object>" : "array<object>";
                output.add(new SchemaField(prefix, typeName, required, "", "responseBody"));
            }
            return;
        }

        flattenOutputObjectType(clazz, prefix, required, output, visited, serviceClass, method);
    }

    private void flattenOutputObjectType(
            Class<?> objectClass,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> serviceClass,
            Method method
    ) {
        if (!visited.add(objectClass)) {
            throw unsupported(serviceClass, method, "Cyclic response type detected: " + objectClass.getName());
        }

        List<Field> declaredFields = Arrays.stream(objectClass.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .filter(field -> !field.isSynthetic())
                .sorted(Comparator.comparing(Field::getName))
                .toList();

        for (Field field : declaredFields) {
            String fieldName = prefix.isBlank() ? field.getName() : prefix + "." + field.getName();
            Type fieldType = field.getGenericType();

            if (fieldType instanceof TypeVariable<?> || fieldType instanceof WildcardType || fieldType instanceof GenericArrayType) {
                throw unsupported(serviceClass, method,
                        "Unsupported generic response field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            if (fieldType instanceof ParameterizedType parameterizedType) {
                Type raw = parameterizedType.getRawType();
                if (!(raw instanceof Class<?> rawClass)) {
                    throw unsupported(serviceClass, method,
                            "Unsupported parameterized response field type at '" + fieldName + "': "
                                    + fieldType.getTypeName());
                }

                if (Optional.class.isAssignableFrom(rawClass)) {
                    collectOutputFields(
                            parameterizedType.getActualTypeArguments()[0],
                            fieldName,
                            false,
                            output,
                            visited,
                            serviceClass,
                            method
                    );
                    continue;
                }

                if (List.class.isAssignableFrom(rawClass)) {
                    String itemType = toArrayItemType(
                            parameterizedType.getActualTypeArguments()[0],
                            context(serviceClass, method, "response field '" + fieldName + "' list item"),
                            serviceClass,
                            method
                    );
                    output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
                    if ("object".equals(itemType)) {
                        collectOutputFields(
                                parameterizedType.getActualTypeArguments()[0],
                                fieldName + ".item",
                                required,
                                output,
                                visited,
                                serviceClass,
                                method
                        );
                    }
                    continue;
                }

                if (Map.class.isAssignableFrom(rawClass)) {
                    String mapValueType = toMapValueType(
                            parameterizedType.getActualTypeArguments()[0],
                            parameterizedType.getActualTypeArguments()[1],
                            context(serviceClass, method, "response field '" + fieldName + "' map value"),
                            serviceClass,
                            method
                    );
                    output.add(new SchemaField(fieldName, "map<" + mapValueType + ">", required, "", "responseBody"));
                    continue;
                }
                throw unsupported(serviceClass, method,
                        "Unsupported parameterized response field type at '" + fieldName + "': "
                                + fieldType.getTypeName());
            }

            if (!(fieldType instanceof Class<?> fieldClass)) {
                throw unsupported(serviceClass, method,
                        "Unsupported response field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            String primitive = tryPrimitiveSchemaType(fieldClass);
            if (primitive != null) {
                output.add(new SchemaField(fieldName, primitive, required, "", "responseBody"));
                continue;
            }

            if (fieldClass.isArray()) {
                String itemType = toArrayItemType(
                        fieldClass.getComponentType(),
                        context(serviceClass, method, "response field '" + fieldName + "' array item"),
                        serviceClass,
                        method
                );
                output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
                if ("object".equals(itemType)) {
                    collectOutputFields(
                            fieldClass.getComponentType(),
                            fieldName + ".item",
                            required,
                            output,
                            visited,
                            serviceClass,
                            method
                    );
                }
                continue;
            }

            if (Map.class.isAssignableFrom(fieldClass)) {
                output.add(new SchemaField(fieldName, "map<object>", required, "", "responseBody"));
                continue;
            }
            if (List.class.isAssignableFrom(fieldClass)) {
                output.add(new SchemaField(fieldName, "array<object>", required, "", "responseBody", "object", ""));
                continue;
            }
            if (fieldClass.getName().startsWith("java.")) {
                output.add(new SchemaField(fieldName, "object", required, "", "responseBody"));
                continue;
            }

            flattenOutputObjectType(fieldClass, fieldName, required, output, visited, serviceClass, method);
        }

        visited.remove(objectClass);
    }

    private String toOutputSchemaType(Type type, String context, Class<?> serviceClass, Method method) {
        if (type instanceof TypeVariable<?> || type instanceof WildcardType || type instanceof GenericArrayType) {
            throw unsupported(serviceClass, method, "Unsupported generic type for " + context + ": " + type.getTypeName());
        }

        if (type instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw unsupported(serviceClass, method, "Unsupported parameterized type for " + context + ": " + type.getTypeName());
            }

            if (isUnsupportedAsyncOrReactiveType(rawClass)) {
                throw unsupported(serviceClass, method,
                        "Async/reactive return types are unsupported in this iteration: " + type.getTypeName());
            }

            if (Optional.class.isAssignableFrom(rawClass)) {
                return toOutputSchemaType(parameterizedType.getActualTypeArguments()[0], context + " optional payload", serviceClass, method);
            }

            if (List.class.isAssignableFrom(rawClass)) {
                String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0], context + " list item", serviceClass, method);
                return "array<" + itemType + ">";
            }

            if (Map.class.isAssignableFrom(rawClass)) {
                String mapValueType = toMapValueType(
                        parameterizedType.getActualTypeArguments()[0],
                        parameterizedType.getActualTypeArguments()[1],
                        context + " map value",
                        serviceClass,
                        method
                );
                return "map<" + mapValueType + ">";
            }

            throw unsupported(serviceClass, method, "Unsupported generic type for " + context + ": " + type.getTypeName());
        }

        if (type instanceof Class<?> clazz) {
            if (Void.TYPE.equals(clazz) || Void.class.equals(clazz)) {
                return "none";
            }

            if (isUnsupportedAsyncOrReactiveType(clazz)) {
                throw unsupported(serviceClass, method,
                        "Async/reactive return types are unsupported in this iteration: " + clazz.getName());
            }

            String primitive = tryPrimitiveSchemaType(clazz);
            if (primitive != null) {
                return primitive;
            }

            if (clazz.isArray()) {
                String itemType = toArrayItemType(clazz.getComponentType(), context + " array item", serviceClass, method);
                return "array<" + itemType + ">";
            }

            if (Map.class.isAssignableFrom(clazz)) {
                return "map<object>";
            }

            if (List.class.isAssignableFrom(clazz)) {
                return "array<object>";
            }

            return "object";
        }

        throw unsupported(serviceClass, method, "Unsupported type for " + context + ": " + type.getTypeName());
    }

    private String toArrayItemType(Type type, String context, Class<?> serviceClass, Method method) {
        String resolved = toOutputSchemaType(type, context, serviceClass, method);
        if ("none".equals(resolved)) {
            throw unsupported(serviceClass, method,
                    "Void array/list item type is unsupported for " + context + ".");
        }
        return switch (resolved) {
            case "string", "integer", "number", "boolean" -> resolved;
            default -> "object";
        };
    }

    private String toMapValueType(
            Type mapKeyType,
            Type mapValueType,
            String context,
            Class<?> serviceClass,
            Method method
    ) {
        validateStringMapKeyType(mapKeyType, context, serviceClass, method);
        String resolvedValueType = toOutputSchemaType(mapValueType, context + " value", serviceClass, method);
        if ("none".equals(resolvedValueType)) {
            throw unsupported(serviceClass, method,
                    "Void map value type is unsupported for " + context + ".");
        }
        return resolvedValueType;
    }

    private void validateStringMapKeyType(
            Type mapKeyType,
            String context,
            Class<?> serviceClass,
            Method method
    ) {
        if (mapKeyType instanceof Class<?> keyClass
                && (String.class.equals(keyClass) || CharSequence.class.isAssignableFrom(keyClass))) {
            return;
        }
        throw unsupported(serviceClass, method,
                "Unsupported map key type for " + context + ": " + mapKeyType.getTypeName()
                        + ". Supported map keys: String.");
    }

    private String tryPrimitiveSchemaType(Class<?> clazz) {
        if (clazz.isEnum()) {
            return "string";
        }

        if (CharSequence.class.isAssignableFrom(clazz)
                || clazz.equals(java.util.UUID.class)
                || clazz.equals(java.time.LocalDate.class)
                || clazz.equals(java.time.LocalDateTime.class)
                || clazz.equals(java.time.OffsetDateTime.class)
                || clazz.equals(java.time.Instant.class)) {
            return "string";
        }

        if (clazz.equals(boolean.class) || clazz.equals(Boolean.class)) {
            return "boolean";
        }

        if (clazz.equals(byte.class) || clazz.equals(short.class)
                || clazz.equals(int.class) || clazz.equals(long.class)
                || clazz.equals(Byte.class) || clazz.equals(Short.class)
                || clazz.equals(Integer.class) || clazz.equals(Long.class)
                || clazz.equals(java.math.BigInteger.class)) {
            return "integer";
        }

        if (clazz.equals(float.class) || clazz.equals(double.class)
                || clazz.equals(Float.class) || clazz.equals(Double.class)
                || clazz.equals(java.math.BigDecimal.class)
                || Number.class.isAssignableFrom(clazz)) {
            return "number";
        }

        return null;
    }

    private boolean isUnsupportedInfrastructureParameter(Class<?> type) {
        String className = type.getName();
        return className.startsWith("org.springframework.")
                || className.startsWith("jakarta.servlet.")
                || className.startsWith("javax.servlet.")
                || className.equals("java.security.Principal")
                || className.equals("java.util.Locale")
                || className.equals("java.io.InputStream")
                || className.equals("java.io.OutputStream")
                || className.equals("java.io.Reader")
                || className.equals("java.io.Writer");
    }

    private boolean isUnsupportedAsyncOrReactiveType(Class<?> type) {
        String className = type.getName();
        return CompletionStage.class.isAssignableFrom(type)
                || Future.class.isAssignableFrom(type)
                || className.startsWith("reactor.core.publisher.")
                || className.startsWith("io.reactivex.")
                || className.equals("org.reactivestreams.Publisher");
    }

    private String resolveParameterName(Parameter parameter, int index) {
        String reflectedName = parameter.getName();
        if (reflectedName == null || reflectedName.isBlank()) {
            return "arg" + index;
        }
        return reflectedName.trim();
    }

    private Set<String> resolveOverloadedMethodNames(List<Method> methods) {
        Map<String, Integer> nameCounts = new LinkedHashMap<>();
        for (Method method : methods) {
            nameCounts.merge(method.getName(), 1, Integer::sum);
        }

        Set<String> overloadedNames = new LinkedHashSet<>();
        for (Map.Entry<String, Integer> entry : nameCounts.entrySet()) {
            if (entry.getValue() > 1) {
                overloadedNames.add(entry.getKey());
            }
        }
        return overloadedNames;
    }

    private String deriveOperationId(Class<?> serviceClass, Method method, boolean includeSignatureSuffix) {
        String base = serviceClass.getSimpleName() + "." + method.getName();
        if (!includeSignatureSuffix) {
            return base;
        }
        return base + "__" + deriveMethodSignatureSuffix(method);
    }

    private String deriveMethodSignatureSuffix(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        if (parameterTypes.length == 0) {
            return "no_args";
        }
        StringBuilder suffix = new StringBuilder();
        for (int index = 0; index < parameterTypes.length; index++) {
            if (index > 0) {
                suffix.append("_");
            }
            suffix.append(normalizeTypeSignatureToken(parameterTypes[index]));
        }
        return suffix.toString();
    }

    private String normalizeTypeSignatureToken(Class<?> parameterType) {
        if (parameterType.isArray()) {
            return normalizeTypeSignatureToken(parameterType.getComponentType()) + "_array";
        }

        String normalized = parameterType.getName()
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .replaceAll("[^A-Za-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "")
                .toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            return "param";
        }
        return normalized;
    }

    private String deriveToolName(String operationId) {
        String normalized = operationId.trim()
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .replaceAll("[^A-Za-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "")
                .toLowerCase(Locale.ROOT);

        if (normalized.isBlank()) {
            throw new GeneratorValidationException("OperationId '" + operationId
                    + "' cannot be converted to a valid tool name.");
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

    private String toClassName(Path classesDirectory, Path classFile) {
        String relativePath = classesDirectory.relativize(classFile).toString();
        return relativePath
                .replace('/', '.')
                .replace('\\', '.')
                .replaceAll("\\.class$", "");
    }

    private List<Path> listFiles(Path root, String suffix) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(suffix))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed listing files under directory: " + root, e);
        }
    }

    private void validateDirectory(Path path, String label) {
        if (path == null || !Files.exists(path)) {
            throw new GeneratorValidationException(label + " does not exist: " + path);
        }
        if (!Files.isDirectory(path)) {
            throw new GeneratorValidationException(label + " must be a directory: " + path);
        }
    }

    private GeneratorValidationException unsupported(Class<?> serviceClass, Method method, String message) {
        return new GeneratorValidationException("Unsupported service method pattern in "
                + serviceClass.getName() + "#" + method.getName() + ": " + message);
    }

    private String context(Class<?> serviceClass, Method method, String detail) {
        return serviceClass.getName() + "#" + method.getName() + " (" + detail + ")";
    }

    private void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }

        try (Stream<Path> stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best-effort temp cleanup.
        }
    }

    private List<ToolDefinition> failIfUnsupportedOrEmpty(ServiceScanReport report) {
        long unsupportedCount = report.methods().stream()
                .filter(method -> method.status() == MethodStatus.UNSUPPORTED)
                .count();
        if (unsupportedCount > 0) {
            String firstUnsupported = report.methods().stream()
                    .filter(method -> method.status() == MethodStatus.UNSUPPORTED)
                    .findFirst()
                    .map(method -> method.serviceClass() + "#" + method.methodSignature() + ": " + method.detail())
                    .orElse("Unknown unsupported service pattern.");
            throw new GeneratorValidationException("Service scanning found " + unsupportedCount
                    + " unsupported method(s). First issue: " + firstUnsupported);
        }
        if (report.supportedTools().isEmpty()) {
            throw new GeneratorValidationException("No exposed service methods found. Annotate methods with @McpTool.");
        }
        return report.supportedTools();
    }

    private <T> void markDuplicateErrors(
            List<OperationCandidate> candidates,
            java.util.function.Function<OperationCandidate, T> keyExtractor,
            String messagePrefix
    ) {
        Map<T, List<OperationCandidate>> grouped = new LinkedHashMap<>();
        for (OperationCandidate candidate : candidates) {
            grouped.computeIfAbsent(keyExtractor.apply(candidate), ignored -> new ArrayList<>()).add(candidate);
        }

        for (Map.Entry<T, List<OperationCandidate>> entry : grouped.entrySet()) {
            if (entry.getValue().size() <= 1) {
                continue;
            }
            String message = messagePrefix + entry.getKey();
            for (OperationCandidate candidate : entry.getValue()) {
                candidate.errors().add(message);
            }
        }
    }

    private ServiceMethodAnalysis exposedMethod(OperationCandidate candidate) {
        return new ServiceMethodAnalysis(
                candidate.serviceClass().getName(),
                candidate.method().toGenericString(),
                candidate.operationId(),
                candidate.toolName(),
                candidate.httpMethod(),
                candidate.path(),
                MethodStatus.EXPOSED,
                "Method is eligible for MCP exposure.",
                List.copyOf(candidate.inputFields()),
                candidate.outputSchema()
        );
    }

    private ServiceMethodAnalysis notExposedMethod(
            Class<?> serviceClass,
            Method method,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            String detail
    ) {
        return new ServiceMethodAnalysis(
                serviceClass.getName(),
                method.toGenericString(),
                operationId,
                toolName,
                httpMethod,
                path,
                MethodStatus.NOT_EXPOSED,
                detail,
                List.of(),
                null
        );
    }

    private ServiceMethodAnalysis unsupportedMethod(
            Class<?> serviceClass,
            Method method,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            String detail
    ) {
        return new ServiceMethodAnalysis(
                serviceClass.getName(),
                method.toGenericString(),
                operationId,
                toolName,
                httpMethod,
                path,
                MethodStatus.UNSUPPORTED,
                detail,
                List.of(),
                null
        );
    }

    private record OperationCandidate(
            Class<?> serviceClass,
            Method method,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            List<SchemaField> inputFields,
            OutputSchema outputSchema,
            ToolDefinition tool,
            List<String> errors
    ) {
        private OperationCandidate(
                Class<?> serviceClass,
                Method method,
                String operationId,
                String toolName,
                String httpMethod,
                String path,
                List<SchemaField> inputFields,
                OutputSchema outputSchema,
                ToolDefinition tool
        ) {
            this(serviceClass, method, operationId, toolName, httpMethod, path, inputFields, outputSchema, tool,
                    new ArrayList<>());
        }
    }

    /**
     * One analyzed service method, including exposure status and diagnostics.
     */
    public record ServiceMethodAnalysis(
            String serviceClass,
            String methodSignature,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            MethodStatus status,
            String detail,
            List<SchemaField> inputFields,
            OutputSchema outputSchema
    ) {
        /**
         * Returns {@code true} when the method is not marked as unsupported.
         */
        public boolean supported() {
            return status != MethodStatus.UNSUPPORTED;
        }

        /**
         * Returns {@code true} when the method is exposed as an MCP tool.
         */
        public boolean exposed() {
            return status == MethodStatus.EXPOSED;
        }
    }

    /**
     * Service method classification used by analysis and generation filtering.
     */
    public enum MethodStatus {
        EXPOSED,
        NOT_EXPOSED,
        UNSUPPORTED
    }

    /**
     * Deterministic service scan result containing diagnostics and exposed tools.
     */
    public record ServiceScanReport(
            List<ServiceMethodAnalysis> methods,
            List<ToolDefinition> supportedTools
    ) {
    }
}
