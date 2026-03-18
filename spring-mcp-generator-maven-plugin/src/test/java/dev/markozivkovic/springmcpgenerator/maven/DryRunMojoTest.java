package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DryRunMojoTest {

    @TempDir
    Path tempDir;

    @Test
    void dryRunLogsEffectiveMetadataFromModernOverrideDsl() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      responses:
                        '201':
                          description: Created
                    delete:
                      operationId: deleteOrder
                      responses:
                        '204':
                          description: Deleted
                """);
        Files.writeString(config, """
                mcp:
                  toolDefaults:
                    tags: [global]
                    authRequired: true
                  toolOverrides:
                    byOperationId:
                      createOrder:
                        exposedName: create_order_alias
                  selection:
                    include:
                      operationIds: [createOrder]
                """);

        DryRunMojo mojo = new DryRunMojo();
        CapturingLog log = new CapturingLog();
        setField(mojo, "inputSpec", openApi.toFile());
        setField(mojo, "generatorConfig", config.toFile());
        setField(mojo, "outputDirectory", tempDir.resolve("generated").toFile());
        setField(mojo, "executionRootDirectory", tempDir.toFile());
        setField(mojo, "projectBaseDirectory", tempDir.toFile());
        setField(mojo, "projectBuildDirectory", tempDir.resolve("target").toFile());
        setField(mojo, "generatedGroupId", "dev.markozivkovic");
        setField(mojo, "generatedArtifactId", "generated-mcp-server");
        setField(mojo, "generatedVersion", "0.1.0-SNAPSHOT");
        setField(mojo, "generatedBasePackage", "dev.markozivkovic.generated");
        setField(mojo, "generatedProjectName", "Generated MCP Server");
        setField(mojo, "generatedDescription", "Generated Spring Boot MCP server");
        mojo.setLog(log);

        mojo.execute();

        assertTrue(log.infoLines.stream().anyMatch(line ->
                line.contains("create_order_alias")
                        && line.contains("operationId=createOrder")
                        && line.contains("authRequired=true")
                        && line.contains("tags=[global]")));
        assertTrue(log.infoLines.stream().noneMatch(line -> line.contains("operationId=deleteOrder")));
    }

    private static final class CapturingLog implements Log {
        private final List<String> infoLines = new ArrayList<>();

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
        }

        @Override
        public void warn(CharSequence content, Throwable error) {
        }

        @Override
        public void warn(Throwable error) {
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
}
