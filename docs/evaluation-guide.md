# Evaluation Guide

Use this guide if you want to evaluate Spring MCP Generator quickly as an external Java/Spring developer.

## What to try first

Start with the OpenAPI flow (`examples/minimal-order-api`).

- Why first: it is the primary and most mature path.
- Expected time to first success: about 10-15 minutes on a clean machine.

## Quick evaluation path

1. Build and verify the repository:

```bash
mvn -B clean verify
```

2. Generate from the minimal OpenAPI example:

```bash
RELEASE_VERSION=1.0.0

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

3. Build the generated project:

```bash
mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml
```

## What generated output should look like

In `target/generated-mcp-server` expect:

- standard Spring Boot project structure (`pom.xml`, `src/main/java`, `src/main/resources`)
- generated tool handlers and registration/configuration classes
- governance runtime hook contracts
- `src/main/resources/governance-manifest.json` with effective post-override tool state

## Next checks for deeper evaluation

- Try `examples/advanced-order-api` for richer OpenAPI and governance overrides.
- Try `examples/controller-order-api` to evaluate Spring MVC scanning behavior.

## Controller/service limitations to know up front

Before evaluating controller/service flows, assume conservative subset support:

- unsupported mapping/type patterns fail clearly (they are not silently ignored)
- run analysis goals first (`analyze-controllers`, `analyze-services`) before generation
- use `-DspringMcp.failOnUnsupported=false` only for exploratory analysis
