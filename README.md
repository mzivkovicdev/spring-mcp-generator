# Spring MCP Generator

Spring MCP Generator is a Maven-first code generator that turns OpenAPI 3.x specifications into inspectable Spring Boot MCP servers.

Status: experimental (`0.1.0-SNAPSHOT`).

## Why this exists

Most teams already have REST APIs with OpenAPI contracts. This project helps map those operations into MCP tools while keeping generated Java/Spring code readable and customizable.

## Current milestone (Milestone 1)

Implemented in this repository:
- multi-module Maven architecture
- OpenAPI-first input reader
- Spring MVC controller scanning module
- service-layer scanning foundation module
- Maven plugin controller analysis goal (`analyze-controllers`)
- Maven plugin service analysis goal (`analyze-services`)
- Maven plugin controller-driven generation goal (`generate-from-controllers`)
- canonical internal model decoupled from OpenAPI classes
- deterministic Spring Boot skeleton generation
- generated upstream HTTP client/service delegation layer (`RestClient` based)
- generated MCP tool handlers that delegate to the client layer
- generated tool registration metadata including exposure/auth/audit/rate-limit fields
- generated governance runtime hooks (authorizer, audit hook, rate limiter, invocation orchestrator)
- generated upstream runtime properties (base URL + timeouts)
- FreeMarker (`.ftl`) template-driven text file generation
- Maven plugin goals: `generate`, `validate`, `dry-run`, `analyze-controllers`, `analyze-services`, `generate-from-controllers`
- end-to-end verification that generated projects can be built with Maven
- practical generated-runtime verification with outbound HTTP request checks

Not implemented yet:
- Maven-plugin-driven generation from service scanning
- enterprise-grade policy engine / framework-level security enforcement

## Module layout

- `spring-mcp-generator-core`: canonical model and shared contracts
- `spring-mcp-generator-openapi`: OpenAPI/config parsing and mapping
- `spring-mcp-generator-scanner-springmvc`: Spring MVC controller discovery and canonical mapping
- `spring-mcp-generator-scanner-service`: Spring service-method discovery and canonical mapping foundation
- `spring-mcp-generator-codegen`: Spring Boot skeleton generation
- `spring-mcp-generator-maven-plugin`: Maven plugin goals
- `examples/minimal-order-api`: sample OpenAPI and optional generator config

## Generation template policy

Generated text-based output files (XML, YAML, Markdown, Java source, properties/config) are rendered from FreeMarker templates in `spring-mcp-generator-codegen/src/main/resources/templates`.
Java generation code prepares explicit template models and file paths, while output text structure lives in `.ftl` templates.

## Mapping behavior (v1)

- Tool naming is deterministic:
  - `exposedName` override is used when provided
  - otherwise `operationId` is normalized to snake_case
- Input mapping includes:
  - path params (`path.<name>`)
  - query params (`query.<name>`)
  - header params (`header.<normalized_name>`)
  - JSON request body object fields (including nested flattening with dot notation)
  - request body arrays of object schemas (including `$ref` item schemas from local multi-file specs)
  - nested request body `$ref` object schemas (flattened for object properties, preserved as array fields for object arrays)
- Unsupported complex schema patterns fail fast with clear errors instead of silent partial generation.

Spring MVC scanner + generation behavior:
- discovers public request-mapped methods in `@RestController` classes
- supports common mapping annotations:
  - `@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`, `@PatchMapping`
- maps supported methods into canonical `ToolDefinition` records
- source inputs (`.java`) and compiled inputs (`.class`) are both supported for scanning
- unsupported controller patterns fail clearly (for example ambiguous mappings, multipart `@RequestPart`, unsupported generic signatures)
- plugin controller analysis can export deterministic JSON reports for inspection
- plugin controller-driven generation reuses the same canonical-model to codegen pipeline used by OpenAPI flow

OpenAPI remains the primary and fully supported generation path.

Service-layer scanning foundation behavior:
- discovers classes annotated with `@Service`
- evaluates public non-static methods as tool candidates
- maps supported methods into canonical `ToolDefinition` records
- supports source-directory scanning and compiled-class scanning
- emits explicit unsupported analysis for ambiguous/unsupported method shapes
- includes Maven plugin analysis goal (`analyze-services`) for report/export workflows
- generation from service scanning is not wired yet

Governance/security metadata foundation (shared across OpenAPI/controller flows and service-scanner foundation):
- `enabled` tool selection metadata
- `exposure` metadata (`exposed`, `level`)
- security metadata (`authenticated`)
- audit metadata (`enabled`, `maskFields`)
- rate limit metadata (`requestsPerMinute`)
- tags/classification metadata (`tags`)

Current runtime effect in generated projects:
- disabled/non-exposed tools are blocked at invocation time and excluded from registration list
- auth-required tools are checked by default `ToolAuthorizer` (`auth.subject` placeholder input)
- audit-enabled tools call `ToolAuditHook` (default logging hook with configured field masking)
- rate-limited tools call `ToolRateLimiter` (default in-memory per-tool/per-subject limiter)

Override behavior is deterministic across both input paths:
- if any `mcp.tools` overrides are present, only listed operations are considered
- `enabled: false` disables a listed operation
- unknown override operation IDs fail validation
- duplicate resulting tool names fail validation

## Quick start

1. Build the generator:

```bash
mvn clean test
```

2. Run generation using sample files:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

3. Validate without writing files:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:validate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

4. Preview generated files only:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:dry-run \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

5. Analyze Spring MVC controllers:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

6. Analyze Spring service-layer classes:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

7. Generate from Spring MVC controllers:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-controllers"
```

8. Build the generated Spring Boot project:

```bash
mvn -q -DskipTests package \
  -f "$(pwd)/target/generated-from-controllers/pom.xml"
```

## Plugin configuration example

```xml
<plugin>
  <groupId>dev.markozivkovic</groupId>
  <artifactId>spring-mcp-generator-maven-plugin</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <configuration>
    <inputSpec>${project.basedir}/openapi.yaml</inputSpec>
    <generatorConfig>${project.basedir}/mcp-generator.yaml</generatorConfig>
    <outputDirectory>${project.build.directory}/generated-mcp-server</outputDirectory>
    <generatedBasePackage>dev.markozivkovic.generated.orders</generatedBasePackage>
  </configuration>
</plugin>
```

## Example `mcp-generator.yaml`

See [`examples/minimal-order-api/mcp-generator.yaml`](examples/minimal-order-api/mcp-generator.yaml).

## Docs

- [`docs/architecture.md`](docs/architecture.md)
- [`docs/configuration.md`](docs/configuration.md)
- [`docs/roadmap.md`](docs/roadmap.md)

## Working Generation (Current Meaning)

For this stage, "working generation" means:
- OpenAPI input is mapped into the canonical model
- generator writes a coherent Spring Boot project with handler-to-client delegation
- generated project passes a Maven build (`mvn package`)
- generated app can be started as a Spring Boot app (`mvn spring-boot:run`)
- generated tool handlers call the generated upstream API client at runtime

Current runtime delegation coverage in this milestone:
- generated runtime delegation supports practical CRUD patterns:
  - GET with path/query inputs
  - POST with JSON request body inputs
  - PUT with path parameters and optional JSON request body inputs
  - DELETE with path parameters and no-content response handling
  - PATCH with JSON request body inputs
- generated governance behavior is intentionally minimal and extension-oriented (not a full policy engine)
- concrete MCP runtime adapter wiring is left as an extension point
- runtime delegation fails fast for unsupported patterns (for example unsupported HTTP methods or unsupported input sources)
