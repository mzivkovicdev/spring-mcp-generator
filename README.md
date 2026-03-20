# Spring MCP Generator

Spring MCP Generator is a Maven-first generator and analysis tool that maps OpenAPI specs and Spring application code into a shared canonical model, then generates readable Spring Boot MCP server projects.

Status: experimental (`0.1.0-SNAPSHOT`).

## What it does today

Supported input modes:
- OpenAPI 3.x
- Spring MVC `@RestController` scanning
- Spring `@Service` scanning

Supported Maven plugin goals:
- `generate`
- `validate`
- `dry-run`
- `plan-regeneration`
- `analyze-controllers`
- `generate-from-controllers`
- `plan-regeneration-from-controllers`
- `analyze-services`
- `generate-from-services`
- `plan-regeneration-from-services`

Implemented capability areas:
- canonical internal model decoupled from source-specific APIs
- deterministic OpenAPI/controller/service mapping to `ToolDefinition` and schema/policy records
- deterministic Spring Boot project generation via FreeMarker templates (`.ftl`)
- override/config DSL with validation (`mcp.tools`, `toolDefaults`, `toolOverrides`, `selection`)
- shared governance/security metadata (exposure, auth, audit, rate-limit, tags)
- generated runtime governance hooks (authorizer/audit/rate-limit/invocation orchestration)
- Spring-friendly default governance bean wiring with safe override hooks (`@ConditionalOnMissingBean`)
- generated governance manifest (`src/main/resources/governance-manifest.json`) with effective tool inventory
- deterministic analysis export for controllers/services (JSON)
- incremental regeneration with added/changed/unchanged/skipped reporting
- merge-safe generation with ownership/conflict reporting
- multi-module Maven execution with explicit module selection support
- generated-project smoke fixtures and integration-style verification

## Current positioning

OpenAPI remains the primary and most mature generation path.

Controller-driven and service-driven generation flows are implemented and route through the same canonical-model-to-codegen pipeline, with explicit supported/unsupported reporting and fail-fast validation for unsupported patterns.

## Module layout

- `spring-mcp-generator-core`: canonical model, shared contracts, override/config parsing and application
- `spring-mcp-generator-openapi`: OpenAPI parsing/validation and canonical mapping
- `spring-mcp-generator-scanner-springmvc`: Spring MVC scanning and canonical mapping
- `spring-mcp-generator-scanner-service`: Spring service scanning and canonical mapping
- `spring-mcp-generator-codegen`: deterministic Spring Boot MCP project generation
- `spring-mcp-generator-maven-plugin`: Maven goals and module-aware orchestration
- `examples/minimal-order-api`: sample OpenAPI + config input

## Quick start

1. Build and test:

```bash
mvn clean test
```

2. OpenAPI generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

2a. OpenAPI regeneration plan (no writes):

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

3. Controller analysis and generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=false

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-controllers"

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-controllers"
```

4. Service analysis and generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=false

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-services"

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration-from-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-services"
```

5. Build generated project:

```bash
mvn -q -DskipTests package -f "$(pwd)/target/generated-from-services/pom.xml"
```

## What is intentionally still limited

- no enterprise IAM/policy engine integration
- no distributed rate-limit or durable enterprise audit backend by default
- no non-Spring framework support

## Docs

- [`docs/architecture.md`](docs/architecture.md)
- [`docs/configuration.md`](docs/configuration.md)
- [`docs/roadmap.md`](docs/roadmap.md)
