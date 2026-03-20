# Service Flow

Use this flow when you want to expose service-layer capabilities instead of controller endpoints.

The scanner analyzes Spring `@Service` classes and maps methods to tools when methods are explicitly exposed.

## When to use it

Use service flow if:

- business behavior is centered in service classes
- you want to expose tool capabilities independent of HTTP endpoint design
- you prefer explicit exposure control on service methods

## Input expectations

- Spring `@Service` classes
- methods must be explicitly exposed with `@McpTool`
- scan input can be source or compiled classes

Methods without `@McpTool` are reported as not exposed, not silently generated.

Scan mode options:

- `auto` (default): prefer compiled classes if present, else source
- `compiled`: scan `target/classes` or explicit compiled path
- `source`: scan `src/main/java` or explicit source path

## Main Maven goals

- `analyze-services`: scan and write deterministic analysis report
- `generate-from-services`: generate MCP project from exposed supported methods
- `plan-regeneration-from-services`: preview incremental changes without writing files

## Minimal example

Analyze first:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:analyze-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=false
```

Generate:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=true \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-from-services"
```

## Output artifacts

- analysis report (default): `${project.build.directory}/service-analysis.json`
- generated project (default): `target/generated-mcp-server` unless overridden
- governance manifest in generated output: `src/main/resources/governance-manifest.json`

## Supported vs unsupported expectations

Exposed and supported methods are generated. Unsupported methods are reported with clear reasons.

Examples of currently unsupported service patterns include:

- async/reactive parameter or return types
- unsupported complex/generic type shapes
- infrastructure parameter types that cannot be safely mapped

If no methods are exposed, generation fails with guidance to annotate methods with `@McpTool`.

## Troubleshooting

1. `No exposed service methods found`.
- Add `@McpTool` annotations to methods you want to expose.

2. Unsupported pattern failures.
- Run `analyze-services` first and inspect details in the report/log.

3. Ambiguous module resolution in multi-module root.
- Set `-DspringMcp.inputModule=<moduleName>` or explicit `springMcp.serviceScanPath`.

4. Expected method not generated.
- Verify it is `@McpTool`-annotated and not disabled by config selection/overrides.
