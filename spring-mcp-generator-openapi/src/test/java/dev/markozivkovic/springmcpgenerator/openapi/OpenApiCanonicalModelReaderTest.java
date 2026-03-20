package dev.markozivkovic.springmcpgenerator.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;
import dev.markozivkovic.springmcpgenerator.core.model.SchemaField;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

class OpenApiCanonicalModelReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void mapsOpenApiToCanonicalToolsWithoutOverridesUsingDeterministicToolNames() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Minimal Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create an order
                      responses:
                        '201':
                          description: Created
                    get:
                      operationId: listOrders
                      summary: List orders
                      responses:
                        '200':
                          description: OK
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        assertEquals("openapi", spec.sourceType());
        assertEquals(2, spec.mcpServerSpec().tools().size());
        assertEquals(List.of("create_order", "list_orders"),
                spec.mcpServerSpec().tools().stream().map(ToolDefinition::toolName).toList());
    }

    @Test
    void resolvesMultiFileRelativeRefsFromLocalFilesystem() throws Exception {
        Path openApi = writeMultiFileUserApi(tempDir.resolve("multifile-api"));

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        assertMultiFileUserApiMapping(spec);
    }

    @Test
    void resolvesMultiFileRelativeRefsWhenRootSpecPathContainsSpaces() throws Exception {
        Path openApi = writeMultiFileUserApi(tempDir
                .resolve("Blog Projects")
                .resolve("Obradjeni projekti")
                .resolve("user api"));

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        assertMultiFileUserApiMapping(spec);
    }

    @Test
    void appliesOverridePrecedenceAndDefaultsEnabledToTrueWhenListed() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create order
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                    delete:
                      operationId: deleteOrder
                      summary: Delete order
                      responses:
                        '204':
                          description: Deleted
                """);

        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      exposedName: create_order_custom
                      description: Custom override description
                      tags: [custom, write]
                      exposure:
                        exposed: false
                        level: internal
                      authRequired: true
                      audit:
                        enabled: true
                        maskFields: [customerId]
                      rateLimit:
                        requestsPerMinute: 50
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, config, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("create_order_custom", tool.toolName());
        assertEquals("Custom override description", tool.description());
        assertEquals(List.of("custom", "write"), tool.tags());
        assertTrue(!tool.exposurePolicy().exposed());
        assertEquals("internal", tool.exposurePolicy().level());
        assertTrue(tool.securityPolicy().authRequired());
        assertTrue(tool.auditPolicy().enabled());
        assertEquals(List.of("customerId"), tool.auditPolicy().maskFields());
        assertEquals(50, tool.rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void appliesModernDslOverridesWithDefaultsSelectorsAndSelection() throws Exception {
        Path openApi = tempDir.resolve("modern-overrides-openapi.yaml");
        Path config = tempDir.resolve("modern-overrides-config.yaml");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create order
                      responses:
                        '201':
                          description: Created
                    delete:
                      operationId: deleteOrder
                      summary: Delete order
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
                    byToolName:
                      create_order:
                        exposedName: create_order_alias
                    byOperationId:
                      createOrder:
                        description: Operation-specific description
                        rateLimit:
                          requestsPerMinute: 22
                  selection:
                    exclude:
                      operationIds: [deleteOrder]
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, config, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("createOrder", tool.operationId());
        assertEquals("create_order_alias", tool.toolName());
        assertEquals("Operation-specific description", tool.description());
        assertEquals(List.of("global"), tool.tags());
        assertTrue(tool.authRequired());
        assertEquals(22, tool.rateLimitPolicy().requestsPerMinute());
    }

    @Test
    void mapsPathQueryHeaderAndRequestBodyFieldsIncludingNestedObjectAndArrays() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders/{orderId}:
                    put:
                      operationId: updateOrder
                      summary: Update order
                      parameters:
                        - name: orderId
                          in: path
                          required: true
                          schema:
                            type: string
                        - name: dryRun
                          in: query
                          schema:
                            type: boolean
                        - name: X-Request-Id
                          in: header
                          schema:
                            type: string
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId, metadata]
                              properties:
                                customerId:
                                  type: string
                                metadata:
                                  type: object
                                  required: [channel]
                                  properties:
                                    channel:
                                      type: string
                                    note:
                                      type: string
                                items:
                                  type: array
                                  items:
                                    type: string
                      responses:
                        '200':
                          description: Updated
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals(7, fields.size());

        assertTrue(fields.get("path.orderId").required());
        assertEquals("string", fields.get("path.orderId").type());

        assertEquals("query", fields.get("query.dryRun").source());
        assertEquals("boolean", fields.get("query.dryRun").type());
        assertTrue(!fields.get("query.dryRun").required());

        assertEquals("header", fields.get("header.x_request_id").source());
        assertEquals("string", fields.get("header.x_request_id").type());
        assertEquals("X-Request-Id", fields.get("header.x_request_id").wireName());

        assertTrue(fields.get("customerId").required());
        assertTrue(fields.get("metadata.channel").required());
        assertTrue(!fields.get("metadata.note").required());
        assertEquals("array<string>", fields.get("items").type());
    }

    @Test
    void mapsRequestBodyWithNestedObjectFieldsAndArrayOfReferencedObjects() throws Exception {
        Path openApi = tempDir.resolve("product-openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Product API
                  version: 1.0.0
                paths:
                  /products:
                    post:
                      operationId: productsPost
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: '#/components/schemas/ProductCreatePayload'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                components:
                  schemas:
                    ProductCreatePayload:
                      type: object
                      required: [name, price, users, details, metadata]
                      properties:
                        name:
                          type: string
                        price:
                          type: integer
                        users:
                          type: array
                          items:
                            $ref: '#/components/schemas/UserInput'
                        details:
                          type: array
                          items:
                            $ref: '#/components/schemas/ProductDetailsPayload'
                        metadata:
                          type: object
                          required: [channel]
                          properties:
                            channel:
                              type: string
                            attributes:
                              type: object
                              properties:
                                color:
                                  type: string
                        status:
                          type: string
                          enum: [ACTIVE, INACTIVE]
                    UserInput:
                      type: object
                      required: [id]
                      properties:
                        id:
                          type: string
                        role:
                          type: string
                    ProductDetailsPayload:
                      type: object
                      properties:
                        description:
                          type: string
                        weight:
                          type: number
                        option:
                          type: string
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals(7, fields.size());
        assertEquals("string", fields.get("name").type());
        assertEquals("integer", fields.get("price").type());
        assertEquals("array<object>", fields.get("users").type());
        assertEquals("object", fields.get("users").itemType());
        assertEquals("UserInput", fields.get("users").schemaRef());
        assertEquals("array<object>", fields.get("details").type());
        assertEquals("object", fields.get("details").itemType());
        assertEquals("ProductDetailsPayload", fields.get("details").schemaRef());
        assertTrue(fields.get("metadata.channel").required());
        assertTrue(!fields.get("metadata.attributes.color").required());
        assertEquals("string", fields.get("status").type());
    }

    @Test
    void mapsRequestBodyWithNestedExternalRefsAndArrayOfObjectRefs() throws Exception {
        Path openApi = writeMultiFileProductApi(tempDir.resolve("multifile-product-api"));

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("productsPost", tool.operationId());

        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals("array<object>", fields.get("details").type());
        assertEquals("object", fields.get("details").itemType());
        assertTrue(!fields.get("details").schemaRef().isBlank());
        assertEquals("array<object>", fields.get("users").type());
        assertEquals("object", fields.get("users").itemType());
        assertTrue(!fields.get("users").schemaRef().isBlank());
        assertEquals("string", fields.get("profile.manufacturer.contact.email").type());
    }

    @Test
    void mapsInlineOpenApi31QueryParametersIncludingRequiredIntegers() throws Exception {
        Path openApi = tempDir.resolve("openapi-31-query.yaml");
        Files.writeString(openApi, """
                openapi: 3.1.0
                info:
                  title: Users
                  version: 1.0.0
                paths:
                  /tenants/{tenantId}/users:
                    get:
                      operationId: usersGet
                      parameters:
                        - name: tenantId
                          in: path
                          required: true
                          schema:
                            type: string
                        - name: pageNumber
                          in: query
                          required: true
                          schema:
                            type: integer
                            format: int32
                        - name: pageSize
                          in: query
                          required: true
                          schema:
                            type: integer
                            format: int32
                        - name: includeInactive
                          in: query
                          required: false
                          schema:
                            type: boolean
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("usersGet", tool.operationId());

        Map<String, SchemaField> fields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertEquals(4, fields.size());
        assertEquals("string", fields.get("path.tenantId").type());
        assertTrue(fields.get("path.tenantId").required());
        assertEquals("path", fields.get("path.tenantId").source());

        assertEquals("integer", fields.get("query.pageNumber").type());
        assertTrue(fields.get("query.pageNumber").required());
        assertEquals("query", fields.get("query.pageNumber").source());
        assertTrue(fields.get("query.pageNumber").description().contains("format: int32"));

        assertEquals("integer", fields.get("query.pageSize").type());
        assertTrue(fields.get("query.pageSize").required());
        assertEquals("query", fields.get("query.pageSize").source());

        assertEquals("boolean", fields.get("query.includeInactive").type());
        assertTrue(!fields.get("query.includeInactive").required());
        assertEquals("query", fields.get("query.includeInactive").source());
    }

    @Test
    void marksBodyPropertiesOptionalWhenRequestBodyIsOptional() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId]
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        SchemaField field = spec.mcpServerSpec().tools().get(0).inputSchema().fields().get(0);
        assertEquals("customerId", field.name());
        assertTrue(!field.required());
    }

    @Test
    void mapsAdditionalPropertiesMapsAndNullableFieldsInRequestAndResponse() throws Exception {
        Path openApi = tempDir.resolve("openapi-map-nullable.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Accounts
                  version: 1.0.0
                paths:
                  /accounts:
                    post:
                      operationId: upsertAccount
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [tags, profile]
                              properties:
                                tags:
                                  type: object
                                  additionalProperties:
                                    type: string
                                metrics:
                                  type: object
                                  additionalProperties:
                                    type: number
                                profile:
                                  type: object
                                  required: [nickname]
                                  properties:
                                    nickname:
                                      type: string
                                      nullable: true
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                type: object
                                required: [status, counters]
                                properties:
                                  status:
                                    type: string
                                    nullable: true
                                  counters:
                                    type: object
                                    additionalProperties:
                                      type: integer
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("map<string>", inputFields.get("tags").type());
        assertTrue(inputFields.get("tags").required());
        assertEquals("map<number>", inputFields.get("metrics").type());
        assertTrue(!inputFields.get("metrics").required());
        assertEquals("string", inputFields.get("profile.nickname").type());
        assertTrue(inputFields.get("profile.nickname").required());
        assertTrue(inputFields.get("profile.nickname").nullable());

        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", outputFields.get("status").type());
        assertTrue(outputFields.get("status").required());
        assertTrue(outputFields.get("status").nullable());
        assertEquals("map<integer>", outputFields.get("counters").type());
        assertTrue(outputFields.get("counters").required());
    }

    @Test
    void supportsTopLevelArrayRequestBodyAsRootField() throws Exception {
        Path openApi = tempDir.resolve("openapi-top-level-array.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Batch API
                  version: 1.0.0
                paths:
                  /batch:
                    post:
                      operationId: submitBatch
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: array
                              items:
                                type: string
                      responses:
                        '200':
                          description: Accepted
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        assertEquals(1, tool.inputSchema().fields().size());
        SchemaField field = tool.inputSchema().fields().get(0);
        assertEquals("body", field.name());
        assertEquals("array<string>", field.type());
        assertEquals("requestBody", field.source());
        assertTrue(field.required());
        assertTrue(field.rootValue());
    }

    @Test
    void failsOnUntypedAdditionalPropertiesTrue() throws Exception {
        Path openApi = tempDir.resolve("openapi-untyped-additional-properties.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Invalid Map API
                  version: 1.0.0
                paths:
                  /items:
                    post:
                      operationId: createItem
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                labels:
                                  type: object
                                  additionalProperties: true
                      responses:
                        '200':
                          description: OK
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("additionalProperties=true"));
    }

    @Test
    void marksNoContentSuccessfulResponsesAsNoneOutputSchema() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /orders/{orderId}:
                    delete:
                      operationId: deleteOrder
                      parameters:
                        - name: orderId
                          in: path
                          required: true
                          schema:
                            type: string
                      responses:
                        '204':
                          description: Deleted
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        assertEquals("none", tool.outputSchema().schemaType());
        assertEquals("", tool.outputSchema().contentType());
    }

    @Test
    void failsWhenOverrideReferencesUnknownOperationId() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, minimalOpenApi());
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: doesNotExist
                      enabled: true
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));
        assertTrue(ex.getMessage().contains("unknown operationId"), ex.getMessage());
    }

    @Test
    void failsOnDuplicateDerivedToolNames() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
                  version: 1.0.0
                paths:
                  /a:
                    get:
                      operationId: createOrder
                      responses:
                        '200':
                          description: ok
                  /b:
                    get:
                      operationId: create_order
                      responses:
                        '200':
                          description: ok
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults()));

        assertTrue(ex.getMessage().contains("Duplicate tool names"));
    }

    @Test
    void failsOnUnsupportedSchemaShape() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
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
                              type: object
                              properties:
                                payload:
                                  oneOf:
                                    - type: string
                                    - type: number
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults()));

        assertTrue(ex.getMessage().contains("oneOf"));
    }

    @Test
    void supportsSingleBranchNullableOneOfAndAnyOfWrappers() throws Exception {
        Path openApi = tempDir.resolve("openapi-single-branch-composition.yaml");
        Files.writeString(openApi, """
                openapi: 3.1.0
                info:
                  title: Nullable Composition API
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
                              type: object
                              required: [nickname]
                              properties:
                                nickname:
                                  oneOf:
                                    - type: string
                                    - type: "null"
                                age:
                                  anyOf:
                                    - type: integer
                                    - type: "null"
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: object
                                required: [status]
                                properties:
                                  status:
                                    anyOf:
                                      - type: string
                                      - type: "null"
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", inputFields.get("nickname").type());
        assertTrue(inputFields.get("nickname").required());
        assertTrue(inputFields.get("nickname").nullable());
        assertEquals("integer", inputFields.get("age").type());
        assertTrue(!inputFields.get("age").required());
        assertTrue(inputFields.get("age").nullable());

        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", outputFields.get("status").type());
        assertTrue(outputFields.get("status").required());
        assertTrue(outputFields.get("status").nullable());
    }

    @Test
    void supportsAllOfObjectFlatteningForRequestAndResponseSchemas() throws Exception {
        Path openApi = tempDir.resolve("openapi-allof-flattening.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: AllOf API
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
                        note:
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
                                source:
                                  type: string
                            tags:
                              type: array
                              items:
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
                          required: [status, details]
                          properties:
                            status:
                              type: string
                            details:
                              type: object
                              required: [code]
                              properties:
                                code:
                                  type: string
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", inputFields.get("customerId").type());
        assertTrue(inputFields.get("customerId").required());
        assertEquals("string", inputFields.get("note").type());
        assertTrue(!inputFields.get("note").required());
        assertEquals("string", inputFields.get("metadata.channel").type());
        assertTrue(inputFields.get("metadata.channel").required());
        assertEquals("string", inputFields.get("metadata.source").type());
        assertTrue(!inputFields.get("metadata.source").required());
        assertEquals("array<string>", inputFields.get("tags").type());
        assertTrue(!inputFields.get("tags").required());

        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", outputFields.get("id").type());
        assertTrue(outputFields.get("id").required());
        assertEquals("string", outputFields.get("status").type());
        assertTrue(outputFields.get("status").required());
        assertEquals("string", outputFields.get("details.code").type());
        assertTrue(outputFields.get("details.code").required());
    }

    @Test
    void failsOnAllOfWhenAnyBranchIsNotObject() throws Exception {
        Path openApi = tempDir.resolve("openapi-invalid-allof-branch.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Invalid AllOf API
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
                              type: object
                              properties:
                                payload:
                                  allOf:
                                    - type: string
                                    - type: object
                                      properties:
                                        id:
                                          type: string
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("allOf"));
        assertTrue(ex.getMessage().contains("object"));
    }

    @Test
    void supportsAllOfWhenDuplicatePropertyDefinitionsAreEquivalent() throws Exception {
        Path openApi = tempDir.resolve("openapi-allof-equivalent-duplicates.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Compatible AllOf Duplicates API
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
                      required: [id]
                      properties:
                        id:
                          type: string
                        customerId:
                          type: string
                    EnrichedOrderRequest:
                      type: object
                      required: [id, status]
                      properties:
                        id:
                          type: string
                        status:
                          type: string
                    CreateOrderRequest:
                      allOf:
                        - $ref: '#/components/schemas/BaseOrderRequest'
                        - $ref: '#/components/schemas/EnrichedOrderRequest'
                    BaseOrderResponse:
                      type: object
                      required: [id]
                      properties:
                        id:
                          type: string
                    EnrichedOrderResponse:
                      type: object
                      required: [id, result]
                      properties:
                        id:
                          type: string
                        result:
                          type: string
                    CreateOrderResponse:
                      allOf:
                        - $ref: '#/components/schemas/BaseOrderResponse'
                        - $ref: '#/components/schemas/EnrichedOrderResponse'
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);

        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", inputFields.get("id").type());
        assertTrue(inputFields.get("id").required());
        assertEquals("string", inputFields.get("customerId").type());
        assertTrue(!inputFields.get("customerId").required());
        assertEquals("string", inputFields.get("status").type());
        assertTrue(inputFields.get("status").required());

        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("string", outputFields.get("id").type());
        assertTrue(outputFields.get("id").required());
        assertEquals("string", outputFields.get("result").type());
        assertTrue(outputFields.get("result").required());
    }

    @Test
    void failsOnAllOfWithDuplicatePropertyNamesAcrossBranches() throws Exception {
        Path openApi = tempDir.resolve("openapi-invalid-allof-duplicate-properties.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Invalid AllOf Duplicate Properties API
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
                components:
                  schemas:
                    BaseOrder:
                      type: object
                      properties:
                        id:
                          type: string
                    ConflictingOrder:
                      type: object
                      properties:
                        id:
                          type: integer
                    CreateOrderRequest:
                      allOf:
                        - $ref: '#/components/schemas/BaseOrder'
                        - $ref: '#/components/schemas/ConflictingOrder'
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("allOf property 'id'"));
        assertTrue(ex.getMessage().contains("defined multiple times"));
    }

    @Test
    void failsOnAnyOfSchemaShape() throws Exception {
        Path openApi = tempDir.resolve("openapi-anyof.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: AnyOf API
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
                              type: object
                              properties:
                                payload:
                                  anyOf:
                                    - type: string
                                    - type: number
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("anyOf"));
    }

    @Test
    void failsOnNotSchemaShape() throws Exception {
        Path openApi = tempDir.resolve("openapi-not.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Not API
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
                              type: object
                              properties:
                                payload:
                                  not:
                                    type: string
                      responses:
                        '201':
                          description: Created
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("not schema"));
    }

    @Test
    void failsOnDiscriminatorBasedCompositionShape() throws Exception {
        Path openApi = tempDir.resolve("openapi-discriminator.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Discriminator API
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
                              oneOf:
                                - $ref: '#/components/schemas/Cat'
                                - $ref: '#/components/schemas/Dog'
                              discriminator:
                                propertyName: kind
                      responses:
                        '201':
                          description: Created
                components:
                  schemas:
                    Cat:
                      type: object
                      required: [kind]
                      properties:
                        kind:
                          type: string
                        name:
                          type: string
                    Dog:
                      type: object
                      required: [kind]
                      properties:
                        kind:
                          type: string
                        barkVolume:
                          type: integer
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("discriminator"));
    }

    @Test
    void failsOnInvalidExposedNameOverridePattern() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, minimalOpenApi());
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      enabled: true
                      exposedName: Create Order
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));

        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
    }

    @Test
    void failsOnUnknownAuditMaskFieldReferenceFromOverrides() throws Exception {
        Path openApi = tempDir.resolve("openapi.yaml");
        Path config = tempDir.resolve("mcp-generator.yaml");

        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Orders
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
                              type: object
                              properties:
                                customerId:
                                  type: string
                      responses:
                        '201':
                          description: Created
                """);
        Files.writeString(config, """
                mcp:
                  tools:
                    - operationId: createOrder
                      audit:
                        enabled: true
                        maskFields: [doesNotExist]
                """);

        GeneratorValidationException ex = assertThrows(GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, config, defaults()));

        assertTrue(ex.getMessage().contains("audit.maskFields"));
    }

    private GeneratorProjectSpec defaults() {
        return new GeneratorProjectSpec(
                "dev.markozivkovic",
                "generated-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated",
                "Generated MCP Server",
                "Generated project"
        );
    }

    private Path writeMultiFileUserApi(Path rootDir) throws Exception {
        Path schemaDir = rootDir.resolve("components").resolve("schemas");
        Files.createDirectories(schemaDir);

        Files.writeString(rootDir.resolve("user-api.yaml"), """
                openapi: 3.0.3
                info:
                  title: User API
                  version: 1.0.0
                paths:
                  /users:
                    post:
                      operationId: createUser
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: './components/schemas/userCreatePayload.yaml'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                $ref: './components/schemas/userPayload.yaml'
                  /users/{id}:
                    put:
                      operationId: updateUser
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              $ref: './components/schemas/userUpdatePayload.yaml'
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                $ref: './components/schemas/userPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("userPayload.yaml"), """
                type: object
                required: [id, name]
                properties:
                  id:
                    type: string
                  name:
                    type: string
                  email:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("userCreatePayload.yaml"), """
                type: object
                required: [name]
                properties:
                  name:
                    type: string
                  email:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("userUpdatePayload.yaml"), """
                type: object
                properties:
                  name:
                    type: string
                  email:
                    type: string
                """);

        return rootDir.resolve("user-api.yaml");
    }

    private Path writeMultiFileProductApi(Path rootDir) throws Exception {
        Path schemaDir = rootDir.resolve("schemas");
        Files.createDirectories(schemaDir);

        Files.writeString(rootDir.resolve("product-api.yaml"), """
                openapi: 3.0.3
                info:
                  title: Product API
                  version: 1.0.0
                paths:
                  /products:
                    post:
                      operationId: productsPost
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              $ref: './schemas/productCreatePayload.yaml'
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        Files.writeString(schemaDir.resolve("productCreatePayload.yaml"), """
                type: object
                required: [name, price, users, details, profile]
                properties:
                  name:
                    type: string
                  price:
                    type: integer
                  users:
                    type: array
                    items:
                      $ref: './userInput.yaml'
                  details:
                    type: array
                    items:
                      $ref: './productDetailsPayload.yaml'
                  profile:
                    $ref: './productProfilePayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("userInput.yaml"), """
                type: object
                required: [id]
                properties:
                  id:
                    type: string
                  role:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("productDetailsPayload.yaml"), """
                type: object
                properties:
                  description:
                    type: string
                  weight:
                    type: number
                  option:
                    type: string
                """);

        Files.writeString(schemaDir.resolve("productProfilePayload.yaml"), """
                type: object
                required: [manufacturer]
                properties:
                  manufacturer:
                    $ref: './manufacturerPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("manufacturerPayload.yaml"), """
                type: object
                required: [id, contact]
                properties:
                  id:
                    type: string
                  contact:
                    $ref: './contactPayload.yaml'
                """);

        Files.writeString(schemaDir.resolve("contactPayload.yaml"), """
                type: object
                required: [email]
                properties:
                  email:
                    type: string
                """);

        return rootDir.resolve("product-api.yaml");
    }

    private void assertMultiFileUserApiMapping(GeneratorSpec spec) {
        assertEquals(2, spec.mcpServerSpec().tools().size());
        Map<String, ToolDefinition> toolsByOperationId = spec.mcpServerSpec().tools().stream()
                .collect(Collectors.toMap(ToolDefinition::operationId, Function.identity()));

        ToolDefinition createUser = toolsByOperationId.get("createUser");
        ToolDefinition updateUser = toolsByOperationId.get("updateUser");

        assertTrue(createUser != null);
        assertTrue(updateUser != null);
        assertEquals("POST", createUser.httpMethod());
        assertEquals("PUT", updateUser.httpMethod());

        Map<String, SchemaField> createFields = createUser.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(createFields.get("name").required());
        assertTrue(!createFields.get("email").required());

        Map<String, SchemaField> updateFields = updateUser.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("path", updateFields.get("path.id").source());
        assertTrue(updateFields.get("path.id").required());
        assertTrue(!updateFields.get("name").required());
        assertTrue(!updateFields.get("email").required());
    }

    @Test
    void mapsPatchOperationAndBuildsStructuredOutputFields() throws Exception {
        Path openApi = tempDir.resolve("patch-openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Accounts API
                  version: 1.0.0
                paths:
                  /accounts/{id}:
                    patch:
                      operationId: patchAccount
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: false
                        content:
                          application/json:
                            schema:
                              type: object
                              properties:
                                displayName:
                                  type: string
                                preferences:
                                  type: object
                                  properties:
                                    locale:
                                      type: string
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                type: object
                                required: [id, status]
                                properties:
                                  id:
                                    type: string
                                  status:
                                    type: string
                                  profile:
                                    type: object
                                    properties:
                                      nickname:
                                        type: string
                                  roles:
                                    type: array
                                    items:
                                      type: object
                                      required: [name]
                                      properties:
                                        name:
                                          type: string
                                        level:
                                          type: integer
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());

        assertEquals(1, spec.mcpServerSpec().tools().size());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        assertEquals("PATCH", tool.httpMethod());
        assertEquals("/accounts/{id}", tool.path());

        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertTrue(inputFields.get("path.id").required());
        assertTrue(!inputFields.get("displayName").required());
        assertTrue(!inputFields.get("preferences.locale").required());

        Map<String, SchemaField> outputFields = tool.outputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));
        assertEquals("object", tool.outputSchema().schemaType());
        assertTrue(outputFields.get("id").required());
        assertTrue(outputFields.get("status").required());
        assertTrue(!outputFields.get("profile.nickname").required());
        assertEquals("array<object>", outputFields.get("roles").type());
        assertTrue(!outputFields.get("roles.item.name").required());
        assertTrue(!outputFields.get("roles.item.level").required());
    }

    @Test
    void treatsPatchRequestBodyObjectFieldsAsOptionalForPartialUpdateSemantics() throws Exception {
        Path openApi = tempDir.resolve("patch-required-openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Accounts API
                  version: 1.0.0
                paths:
                  /accounts/{id}:
                    patch:
                      operationId: patchAccount
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [displayName, preferences]
                              properties:
                                displayName:
                                  type: string
                                preferences:
                                  type: object
                                  required: [locale]
                                  properties:
                                    locale:
                                      type: string
                      responses:
                        '200':
                          description: Updated
                          content:
                            application/json:
                              schema:
                                type: object
                """);

        GeneratorSpec spec = new OpenApiCanonicalModelReader().read(openApi, null, defaults());
        ToolDefinition tool = spec.mcpServerSpec().tools().get(0);
        Map<String, SchemaField> inputFields = tool.inputSchema().fields().stream()
                .collect(Collectors.toMap(SchemaField::name, Function.identity()));

        assertTrue(inputFields.get("path.id").required());
        assertTrue(!inputFields.get("displayName").required());
        assertTrue(!inputFields.get("preferences.locale").required());
    }

    @Test
    void failsClearlyForPatchRequestBodyWithNonObjectShape() throws Exception {
        Path openApi = tempDir.resolve("patch-array-openapi.yaml");
        Files.writeString(openApi, """
                openapi: 3.0.3
                info:
                  title: Accounts API
                  version: 1.0.0
                paths:
                  /accounts/{id}:
                    patch:
                      operationId: patchAccount
                      parameters:
                        - name: id
                          in: path
                          required: true
                          schema:
                            type: string
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: array
                              items:
                                type: string
                      responses:
                        '200':
                          description: Updated
                """);

        GeneratorValidationException ex = assertThrows(
                GeneratorValidationException.class,
                () -> new OpenApiCanonicalModelReader().read(openApi, null, defaults())
        );

        assertTrue(ex.getMessage().contains("PATCH requestBody"));
        assertTrue(ex.getMessage().contains("object schema"));
    }

    private String minimalOpenApi() {
        return """
                openapi: 3.0.3
                info:
                  title: Minimal Order API
                  version: 1.0.0
                paths:
                  /orders:
                    post:
                      operationId: createOrder
                      summary: Create an order
                      requestBody:
                        required: true
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [customerId]
                              properties:
                                customerId:
                                  type: string
                                amount:
                                  type: number
                      responses:
                        '201':
                          description: Created
                          content:
                            application/json:
                              schema:
                                type: object
                    get:
                      operationId: listOrders
                      summary: List orders
                      parameters:
                        - name: status
                          in: query
                          schema:
                            type: string
                      responses:
                        '200':
                          description: OK
                          content:
                            application/json:
                              schema:
                                type: array
                """;
    }
}
