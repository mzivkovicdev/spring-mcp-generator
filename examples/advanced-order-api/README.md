# Advanced OpenAPI Example

This example demonstrates a richer OpenAPI-first generation flow than `minimal-order-api`.

## What it demonstrates

- multiple HTTP methods (`GET`, `POST`, `PATCH`, `DELETE`)
- path/query/header/requestBody input mapping
- nested request-body schema flattening
- governance defaults and per-operation overrides
- disabled operation filtering (`deleteOrderV2`)
- generated governance manifest with effective post-override tool state

## Run generation

```bash
RELEASE_VERSION=1.0.0

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/advanced-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/advanced-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-advanced-mcp-server"
```

## What output to expect

- generated project in `target/generated-advanced-mcp-server`
- `src/main/resources/governance-manifest.json` with `sourceType=openapi`
- 4 generated tools (one operation is intentionally disabled by override config)

Optional build check:

```bash
mvn -q -DskipTests package -f target/generated-advanced-mcp-server/pom.xml
```
