# Contributing

Thanks for helping improve Spring MCP Generator.

## Before you start

- Read [README.md](README.md) for product overview.
- Read [docs/getting-started.md](docs/getting-started.md) for local setup.
- If your change touches generation semantics, also read [docs/architecture.md](docs/architecture.md).

## Local workflow

1. Create a branch from `main`.
2. Implement the smallest complete change.
3. Add or update tests.
4. Run verification locally:

```bash
mvn -B clean verify
```

If your change affects generated output, also run the documented example flow:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"

mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml
```

## Pull request expectations

- Keep PRs focused.
- Explain user-visible behavior changes.
- Include tests for non-trivial changes.
- Update docs when behavior or commands change.
- Keep unsupported cases explicit (do not silently degrade behavior).

## Coding guidelines

- Java 17, Maven multi-module project.
- Preserve deterministic generation and analysis output.
- Keep canonical model boundaries clear.
- Prefer readable generated code over opaque runtime behavior.

## Reporting issues

- Use GitHub Issues for bugs and feature requests.
- For security issues, see [SECURITY.md](SECURITY.md).
