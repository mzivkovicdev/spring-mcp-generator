# Spring MCP Generator Codex Brief

## Product intent

Spring MCP Generator is a Maven-first generator and analysis tool that maps OpenAPI and Spring application inputs
into a shared canonical model and generates readable Spring Boot MCP server projects.

The core goals are:

- OpenAPI-first foundation with no regressions in existing OpenAPI flows
- Spring-native analysis and generation support for controllers and services
- deterministic canonical-model mapping across all supported input modes
- inspectable generated code with template-first generation
- practical Maven plugin UX with safe regeneration workflows

## Current input modes

- OpenAPI 3.x
- Spring MVC `@RestController` scanning
- Spring `@Service` scanning

All input modes should converge through the same canonical model (`GeneratorSpec`, `ToolDefinition`, schema/policy records)
before code generation.

## Current Maven goals

- `generate`
- `validate`
- `dry-run`
- `analyze-controllers`
- `generate-from-controllers`
- `analyze-services`
- `generate-from-services`

## Architecture constraints

1. Keep the canonical model isolated from source-specific implementation details.
2. Preserve deterministic behavior in mapping, generation, and analysis exports.
3. Keep generated output readable and template-driven via FreeMarker `.ftl`.
4. Prefer explicit validation errors over silent fallback when behavior is ambiguous or unsupported.
5. Reuse shared override/config and governance metadata paths across all input modes.

## Governance/security baseline

Per-tool metadata should remain consistent across input modes:

- enablement/exposure
- auth-required
- audit settings including `maskFields`
- rate-limit metadata
- tags/classification

Generated runtime should enforce a practical subset of governance behavior through clear extension points.

## Regeneration and project layout expectations

- support incremental and merge-safe regeneration
- preserve deterministic ownership behavior for protected vs managed files
- support practical Maven multi-module execution with explicit module selection

## Delivery principles

- implement the smallest safe increment first
- avoid speculative architecture
- maintain backward compatibility where practical
- add tests for each meaningful behavior change
