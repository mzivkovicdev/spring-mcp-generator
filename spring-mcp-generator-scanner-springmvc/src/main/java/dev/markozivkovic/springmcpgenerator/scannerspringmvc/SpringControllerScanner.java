package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import java.io.File;
import java.io.IOException;
import java.net.JarURLConnection;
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
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.MatrixVariable;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.multipart.MultipartFile;

import dev.markozivkovic.springmcpgenerator.core.model.InputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.OutputSchema;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Foundation scanner for discovering Spring MVC {@code @RestController} operations
 * and mapping them into canonical {@link ToolDefinition} records.
 */
public class SpringControllerScanner {

    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final Set<String> SUPPORTED_HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    /**
     * Scans Java source input and returns only supported controller tools.
     *
     * <p>Fails fast when unsupported patterns are discovered.</p>
     *
     * @param sourceDirectory root source directory to scan
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanSourceDirectory(Path sourceDirectory) {
        ControllerScanReport report = analyzeSourceDirectory(sourceDirectory);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes Java source input and returns both supported and unsupported operations.
     *
     * @param sourceDirectory root source directory to scan
     * @return full analysis report used by plugin analysis goals
     */
    public ControllerScanReport analyzeSourceDirectory(Path sourceDirectory) {
        validateDirectory(sourceDirectory, "Spring source directory");

        List<Path> sourceFiles = listFiles(sourceDirectory, ".java");
        if (sourceFiles.isEmpty()) {
            throw new GeneratorValidationException("No Java source files found in: " + sourceDirectory);
        }

        Path tempOutput;
        try {
            tempOutput = Files.createTempDirectory("spring-mcp-generator-scanner-");
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed creating temporary output directory for source scan.", e);
        }

        try {
            compileSourceFiles(sourceFiles, tempOutput);
            return analyzeCompiledClasses(tempOutput);
        } finally {
            deleteRecursively(tempOutput);
        }
    }

    /**
     * Scans compiled class input and returns only supported controller tools.
     *
     * <p>Fails fast when unsupported patterns are discovered.</p>
     *
     * @param classesDirectory compiled classes root directory
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanCompiledClasses(Path classesDirectory) {
        ControllerScanReport report = analyzeCompiledClasses(classesDirectory);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes compiled class input and returns both supported and unsupported operations.
     *
     * @param classesDirectory compiled classes root directory
     * @return full analysis report used by plugin analysis goals
     */
    public ControllerScanReport analyzeCompiledClasses(Path classesDirectory) {
        validateDirectory(classesDirectory, "Spring compiled classes directory");

        List<Path> classFiles = listFiles(classesDirectory, ".class").stream()
                .filter(path -> !path.getFileName().toString().contains("$"))
                .toList();

        if (classFiles.isEmpty()) {
            throw new GeneratorValidationException("No .class files found in: " + classesDirectory);
        }

        List<Class<?>> classes = loadClasses(classesDirectory, classFiles);
        return analyzeControllerClasses(classes);
    }

    /**
     * Scans in-memory candidate classes and returns only supported controller tools.
     *
     * @param candidateClasses candidate classes that may contain {@code @RestController} endpoints
     * @return deterministic list of supported canonical tools
     */
    public List<ToolDefinition> scanControllerClasses(List<Class<?>> candidateClasses) {
        ControllerScanReport report = analyzeControllerClasses(candidateClasses);
        return failIfUnsupportedOrEmpty(report);
    }

