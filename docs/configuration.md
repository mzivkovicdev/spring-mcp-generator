# Configuration

## Maven plugin parameters

- `springMcp.inputSpec` (required for `generate`, `validate`, `dry-run`): path to OpenAPI 3.x file
- `springMcp.generatorConfig` (optional): path to `mcp-generator.yaml`
- `springMcp.outputDirectory` (optional): output directory for generated project
- `springMcp.controllerScanMode` (`auto` | `compiled` | `source`, default `auto`) for `analyze-controllers` and `generate-from-controllers`
- `springMcp.controllerScanPath` (optional directory override) for `analyze-controllers` and `generate-from-controllers`
- `springMcp.serviceScanMode` (`auto` | `compiled` | `source`, default `auto`) for `analyze-services`
- `springMcp.serviceScanPath` (optional directory override) for `analyze-services`
- `springMcp.failOnUnsupported` (`true`/`false`, default `true`) for `analyze-controllers`, `analyze-services`, and `generate-from-controllers`

Default generation values if not provided in config:

- `springMcp.groupId` default: `dev.markozivkovic`
- `springMcp.artifactId` default: `generated-mcp-server`
- `springMcp.version` default: `0.1.0-SNAPSHOT`
- `springMcp.basePackage` default: `dev.markozivkovic.generated`
- `springMcp.projectName` default: `Generated MCP Server`
- `springMcp.description` default: `Generated Spring Boot MCP server`

## Optional `mcp-generator.yaml`

```yaml
generator:
  groupId: dev.markozivkovic
  artifactId: order-mcp-server
  version: 0.1.0-SNAPSHOT
  basePackage: dev.markozivkovic.generated.orders
  projectName: Order MCP Server
  description: Generated MCP server for order operations

mcp:
  server:
    name: order-mcp-server
    version: 0.1.0
  tools:
    - operationId: createOrder
      enabled: true
      exposedName: create_order
      description: Create a new order
      tags: [orders, write]
      exposure:
        exposed: true
        level: public
      security:
        authenticated: true
      audit:
        enabled: true
        maskFields: [creditCardNumber]
      rateLimit:
        requestsPerMinute: 30
```

## Tool enablement rules (v1)

- No tool overrides present: all valid operations from the selected input source are generated
- Tool overrides present: only listed operations are considered
- For listed operations, `enabled` defaults to `true` when omitted
- `enabled: false` explicitly disables a listed operation
- Unknown override `operationId`: validation error
- Duplicate resulting tool names: validation error

For controller-derived generation, `operationId` uses scanner identity format:
- `<ControllerSimpleClassName>.<methodName>`
- example: `OrdersController.createOrder`

## Tool naming rules (v1)

- `exposedName` override has priority when provided
- `exposedName` must match: `^[a-z][a-z0-9_]*$`
- Without `exposedName`, tool name is derived from `operationId` using deterministic snake_case normalization
  - example: `createOrder` -> `create_order`
- Duplicate resulting tool names fail validation

## Governance/Security metadata (v1 basic runtime hooks)

Supported canonical metadata:
- `enabled` (tool inclusion decision during generation)
- `exposure.exposed` and `exposure.level`
- `security.authenticated`
- `audit.enabled` and `audit.maskFields`
- `rateLimit.requestsPerMinute`
- `tags` (classification metadata)

Current behavior:
- metadata is generated and exposed in inspectable output structures
- generated handlers call governance hooks before/after upstream invocation
- disabled or non-exposed tools are blocked at runtime in governance checks
- auth-required tools use a default authorizer hook (`auth.subject` input placeholder)
- audit-enabled tools use a default audit hook with input masking for configured `maskFields`
- rate-limit metadata is checked by a simple in-memory per-tool/per-subject limiter
- governance remains intentionally lightweight and extensible (`generated.mcp.governance.enforcement-mode: basic-hooks`)

## Input mapping support (v1)

Supported operation methods:
- `GET`, `POST`, `PUT`, `PATCH`, `DELETE`

Supported input parameter locations:
- path parameters -> `path.<name>`
- query parameters -> `query.<name>`
- header parameters -> `header.<normalized_name>`

