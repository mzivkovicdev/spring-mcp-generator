# Architecture

## Overview

Spring MCP Generator uses a three-layer design:

1. Input readers
   - Current: `OpenApiCanonicalModelReader`
   - Future: controller/service scanners
2. Canonical model
   - Core model in `spring-mcp-generator-core`
   - Independent from OpenAPI classes
3. Code generation
   - `SpringBootMcpProjectGenerator` writes deterministic, inspectable files

## Module boundaries

- `spring-mcp-generator-core`
  - canonical model (`GeneratorSpec`, `ToolDefinition`, policies)
  - shared contracts (`CanonicalModelReader`, `ProjectGenerator`)
- `spring-mcp-generator-openapi`
  - OpenAPI parsing/validation
  - optional `mcp-generator.yaml` parsing
  - mapping into canonical model
- `spring-mcp-generator-codegen`
  - deterministic generation plan
  - FreeMarker-based template rendering (`src/main/resources/templates`)
  - project skeleton rendering/writing via explicit template models
- `spring-mcp-generator-maven-plugin`
  - `generate`, `validate`, `dry-run`
  - orchestration and Maven-facing UX
  - integration verification path for generated-project buildability

## Buildable generated output

The generated output is treated as a real Spring Boot project skeleton:
- generated `pom.xml` has Spring Boot parent and required starter dependencies
- generated Java classes are package/import consistent and compile together
- generated project can be built with Maven (`mvn package`)
- generated project can be started as a Spring Boot app skeleton (`mvn spring-boot:run`)

Automated verification includes integration-style generation tests and generated-project Maven build checks.

## Extension points (intentionally left for later)

- additional input readers:
  - Spring `@RestController` scanner
  - service-layer scanner
- governance/security runtime enforcement:
  - auth interceptors
  - audit sinks
  - rate limiting enforcement
- advanced DX:
  - diff goal
  - merge-safe regeneration strategy

## Template-first generation rule

Generated text files should use FreeMarker `.ftl` templates by default.
Keep business/mapping logic in Java and keep output layout in templates.
Avoid adding new large inline text blocks (`.formatted`, `String.format`, manual concatenation) for generated files unless there is a strong technical reason.
