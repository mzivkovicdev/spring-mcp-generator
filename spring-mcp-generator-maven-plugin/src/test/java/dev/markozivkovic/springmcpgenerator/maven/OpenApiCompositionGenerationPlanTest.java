package dev.markozivkovic.springmcpgenerator.maven;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.api.GenerationFile;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;

class OpenApiCompositionGenerationPlanTest {

    @TempDir
    Path tempDir;

    @Test
    void plansGeneratedRuntimeFromOpenApiWithSupportedAllOfFlattening() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: AllOf Generation Plan API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: '#/components/schemas/CreateOrderRequest'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                $ref: '#/components/schemas/CreateOrderResponse'
                components:
                  schemas:
                    BaseOrderRequest:
                      type: object
                      required: [customerId]
                      properties:
                        customerId:
                          type: string
                    CreateOrderRequest:
                      allOf:
                        - $ref: '#/components/schemas/BaseOrderRequest'
                        - type: object
                          required: [metadata]
                          properties:
                            metadata:
                              type: object
                              required: [channel]
                              properties:
                                channel:
                                  type: string
                    BaseOrderResponse:
                      type: object
                      required: [id]
                      properties:
                        id:
                          type: string
                    CreateOrderResponse:
                      allOf:
                        - $ref: '#/components/schemas/BaseOrderResponse'
                        - type: object
                          required: [status]
                          properties:
                            status:
                              type: string
                """);

        GeneratorExecutionRequest request = new GeneratorExecutionRequest(
                openApi,
                null,
                tempDir.resolve("generated"),
                new GeneratorProjectSpec(
                        "dev.markozivkovic",
                        "allof-plan-server",
                        "0.1.0-SNAPSHOT",
                        "dev.markozivkovic.generated.allof",
                        "AllOf Plan Server",
                        "Generated for composition planning tests"
                )
        );

        List<GenerationFile> plannedFiles = new GeneratorExecutionEngine().dryRun(request);

        assertTrue(!plannedFiles.isEmpty());
        String clientContent = plannedFiles.stream()
                .filter(file -> file.relativePath().endsWith("/client/UpstreamApiClient.java"))
                .findFirst()
                .map(GenerationFile::content)
                .orElseThrow();
        assertTrue(clientContent.contains("new BodyField(\"customerId\", true"));
        assertTrue(clientContent.contains("new BodyField(\"metadata.channel\", true"));
        assertTrue(clientContent.contains("private Map<String, Object> createOrder"));
    }
}

