package dev.markozivkovic.springmcpgenerator.maven;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Resolves module-aware file locations for Maven multi-module usage.
 */
final class ReactorModulePathResolver {

    private final Path executionRootDirectory;
    private final Path executionModuleDirectory;
    private final List<Path> declaredModuleDirectories;

    ReactorModulePathResolver(File executionRootDirectory, File executionModuleDirectory) {
        this(
                executionRootDirectory == null ? null : executionRootDirectory.toPath(),
                executionModuleDirectory == null ? null : executionModuleDirectory.toPath()
        );
    }

    ReactorModulePathResolver(Path executionRootDirectory, Path executionModuleDirectory) {
        this.executionModuleDirectory = normalizeExistingDirectory(
                Objects.requireNonNull(executionModuleDirectory, "executionModuleDirectory must not be null"),
                "execution module directory"
        );
        this.executionRootDirectory = normalizeExistingDirectory(
                executionRootDirectory == null ? this.executionModuleDirectory : executionRootDirectory,
                "execution root directory"
        );
        this.declaredModuleDirectories = loadDeclaredModules(this.executionRootDirectory);
    }

    Path executionRootDirectory() {
        return executionRootDirectory;
    }

    Path executionModuleDirectory() {
        return executionModuleDirectory;
    }

    List<Path> declaredModuleDirectories() {
        return declaredModuleDirectories;
    }

    Path resolveModuleDirectory(String configuredModule, String parameterName) {
        String module = configuredModule == null ? "" : configuredModule.trim();
        if (module.isBlank()) {
            return executionModuleDirectory;
        }

        Path asPath = Path.of(module);
        if (asPath.isAbsolute()) {
            return validateModuleDirectory(asPath.normalize(), parameterName, !declaredModuleDirectories.isEmpty());
        }

        if (declaredModuleDirectories.isEmpty()) {
            Path candidate = executionRootDirectory.resolve(asPath).normalize();
            return validateModuleDirectory(candidate, parameterName, false);
        }

        return resolveRelativeModuleWithReactor(module, parameterName);
    }

    Path resolvePathInModule(File configuredPath, Path moduleDirectory) {
        Objects.requireNonNull(moduleDirectory, "moduleDirectory must not be null");
        if (configuredPath == null) {
            return null;
        }

        Path path = configuredPath.toPath();
        Path resolved = path.isAbsolute() ? path : moduleDirectory.resolve(path);
        return resolved.normalize();
    }

    Path resolveOutputDirectory(
            File configuredOutputDirectory,
            Path outputModuleDirectory,
            boolean outputModuleConfigured,
            Path defaultOutputDirectory
    ) {
        Objects.requireNonNull(outputModuleDirectory, "outputModuleDirectory must not be null");
        Objects.requireNonNull(defaultOutputDirectory, "defaultOutputDirectory must not be null");

        if (configuredOutputDirectory == null) {
            return defaultOutputDirectory.normalize();
        }

        Path raw = configuredOutputDirectory.toPath();
        Path resolved = raw.isAbsolute()
                ? raw.normalize()
                : (outputModuleConfigured
                ? outputModuleDirectory.resolve(raw).normalize()
                : executionModuleDirectory.resolve(raw).normalize());

        if (outputModuleConfigured && !resolved.startsWith(outputModuleDirectory)) {
            throw new IllegalArgumentException("Conflicting module output configuration: outputDirectory '"
                    + resolved + "' is outside outputModule '" + outputModuleDirectory + "'.");
        }
        return resolved;
    }

    String displayPath(Path absolutePath) {
        if (absolutePath == null) {
            return "(not set)";
        }
        Path normalized = absolutePath.toAbsolutePath().normalize();
        if (normalized.startsWith(executionRootDirectory)) {
            Path relative = executionRootDirectory.relativize(normalized);
            return relative.toString().isBlank() ? "." : relative.toString();
        }
        return normalized.toString();
    }

    private Path resolveRelativeModuleWithReactor(String module, String parameterName) {
        String normalizedModule = module.replace('\\', '/');
        Path byExact = findUniqueOrNull(
                declaredModuleDirectories,
                candidate -> executionRootDirectory.relativize(candidate)
                        .toString()
                        .replace('\\', '/')
                        .equals(normalizedModule),
                parameterName,
                module
        );
        if (byExact != null) {
            return byExact;
        }

        Path byLeaf = findUniqueOrNull(
                declaredModuleDirectories,
                candidate -> candidate.getFileName() != null
                        && candidate.getFileName().toString().equals(module),
                parameterName,
                module
        );
        if (byLeaf != null) {
            return byLeaf;
        }

        Path candidate = executionRootDirectory.resolve(module).normalize();
        return validateModuleDirectory(candidate, parameterName, true);
    }

    private Path findUniqueOrNull(
            List<Path> candidates,
            java.util.function.Predicate<Path> predicate,
            String parameterName,
            String requestedValue
    ) {
        List<Path> matches = candidates.stream()
                .filter(predicate)
                .sorted(Comparator.comparing(Path::toString))
                .toList();
        if (matches.isEmpty()) {
            return null;
        }
        if (matches.size() > 1) {
            String joined = matches.stream()
                    .map(this::displayPath)
                    .collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Ambiguous module selector '" + requestedValue + "' for "
                    + parameterName + ". Matching modules: " + joined
                    + ". Use an explicit reactor-relative module path.");
        }
        return matches.get(0);
    }

    private Path validateModuleDirectory(
            Path candidate,
            String parameterName,
            boolean mustBeDeclaredWhenReactorPresent
    ) {
        if (!Files.exists(candidate) || !Files.isDirectory(candidate)) {
            throw new IllegalArgumentException("Selected module for " + parameterName
                    + " does not exist or is not a directory: " + candidate);
        }
        if (mustBeDeclaredWhenReactorPresent
                && !declaredModuleDirectories.isEmpty()
                && !declaredModuleDirectories.contains(candidate)) {
            String declared = declaredModuleDirectories.stream()
                    .map(this::displayPath)
                    .collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Selected module '" + candidate + "' for " + parameterName
                    + " is not declared in reactor modules under " + executionRootDirectory
                    + ". Declared modules: " + declared);
        }
        return candidate;
    }

    private List<Path> loadDeclaredModules(Path rootDirectory) {
        Path pom = rootDirectory.resolve("pom.xml");
        if (!Files.exists(pom) || !Files.isRegularFile(pom)) {
            return List.of();
        }

        try (InputStream in = Files.newInputStream(pom)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setExpandEntityReferences(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);

            Document document = factory.newDocumentBuilder().parse(in);
            NodeList moduleNodes = document.getElementsByTagName("module");
            Set<Path> modules = new LinkedHashSet<>();
            for (int i = 0; i < moduleNodes.getLength(); i++) {
                String text = moduleNodes.item(i).getTextContent();
                if (text == null || text.isBlank()) {
                    continue;
                }
                modules.add(rootDirectory.resolve(text.trim()).normalize());
            }
            return List.copyOf(new ArrayList<>(modules));
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to parse reactor modules from " + pom, e);
        }
    }

    private Path normalizeExistingDirectory(Path path, String label) {
        Path normalized = path.toAbsolutePath().normalize();
        if (!Files.exists(normalized) || !Files.isDirectory(normalized)) {
            throw new IllegalArgumentException("Configured " + label + " does not exist: " + normalized);
        }
        return normalized;
    }
}
