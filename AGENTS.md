# AGENTS.md

This repository contains the open source project **Spring MCP Generator**.

## Project identity

- **Group ID:** `dev.markozivkovic`
- **Root artifact ID:** `spring-mcp-generator`
- **Language:** Java
- **Build tool:** Maven
- **License:** Apache License 2.0

## Mission

Build a **Maven-first generator and analysis tool** that turns **OpenAPI specifications** and **existing Spring applications** into **production-ready Spring Boot MCP server code**.

The project supports multiple input modes while preserving:

- a shared canonical model
- readable generated code
- Maven-first developer experience
- safe, incremental evolution
- practical governance/security controls

---

## Source of truth

Before making changes, always read and follow:

- `spring_mcp_generator_codex_brief.md`

That file is the main product and architecture specification.

If this file and another local instruction conflict, prefer the brief unless the newer instruction is more specific to the current task.

---

## Product principles

1. **OpenAPI-first foundation**
   - OpenAPI remains a first-class input mode.
   - New capabilities must not regress the OpenAPI-based flow.

2. **Spring-native expansion**
   - The project also supports Spring-native analysis and generation from controllers and services.
   - These flows should reuse shared architecture wherever practical.

3. **Canonical model internally**
   - Do not couple the generator directly to OpenAPI classes, Spring MVC reflection details, or service scanning details across the whole codebase.
   - Map external inputs into an internal canonical model first.

4. **Inspectable generated code**
   - Generate normal, readable Java/Spring source files.
   - Avoid black-box runtime magic unless there is a strong technical reason.

5. **Maven plugin DX matters**
   - This project should feel natural to Java/Maven developers.
   - Plugin UX is a core differentiator.

6. **Safe evolution**
   - Keep architecture extensible for:
     - additional Spring-native capabilities
     - richer governance/security behavior
     - better regeneration workflows
     - stronger enterprise/project-layout support

7. **Do not over-engineer**
   - Prefer a small correct milestone over oversized abstraction-heavy design.

---

## Current supported input modes

The project currently supports or actively evolves around these input modes:

- OpenAPI 3.x input
- Spring `@RestController` analysis/generation
- Spring `@Service` analysis/generation

All of these should converge through a shared canonical model where practical.

---

## Current supported capability areas

The project currently includes or actively supports work in these areas:

- OpenAPI validation / dry-run / generation
- controller analysis
- controller-based generation
- service analysis
- service-based generation
- governance/security metadata per tool
- override/config DSL
- runtime governance/security enforcement hooks or behavior
- model/schema export from analysis
- generated governance/export artifacts where implemented
- generated-project smoke-test fixtures
- incremental regeneration / diff-aware generation
- dedicated regeneration planning/diff workflows where implemented
- merge-safe generation
- multi-module Maven support
- incremental OpenAPI and Spring-native compatibility expansion

This means the project is no longer only a “future-ready OpenAPI v1 skeleton”.
It is a broader Spring MCP generation tool with multiple analysis and generation paths.

---

## Current Maven plugin goals

The Maven plugin is a first-class deliverable.

Expected goals include at least:

- `generate`
- `validate`
- `dry-run`
- `analyze-controllers`
- `generate-from-controllers`
- `analyze-services`
- `generate-from-services`

If dedicated diff/planning goals or additional goal variants exist in the repository, keep them coherent with this Maven-first UX.

When working on plugin tasks:

- keep plugin parameters explicit and understandable
- use sensible defaults
- print useful logs/errors
- make local execution straightforward
- preserve backward compatibility where practical
- avoid surprising behavior in multi-module or regeneration scenarios

---

## Current scope

Implement and improve these capabilities:

- parse OpenAPI 3.x input
- parse and apply generator configuration / override configuration
- map all supported input modes into a canonical model
- generate Spring Boot MCP server output
- support analysis-first workflows for existing Spring applications
- support governance/security metadata through the model and generated output
- support generated/exported governance/runtime inventory artifacts where implemented
- support safe regeneration workflows
- support practical multi-module Maven usage
- keep generated output human-readable and easy to inspect

---

## Non-goals for now

Do **not** implement these unless explicitly requested:

- support for non-Spring frameworks
- UI/dashboard features
- runtime bytecode instrumentation
- full external policy-engine integration
- full enterprise IAM platform integration
- highly dynamic policy scripting
- broad “platform” features unrelated to the generator core
- cross-build-system support beyond Maven unless explicitly requested
- large speculative abstractions without clear immediate value

