# Spring MCP Generator

Spring MCP Generator is a Maven-first code generator that turns OpenAPI 3.x specifications into inspectable Spring Boot MCP server skeletons.

Status: experimental (`0.1.0-SNAPSHOT`).

## Why this exists

Most teams already have REST APIs with OpenAPI contracts. This project helps map those operations into MCP tools while keeping generated Java/Spring code readable and customizable.

## Current milestone (Milestone 1)

Implemented in this repository:
- multi-module Maven architecture
- OpenAPI-first input reader
- canonical internal model decoupled from OpenAPI classes
- deterministic Spring Boot skeleton generation
- FreeMarker (`.ftl`) template-driven text file generation
- Maven plugin goals: `generate`, `validate`, `dry-run`

Not implemented yet:
- scanning `@RestController` classes
- scanning service-layer methods
- enterprise-grade policy enforcement (extension points only)

## Module layout

- `spring-mcp-generator-core`: canonical model and shared contracts
- `spring-mcp-generator-openapi`: OpenAPI/config parsing and mapping
- `spring-mcp-generator-codegen`: Spring Boot skeleton generation
- `spring-mcp-generator-maven-plugin`: Maven plugin goals
- `examples/minimal-order-api`: sample OpenAPI and optional generator config

## Generation template policy

Generated text-based output files (XML, YAML, Markdown, Java source, properties/config) are rendered from FreeMarker templates in `spring-mcp-generator-codegen/src/main/resources/templates`.
Java generation code prepares explicit template models and file paths, while output text structure lives in `.ftl` templates.

## Quick start

1. Build the generator:

```bash
mvn clean test
```

2. Run generation using sample files:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

3. Validate without writing files:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:validate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

4. Preview generated files only:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:dry-run \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

## Plugin configuration example

```xml
<plugin>
  <groupId>dev.markozivkovic</groupId>
  <artifactId>spring-mcp-generator-maven-plugin</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <configuration>
    <inputSpec>${project.basedir}/openapi.yaml</inputSpec>
    <generatorConfig>${project.basedir}/mcp-generator.yaml</generatorConfig>
    <outputDirectory>${project.build.directory}/generated-mcp-server</outputDirectory>
    <generatedBasePackage>dev.markozivkovic.generated.orders</generatedBasePackage>
  </configuration>
</plugin>
```

## Example `mcp-generator.yaml`

See [`examples/minimal-order-api/mcp-generator.yaml`](examples/minimal-order-api/mcp-generator.yaml).

## Docs

- [`docs/architecture.md`](docs/architecture.md)
- [`docs/configuration.md`](docs/configuration.md)
- [`docs/roadmap.md`](docs/roadmap.md)
