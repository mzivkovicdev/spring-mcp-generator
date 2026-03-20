# Architecture

Read this after `README.md` and `docs/getting-started.md`.

This document is for contributors who need to understand where to implement changes without breaking flow boundaries.

## System shape

Spring MCP Generator has three layers:

1. Input mapping layer (OpenAPI, controller scanner, service scanner)
2. Canonical model layer (`spring-mcp-generator-core`)
3. Generation/orchestration layer (codegen + Maven plugin)

The core rule: input-specific details end before generation starts. All flows generate from the same canonical model.

## Module boundaries

- `spring-mcp-generator-core`
  - canonical model (`GeneratorSpec`, `McpServerSpec`, `ToolDefinition`, schema/policy records)
  - shared contracts (`CanonicalModelReader`, `ProjectGenerator`)
  - config parsing and override application (`GeneratorConfigParser`, `ToolOverrideApplier`)

- `spring-mcp-generator-openapi`
  - OpenAPI parsing/validation
  - deterministic mapping to canonical tools

- `spring-mcp-generator-scanner-springmvc`
  - Spring MVC scanning (source or compiled)
  - supported/unsupported operation analysis
  - canonical mapping from controller methods

- `spring-mcp-generator-scanner-service`
  - service scanning (source or compiled)
  - exposed/not-exposed/unsupported method analysis
  - canonical mapping from service methods

- `spring-mcp-generator-codegen`
  - deterministic project planning and file generation
  - FreeMarker templates (`.ftl`) for generated text files

- `spring-mcp-generator-maven-plugin`
  - Maven goals and execution wiring
  - module-aware path resolution
  - incremental/merge-safe regeneration and planning

## Canonical model pipeline

All generation paths follow the same conceptual pipeline:

1. Read input (OpenAPI/controller/service).
2. Build canonical `GeneratorSpec`.
3. Parse and apply overrides/governance config.
4. Generate deterministic file plan.
5. Apply incremental/merge-safe write strategy (or preview in planning goals).

This keeps behavior consistent across input modes and reduces duplicated generation logic.

## Input-specific logic vs generation logic

Keep these concerns separate:

- Input modules decide what can be mapped and what is unsupported.
- Core config/override logic decides effective tool state.
- Codegen generates project files from the effective canonical tool set.

Do not add input-specific branching directly in templates unless truly unavoidable.

## Override and governance flow

`GeneratorConfigParser` reads `mcp-generator.yaml`, then `ToolOverrideApplier` applies deterministic precedence:

1. discovered base tool
2. `toolDefaults`
3. `toolOverrides.byToolName`
4. `toolOverrides.byOperationId`

Selection/include/exclude and validation run in the same flow.

Effective governance metadata is carried through canonical `ToolDefinition` and used by:

- generated runtime governance hooks
- generated `governance-manifest.json`

## Generated runtime (high level)

Generated runtime wiring is intentionally explicit:

1. tool handlers receive invocation input
2. governance hooks run (exposure/auth/audit/rate-limit)
3. handler delegates to `UpstreamApiClient`
4. client maps canonical fields to HTTP request parts
5. normalized output is returned

Default auth/audit/rate-limit beans are generated with Spring replacement hooks (`@ConditionalOnMissingBean`) so projects can plug in custom implementations.

## Analysis and export artifacts

Analysis goals (`analyze-controllers`, `analyze-services`) produce deterministic JSON reports (`analysis-export-v1`) from scanner output.

Generation goals produce source/resources and a deterministic governance inventory manifest (`governance-manifest-v1`) from effective canonical tool definitions.

## Regeneration and planning

The plugin uses an incremental comparison model with file status classification (`ADDED`, `CHANGED`, `UNCHANGED`, `SKIPPED`, `CONFLICT`).

Planning goals (`plan-regeneration*`) run the same classification path without writing files.

Merge-safe mode adds managed/protected ownership semantics to reduce accidental overwrite of user-edited files.

## Determinism expectations

Contributors should preserve:

- stable tool identity mapping
- stable ordering in generated outputs
- stable JSON/export structures
- explicit unsupported reporting instead of silent fallback behavior