You may leave extension points for future support.

---

## Repository structure expectations

The repository should remain a **multi-module Maven project**.

Core expected modules include:

- `spring-mcp-generator-core`
- `spring-mcp-generator-openapi`
- `spring-mcp-generator-codegen`
- `spring-mcp-generator-maven-plugin`

Additional modules are acceptable when they clearly improve boundaries, for example around:

- Spring MVC scanning
- service scanning
- runtime governance/security support
- test support
- shared annotations

Do not collapse everything into one giant module.
Do not introduce unnecessary module sprawl.

---

## Package naming

Use packages under:

- `dev.markozivkovic.springmcpgenerator.core`
- `dev.markozivkovic.springmcpgenerator.openapi`
- `dev.markozivkovic.springmcpgenerator.codegen`
- `dev.markozivkovic.springmcpgenerator.maven`

Additional package areas are acceptable if they align with actual repository modules and responsibilities.

Generated code package names should remain configurable.

---

## Coding guidelines

- Use clean, modern Java.
- Prefer small, testable classes.
- Avoid god classes.
- Keep module boundaries clear.
- Favor composition over inheritance.
- Use interfaces only when they provide real value.
- Keep generated output deterministic.
- Keep analysis results deterministic.
- Public APIs should have clear names and useful Javadoc when appropriate.
- Fail fast on invalid input.
- Do not silently ignore important mapping, scanning, override, validation, or generation issues.
- Prefer explicit supported/unsupported reporting over ambiguous implicit behavior.

---

## Canonical model guidance

The internal model should stay independent from OpenAPI-specific, controller-specific, and service-specific implementation details as much as possible.

Typical concepts may include:

- `GeneratorProjectSpec`
- `McpServerSpec`
- `ToolDefinition`
- `InputSchema`
- `OutputSchema`
- `SecurityPolicy`
- `AuditPolicy`
- `RateLimitPolicy`

Names can evolve, but the architecture should preserve this separation.

The canonical model should remain the main bridge between:

- OpenAPI input
- controller-derived input
- service-derived input
- override/config application
- generation
- governance/security behavior

Do not bypass the canonical model casually just because one input mode is easier to wire directly.

---

## Analysis and scanning rules

When implementing controller/service analysis:

- prefer readable, useful analysis output
- clearly distinguish supported vs unsupported cases
- do not silently skip important methods/endpoints
- provide explicit reasons for unsupported patterns
- derive tool names deterministically
- preserve a path toward canonical-model reuse where practical
- prefer conservative support classification over over-claiming support

Analysis output should help users understand:

- what was discovered
- what is supported
- what is unsupported
- why

---

## Generation rules

When implementing generation logic:

- prefer readable generated Java/Spring code
- generate stable file content
- keep file structure predictable
- make output easy for users to customize
- keep generated runtime behavior inspectable
- avoid destructive regeneration patterns unless explicitly designed and documented

Generated output should remain understandable across all supported input modes.

For the generator generally, output may include at least:

- generated `pom.xml`
- Spring Boot application class
- MCP server configuration/registration code
- handler/adaptor/wrapper classes for generated tools
- configuration/resources files
- supporting metadata/runtime classes where needed
- generated README or similar project guidance where applicable
- structured export/manifest artifacts where implemented

---

## Regeneration rules

The project supports more than one generation run over time.

When implementing regeneration behavior:

- prefer deterministic file comparison and update behavior
- avoid rewriting unchanged files unnecessarily
- make file ownership/management rules explicit
- keep merge-safe behavior understandable
- report added/changed/unchanged/skipped/conflicting files clearly
- do not silently overwrite likely user-edited files in surprising ways

Incremental and merge-safe behavior should improve developer trust, not reduce it.

---

## Governance and security rules

Governance/security support is part of the project scope.

When implementing governance/security features:

- keep metadata consistent through the canonical model
- keep override/config behavior deterministic
- keep generated enforcement readable and inspectable
- keep runtime integration hooks and export artifacts aligned with effective tool state where implemented
- do not claim runtime enforcement for behavior that is not actually implemented
- prefer explicit hook points and practical enforcement over fake enterprise complexity

Good first-class concepts may include:

- enabled/disabled tools
- exposed name overrides
- auth-required flags
- audit configuration
- field masking
- rate-limiting metadata
- classification/tags

---

## Validation rules

Validation quality is important.

