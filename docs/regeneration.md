# Regeneration

This guide explains how repeated generation behaves when files already exist.

## Why regeneration matters

You usually run generation more than once as your API/controllers/services evolve. Spring MCP Generator is designed to make those reruns predictable.

## Incremental regeneration

On each generation run, files are classified and reported as:

- `ADDED`: new generated file
- `CHANGED`: generated content differs and can be updated
- `UNCHANGED`: generated content is identical
- `SKIPPED`: change exists but overwrite is disabled
- `CONFLICT`: protected file differs in merge-safe mode

The plugin logs summary counts and file-level details.

## Overwrite behavior

Parameter: `springMcp.overwriteChangedFiles` (default `true`)

- `true`: changed managed files are updated
- `false`: changed files are reported as `SKIPPED`

This applies to `generate`, `generate-from-controllers`, and `generate-from-services`.

## Merge-safe behavior

Parameter: `springMcp.mergeSafe` (default `false`)

When enabled, generated files are treated by ownership (managed vs protected). Protected files are not blindly overwritten.

If a protected file differs from previously generated content, it is reported as `CONFLICT` so you can resolve it deliberately.

## Planning goals (no writes)

Use planning goals to preview what would change before writing files:

- OpenAPI: `plan-regeneration`
- Controller flow: `plan-regeneration-from-controllers`
- Service flow: `plan-regeneration-from-services`

These goals produce the same incremental classification summary but do not write output files.

## Typical workflow

1. Run a planning goal first.
2. Review `ADDED/CHANGED/SKIPPED/CONFLICT` output.
3. Adjust config or code if needed.
4. Run the corresponding `generate*` goal to apply.

## Manual edits in generated output

If you edit generated output manually, regeneration behavior depends on your settings:

- With overwrite enabled and non-merge-safe mode, managed files may be updated.
- With merge-safe mode, protected file changes are surfaced as conflicts instead of silent replacement.

For custom behavior, prefer:

- merge-safe mode for collaborative projects
- planning goals in CI or pre-merge checks

## Command examples

OpenAPI plan:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"
```

Controller/service planning goals follow the same pattern with their flow-specific goal names and scan settings.
