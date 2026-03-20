# Architecture

## Overview

Spring MCP Generator follows a three-layer architecture:

1. Input readers/scanners
   - `OpenApiCanonicalModelReader`
   - `SpringMvcCanonicalModelReader` + `SpringControllerScanner`
   - `SpringServiceCanonicalModelReader` + `ServiceMethodScanner`
2. Canonical model (`spring-mcp-generator-core`)
   - `GeneratorSpec`, `GeneratorProjectSpec`, `McpServerSpec`, `ToolDefinition`
   - shared schema and governance metadata (`InputSchema`, `OutputSchema`, `ExposurePolicy`, `SecurityPolicy`, `AuditPolicy`, `RateLimitPolicy`)
3. Generation and plugin orchestration
   - `SpringBootMcpProjectGenerator` (deterministic plan + template rendering)
   - Maven plugin mojos for analysis/generation workflows

The key rule is that all input modes map into the same canonical model before generation.

## Module boundaries

- `spring-mcp-generator-core`
  - canonical model
  - reader/generator contracts
  - override/config parsing and deterministic override application
- `spring-mcp-generator-openapi`
  - OpenAPI parsing + validation
  - mapping OpenAPI operations into canonical tools
- `spring-mcp-generator-scanner-springmvc`
  - Spring MVC controller scanning (source or compiled)
  - supported/unsupported operation analysis
  - controller-derived canonical mapping
- `spring-mcp-generator-scanner-service`
  - Spring service scanning (source or compiled)
  - exposed/not-exposed/unsupported method analysis
  - service-derived canonical mapping
- `spring-mcp-generator-codegen`
  - FreeMarker-driven output rendering
  - deterministic generated project structure and contents
- `spring-mcp-generator-maven-plugin`
  - goals: `generate`, `validate`, `dry-run`, `plan-regeneration`, `analyze-controllers`, `generate-from-controllers`, `plan-regeneration-from-controllers`, `analyze-services`, `generate-from-services`, `plan-regeneration-from-services`
  - module-aware path resolution and regeneration behavior

## Input flows

### OpenAPI flow

`inputSpec` -> `OpenApiCanonicalModelReader` -> canonical `GeneratorSpec` -> `SpringBootMcpProjectGenerator`

### Controller flow

controller scan path (`.java` / `.class`) -> `SpringControllerScanner` -> `SpringMvcCanonicalModelReader` -> canonical `GeneratorSpec` -> generator

### Service flow

service scan path (`.java` / `.class`) -> `ServiceMethodScanner` -> `SpringServiceCanonicalModelReader` -> canonical `GeneratorSpec` -> generator

For overloaded controller/service methods, scanners keep deterministic operation identity by suffixing overloaded method names with
parameter-type signatures (for example `OrdersService.find__java_lang_string`), while non-overloaded methods keep the existing
`ClassName.methodName` identity.

All three generation flows use the same override/governance application pipeline from core config components.

## Override and governance flow

1. `GeneratorConfigParser` parses `mcp-generator.yaml`.
2. `ToolOverrideApplier` validates references/selectors and applies deterministic precedence:
   - base discovered tool
   - `toolDefaults`
   - `toolOverrides.byToolName`
   - `toolOverrides.byOperationId`
3. Selection and enablement are enforced.
4. Validation fails on unknown selectors, invalid names, duplicate resulting tool names, invalid audit/rate-limit values, and unknown mask fields.

Governance metadata is preserved across input modes and propagated to generated runtime hooks.

## Generated runtime flow

1. Generated tool handler receives invocation.
2. Governance checks/hooks run (exposure, auth, audit, rate-limit).
3. Handler delegates to generated `UpstreamApiClient` by operation.
4. Client maps canonical input fields to HTTP path/query/body and calls upstream via `RestClient`.
5. Response is normalized for MCP tool output.

Current generated governance runtime is practical and inspectable, not a full enterprise policy engine.
Default authorizer/rate-limit/audit beans are generated with conditional wiring so Spring applications can replace them with project-specific implementations cleanly.
Generated projects also include a deterministic governance manifest (`src/main/resources/governance-manifest.json`) derived from effective post-override canonical tool definitions.

## Regeneration and multi-module behavior

- Incremental generation tracks added/changed/unchanged/skipped/conflict file states.
- Merge-safe mode distinguishes managed vs protected files and reports conflicts explicitly.
- Dedicated planning goals (`plan-regeneration*`) reuse the same incremental/merge-safe classification path without writing files.
- Planning behavior respects `overwriteChangedFiles`, so changed files are classified as `SKIPPED` when overwrite is disabled.
- Maven plugin supports module-aware execution via `springMcp.inputModule` / `springMcp.outputModule`.
- When run from a reactor root with multiple modules, scan goals fail clearly on ambiguous module selection unless module/path is provided explicitly.

## Analysis export

Analysis goals emit deterministic JSON export (`analysis-export-v1`):
- controller analysis: operation status (`SUPPORTED` / `UNSUPPORTED`)
- service analysis: method status (`EXPOSED` / `NOT_EXPOSED` / `UNSUPPORTED`)

Exports include source summaries, operation/method metadata, canonical schema details, and governance metadata for supported/exposed tools.

## Template-first generation

Generated text files are rendered from FreeMarker templates in `spring-mcp-generator-codegen/src/main/resources/templates`.

Java code prepares template models and file ownership metadata; template files define output layout.