Request body support:
- only JSON content types are supported: `application/json` and `application/*+json`
- top-level request body must be an object
- nested object properties are flattened with dot notation (example: `metadata.channel`)
- arrays of primitive items are supported (example type: `array<string>`)
- arrays of object items are supported (example type: `array<object>`)
- array item schemas can be referenced with `$ref` (including local multi-file specs)
- nested object `$ref` schemas inside request bodies are supported
- canonical input fields preserve:
  - flattened field path (`name`)
  - required/optional flag
  - resolved field `type`
  - `itemType` for arrays
  - `schemaRef` when the schema originated from a named/reference schema

Unsupported shapes fail fast with clear errors:
- `oneOf`, `anyOf`, `allOf`, `not`
- non-JSON request body content types
- object schemas without explicit properties
- unresolved `$ref` schemas
- unsupported parameter locations (for example, `cookie`)

## Build generated project

After running the `generate` goal, build generated output with Maven:

```bash
mvn -DskipTests package -f /path/to/generated-project/pom.xml
```

Run the generated Spring Boot skeleton:

```bash
mvn spring-boot:run -f /path/to/generated-project/pom.xml
```

## Controller analysis goal

Run controller analysis with Maven:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

Controller analysis parameters:
- `springMcp.controllerScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.controllerScanPath` (optional directory override)
- `springMcp.writeControllerAnalysis` (`true`/`false`, default `true`)
- `springMcp.controllerAnalysisOutputFile` (default `${project.build.directory}/controller-analysis.json`)
- `springMcp.failOnUnsupported` (`true`/`false`, default `true`)

`auto` mode behavior:
- if `controllerScanPath` is provided, detect `.class` vs `.java` content
- otherwise prefer `${project.build.outputDirectory}` when `.class` files exist
- fallback to `${project.basedir}/src/main/java` when `.java` files exist

Analysis report includes:
- discovered controller classes/method signatures
- derived operation identity and tool names
- HTTP method + path
- input field mapping summary
- per-operation status (`SUPPORTED` / `UNSUPPORTED`)
- unsupported detail messages

## Service analysis goal

Run service analysis with Maven:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

Service analysis parameters:
- `springMcp.serviceScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.serviceScanPath` (optional directory override)
- `springMcp.writeServiceAnalysis` (`true`/`false`, default `true`)
- `springMcp.serviceAnalysisOutputFile` (default `${project.build.directory}/service-analysis.json`)
- `springMcp.failOnUnsupported` (`true`/`false`, default `true`)

`auto` mode behavior:
- if `serviceScanPath` is provided, detect `.class` vs `.java` content
- otherwise prefer `${project.build.outputDirectory}` when `.class` files exist
- fallback to `${project.basedir}/src/main/java` when `.java` files exist

Analysis report includes:
- discovered service classes/method signatures
- derived operation identity and tool names
- canonical placeholder transport metadata (`POST /services/<toolName>`)
- input field mapping summary
- output schema summary
- per-method status (`SUPPORTED` / `UNSUPPORTED`)
- unsupported detail messages

## Controller-driven generation goal

Run generation from Spring MVC controllers:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-controllers"
```

Controller-driven generation path:
- scans controllers from source (`.java`) or compiled output (`.class`)
- maps supported operations into canonical model (`ToolDefinition`, schemas, HTTP/path metadata)
- reuses the same code generation pipeline as OpenAPI-driven generation
- applies the same `mcp-generator.yaml` override semantics as OpenAPI flow

Currently supported controller patterns for generation:
- `@RestController` classes with public request-mapped methods
- one mapping annotation per method (`@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`, `@PatchMapping`)
- input mappings from `@PathVariable`, `@RequestParam`, and `@RequestBody`
- output schema basics derived from method return type (`ResponseEntity<T>`, `HttpEntity<T>`, plain return types)

`failOnUnsupported` behavior:
- `true`: fail fast when unsupported controller patterns are discovered
- `false`: continue generation using supported operations only

## Governance metadata validation rules

Validation fails clearly for:
- override `operationId` that does not exist in selected/supported operations
- duplicate resulting tool names after override mapping
- invalid `exposedName` pattern (`^[a-z][a-z0-9_]*$`)
- `audit.maskFields` when `audit.enabled=false`
- `audit.maskFields` that reference fields not present in the tool input schema
- non-positive `rateLimit.requestsPerMinute`

## Generated upstream runtime configuration

Generated `application.yml` includes:

```yaml
generated:
  mcp:
    governance:
      enforcement-mode: basic-hooks
  upstream:
    base-url: http://localhost:8080
    connect-timeout-ms: 1000
    read-timeout-ms: 3000
