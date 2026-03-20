# Getting Started

Use this guide if you want first success quickly.

If you are new to the project, start with the OpenAPI flow. It is the most mature path in the current codebase.

## Prerequisites

- Java 17
- Maven 3.9+
- Git

Check locally:

```bash
java -version
mvn -version
```

## 1) Build the project

From repository root:

```bash
mvn clean test
```

## 2) Generate your first MCP server project (OpenAPI example)

This command uses the sample files under `examples/minimal-order-api`:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

## 3) Inspect generated output

Look at:

- `target/generated-mcp-server/pom.xml`
- `target/generated-mcp-server/src/main/java/...`
- `target/generated-mcp-server/src/main/resources/application.yml`
- `target/generated-mcp-server/src/main/resources/governance-manifest.json`

The generated project is plain Spring Boot code and templates, intended to be readable and editable.

## 4) Build the generated project

```bash
mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml
```

## What to do next

- Fast external evaluation path: [Evaluation guide](evaluation-guide.md)
- Learn input-specific details:
  - [OpenAPI flow](openapi-flow.md)
  - [Controller flow](controller-flow.md)
  - [Service flow](service-flow.md)
- Learn config and overrides: [Configuration](configuration.md)
- Learn incremental/merge-safe behavior: [Regeneration](regeneration.md)
- If something fails unexpectedly, check [Troubleshooting](troubleshooting.md)

## Common beginner mistakes

1. Wrong input path.
- For OpenAPI flow, `springMcp.inputSpec` must point to an existing OpenAPI 3.x file.

2. Running scan goals from a multi-module reactor root without module selection.
- Set `-DspringMcp.inputModule=<moduleName>` or provide explicit scan path.

3. Expecting unsupported schema/patterns to silently pass.
- The project fails fast for unsupported shapes and reports why.

4. Forgetting that `plan-regeneration*` goals do not write files.
- Use `generate*` goals to apply changes.

5. Expecting enterprise governance integrations out of the box.
- Generated defaults are local/practical, with Spring extension hooks for custom integrations.
