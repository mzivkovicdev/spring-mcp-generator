# Spring MCP Generator — Codex Implementation Brief

## Project identity

- **Group ID:** `dev.markozivkovic`
- **Artifact ID:** `spring-mcp-generator`
- **License:** Apache License 2.0
- **Language:** Java
- **Build tool:** Maven
- **Primary framework:** Spring Boot
- **Primary goal:** Generate production-ready Spring MCP server code from an OpenAPI specification, with an architecture that can later support scanning existing Spring `@RestController` classes and service-layer methods.

## One-sentence product pitch

**Spring MCP Generator is a Maven-first code generator that turns OpenAPI specs into production-ready Spring Boot MCP servers, with a path toward controller scanning, service scanning, and enterprise-grade security/governance.**

---

## Why this project exists

The project should not be positioned as a generic MCP demo or a thin wrapper around Spring AI starters. It should solve a real developer workflow problem:

- developers already have REST APIs described by OpenAPI
- they want to expose selected capabilities as MCP tools
- they want generated, inspectable Java/Spring code instead of black-box runtime magic
- they want Maven plugin DX
- they want a clean path to future enterprise-grade security/governance

This project must feel like an actual developer product, not a proof of concept.

---

## Non-goals for v1

Do **not** implement these in the first iteration unless they come almost for free:

- scanning existing `@RestController` classes
- scanning service layer methods
- OAuth2 authorization server integration
- full policy engine
- advanced UI/dashboard
- multi-module monorepo examples beyond what is needed for a minimal demo
- code generation for non-Spring frameworks
- runtime bytecode instrumentation

These can be planned, but should not block the first release.

---

## Product principles

1. **OpenAPI-first for v1**
   - The initial input is an OpenAPI 3.x file.
   - The generated output is Spring Boot MCP server code.

2. **Canonical model internally**
   - The generator must not be tightly coupled to OpenAPI classes.
   - Use an internal canonical model so future sources can be added later.

3. **Generated code must be inspectable**
   - Favor generating normal Java classes and Spring configuration over hidden runtime magic.
   - Users should be able to open generated files, understand them, and customize them.

4. **Safe regeneration**
   - Generated files should be clearly separated from hand-written files whenever possible.
   - Regeneration must not casually destroy user code.

5. **Maven-first DX**
   - The plugin experience should be clean, predictable, and friendly for Java developers.

6. **Extensible architecture**
   - v1 must leave clear extension points for controller scanning, service scanning, and governance/security features.

---

## High-level architecture

The project should be structured around three layers:

### 1. Input readers
Responsible for turning external input into a canonical model.

Examples:
- `OpenApiReader` (v1)
- `SpringControllerScanner` (future)
- `SpringServiceScanner` (future)

### 2. Canonical model
A framework-neutral internal representation of MCP-exposed capabilities.

Example concepts:
- `ToolDefinition`
- `InputSchema`
- `OutputSchema`
- `ExposurePolicy`
- `SecurityPolicy`
- `AuditPolicy`
- `RateLimitPolicy`
- `TransportDefinition`
- `GenerationMetadata`

### 3. Code generation layer
Responsible for generating Spring Boot MCP server source files and resources.

Example components:
- `ProjectScaffolder`
- `McpServerCodeGenerator`
- `ToolHandlerGenerator`
- `ApplicationPropertiesGenerator`
- `PomGenerator` or `PomFragmentGenerator`
- `READMEGenerator`

---

## Suggested Maven module structure

Use a multi-module Maven project from the beginning.

### Root project
- artifact: `spring-mcp-generator`
- packaging: `pom`

### Modules

#### `spring-mcp-generator-core`
Contains:
- canonical model
- shared configuration model
- validation abstractions
- generator contracts

#### `spring-mcp-generator-openapi`
Contains:
- OpenAPI parsing
- mapping from OpenAPI to canonical model

#### `spring-mcp-generator-codegen`
Contains:
- Java/Spring code generation logic
- templates or source rendering utilities
- output project/file structure logic

#### `spring-mcp-generator-maven-plugin`
Contains:
- Maven plugin goals
- plugin parameter binding
- orchestration across modules

#### `examples/openapi-petstore-demo` or similar
Contains:
- minimal demo input and/or generated sample output

Optional later:
- `spring-mcp-generator-scanner-springmvc`
- `spring-mcp-generator-security`
- `spring-mcp-generator-test-support`

---

## v1 user workflow

The first version should support this workflow:

1. User has `openapi.yaml`
2. User optionally has `mcp-generator.yaml`
3. User runs Maven goal
4. Generator validates input
5. Generator maps OpenAPI to canonical model
6. Generator produces a Spring Boot MCP server project or generated source set
7. User can build and run the generated project

