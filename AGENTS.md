# AGENTS.md

This repository contains the open source project **Spring MCP Generator**.

## Project identity

- **Group ID:** `dev.markozivkovic`
- **Root artifact ID:** `spring-mcp-generator`
- **Language:** Java
- **Build tool:** Maven
- **License:** Apache License 2.0

## Mission

Build a **Maven-first code generator** that turns **OpenAPI specifications** into **production-ready Spring Boot MCP server code**.

The project must be designed so it can later support:

- scanning existing Spring `@RestController` classes
- scanning service-layer methods
- production-grade security and governance features

## Source of truth

Before making changes, always read and follow:

- `spring_mcp_generator_codex_brief.md`

That file is the main product and architecture specification.

If this file and another local instruction conflict, prefer the brief unless the newer instruction is more specific to the current task.

---

## Product principles

1. **OpenAPI-first in v1**
   - The first version must take an OpenAPI 3.x file as input.

2. **Canonical model internally**
   - Do not couple the generator directly to OpenAPI classes across the whole codebase.
   - Map external inputs into an internal canonical model first.

3. **Inspectable generated code**
   - Generate normal, readable Java/Spring source files.
   - Avoid black-box runtime magic.

4. **Maven plugin DX matters**
   - This project should feel natural to Java/Maven developers.
   - Plugin UX is a core differentiator.

5. **Safe evolution**
   - Keep architecture extensible for future controller scanning, service scanning, and governance/security.

6. **Do not over-engineer**
   - Prefer a small working milestone over an oversized abstraction-heavy design.

---

## Current v1 scope

Implement and improve these capabilities first:

- parse OpenAPI 3.x input
- optionally parse `mcp-generator.yaml`
- map input into a canonical model
- generate a Spring Boot MCP server skeleton
- provide Maven plugin goals:
  - `generate`
  - `validate`
  - `dry-run`

Generated output should be human-readable and easy to inspect.

---

## Non-goals for now

Do **not** implement these unless explicitly requested:

- scanning `@RestController` classes
- scanning service-layer methods
- full enterprise security enforcement
- advanced policy engine
- UI/dashboard
- runtime bytecode instrumentation
- support for non-Spring frameworks
- broad “platform” features unrelated to the generator core

You may leave extension points for future support.

---

## Repository structure expectations

The repository should remain a **multi-module Maven project**.

Expected modules:

- `spring-mcp-generator-core`
- `spring-mcp-generator-openapi`
- `spring-mcp-generator-codegen`
- `spring-mcp-generator-maven-plugin`

Possible future modules:

- `spring-mcp-generator-scanner-springmvc`
- `spring-mcp-generator-security`
- `spring-mcp-generator-test-support`

Do not collapse everything into one giant module.

---

## Package naming

Use packages under:

- `dev.markozivkovic.springmcpgenerator.core`
- `dev.markozivkovic.springmcpgenerator.openapi`
- `dev.markozivkovic.springmcpgenerator.codegen`
- `dev.markozivkovic.springmcpgenerator.maven`

Generated code package names should be configurable.

---

## Coding guidelines

- Use clean, modern Java.
- Prefer small, testable classes.
- Avoid god classes.
- Keep module boundaries clear.
- Favor composition over inheritance.
- Use interfaces only when they provide real value.
- Keep generated output deterministic.
- Public APIs should have clear names and useful Javadoc when appropriate.
- Fail fast on invalid input.
- Do not silently ignore important mapping or generation issues.

---

## Canonical model guidance

The internal model should stay independent from OpenAPI-specific implementation details as much as possible.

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

---

## Generation rules

When implementing generation logic:

- prefer readable generated Java/Spring code
- generate stable file content
- keep file structure predictable
- make output easy for users to customize
- avoid destructive regeneration patterns unless explicitly designed and documented

For v1, generation should produce at least:

- generated `pom.xml`
- Spring Boot application class
- MCP server configuration/registration code
- handler stubs for generated tools
- configuration file
- generated project README

---

## Validation rules

Validation quality is important.

Always provide clear errors for cases like:

- missing OpenAPI file
- invalid OpenAPI input
- unsupported schema shapes
- duplicate tool names
- missing required `operationId`
- override config referencing unknown operations

Do not silently drop operations or configuration.

If something is unsupported, fail clearly or explain the limitation in code/comments/tests.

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

## Maven plugin rules

The Maven plugin is a first-class deliverable.

Expected goals:

- `generate`
- `validate`
- `dry-run`

When working on plugin tasks:

- keep plugin parameters explicit and understandable
- use sensible defaults
- print useful logs/errors
- make local execution straightforward

---

## Testing rules

Every meaningful change should include appropriate tests.

Prioritize:

- unit tests for config parsing
- unit tests for OpenAPI-to-canonical-model mapping
- unit tests for file generation logic
- integration-style tests for end-to-end generation flow

If a task changes generator output, update or add tests that verify the new behavior.

Do not leave major generator behavior untested.

---

## Documentation rules

Keep docs updated when behavior changes.

Important docs:

- `README.md`
- `docs/architecture.md`
- `docs/roadmap.md`
- `docs/configuration.md`

When introducing a new feature or behavior, update documentation in the same change whenever practical.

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
2. Read `spring_mcp_generator_codex_brief.md` if the task touches architecture, scope, or generation behavior.
3. Make a short implementation plan.
4. Implement the smallest correct version that satisfies the task.
5. Run tests/build.
6. Summarize:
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
6. extensibility
7. extra features

---

## What success looks like

A good contribution in this repository usually means:

- it keeps the project aligned with the OpenAPI-first generator vision
- it preserves the canonical model architecture
- it improves Maven plugin usability
- it keeps generated code readable
- it adds or preserves tests
- it avoids unnecessary complexity

---

## Final note

This project should feel like a serious open source developer tool for Java/Spring teams.

Optimize for:

- clarity
- usefulness
- maintainability
- strong first impression
- practical incremental progress