    /**
     * Analyzes in-memory candidate classes and returns per-method support diagnostics.
     *
     * @param candidateClasses candidate classes that may contain {@code @RestController} endpoints
     * @return analysis report containing supported tools and unsupported reasons
     */
    public ControllerScanReport analyzeControllerClasses(List<Class<?>> candidateClasses) {
        Objects.requireNonNull(candidateClasses, "candidateClasses must not be null");

        List<Class<?>> controllers = candidateClasses.stream()
                .filter(Objects::nonNull)
                .filter(clazz -> clazz.isAnnotationPresent(RestController.class))
                .sorted(Comparator.comparing(Class::getName))
                .toList();

        if (controllers.isEmpty()) {
            throw new GeneratorValidationException("No @RestController classes found among provided candidates.");
        }

        List<OperationCandidate> candidates = new ArrayList<>();
        List<ControllerMethodAnalysis> operations = new ArrayList<>();

        for (Class<?> controllerClass : controllers) {
            List<Method> mappedMethods = Arrays.stream(controllerClass.getDeclaredMethods())
                    .filter(method -> Modifier.isPublic(method.getModifiers()))
                    .sorted(Comparator.comparing(Method::getName)
                            .thenComparingInt(Method::getParameterCount)
                            .thenComparing(Method::toGenericString))
                    .toList();
            Set<String> overloadedMappedMethodNames = resolveOverloadedMappedMethodNames(mappedMethods);

            String classPathPrefix;
            try {
                classPathPrefix = resolveClassPathPrefix(controllerClass);
            } catch (GeneratorValidationException e) {
                for (Method method : mappedMethods) {
                    if (!hasMappingAnnotation(method)) {
                        continue;
                    }
                    operations.add(unsupportedOperation(controllerClass, method, null, null, null, null, e.getMessage()));
                }
                continue;
            }

            for (Method method : mappedMethods) {
                Mapping mapping;
                try {
                    mapping = resolveMethodMapping(controllerClass, method);
                } catch (GeneratorValidationException e) {
                    operations.add(unsupportedOperation(controllerClass, method, null, null, null, null, e.getMessage()));
                    continue;
                }
                if (mapping == null) {
                    continue;
                }

                try {
                    String fullPath = normalizePath(combinePaths(classPathPrefix, mapping.path()));
                    String routeKey = mapping.httpMethod() + " " + fullPath;
                    String operationId = deriveOperationId(
                            controllerClass,
                            method,
                            overloadedMappedMethodNames.contains(method.getName())
                    );
                    String toolName = deriveToolName(operationId);
                    List<SchemaField> inputFields = mapInputSchema(method, mapping, controllerClass);
                    OutputSchema outputSchema = mapOutputSchema(method, controllerClass);
                    String description = "Discovered from " + controllerClass.getName() + "#" + method.getName();

                    ToolDefinition tool = new ToolDefinition(
                            operationId,
                            toolName,
                            description,
                            mapping.httpMethod(),
                            fullPath,
                            true,
                            List.of(controllerClass.getSimpleName()),
                            new InputSchema(inputFields),
                            outputSchema,
                            null,
                            null,
                            null,
                            null
                    );

                    candidates.add(new OperationCandidate(
                            controllerClass,
                            method,
                            routeKey,
                            operationId,
                            toolName,
                            mapping.httpMethod(),
                            fullPath,
                            inputFields,
                            outputSchema,
                            tool
                    ));
                } catch (GeneratorValidationException e) {
                    operations.add(unsupportedOperation(
                            controllerClass,
                            method,
                            null,
                            null,
                            mapping.httpMethod(),
                            normalizePath(combinePaths(classPathPrefix, mapping.path())),
                            e.getMessage()
                    ));
                }
            }
        }

        markDuplicateErrors(candidates, OperationCandidate::routeKey, "Duplicate mapping detected for route ");
        markDuplicateErrors(candidates, OperationCandidate::operationId,
                "Duplicate operation identity derived from controller methods: ");
        markDuplicateErrors(candidates, OperationCandidate::toolName,
                "Duplicate derived tool name from controller scanning: ");

        List<ToolDefinition> supportedTools = new ArrayList<>();
        for (OperationCandidate candidate : candidates) {
            if (candidate.errors().isEmpty()) {
                supportedTools.add(candidate.tool());
                operations.add(supportedOperation(candidate));
            } else {
                operations.add(unsupportedOperation(
                        candidate.controllerClass(),
                        candidate.method(),
                        candidate.operationId(),
                        candidate.toolName(),
                        candidate.httpMethod(),
                        candidate.path(),
                        String.join(" | ", candidate.errors())
                ));
            }
        }

        operations.sort(Comparator
                .comparing(ControllerMethodAnalysis::controllerClass)
                .thenComparing(ControllerMethodAnalysis::methodSignature));
        supportedTools.sort(Comparator.comparing(ToolDefinition::toolName));
        return new ControllerScanReport(List.copyOf(operations), List.copyOf(supportedTools));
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
                    "-classpath", resolveCompilationClasspath(),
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
                StringBuilder message = new StringBuilder("Failed to compile Spring controller sources for scanning.");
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
            throw new GeneratorValidationException("Failed preparing source compilation for Spring controller scan.", e);
        }
    }

    private String resolveCompilationClasspath() {
        Set<String> classpathEntries = new LinkedHashSet<>();

        String javaClassPath = System.getProperty("java.class.path", "");
        if (StringUtils.hasText(javaClassPath)) {
            Arrays.stream(javaClassPath.split(Pattern.quote(File.pathSeparator)))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .forEach(classpathEntries::add);
        }

        collectClassLoaderEntries(classpathEntries, Thread.currentThread().getContextClassLoader());
        collectClassLoaderEntries(classpathEntries, SpringControllerScanner.class.getClassLoader());

        if (classpathEntries.isEmpty()) {
            throw new GeneratorValidationException("Failed resolving classpath for controller source compilation.");
        }

        return String.join(File.pathSeparator, classpathEntries);
    }

    private void collectClassLoaderEntries(Set<String> classpathEntries, ClassLoader classLoader) {
        for (ClassLoader current = classLoader; current != null; current = current.getParent()) {
            for (URL url : classLoaderUrls(current)) {
                normalizeClasspathEntry(url).ifPresent(classpathEntries::add);
            }
        }
    }

    private List<URL> classLoaderUrls(ClassLoader classLoader) {
        if (classLoader instanceof URLClassLoader urlClassLoader) {
            return Arrays.asList(urlClassLoader.getURLs());
        }

        try {
            Method method = classLoader.getClass().getMethod("getURLs");
            Object value = method.invoke(classLoader);
            if (value instanceof URL[] urls) {
                return Arrays.asList(urls);
            }
        } catch (ReflectiveOperationException ignored) {
            // no-op
        }

        return List.of();
    }

    private Optional<String> normalizeClasspathEntry(URL url) {
        if ("file".equalsIgnoreCase(url.getProtocol())) {
            try {
                return Optional.of(Path.of(url.toURI()).toString());
            } catch (Exception ignored) {
                return Optional.of(Path.of(url.getPath()).toString());
            }
        }

        if ("jar".equalsIgnoreCase(url.getProtocol())) {
            try {
                JarURLConnection connection = (JarURLConnection) url.openConnection();
                URL jarFileUrl = connection.getJarFileURL();
                return Optional.of(Path.of(jarFileUrl.toURI()).toString());
            } catch (Exception ignored) {
                return Optional.empty();
            }
        }

        return Optional.empty();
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
                    throw new GeneratorValidationException("Failed loading compiled controller class: " + className, e);
                }
            }
            return classes;
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed creating classloader for directory: " + classesDirectory, e);
        }
    }

    private List<SchemaField> mapInputSchema(Method method, Mapping mapping, Class<?> controllerClass) {
        List<SchemaField> fields = new ArrayList<>();
        int requestBodyCount = 0;

        for (Parameter parameter : method.getParameters()) {
            PathVariable pathVariable = parameter.getAnnotation(PathVariable.class);
            if (pathVariable != null) {
                String parameterName = resolveNamedParameter(
                        pathVariable.name(),
                        pathVariable.value(),
                        parameter,
                        context(controllerClass, method, "@PathVariable")
                );
                fields.add(new SchemaField(
                        "path." + parameterName,
                        toPrimitiveInputType(parameter.getParameterizedType(), context(controllerClass, method, "path variable")),
                        true,
                        "",
                        "path"
                ));
                continue;
            }

            RequestParam requestParam = parameter.getAnnotation(RequestParam.class);
            if (requestParam != null) {
                String parameterName = resolveNamedParameter(
                        requestParam.name(),
                        requestParam.value(),
                        parameter,
                        context(controllerClass, method, "@RequestParam")
                );
                boolean required = requestParam.required()
                        && ValueConstants.DEFAULT_NONE.equals(requestParam.defaultValue());
                fields.add(new SchemaField(
                        "query." + parameterName,
                        toPrimitiveInputType(parameter.getParameterizedType(), context(controllerClass, method, "request param")),
                        required,
                        "",
                        "query"
                ));
                continue;
            }

            RequestHeader requestHeader = parameter.getAnnotation(RequestHeader.class);
            if (requestHeader != null) {
                String parameterName = resolveNamedParameter(
                        requestHeader.name(),
                        requestHeader.value(),
                        parameter,
                        context(controllerClass, method, "@RequestHeader")
                );
                boolean required = requestHeader.required()
                        && ValueConstants.DEFAULT_NONE.equals(requestHeader.defaultValue());
                fields.add(new SchemaField(
                        normalizeHeaderFieldName(parameterName),
                        toPrimitiveInputType(parameter.getParameterizedType(), context(controllerClass, method, "request header")),
                        required,
                        "",
                        "header",
                        "",
                        "",
                        parameterName
                ));
                continue;
            }

            RequestBody requestBody = parameter.getAnnotation(RequestBody.class);
            if (requestBody != null) {
                requestBodyCount++;
                if (requestBodyCount > 1) {
                    throw unsupported(controllerClass, method,
                            "Multiple @RequestBody parameters are unsupported in this iteration.");
                }
                if (isMultipartType(parameter.getType())) {
                    throw unsupported(controllerClass, method,
                            "Multipart/file upload request bodies are unsupported in this iteration.");
                }

                if ("GET".equals(mapping.httpMethod()) || "DELETE".equals(mapping.httpMethod())) {
                    throw unsupported(controllerClass, method,
                            "@RequestBody on " + mapping.httpMethod() + " methods is unsupported in this iteration.");
                }
                if ("PATCH".equals(mapping.httpMethod())) {
                    validatePatchRequestBodyType(parameter.getParameterizedType(), controllerClass, method);
                }

                boolean requestBodyRequired = !"PATCH".equals(mapping.httpMethod()) && requestBody.required();
                fields.addAll(mapRequestBodyFields(parameter.getParameterizedType(), requestBodyRequired, controllerClass, method));
                continue;
            }

            if (parameter.isAnnotationPresent(RequestPart.class)) {
                throw unsupported(controllerClass, method,
                        "@RequestPart is unsupported in this iteration.");
            }
            if (parameter.isAnnotationPresent(CookieValue.class)) {
                throw unsupported(controllerClass, method,
                        "@CookieValue is unsupported in this iteration.");
            }
            if (parameter.isAnnotationPresent(MatrixVariable.class)) {
                throw unsupported(controllerClass, method,
                        "@MatrixVariable is unsupported in this iteration.");
            }
            if (parameter.isAnnotationPresent(ModelAttribute.class)) {
                throw unsupported(controllerClass, method,
                        "@ModelAttribute is unsupported in this iteration.");
            }

            if (isIgnorableFrameworkParameter(parameter.getType())) {
                continue;
            }

            throw unsupported(controllerClass, method,
                    "Unsupported unannotated method parameter type: " + parameter.getType().getName()
                            + ". Add @PathVariable, @RequestParam or @RequestBody.");
        }

        fields.sort(Comparator
                .comparing((SchemaField field) -> sourceSortOrder(field.source()))
                .thenComparing(SchemaField::name));
        return List.copyOf(fields);
    }

    private List<SchemaField> mapRequestBodyFields(
            Type bodyType,
            boolean required,
            Class<?> controllerClass,
            Method method
    ) {
        if (bodyType instanceof TypeVariable<?> || bodyType instanceof WildcardType || bodyType instanceof GenericArrayType) {
            throw unsupported(controllerClass, method,
                    "Unsupported generic request body type: " + bodyType.getTypeName());
        }

        if (bodyType instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (raw instanceof Class<?> rawClass && Optional.class.isAssignableFrom(rawClass)) {
                return mapRequestBodyFields(
                        parameterizedType.getActualTypeArguments()[0],
                        false,
                        controllerClass,
                        method
                );
            }
            if (raw instanceof Class<?> rawClass && Map.class.isAssignableFrom(rawClass)) {
                String mapValueType = toMapValueType(
                        parameterizedType.getActualTypeArguments()[0],
                        parameterizedType.getActualTypeArguments()[1],
                        context(controllerClass, method, "requestBody map value"),
                        controllerClass,
                        method
                );
                return List.of(new SchemaField("body", "map<" + mapValueType + ">", required, "", "requestBody",
                        "", "", "", false, true));
            }
            if (raw instanceof Class<?> rawClass && List.class.isAssignableFrom(rawClass)) {
                String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0],
                        context(controllerClass, method, "requestBody list item"));
                return List.of(new SchemaField("body", "array<" + itemType + ">", required, "", "requestBody",
                        itemType, "", "", false, true));
            }
            throw unsupported(controllerClass, method,
                    "Unsupported generic request body type: " + bodyType.getTypeName());
        }

        if (bodyType instanceof Class<?> bodyClass) {
            if (isMultipartType(bodyClass)) {
                throw unsupported(controllerClass, method,
                        "Multipart/file upload request bodies are unsupported in this iteration.");
            }

            String primitiveSchema = tryPrimitiveSchemaType(bodyClass);
            if (primitiveSchema != null) {
                return List.of(new SchemaField("body", primitiveSchema, required, "", "requestBody",
                        "", "", "", false, true));
            }

            if (bodyClass.isArray()) {
                String itemType = toArrayItemType(bodyClass.getComponentType(), context(controllerClass, method, "requestBody array item"));
                return List.of(new SchemaField("body", "array<" + itemType + ">", required, "", "requestBody",
                        itemType, "", "", false, true));
            }

            if (Map.class.isAssignableFrom(bodyClass)) {
                return List.of(new SchemaField("body", "map<object>", required, "", "requestBody",
                        "", "", "", false, true));
            }

            if (List.class.isAssignableFrom(bodyClass)) {
                return List.of(new SchemaField("body", "array<object>", required, "", "requestBody",
                        "object", "", "", false, true));
            }

            if (bodyClass.getName().startsWith("java.")) {
                return List.of(new SchemaField("body", "object", required, "", "requestBody",
                        "", "", "", false, true));
            }

            List<SchemaField> flattened = new ArrayList<>();
            flattenBodyObjectType(bodyClass, "", required, flattened, new LinkedHashSet<>(), controllerClass, method);
            if (flattened.isEmpty()) {
                throw unsupported(controllerClass, method,
                        "Request body type has no discoverable fields: " + bodyClass.getName());
            }
            return List.copyOf(flattened);
        }

        throw unsupported(controllerClass, method,
                "Unsupported request body type shape: " + bodyType.getTypeName());
    }

    private void validatePatchRequestBodyType(
            Type bodyType,
            Class<?> controllerClass,
            Method method
    ) {
        Type effectiveType = bodyType;
        if (effectiveType instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (raw instanceof Class<?> rawClass && Optional.class.isAssignableFrom(rawClass)) {
                effectiveType = parameterizedType.getActualTypeArguments()[0];
            }
        }

        if (effectiveType instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (raw instanceof Class<?> rawClass
                    && (List.class.isAssignableFrom(rawClass) || Map.class.isAssignableFrom(rawClass))) {
                throw unsupported(controllerClass, method,
                        "PATCH request body must be an object DTO for partial-update mapping in this iteration."
                                + " Non-object PATCH payloads (for example JSON Patch arrays/maps) are unsupported.");
            }
            throw unsupported(controllerClass, method,
                    "Unsupported generic request body type for PATCH partial-update mapping: " + effectiveType.getTypeName());
        }

        if (!(effectiveType instanceof Class<?> bodyClass)) {
            throw unsupported(controllerClass, method,
                    "Unsupported request body type for PATCH partial-update mapping: " + effectiveType.getTypeName());
        }

        if (isMultipartType(bodyClass)) {
            throw unsupported(controllerClass, method,
                    "Multipart/file upload request bodies are unsupported in this iteration.");
        }
        if (bodyClass.isArray() || Map.class.isAssignableFrom(bodyClass) || List.class.isAssignableFrom(bodyClass)) {
            throw unsupported(controllerClass, method,
                    "PATCH request body must be an object DTO for partial-update mapping in this iteration."
                            + " Non-object PATCH payloads (for example JSON Patch arrays/maps) are unsupported.");
        }
        if (tryPrimitiveSchemaType(bodyClass) != null) {
            throw unsupported(controllerClass, method,
                    "PATCH request body must be an object DTO for partial-update mapping in this iteration."
                            + " Primitive PATCH payloads are unsupported.");
        }
        if (bodyClass.getName().startsWith("java.")) {
            throw unsupported(controllerClass, method,
                    "PATCH request body must be an object DTO for partial-update mapping in this iteration."
                            + " Generic java.* object payloads are unsupported.");
        }
    }

    private void flattenBodyObjectType(
            Class<?> bodyClass,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> controllerClass,
            Method method
    ) {
        if (!visited.add(bodyClass)) {
            throw unsupported(controllerClass, method,
                    "Cyclic request body type detected: " + bodyClass.getName());
        }

        List<Field> declaredFields = Arrays.stream(bodyClass.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .filter(field -> !field.isSynthetic())
                .sorted(Comparator.comparing(Field::getName))
                .toList();

        for (Field field : declaredFields) {
            String fieldName = prefix.isBlank() ? field.getName() : prefix + "." + field.getName();
            Type fieldType = field.getGenericType();

            if (fieldType instanceof TypeVariable<?> || fieldType instanceof WildcardType || fieldType instanceof GenericArrayType) {
                throw unsupported(controllerClass, method,
                        "Unsupported generic request body field type at '" + fieldName + "': " + fieldType.getTypeName());
            }
            flattenBodyObjectTypeFromType(
                    fieldType,
                    fieldName,
                    required,
                    output,
                    visited,
                    controllerClass,
                    method
            );
        }

        visited.remove(bodyClass);
    }

    private void flattenBodyObjectTypeFromType(
            Type fieldType,
            String fieldName,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> controllerClass,
            Method method
    ) {
        if (fieldType instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw unsupported(controllerClass, method,
                        "Unsupported generic request body field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            if (Optional.class.isAssignableFrom(rawClass)) {
                flattenBodyObjectTypeFromType(
                        parameterizedType.getActualTypeArguments()[0],
                        fieldName,
                        false,
                        output,
                        visited,
                        controllerClass,
                        method
                );
                return;
            }
            if (List.class.isAssignableFrom(rawClass)) {
                String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0],
                        context(controllerClass, method, "requestBody list field '" + fieldName + "'"));
                output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "requestBody",
                        itemType, ""));
                return;
            }
            if (Map.class.isAssignableFrom(rawClass)) {
                String mapValueType = toMapValueType(
                        parameterizedType.getActualTypeArguments()[0],
                        parameterizedType.getActualTypeArguments()[1],
                        context(controllerClass, method, "requestBody map field '" + fieldName + "'"),
                        controllerClass,
                        method
                );
                output.add(new SchemaField(fieldName, "map<" + mapValueType + ">", required, "", "requestBody"));
                return;
            }
            throw unsupported(controllerClass, method,
                    "Unsupported generic request body field type at '" + fieldName + "': " + fieldType.getTypeName());
        }

        if (fieldType instanceof Class<?> fieldClass) {
            if (isMultipartType(fieldClass)) {
                throw unsupported(controllerClass, method,
                        "Multipart/file request body field is unsupported at '" + fieldName + "'.");
            }

            String primitiveSchema = tryPrimitiveSchemaType(fieldClass);
            if (primitiveSchema != null) {
                output.add(new SchemaField(fieldName, primitiveSchema, required, "", "requestBody"));
                return;
            }

            if (fieldClass.isArray()) {
                String itemType = toArrayItemType(fieldClass.getComponentType(),
                        context(controllerClass, method, "requestBody array field '" + fieldName + "'"));
                output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "requestBody",
                        itemType, ""));
                return;
            }

            if (Map.class.isAssignableFrom(fieldClass)) {
                output.add(new SchemaField(fieldName, "map<object>", required, "", "requestBody"));
                return;
            }

            if (List.class.isAssignableFrom(fieldClass)) {
                output.add(new SchemaField(fieldName, "array<object>", required, "", "requestBody", "object", ""));
                return;
            }

            if (fieldClass.getName().startsWith("java.")) {
                output.add(new SchemaField(fieldName, "object", required, "", "requestBody"));
                return;
            }

            flattenBodyObjectType(fieldClass, fieldName, required, output, visited, controllerClass, method);
            return;
        }

        throw unsupported(controllerClass, method,
                "Unsupported request body field type at '" + fieldName + "': " + fieldType.getTypeName());
    }

    private OutputSchema mapOutputSchema(Method method, Class<?> controllerClass) {
        Type returnType = method.getGenericReturnType();

        Type payloadType = returnType;
        if (returnType instanceof ParameterizedType parameterizedType
                && parameterizedType.getRawType() instanceof Class<?> rawType
                && (ResponseEntity.class.isAssignableFrom(rawType) || HttpEntity.class.isAssignableFrom(rawType))) {
            payloadType = parameterizedType.getActualTypeArguments()[0];
        } else if (method.getReturnType().equals(ResponseEntity.class) || method.getReturnType().equals(HttpEntity.class)) {
            payloadType = Object.class;
        }

        String schemaType = toOutputSchemaType(payloadType, context(controllerClass, method, "return type"));
        List<SchemaField> outputFields = mapOutputFields(payloadType, controllerClass, method);
        if ("none".equals(schemaType)) {
            return new OutputSchema("", "none", "Derived from " + method.getGenericReturnType().getTypeName(), outputFields);
        }

        return new OutputSchema(
                "application/json",
                schemaType,
                "Derived from " + method.getGenericReturnType().getTypeName(),
                outputFields
        );
    }

    private List<SchemaField> mapOutputFields(Type payloadType, Class<?> controllerClass, Method method) {
        String schemaType = toOutputSchemaType(payloadType, context(controllerClass, method, "return type"));
        if ("none".equals(schemaType)) {
            return List.of();
        }
        if ("string".equals(schemaType)
                || "integer".equals(schemaType)
                || "number".equals(schemaType)
                || "boolean".equals(schemaType)) {
            return List.of();
        }

        List<SchemaField> fields = new ArrayList<>();
        collectOutputFields(payloadType, "", false, fields, new LinkedHashSet<>(), controllerClass, method);
        fields.sort(Comparator.comparing(SchemaField::name));
        return List.copyOf(fields);
    }

    private void collectOutputFields(
            Type type,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> controllerClass,
            Method method
    ) {
        if (type instanceof TypeVariable<?> || type instanceof WildcardType || type instanceof GenericArrayType) {
            throw unsupported(controllerClass, method,
                    "Unsupported generic response type at '" + (prefix.isBlank() ? "$" : prefix)
                            + "': " + type.getTypeName());
        }

        if (type instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw unsupported(controllerClass, method,
                        "Unsupported parameterized response type at '" + (prefix.isBlank() ? "$" : prefix)
                                + "': " + type.getTypeName());
            }

            if (ResponseEntity.class.isAssignableFrom(rawClass) || HttpEntity.class.isAssignableFrom(rawClass)) {
                collectOutputFields(
                        parameterizedType.getActualTypeArguments()[0],
                        prefix,
                        required,
                        output,
                        visited,
                        controllerClass,
                        method
                );
                return;
            }
            if (Optional.class.isAssignableFrom(rawClass)) {
                collectOutputFields(
                        parameterizedType.getActualTypeArguments()[0],
                        prefix,
                        false,
                        output,
                        visited,
                        controllerClass,
                        method
                );
                return;
            }

            if (List.class.isAssignableFrom(rawClass)) {
                Type itemType = parameterizedType.getActualTypeArguments()[0];
                String itemSchemaType = toOutputSchemaType(itemType, context(controllerClass, method, "return list item"));
                if (!prefix.isBlank()) {
                    output.add(new SchemaField(prefix, "array<" + itemSchemaType + ">", required, "", "responseBody",
                            itemSchemaType, ""));
                }
                if ("object".equals(itemSchemaType)) {
                    String itemPrefix = prefix.isBlank() ? "item" : prefix + ".item";
                    collectOutputFields(itemType, itemPrefix, required, output, visited, controllerClass, method);
                }
                return;
            }

            if (Map.class.isAssignableFrom(rawClass)) {
                if (!prefix.isBlank()) {
                    String mapSchemaType = toOutputSchemaType(type, context(controllerClass, method, "return map"));
                    output.add(new SchemaField(prefix, mapSchemaType, required, "", "responseBody"));
                }
                return;
            }

            throw unsupported(controllerClass, method,
                    "Unsupported parameterized response type at '" + (prefix.isBlank() ? "$" : prefix)
                            + "': " + type.getTypeName());
        }

        if (!(type instanceof Class<?> clazz)) {
            throw unsupported(controllerClass, method,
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
            String itemType = toArrayItemType(clazz.getComponentType(), context(controllerClass, method, "return array item"));
            if (!prefix.isBlank()) {
                output.add(new SchemaField(prefix, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
            }
            if ("object".equals(itemType)) {
                String itemPrefix = prefix.isBlank() ? "item" : prefix + ".item";
                collectOutputFields(clazz.getComponentType(), itemPrefix, required, output, visited, controllerClass, method);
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

        flattenOutputObjectType(clazz, prefix, required, output, visited, controllerClass, method);
    }

    private void flattenOutputObjectType(
            Class<?> objectClass,
            String prefix,
            boolean required,
            List<SchemaField> output,
            Set<Class<?>> visited,
            Class<?> controllerClass,
            Method method
    ) {
        if (!visited.add(objectClass)) {
            throw unsupported(controllerClass, method,
                    "Cyclic response type detected: " + objectClass.getName());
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
                throw unsupported(controllerClass, method,
                        "Unsupported generic response field type at '" + fieldName + "': " + fieldType.getTypeName());
            }

            if (fieldType instanceof ParameterizedType parameterizedType) {
                Type raw = parameterizedType.getRawType();
                if (!(raw instanceof Class<?> rawClass)) {
                    throw unsupported(controllerClass, method,
                            "Unsupported parameterized response field type at '" + fieldName + "': "
                                    + fieldType.getTypeName());
                }

                if (List.class.isAssignableFrom(rawClass)) {
                    String itemType = toArrayItemType(
                            parameterizedType.getActualTypeArguments()[0],
                            context(controllerClass, method, "response field '" + fieldName + "' list item")
                    );
                    output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
                    if ("object".equals(itemType)) {
                        collectOutputFields(
                                parameterizedType.getActualTypeArguments()[0],
                                fieldName + ".item",
                                required,
                                output,
                                visited,
                                controllerClass,
                                method
                        );
                    }
                    continue;
                }
                if (Map.class.isAssignableFrom(rawClass)) {
                    String mapValueType = toMapValueType(
                            parameterizedType.getActualTypeArguments()[0],
                            parameterizedType.getActualTypeArguments()[1],
                            context(controllerClass, method, "response field '" + fieldName + "' map value"),
                            controllerClass,
                            method
                    );
                    output.add(new SchemaField(fieldName, "map<" + mapValueType + ">", required, "", "responseBody"));
                    continue;
                }
                if (java.util.Optional.class.isAssignableFrom(rawClass)) {
                    collectOutputFields(
                            parameterizedType.getActualTypeArguments()[0],
                            fieldName,
                            false,
                            output,
                            visited,
                            controllerClass,
                            method
                    );
                    continue;
                }
                throw unsupported(controllerClass, method,
                        "Unsupported parameterized response field type at '" + fieldName + "': "
                                + fieldType.getTypeName());
            }

            if (!(fieldType instanceof Class<?> fieldClass)) {
                throw unsupported(controllerClass, method,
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
                        context(controllerClass, method, "response field '" + fieldName + "' array item")
                );
                output.add(new SchemaField(fieldName, "array<" + itemType + ">", required, "", "responseBody", itemType, ""));
                if ("object".equals(itemType)) {
                    collectOutputFields(
                            fieldClass.getComponentType(),
                            fieldName + ".item",
                            required,
                            output,
                            visited,
                            controllerClass,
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

            flattenOutputObjectType(fieldClass, fieldName, required, output, visited, controllerClass, method);
        }

        visited.remove(objectClass);
    }

    private String toPrimitiveInputType(Type type, String context) {
        String schemaType = toOutputSchemaType(type, context);
        if ("object".equals(schemaType) || "array<object>".equals(schemaType) || schemaType.startsWith("map<")) {
            throw new GeneratorValidationException("Unsupported input parameter type for " + context
                    + ": " + type.getTypeName() + ". Supported parameter types are primitives and primitive arrays/lists.");
        }
        if ("none".equals(schemaType)) {
            throw new GeneratorValidationException("Unsupported void input parameter type for " + context + ".");
        }
        return schemaType;
    }

    private String toOutputSchemaType(Type type, String context) {
        if (type instanceof TypeVariable<?> || type instanceof WildcardType || type instanceof GenericArrayType) {
            throw new GeneratorValidationException("Unsupported generic type for " + context + ": " + type.getTypeName());
        }

        if (type instanceof ParameterizedType parameterizedType) {
            Type raw = parameterizedType.getRawType();
            if (!(raw instanceof Class<?> rawClass)) {
                throw new GeneratorValidationException("Unsupported parameterized type for " + context + ": " + type.getTypeName());
            }

            if (ResponseEntity.class.isAssignableFrom(rawClass) || HttpEntity.class.isAssignableFrom(rawClass)) {
                return toOutputSchemaType(parameterizedType.getActualTypeArguments()[0], context + " response payload");
            }
            if (Optional.class.isAssignableFrom(rawClass)) {
                return toOutputSchemaType(parameterizedType.getActualTypeArguments()[0], context + " optional value");
            }

            if (List.class.isAssignableFrom(rawClass)) {
                String itemType = toArrayItemType(parameterizedType.getActualTypeArguments()[0], context + " list item");
                return "array<" + itemType + ">";
            }

            if (Map.class.isAssignableFrom(rawClass)) {
                String mapValueType = toMapValueType(
                        parameterizedType.getActualTypeArguments()[0],
                        parameterizedType.getActualTypeArguments()[1],
                        context + " map value",
                        null,
                        null
                );
                return "map<" + mapValueType + ">";
            }

            throw new GeneratorValidationException("Unsupported generic type for " + context + ": " + type.getTypeName());
        }

        if (type instanceof Class<?> clazz) {
            if (Void.TYPE.equals(clazz) || Void.class.equals(clazz)) {
                return "none";
            }

            String primitive = tryPrimitiveSchemaType(clazz);
            if (primitive != null) {
                return primitive;
            }

            if (clazz.isArray()) {
                String itemType = toArrayItemType(clazz.getComponentType(), context + " array item");
                return "array<" + itemType + ">";
            }

            if (Map.class.isAssignableFrom(clazz)) {
                return "map<object>";
            }

            if (List.class.isAssignableFrom(clazz)) {
                return "array<object>";
            }

            if (isMultipartType(clazz)) {
                throw new GeneratorValidationException("Unsupported multipart/file type for " + context + ": " + clazz.getName());
            }

            return "object";
        }

        throw new GeneratorValidationException("Unsupported type for " + context + ": " + type.getTypeName());
    }

    private String toArrayItemType(Type type, String context) {
        String resolved = toOutputSchemaType(type, context);
        return switch (resolved) {
            case "string", "integer", "number", "boolean" -> resolved;
            default -> "object";
        };
    }

    private String toMapValueType(
            Type mapKeyType,
            Type mapValueType,
            String context,
            Class<?> controllerClass,
            Method method
    ) {
        validateStringMapKeyType(mapKeyType, context, controllerClass, method);
        String resolvedValueType = toOutputSchemaType(mapValueType, context + " value");
        if ("none".equals(resolvedValueType)) {
            throw schemaTypeError("Unsupported void map value type for " + context + ".", controllerClass, method);
        }
        return resolvedValueType;
    }

    private void validateStringMapKeyType(
            Type mapKeyType,
            String context,
            Class<?> controllerClass,
            Method method
    ) {
        if (mapKeyType instanceof Class<?> keyClass
                && (String.class.equals(keyClass) || CharSequence.class.isAssignableFrom(keyClass))) {
            return;
        }
        throw schemaTypeError("Unsupported map key type for " + context + ": " + mapKeyType.getTypeName()
                + ". Supported map keys: String.", controllerClass, method);
    }

    private GeneratorValidationException schemaTypeError(
            String message,
            Class<?> controllerClass,
            Method method
    ) {
        if (controllerClass != null && method != null) {
            return unsupported(controllerClass, method, message);
        }
        return new GeneratorValidationException(message);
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

    private Mapping resolveMethodMapping(Class<?> controllerClass, Method method) {
        int mappingCount = 0;
        if (method.isAnnotationPresent(RequestMapping.class)) {
            mappingCount++;
        }
        if (method.isAnnotationPresent(GetMapping.class)) {
            mappingCount++;
        }
        if (method.isAnnotationPresent(PostMapping.class)) {
            mappingCount++;
        }
        if (method.isAnnotationPresent(PutMapping.class)) {
            mappingCount++;
        }
        if (method.isAnnotationPresent(DeleteMapping.class)) {
            mappingCount++;
        }
        if (method.isAnnotationPresent(PatchMapping.class)) {
            mappingCount++;
        }

        if (mappingCount == 0) {
            return null;
        }
        if (mappingCount > 1) {
            throw unsupported(controllerClass, method,
                    "Ambiguous mapping: multiple mapping annotations found on one method.");
        }

        if (method.isAnnotationPresent(GetMapping.class)) {
            GetMapping annotation = method.getAnnotation(GetMapping.class);
            return new Mapping("GET", extractSinglePath(annotation.path(), annotation.value(), context(controllerClass, method, "@GetMapping")));
        }
        if (method.isAnnotationPresent(PostMapping.class)) {
            PostMapping annotation = method.getAnnotation(PostMapping.class);
            return new Mapping("POST", extractSinglePath(annotation.path(), annotation.value(), context(controllerClass, method, "@PostMapping")));
        }
        if (method.isAnnotationPresent(PutMapping.class)) {
            PutMapping annotation = method.getAnnotation(PutMapping.class);
            return new Mapping("PUT", extractSinglePath(annotation.path(), annotation.value(), context(controllerClass, method, "@PutMapping")));
        }
        if (method.isAnnotationPresent(DeleteMapping.class)) {
            DeleteMapping annotation = method.getAnnotation(DeleteMapping.class);
            return new Mapping("DELETE", extractSinglePath(annotation.path(), annotation.value(), context(controllerClass, method, "@DeleteMapping")));
        }
        if (method.isAnnotationPresent(PatchMapping.class)) {
            PatchMapping annotation = method.getAnnotation(PatchMapping.class);
            return new Mapping("PATCH", extractSinglePath(annotation.path(), annotation.value(), context(controllerClass, method, "@PatchMapping")));
        }

        RequestMapping requestMapping = method.getAnnotation(RequestMapping.class);
        RequestMethod[] methods = requestMapping.method();
        if (methods == null || methods.length != 1) {
            throw unsupported(controllerClass, method,
                    "@RequestMapping must define exactly one HTTP method in this iteration.");
        }

        String httpMethod = methods[0].name();
        if (!SUPPORTED_HTTP_METHODS.contains(httpMethod)) {
            throw unsupported(controllerClass, method,
                    "Unsupported HTTP method in @RequestMapping: " + httpMethod
                            + ". Supported: " + String.join(", ", SUPPORTED_HTTP_METHODS));
        }

        return new Mapping(
                httpMethod,
                extractSinglePath(requestMapping.path(), requestMapping.value(), context(controllerClass, method, "@RequestMapping"))
        );
    }

    private String resolveClassPathPrefix(Class<?> controllerClass) {
        RequestMapping requestMapping = controllerClass.getAnnotation(RequestMapping.class);
        if (requestMapping == null) {
            return "";
        }

        if (requestMapping.method() != null && requestMapping.method().length > 0) {
            throw new GeneratorValidationException("Class-level @RequestMapping with method restrictions is unsupported for "
                    + controllerClass.getName() + ".");
        }

        return extractSinglePath(requestMapping.path(), requestMapping.value(),
                "class-level @RequestMapping on " + controllerClass.getName());
    }

    private String resolveNamedParameter(String primaryName, String fallbackName, Parameter parameter, String context) {
        if (StringUtils.hasText(primaryName)) {
            return primaryName.trim();
        }
        if (StringUtils.hasText(fallbackName)) {
            return fallbackName.trim();
        }

        String reflectedName = parameter.getName();
        if (reflectedName == null || reflectedName.isBlank() || reflectedName.matches("arg\\d+")) {
            throw new GeneratorValidationException("Missing explicit parameter name for " + context
                    + ". Add name/value in annotation to avoid reflection-name ambiguity.");
        }
        return reflectedName;
    }

    private String extractSinglePath(String[] pathValues, String[] valueValues, String context) {
        List<String> candidates = new ArrayList<>();

        if (pathValues != null) {
            for (String value : pathValues) {
                if (value != null && !value.isBlank()) {
                    candidates.add(value.trim());
                }
            }
        }

        if (valueValues != null) {
            for (String value : valueValues) {
                if (value != null && !value.isBlank()) {
                    candidates.add(value.trim());
                }
            }
        }

        List<String> deduplicated = candidates.stream().distinct().toList();
        if (deduplicated.size() > 1) {
            throw new GeneratorValidationException("Ambiguous mapping paths for " + context
                    + ": " + String.join(", ", deduplicated)
                    + ". Exactly one path/value is supported in this iteration.");
        }

        if (deduplicated.isEmpty()) {
            return "";
        }

        return deduplicated.get(0);
    }

    private String combinePaths(String classPath, String methodPath) {
        String normalizedClass = normalizePath(classPath);
        String normalizedMethod = normalizePath(methodPath);

        if ("/".equals(normalizedClass)) {
            normalizedClass = "";
        }
        if ("/".equals(normalizedMethod)) {
            normalizedMethod = "";
        }

        if (normalizedClass.isBlank() && normalizedMethod.isBlank()) {
            return "/";
        }
        if (normalizedClass.isBlank()) {
            return normalizedMethod;
        }
        if (normalizedMethod.isBlank()) {
            return normalizedClass;
        }
        return normalizedClass + normalizedMethod;
    }

    private String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }

        String normalized = path.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        normalized = normalized.replaceAll("/{2,}", "/");

        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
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

    private String normalizeHeaderFieldName(String headerName) {
        String normalized = headerName
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .replaceAll("[^A-Za-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "")
                .toLowerCase(Locale.ROOT);

        if (normalized.isBlank()) {
            throw new GeneratorValidationException("Header parameter name '" + headerName
                    + "' cannot be mapped to canonical input field name.");
        }
        return "header." + normalized;
    }

    private Set<String> resolveOverloadedMappedMethodNames(List<Method> mappedMethods) {
        Map<String, Integer> nameCounts = new LinkedHashMap<>();
        for (Method method : mappedMethods) {
            if (!hasMappingAnnotation(method)) {
                continue;
            }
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

    private String deriveOperationId(Class<?> controllerClass, Method method, boolean includeSignatureSuffix) {
        String base = controllerClass.getSimpleName() + "." + method.getName();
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

    private boolean isMultipartType(Class<?> type) {
        return MultipartFile.class.isAssignableFrom(type)
                || "org.springframework.web.multipart.MultipartFile".equals(type.getName());
    }

    private boolean isIgnorableFrameworkParameter(Class<?> type) {
        String className = type.getName();
        return className.startsWith("jakarta.servlet.")
                || className.startsWith("javax.servlet.")
                || className.equals("org.springframework.validation.BindingResult")
                || className.equals("org.springframework.web.context.request.WebRequest")
                || className.equals("java.security.Principal")
                || className.equals("java.util.Locale");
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

    private GeneratorValidationException unsupported(Class<?> controllerClass, Method method, String message) {
        return new GeneratorValidationException("Unsupported controller pattern in "
                + controllerClass.getName() + "#" + method.getName() + ": " + message);
    }

    private String context(Class<?> controllerClass, Method method, String detail) {
        return controllerClass.getName() + "#" + method.getName() + " (" + detail + ")";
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

    private record Mapping(String httpMethod, String path) {
    }

    private boolean hasMappingAnnotation(Method method) {
        return method.isAnnotationPresent(RequestMapping.class)
                || method.isAnnotationPresent(GetMapping.class)
                || method.isAnnotationPresent(PostMapping.class)
                || method.isAnnotationPresent(PutMapping.class)
                || method.isAnnotationPresent(DeleteMapping.class)
                || method.isAnnotationPresent(PatchMapping.class);
    }

    private List<ToolDefinition> failIfUnsupportedOrEmpty(ControllerScanReport report) {
        long unsupportedCount = report.operations().stream().filter(operation -> !operation.supported()).count();
        if (unsupportedCount > 0) {
            String firstUnsupported = report.operations().stream()
                    .filter(operation -> !operation.supported())
                    .findFirst()
                    .map(operation -> operation.controllerClass() + "#" + operation.methodSignature() + ": " + operation.detail())
                    .orElse("Unknown unsupported controller pattern.");
            throw new GeneratorValidationException("Controller scanning found " + unsupportedCount
                    + " unsupported operation(s). First issue: " + firstUnsupported);
        }
        if (report.supportedTools().isEmpty()) {
            throw new GeneratorValidationException("No eligible public request-mapped methods found in @RestController classes.");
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

    private ControllerMethodAnalysis supportedOperation(OperationCandidate candidate) {
        return new ControllerMethodAnalysis(
                candidate.controllerClass().getName(),
                candidate.method().toGenericString(),
                candidate.operationId(),
                candidate.toolName(),
                candidate.httpMethod(),
                candidate.path(),
                true,
                "SUPPORTED",
                List.copyOf(candidate.inputFields()),
                candidate.outputSchema()
        );
    }

    private ControllerMethodAnalysis unsupportedOperation(
            Class<?> controllerClass,
            Method method,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            String detail
    ) {
        return new ControllerMethodAnalysis(
                controllerClass.getName(),
                method.toGenericString(),
                operationId,
                toolName,
                httpMethod,
                path,
                false,
                detail,
                List.of(),
                null
        );
    }

    private record OperationCandidate(
            Class<?> controllerClass,
            Method method,
            String routeKey,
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
                Class<?> controllerClass,
                Method method,
                String routeKey,
                String operationId,
                String toolName,
                String httpMethod,
                String path,
                List<SchemaField> inputFields,
                OutputSchema outputSchema,
                ToolDefinition tool
        ) {
            this(controllerClass, method, routeKey, operationId, toolName, httpMethod, path, inputFields, outputSchema, tool,
                    new ArrayList<>());
        }
    }

    /**
     * One analyzed controller method, including support status and diagnostics.
     *
     * <p>This structure is used by analysis goals and by canonical readers that choose
     * to fail or continue on unsupported patterns.</p>
     */
    public record ControllerMethodAnalysis(
            String controllerClass,
            String methodSignature,
            String operationId,
            String toolName,
            String httpMethod,
            String path,
            boolean supported,
            String detail,
            List<SchemaField> inputFields,
            OutputSchema outputSchema
    ) {
    }

    /**
     * Deterministic controller scan result containing diagnostics and supported tools.
     */
    public record ControllerScanReport(
            List<ControllerMethodAnalysis> operations,
            List<ToolDefinition> supportedTools
    ) {
    }
}