---

## v1 input format

### Required input
- OpenAPI 3.x file, for example `openapi.yaml`

### Optional input
- generator override file, for example `mcp-generator.yaml`

The override file exists to capture MCP-specific or generation-specific behavior that is not naturally modeled in OpenAPI.

### Example `mcp-generator.yaml`

```yaml
generator:
  basePackage: dev.markozivkovic.generated
  artifactId: order-mcp-server
  projectName: Order MCP Server
  description: Generated MCP server for Order API

mcp:
  server:
    name: order-mcp-server
    version: 0.1.0

  tools:
    - operationId: createOrder
      enabled: true
      exposedName: create_order
      description: Create a new order
      tags:
        - orders
        - write
      security:
        authenticated: true
      audit:
        enabled: true
        maskFields:
          - creditCardNumber
      rateLimit:
        requestsPerMinute: 30

    - operationId: deleteOrder
      enabled: false
```

---

## Canonical model design guidance

Design the canonical model so it is independent from OpenAPI-specific terminology where practical.

### Example conceptual classes

#### `GeneratorProjectSpec`
Represents project-level generation settings.

Fields may include:
- `groupId`
- `artifactId`
- `version`
- `basePackage`
- `projectName`
- `description`

#### `McpServerSpec`
Represents the server being generated.

Fields may include:
- `name`
- `version`
- `tools`
- `transport`

#### `ToolDefinition`
Represents one MCP tool.

Fields may include:
- `operationId`
- `toolName`
- `description`
- `inputSchema`
- `outputSchema`
- `httpMethod`
- `path`
- `enabled`
- `tags`
- `securityPolicy`
- `auditPolicy`
- `rateLimitPolicy`

The exact names can differ, but the design must make later input readers easy to add.

---

## v1 generation scope

The first implementation should generate enough code to be genuinely useful, but not try to solve everything.

### Must generate
- Maven project structure for generated server
- `pom.xml`
- Spring Boot application class
- MCP tool registration/configuration classes
- tool handler classes mapped from selected OpenAPI operations
- client/service abstraction for invoking the target HTTP API
- configuration properties for base URL and timeouts
- basic README for the generated output
- application configuration file

### Good to generate if simple
- request/response DTOs needed by handlers
- package-by-feature structure for tools
- logging configuration skeleton

### Do not overcomplicate v1 with
- custom UI
- persistent audit storage
- dynamic policy engine
- full-blown auth implementation

---

## Tool mapping rules for v1

Codex should follow these initial rules unless a better implementation detail is needed.

1. Each OpenAPI operation with a stable `operationId` can become one MCP tool.
2. Only operations explicitly enabled should be generated if overrides are present.
3. If no overrides are present, generate tools for all suitable operations.
4. MCP tool names should default to `operationId`, with optional override by `exposedName`.
5. Operation summary/description should be used as the default MCP tool description.
6. Path/query/body parameters should be mapped into tool input schema.
7. Unsupported or ambiguous schemas should fail with a clear validation error, not silent partial generation.

---

## Security/governance posture for v1

Do not try to implement enterprise security fully in the first pass, but make room for it in the model and generated code.

### v1 security/governance features
- ability to enable or disable tools individually
- ability to attach metadata for authenticated access requirement
- ability to attach audit metadata
- ability to attach rate limit metadata
- generated extension points where future enforcement can be plugged in
- clear TODO markers or interfaces for future policy enforcement

### Important
For v1, it is acceptable if some policies are represented in configuration/model and reflected in generated code structure without full enforcement yet.

The point is to establish the architecture correctly.

---

## Maven plugin DX requirements

The Maven plugin is one of the key differentiators of the project.

### Initial goals to implement

#### `generate`
Main goal.
- reads input files
- validates configuration
- generates output

#### `validate`
- validates OpenAPI input
- validates generator config
- validates mapping into canonical model
- prints clear errors

#### `dry-run`
- parses and validates input
- shows what would be generated
- does not write files

### Optional early goal
#### `diff`
- compares existing generated output with newly computed output
- can come later if too complex for first iteration

### Plugin configuration example

```xml
<plugin>
  <groupId>dev.markozivkovic</groupId>
  <artifactId>spring-mcp-generator-maven-plugin</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <configuration>
    <inputSpec>${project.basedir}/openapi.yaml</inputSpec>
    <generatorConfig>${project.basedir}/mcp-generator.yaml</generatorConfig>
    <outputDirectory>${project.build.directory}/generated-mcp-server</outputDirectory>
  </configuration>
</plugin>
```

---

## Recommended package naming

For generator modules, prefer package names under:

- `dev.markozivkovic.springmcpgenerator.core`
- `dev.markozivkovic.springmcpgenerator.openapi`
- `dev.markozivkovic.springmcpgenerator.codegen`
- `dev.markozivkovic.springmcpgenerator.maven`

For generated output, default package should be configurable, for example:

- `dev.markozivkovic.generated.orders`

---

## Output structure for generated project

A reasonable generated project structure may look like:

```text
src/main/java/.../OrderMcpServerApplication.java
src/main/java/.../config/McpServerConfiguration.java
src/main/java/.../tools/CreateOrderToolHandler.java
src/main/java/.../tools/GetOrderToolHandler.java
src/main/java/.../client/OrderApiClient.java
src/main/java/.../model/...
src/main/resources/application.yml
README.md
pom.xml
```

Keep output structure easy to inspect.

---

## Validation requirements

Validation quality matters a lot.

Codex should prioritize:
- clear error messages
- fail-fast behavior on unsupported inputs
- line-of-responsibility separation between config validation and mapping validation
- no silent dropping of operations without explanation

Examples of validation failures:
- missing OpenAPI file
- unsupported OpenAPI version
- duplicate tool names
- missing `operationId` where required
- invalid override references to unknown operations

---

## Coding guidelines

- Use modern Java style appropriate for the selected baseline version.
- Prefer clean, testable classes.
- Avoid giant god classes.
- Keep module boundaries clear.
- Use interfaces only where they provide real extension value.
- Write meaningful Javadoc on public APIs.
- Favor composition over inheritance.
- Keep generated code deterministic.

---

## Testing requirements for first iteration

At minimum, include:

1. Unit tests for OpenAPI to canonical model mapping
2. Unit tests for generator config parsing
3. Unit tests for file generation logic
4. Integration-style test that runs the Maven plugin on a sample OpenAPI and verifies generated files exist

If possible, also add:
- snapshot-like tests for generated output structure
- validation failure tests

---

## Documentation requirements for first iteration

The repository should quickly become understandable to new users.

### Root `README.md` should include
- what the project does
- why it exists
- quick start
- example plugin config
- example `mcp-generator.yaml`
- current status: experimental / early stage
- roadmap

### Additional docs to create early
- `docs/architecture.md`
- `docs/roadmap.md`
- `docs/configuration.md`

---

## First implementation milestone

The first milestone should be intentionally small but real.

### Milestone 1 definition
A developer can:
- build the project
- run the Maven plugin `generate`
- provide a small OpenAPI file
- receive a generated Spring Boot MCP server skeleton
- inspect generated tool handlers for at least a few operations

This is more important than implementing many advanced options.

---

## First feature set to implement now

Codex should implement these first, in this order:

### 1. Bootstrap the repository structure
- root parent `pom.xml`
- multi-module project setup
- Java version and dependency management
- Checkstyle/Spotless only if easy; do not over-focus on tooling initially

### 2. Implement core canonical model
- project spec classes
- server spec classes
- tool definition classes
- policy placeholder classes

### 3. Implement OpenAPI reader module
- load OpenAPI file
- map operations to canonical model
- basic validation

### 4. Implement code generation module
- generate Maven project skeleton
- generate Spring Boot application class
- generate MCP configuration and tool handler stubs
- generate basic README and application config

### 5. Implement Maven plugin module
- `generate`
- `validate`
- `dry-run`

### 6. Add example and tests
- one minimal OpenAPI example
- one sample override config
- tests proving generation works

---

## Explicit future roadmap hooks

The codebase should be designed so these can be added later without major rewrites:

### Future input sources
- Spring `@RestController` scanning
- service layer scanning
- springdoc/OpenAPI extraction from existing apps

### Future governance/security
- allow/deny tool policies
- policy enforcement interceptors
- audit logging implementation
- rate limit enforcement
- auth strategy integration
- secret masking

### Future DX
- `diff` goal
- incremental regeneration
- merge-safe generation markers
- starter archetypes

---

## Constraints Codex must respect

- Do not add unnecessary frameworks.
- Do not build a huge runtime abstraction layer unless needed.
- Do not over-engineer v1.
- Keep the generated code human-readable.
- Keep the architecture extensible.
- Optimize for a strong first OSS impression.

---

## Initial versioning suggestion

- Start with `0.1.0-SNAPSHOT`
- Treat the first release as experimental

---

## Final instruction to Codex

Build the first working version of `spring-mcp-generator` as a clean multi-module Maven project under groupId `dev.markozivkovic`, with OpenAPI-first input, a canonical internal model, Maven plugin DX, and inspectable generated Spring Boot MCP server output. Prioritize a real working generator over advanced future features, but leave clear extension points for controller scanning, service scanning, and production-grade governance/security.