```

The generated `UpstreamApiClient` reads these properties via `UpstreamApiProperties`.

## Generated runtime behavior (current)

- Generated tool handlers delegate to generated `UpstreamApiClient`.
- Generated tool handlers call generated governance hooks in `governance/` before and after invocation.
- Non-exposed or disabled tools are blocked by default governance checks.
- Auth-required tools are validated via `ToolAuthorizer` (default implementation checks `auth.subject` input).
- Audit-enabled tools trigger `ToolAuditHook` callbacks (default implementation logs start/success/failure and masks configured fields).
- Tools with `rateLimit.requestsPerMinute` use `ToolRateLimiter` checks (default in-memory implementation).
- Supported outbound mapping patterns in this iteration:
  - `GET` with path/query parameters
  - `POST` with JSON request body
  - `PUT` with path/query parameters and optional JSON request body
  - `DELETE` with path/query parameters
  - `PATCH` with path/query parameters and optional JSON request body
- JSON responses are mapped into `Map<String, Object>` output.
- No-content successful responses are mapped to `{ "status": "NO_CONTENT" }`.

Intentional limits for now:
- request body runtime forwarding is currently generated for `POST`, `PUT`, and `PATCH` only
- header/cookie runtime forwarding is not generated in this iteration
- MCP runtime adapter wiring remains an extension point
- no framework-level security integration (OAuth2/JWT/session) is generated yet
- no persistent audit sink is generated yet (default audit hook is log-based)
- rate limiting is local in-memory only (no distributed enforcement)

## Spring MVC scanning + generation (programmatic)

OpenAPI remains the primary plugin-driven flow.

For Spring MVC scanning and canonical mapping, you can also use the scanner module programmatically:

```java
SpringControllerScanner scanner = new SpringControllerScanner();
List<ToolDefinition> toolsFromClasses = scanner.scanCompiledClasses(Path.of("target/classes"));
List<ToolDefinition> toolsFromSources = scanner.scanSourceDirectory(Path.of("src/main/java"));
```

Or use canonical-reader style integration:

```java
SpringMvcCanonicalModelReader reader = new SpringMvcCanonicalModelReader();
GeneratorSpec spec = reader.read(
    Path.of("src/main/java"),
    null,
    defaults
);
```

Current scanner support focuses on:
- `@RestController` discovery
- `@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`, `@PatchMapping`
- `@PathVariable`, `@RequestParam`, `@RequestBody`

Current scanner limitations are explicit and fail fast:
- ambiguous mappings and duplicate route signatures
- multipart/file upload request patterns (`@RequestPart`, `MultipartFile`)
- unsupported generic signatures that cannot be mapped reliably yet
- generated runtime delegation currently supports `GET`, `POST`, `PUT`, `PATCH`, and `DELETE` operations

## Service-layer scanning foundation (programmatic)

Service scanning is currently introduced as a programmatic foundation module.
It includes a Maven plugin analysis goal (`analyze-services`) but is not yet wired as a generation goal.

Programmatic scanner usage:

```java
ServiceMethodScanner scanner = new ServiceMethodScanner();
List<ToolDefinition> toolsFromClasses = scanner.scanServiceClasses(List.of(MyService.class));
List<ToolDefinition> toolsFromSources = scanner.scanSourceDirectory(Path.of("src/main/java"));
```

Canonical-reader style integration:

```java
SpringServiceCanonicalModelReader reader = new SpringServiceCanonicalModelReader();
GeneratorSpec spec = reader.read(
    Path.of("src/main/java"),
    null,
    defaults
);
```

Current service scanner support:
- classes annotated with `@Service`
- public non-static methods
- deterministic operation identity (`<ServiceSimpleClassName>.<methodName>`)
- input parameter mapping into canonical fields (`source=argument`)
- output schema basics from method return type

Current service scanner limitations are explicit:
- overloaded methods that collide on `<ClassSimpleName>.<methodName>` are treated as unsupported
- async/reactive signatures are unsupported (for example `CompletionStage`, `Future`, Reactor/Rx types)
- infrastructure-oriented parameter types are unsupported
- no generation goal integration for service-derived output yet
