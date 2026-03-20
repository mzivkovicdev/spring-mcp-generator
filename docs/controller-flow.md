# Controller Flow

Use this flow when your source of truth is Spring MVC controllers.

The scanner analyzes `@RestController` request mappings, reports supported/unsupported operations, and can generate from supported operations.

## When to use it

Use controller flow if:

- your HTTP API behavior lives in controller code
- OpenAPI is missing, outdated, or not authoritative
- you want an analysis-first workflow before generation

## Input expectations

- Spring MVC `@RestController` classes
- request-mapped public methods
- scan input can be source or compiled classes

Scan mode options:

- `auto` (default): prefer compiled classes if present, else source
- `compiled`: scan `target/classes` or explicit compiled path
- `source`: scan `src/main/java` or explicit source path

## Main Maven goals

- `analyze-controllers`: scan and write deterministic analysis report
- `generate-from-controllers`: generate MCP project from supported operations
- `plan-regeneration-from-controllers`: preview incremental changes without writing files

## Minimal example

Analyze first:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:analyze-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

Generate:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:1.0.0:generate-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-controllers"
```

Repository example:

- `examples/controller-order-api` shows a complete controller-source scan flow with governance overrides.

## Output artifacts

- analysis report (default): `${project.build.directory}/controller-analysis.json`
- generated project (default): `target/generated-mcp-server` unless overridden
- governance manifest in generated output: `src/main/resources/governance-manifest.json`

## Supported vs unsupported expectations

Supported operations are generated; unsupported patterns are explicitly reported with reasons.

Examples of currently unsupported controller patterns include:

- `@RequestPart`
- multipart/file upload request bodies
- `@CookieValue`, `@MatrixVariable`, `@ModelAttribute`
- unsupported request-body/type shapes

Use `-DspringMcp.failOnUnsupported=false` for analysis/discovery, then tighten to `true` for strict generation.

## Troubleshooting

1. No operations discovered.
- Verify scan path/module points to actual controller source/classes.

2. Ambiguous module resolution in multi-module root.
- Set `-DspringMcp.inputModule=<moduleName>` or set explicit `springMcp.controllerScanPath`.

3. Unsupported pattern failures in generate goal.
- Run analyze goal first and inspect the report/reasons.

4. Expected operation missing in generated output.
- Check if it was reported as unsupported.
- Check `mcp-generator.yaml` include/exclude and overrides.
