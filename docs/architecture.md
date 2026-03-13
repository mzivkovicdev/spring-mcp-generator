# Architecture

## Overview

Spring MCP Generator uses a three-layer design:

1. Input readers
   - Current: `OpenApiCanonicalModelReader`
   - Foundation added: `SpringMvcCanonicalModelReader` with `SpringControllerScanner`
   - Foundation added: `SpringServiceCanonicalModelReader` with `ServiceMethodScanner`
   - Future: plugin-driven service scanning/generation workflow
2. Canonical model
   - Core model in `spring-mcp-generator-core`
   - Independent from OpenAPI classes
   - Shared governance/security metadata (`ExposurePolicy`, `SecurityPolicy`, `AuditPolicy`, `RateLimitPolicy`)
3. Code generation
   - `SpringBootMcpProjectGenerator` writes deterministic, inspectable files

## Module boundaries

- `spring-mcp-generator-core`
  - canonical model (`GeneratorSpec`, `ToolDefinition`, policies)
  - shared contracts (`CanonicalModelReader`, `ProjectGenerator`)
  - shared config parsing and override application (`GeneratorConfigParser`, `ToolOverrideApplier`)
- `spring-mcp-generator-openapi`
  - OpenAPI parsing/validation
  - optional `mcp-generator.yaml` parsing
  - mapping into canonical model
- `spring-mcp-generator-scanner-springmvc`
  - Spring MVC `@RestController` discovery (source or compiled inputs)
  - request-mapped method eligibility/validation
  - mapping discovered operations into canonical `ToolDefinition` records
- `spring-mcp-generator-scanner-service`
  - Spring `@Service` discovery (source or compiled inputs)
  - service method eligibility/validation
  - mapping discovered methods into canonical `ToolDefinition` records
- `spring-mcp-generator-codegen`
  - deterministic generation plan
  - FreeMarker-based template rendering (`src/main/resources/templates`)
  - project skeleton rendering/writing via explicit template models
- `spring-mcp-generator-maven-plugin`
  - `generate`, `validate`, `dry-run`, `analyze-controllers`, `analyze-services`, `generate-from-controllers`
  - orchestration and Maven-facing UX
  - integration verification path for generated-project buildability

## Buildable generated output

The generated output is treated as a real Spring Boot project:
- generated `pom.xml` has Spring Boot parent and required starter dependencies
- generated Java classes are package/import consistent and compile together
- generated tool handlers delegate to generated upstream HTTP client code
- generated upstream client wiring uses typed Spring configuration properties
- generated project can be built with Maven (`mvn package`)
- generated project can be started as a Spring Boot app skeleton (`mvn spring-boot:run`)

Automated verification includes integration-style generation tests, generated-project Maven build checks,
and practical outbound request verification using a lightweight mock HTTP server in generated-project tests.

## Generated runtime flow

1. MCP runtime calls a generated `ToolHandler`.
2. Handler executes governance hooks in generated `governance/` classes.
3. Handler delegates to generated `UpstreamApiClient` by `operationId`.
4. `UpstreamApiClient` maps canonical input fields to path/query/body request components.
5. `RestClient` performs outbound HTTP calls against `generated.upstream.base-url`.
6. Response payload is normalized into `Map<String, Object>` for tool output.

Current runtime delegation support targets practical CRUD-focused v1 patterns (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`) and fails fast for unsupported patterns.
Generated `application.yml` includes a governance marker (`generated.mcp.governance.enforcement-mode=basic-hooks`)
to make minimal runtime enforcement behavior explicit.

## Spring MVC Scanner + Generation Path

The scanner module now supports controller-driven generation while keeping OpenAPI-first as the primary path.

Current support includes:
- `@RestController` classes
- public methods with one supported mapping annotation (`@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`, `@PatchMapping`)
- path/query parameter extraction (`@PathVariable`, `@RequestParam`)
- request body extraction (`@RequestBody`) for supported body type shapes
- canonical mapping into `ToolDefinition`, `InputSchema`, and `OutputSchema`
- generation via Maven goal `generate-from-controllers`, reusing canonical-model to codegen flow

Current explicit limitations include:
- OpenAPI remains the main and fully supported generation input
- generated runtime request-body forwarding is limited to `POST`, `PUT`, and `PATCH`
- no `@Controller`-first view/controller scanning path
- service scanning is a separate foundation module and not part of the controller-generation goal
- clear failures for unsupported patterns such as ambiguous mappings, multipart `@RequestPart`, and unsupported generic signatures
- governance/security runtime behavior is intentionally minimal (default authorizer/audit/rate-limit hooks, no policy engine)

## Service Scanner Foundation Path

Service scanning is now available as a programmatic foundation module.

Current support includes:
- `@Service` class discovery
- public non-static method discovery
- canonical mapping into `ToolDefinition`, `InputSchema`, and `OutputSchema`
- explicit supported/unsupported analysis report structure
- source (`.java`) and compiled (`.class`) scan modes
- Maven plugin analysis goal `analyze-services` with deterministic JSON report export

Current explicit limitations include:
- no service-driven generation path wired yet
- unsupported async/reactive method signatures
- unsupported ambiguous overloaded method identities (same class + method name)
- unsupported infrastructure-oriented parameter types

## Extension points (intentionally left for later)

- additional input readers:
  - service-driven generation workflow integration
- governance/security runtime enforcement:
  - framework-integrated auth strategies
  - persistent/distributed audit sinks
  - distributed rate limiting enforcement
- advanced DX:
  - diff goal
  - merge-safe regeneration strategy

## Template-first generation rule

Generated text files should use FreeMarker `.ftl` templates by default.
Keep business/mapping logic in Java and keep output layout in templates.
Avoid adding new large inline text blocks (`.formatted`, `String.format`, manual concatenation) for generated files unless there is a strong technical reason.