Always provide clear errors for cases like:

- missing OpenAPI file
- invalid OpenAPI input
- unsupported schema shapes
- duplicate tool names
- missing required identifiers where applicable
- override config referencing unknown tools/operations
- invalid governance/security metadata
- invalid regeneration configuration
- invalid multi-module configuration
- ambiguous controller/service selection or mapping
- unsupported analysis/generation patterns

Do not silently drop operations, methods, metadata, or configuration.

If something is unsupported, fail clearly or explain the limitation in code/comments/tests/logs.

---

## Template rule

All generated text-based files should use FreeMarker `.ftl` templates by default.

This includes, whenever applicable:

- XML
- YAML
- Markdown
- Java source files
- properties/config files

Do not keep large generated file content inline in Java code using string concatenation, text blocks, `String.format`, `.formatted(...)`, or similar approaches unless there is a strong technical reason.

Prefer Java code to prepare a template model and let FTL templates define the output structure.

---

## Override/configuration rules

Configuration and override behavior are first-class usability concerns.

When implementing config/override behavior:

- keep the structure deterministic
- keep targeting rules clear
- avoid ambiguous matching
- validate unknown or conflicting references clearly
- make precedence rules explicit
- keep future extension possible without creating a complex policy language too early

If the repository supports an evolved override DSL, preserve clarity and backward compatibility where practical.

---

## Multi-module rules

The project supports practical Maven multi-module scenarios.

When implementing multi-module behavior:

- keep module/input/output resolution explicit
- prefer deterministic configuration over heuristic guessing
- preserve simple behavior for single-module users
- fail clearly on ambiguous module resolution
- keep generation output locations predictable

Do not introduce heavy multi-module abstractions unless they solve a real current problem.

---

## Testing rules

Every meaningful change should include appropriate tests.

Prioritize:

- unit tests for config parsing
- unit tests for canonical-model mapping
- unit tests for controller/service analysis behavior
- unit tests for override/governance behavior
- unit tests for regeneration and merge-safe behavior
- unit tests for multi-module resolution where relevant
- unit tests for runtime governance/security behavior where relevant
- integration-style tests for end-to-end generation flow
- smoke tests for generated project buildability

If a task changes analysis output, generator output, override behavior, regeneration behavior, or runtime behavior, update or add tests that verify the new behavior.

Do not leave major project behavior untested.

---

## Documentation rules

Keep docs updated when behavior changes.

Important docs may include:

- `README.md`
- `docs/architecture.md`
- `docs/roadmap.md`
- `docs/configuration.md`

When introducing a new feature or behavior, update documentation in the same change whenever practical, unless the task explicitly says documentation should be deferred.

If documentation is intentionally deferred, keep code/tests/logging clear enough that the behavior remains understandable.

---

## Build and verification

Before finishing work, always run the relevant Maven commands and verify the result.

Typical commands:

```bash
mvn clean test
mvn -q test
mvn clean verify
```

If only one module changed, module-scoped commands are acceptable, but full-repo verification is preferred before finishing larger tasks.

If build/test failures remain, clearly explain them.

---

## Implementation style for tasks

When given a task:

1. Inspect the repository and relevant files first.
2. Read `spring_mcp_generator_codex_brief.md` if the task touches architecture, scope, analysis, generation, runtime behavior, or configuration behavior.
3. Make a short implementation plan.
4. Implement the smallest correct version that satisfies the task.
5. Add or update tests.
6. Run tests/build.
7. Summarize:
   - what changed
   - what commands were run
   - what passed
   - what remains intentionally unimplemented

Do not ask unnecessary questions if reasonable assumptions can be made from the repo and brief.

---

## Priority order

When tradeoffs appear, prefer this order:

1. correctness
2. working build
3. clean architecture
4. test coverage
5. readable generated output
6. deterministic behavior
7. extensibility
8. extra features

---

## What success looks like

A good contribution in this repository usually means:

- it keeps the project aligned with the Spring MCP Generator product vision
- it preserves the canonical model architecture
- it improves or preserves Maven plugin usability
- it keeps generated code readable
- it keeps analysis output useful
- it adds or preserves tests
- it avoids unnecessary complexity
- it does not regress existing OpenAPI/controller/service flows

---

## Final note

This project should feel like a serious open source developer tool for Java/Spring teams.

Optimize for:

- clarity
- usefulness
- maintainability
- strong first impression
- practical incremental progress
- trust in generated and analyzed results