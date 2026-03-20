# OpenAPI Flow

Use this flow when your API contract is already defined in OpenAPI 3.x.

This is the primary and most mature generation path in the project.

## When to use it

Use OpenAPI flow if:

- your team maintains OpenAPI as the contract source of truth
- you want the best current coverage and stability in this project
- you want deterministic mapping from `operationId` to generated tools

## Input expectations

- OpenAPI version: 3.x
- each mapped operation must have `operationId`
- supported HTTP methods in current generated runtime: `GET`, `POST`, `PUT`, `PATCH`, `DELETE`
- supported parameter locations: path/query/header

The parser fails fast for unsupported schema or composition shapes.

## Main Maven goals

- `validate`: validate input and mapping assumptions
- `dry-run`: preview generation content without writing files
- `generate`: generate project files
- `plan-regeneration`: preview incremental changes against an existing output directory

## Minimal example

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

Useful validation-first variant:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:validate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

Additional richer example:

- `examples/advanced-order-api` demonstrates multiple methods, nested body flattening, and richer governance overrides.

## Output artifacts

Default output location: `target/generated-mcp-server` (or module-aware equivalent in multi-module builds).

Key artifacts:

- generated Spring Boot project source under `src/main/java`
- runtime config under `src/main/resources/application.yml`
- effective governance inventory under `src/main/resources/governance-manifest.json`

## Supported vs unsupported expectations

OpenAPI flow supports a practical subset with explicit errors for unsupported shapes. Examples of currently limited areas:

- complex polymorphism/discriminator-based composition
- unsupported `oneOf`/`anyOf` variants
- unsupported `allOf` conflict patterns
- unsupported parameter/content combinations

This behavior is intentional: deterministic generation over implicit guesswork.

## Troubleshooting

1. `Unsupported OpenAPI version`.
- Ensure file is OpenAPI 3.x.

2. `missing required operationId`.
- Add `operationId` for every operation you expect to map.

3. Unsupported schema/composition errors.
- Simplify schema shape or split complex models for current supported subset.

4. Input not found.
- Use absolute paths or verify your working directory.
