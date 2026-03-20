package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GenerateFromServicesMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesProjectFromSourceServicesAndAppliesToolMetadataOverrides() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list(String status) {
                        return "ok";
                    }
                }
                """);

        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: OrdersService.list
                      authRequired: true
                      exposure:
                        exposed: false
                        level: internal
                      audit:
                        enabled: true
                        maskFields: [status]
                      rateLimit:
                        requestsPerMinute: 15
                      tags: [services, read]
                """);

        Path output = tempDir.resolve("generated");
        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = configuredMojo(sourceRoot, output, config, true, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve("README.md")));
        assertTrue(Files.exists(output.resolve("src/main/resources/application.yml")));
        assertTrue(Files.exists(output.resolve("src/main/resources/governance-manifest.json")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/client/UpstreamApiClient.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/governance/ToolGovernanceException.java")));
        Path handler = output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersServiceListToolHandler.java");
        assertTrue(Files.exists(handler));

        String handlerContent = Files.readString(handler);
        assertTrue(handlerContent.contains("\"internal\""));
        assertTrue(handlerContent.contains("List.of(\"status\")"));
        assertTrue(handlerContent.contains("15"));

        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[EXPOSED] demo.OrdersService#list")
                        && line.contains("tool=orders_service_list (OrdersService.list)")
                        && line.contains("transport=POST /services/orders_service_list")
                        && line.contains("params: status:string(required)")
                        && line.contains("return: string")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /services/orders_service_list -> orders_service_list (OrdersService.list)")));
    }

    @Test
    void generatesProjectForOverloadedServiceMethodsUsingDeterministicOperationIds() throws Exception {
        Path sourceRoot = tempDir.resolve("src-overloaded");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("OverloadedService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OverloadedService {

                    @McpTool
                    public String find(String id) {
                        return id;
                    }

                    @McpTool
                    public String find(long id) {
                        return String.valueOf(id);
                    }
                }
                """);

        Path output = tempDir.resolve("generated-overloaded");
        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = configuredMojo(sourceRoot, output, null, true, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OverloadedServiceFindJavaLangStringToolHandler.java")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OverloadedServiceFindLongToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /services/overloaded_service_find_java_lang_string")
                        && line.contains("OverloadedService.find__java_lang_string")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /services/overloaded_service_find_long")
                        && line.contains("OverloadedService.find__long")));
    }

    @Test
    void failsWhenUnsupportedServicesFoundAndFailOnUnsupportedEnabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("AsyncService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                import java.util.concurrent.CompletionStage;

                @Service
                public class AsyncService {

                    @McpTool
                    public CompletionStage<String> fetch(String id) {
                        return null;
                    }
                }
                """);

        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = configuredMojo(
                sourceRoot,
                tempDir.resolve("generated"),
                null,
                true,
                log
        );

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("unsupported patterns"));
        assertTrue(ex.getMessage().contains("Async/reactive"));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.AsyncService#fetch")
                        && line.contains("candidate=async_service_fetch (AsyncService.fetch)")
                        && line.contains("Async/reactive")));
    }

    @Test
    void generatesUsingSupportedServicesWhenFailOnUnsupportedDisabled() throws Exception {
        Path sourceRoot = tempDir.resolve("src-mixed");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("MixedService.java"), """
                package demo;

                import org.springframework.context.ApplicationContext;
                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class MixedService {

                    @McpTool
                    public String ok(String status) {
                        return "ok";
                    }

                    @McpTool
                    public String bad(ApplicationContext context) {
                        return context.getApplicationName();
                    }
                }
                """);

        Path output = tempDir.resolve("generated-mixed");
        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = configuredMojo(sourceRoot, output, null, false, log);
        mojo.execute();

        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/MixedServiceOkToolHandler.java")));
        assertTrue(log.warnLines.stream().anyMatch(line ->
                line.contains("[UNSUPPORTED] demo.MixedService#bad")
                        && line.contains("Infrastructure parameter type")));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[GENERATED] POST /services/mixed_service_ok -> mixed_service_ok (MixedService.ok)")));
    }

    @Test
    void failsWhenNoMethodsAreExplicitlyExposed() throws Exception {
        Path sourceRoot = tempDir.resolve("src-no-exposed");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);

        Files.writeString(packageDir.resolve("PlainService.java"), """
                package demo;

                import org.springframework.stereotype.Service;

                @Service
                public class PlainService {

                    public String helper(String status) {
                        return status;
                    }
                }
                """);

        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = configuredMojo(
                sourceRoot,
                tempDir.resolve("generated-no-exposed"),
                null,
                false,
                log
        );

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("No exposed service methods found"));
        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("[NOT_EXPOSED] demo.PlainService#helper")
                        && line.contains("not annotated with @McpTool")));
    }

    @Test
    void supportsModuleAwareServiceInputAndOutput() throws Exception {
        Path root = tempDir.resolve("reactor");
        Path sourceModule = root.resolve("service-module");
        Path generatedModule = root.resolve("generated-module");
        Path sourceRoot = sourceModule.resolve("src/main/java");
        Path packageDir = sourceRoot.resolve("demo");
        Files.createDirectories(packageDir);
        Files.createDirectories(generatedModule);
        writeReactorPom(root, "service-module", "generated-module");

        Files.writeString(packageDir.resolve("OrdersService.java"), """
                package demo;

                import org.springframework.stereotype.Service;
                import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

                @Service
                public class OrdersService {

                    @McpTool
                    public String list(String status) {
                        return status;
                    }
                }
                """);

        CapturingLog log = new CapturingLog();
        GenerateFromServicesMojo mojo = new GenerateFromServicesMojo();
        setField(mojo, "serviceScanPath", null);
        setField(mojo, "serviceScanMode", "source");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", "service-module");
        setField(mojo, "outputModule", "generated-module");
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from services");
        setField(mojo, "generatorConfig", (File) null);
        mojo.setLog(log);
        mojo.execute();

        Path output = generatedModule.resolve("target/generated-mcp-server");
        assertTrue(Files.exists(output.resolve("pom.xml")));
        assertTrue(Files.exists(output.resolve(
                "src/main/java/dev/markozivkovic/generated/orders/tools/OrdersServiceListToolHandler.java")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Analyzed module: service-module")));
        assertTrue(log.infoLines.stream().anyMatch(line -> line.contains("Output directory: generated-module/target/generated-mcp-server")));
    }

    @Test
    void failsClearlyForAmbiguousServiceScanFromReactorRootWithoutInputModule() throws Exception {
        Path root = tempDir.resolve("reactor-ambiguous");
        Files.createDirectories(root.resolve("orders-service/src/main/java/demo"));
        Files.createDirectories(root.resolve("billing-service/src/main/java/demo"));
        writeReactorPom(root, "orders-service", "billing-service");

        GenerateFromServicesMojo mojo = new GenerateFromServicesMojo();
        setField(mojo, "serviceScanPath", null);
        setField(mojo, "serviceScanMode", "auto");
        setField(mojo, "failOnUnsupported", true);
        setField(mojo, "outputDirectory", null);
        setField(mojo, "inputModule", null);
        setField(mojo, "outputModule", null);
        setField(mojo, "executionRootDirectory", root.toFile());
        setField(mojo, "projectBaseDirectory", root.toFile());
        setField(mojo, "projectBuildDirectory", root.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from services");
        setField(mojo, "generatorConfig", (File) null);

        MojoFailureException ex = assertThrows(MojoFailureException.class, mojo::execute);
        assertTrue(ex.getMessage().contains("Ambiguous module resolution"));
        assertTrue(ex.getMessage().contains("springMcp.inputModule"));
    }

    private GenerateFromServicesMojo configuredMojo(
            Path sourceRoot,
            Path outputDirectory,
            Path generatorConfigPath,
            boolean failOnUnsupported,
            CapturingLog log
    ) throws Exception {
        GenerateFromServicesMojo mojo = new GenerateFromServicesMojo();

        setField(mojo, "serviceScanPath", sourceRoot.toFile());
        setField(mojo, "serviceScanMode", "source");
        setField(mojo, "failOnUnsupported", failOnUnsupported);

        setField(mojo, "outputDirectory", outputDirectory.toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "order-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated.orders");
        setField(mojo, "generatedProjectName", "Order MCP Server");
        setField(mojo, "generatedDescription", "Generated from services");
        setField(mojo, "generatorConfig", generatorConfigPath == null ? null : generatorConfigPath.toFile());
        if (log != null) {
            mojo.setLog(log);
        }

        return mojo;
    }

    private static final class CapturingLog implements Log {
        private final List<String> infoLines = new ArrayList<>();
        private final List<String> warnLines = new ArrayList<>();

        @Override
        public boolean isDebugEnabled() {
            return false;
        }

        @Override
        public void debug(CharSequence content) {
        }

        @Override
        public void debug(CharSequence content, Throwable error) {
        }

        @Override
        public void debug(Throwable error) {
        }

        @Override
        public boolean isInfoEnabled() {
            return true;
        }

        @Override
        public void info(CharSequence content) {
            infoLines.add(String.valueOf(content));
        }

        @Override
        public void info(CharSequence content, Throwable error) {
            infoLines.add(String.valueOf(content));
        }

        @Override
        public void info(Throwable error) {
            infoLines.add(String.valueOf(error));
        }

        @Override
        public boolean isWarnEnabled() {
            return true;
        }

        @Override
        public void warn(CharSequence content) {
            warnLines.add(String.valueOf(content));
        }

        @Override
        public void warn(CharSequence content, Throwable error) {
            warnLines.add(String.valueOf(content));
        }

        @Override
        public void warn(Throwable error) {
            warnLines.add(String.valueOf(error));
        }

        @Override
        public boolean isErrorEnabled() {
            return true;
        }

        @Override
        public void error(CharSequence content) {
        }

        @Override
        public void error(CharSequence content, Throwable error) {
        }

        @Override
        public void error(Throwable error) {
        }
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new IllegalArgumentException("Field not found: " + fieldName + " on " + target.getClass().getName());
    }

    private void writeReactorPom(Path root, String... modules) throws Exception {
        Files.createDirectories(root);
        StringBuilder moduleXml = new StringBuilder();
        for (String module : modules) {
            moduleXml.append("        <module>").append(module).append("</module>").append(System.lineSeparator());
        }

        Files.writeString(root.resolve("pom.xml"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                    <modelVersion>4.0.0</modelVersion>
                    <groupId>dev.markozivkovic</groupId>
                    <artifactId>reactor</artifactId>
                    <version>1.0.0</version>
                    <packaging>pom</packaging>
                    <modules>
                """ + moduleXml + """
                    </modules>
                </project>
                """);
    }
}
