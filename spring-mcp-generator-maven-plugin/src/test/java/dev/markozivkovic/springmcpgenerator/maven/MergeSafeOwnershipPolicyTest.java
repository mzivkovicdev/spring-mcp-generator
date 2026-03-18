package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MergeSafeOwnershipPolicyTest {

    private final MergeSafeOwnershipPolicy policy = new MergeSafeOwnershipPolicy();

    @Test
    void classifiesExplicitProtectedPaths() {
        assertEquals(GenerationFileOwnership.PROTECTED, policy.classify("README.md"));
        assertEquals(GenerationFileOwnership.PROTECTED, policy.classify("src/main/resources/application.yml"));
        assertEquals(GenerationFileOwnership.PROTECTED,
                policy.classify("src/main/java/dev/demo/tools/CreateOrderToolHandler.java"));
    }

    @Test
    void keepsSharedToolInterfaceManaged() {
        assertEquals(GenerationFileOwnership.MANAGED,
                policy.classify("src/main/java/dev/demo/tools/ToolHandler.java"));
    }

    @Test
    void defaultsRemainingFilesToManaged() {
        assertEquals(GenerationFileOwnership.MANAGED, policy.classify("pom.xml"));
        assertEquals(GenerationFileOwnership.MANAGED,
                policy.classify("src/main/java/dev/demo/config/ToolRegistration.java"));
    }
}
