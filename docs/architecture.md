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
  - project skeleton rendering/writing
- `spring-mcp-generator-maven-plugin`
  - `generate`, `validate`, `dry-run`
  - orchestration and Maven-facing UX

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
