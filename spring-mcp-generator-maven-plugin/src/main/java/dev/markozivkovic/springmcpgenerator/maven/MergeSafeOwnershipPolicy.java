package dev.markozivkovic.springmcpgenerator.maven;

/**
 * Explicit ownership model for generated project files.
 *
 * <p>Protected files are likely to receive user customizations and should
 * not be overwritten blindly in merge-safe mode.</p>
 */
final class MergeSafeOwnershipPolicy {

    GenerationFileOwnership classify(String relativePath) {
        if ("README.md".equals(relativePath)) {
            return GenerationFileOwnership.PROTECTED;
        }
        if ("src/main/resources/application.yml".equals(relativePath)) {
            return GenerationFileOwnership.PROTECTED;
        }
        if (relativePath.endsWith("/tools/ToolHandler.java")) {
            return GenerationFileOwnership.MANAGED;
        }
        if (relativePath.contains("/tools/") && relativePath.endsWith("ToolHandler.java")) {
            return GenerationFileOwnership.PROTECTED;
        }
        return GenerationFileOwnership.MANAGED;
    }
}
