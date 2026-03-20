# Troubleshooting

This page covers common issues when evaluating Spring MCP Generator.

## 1) Wrong path or config arguments

### Symptoms

- `OpenAPI file does not exist`
- `Generator config file does not exist`
- scan directory errors for controller/service flows

### What to check

- `springMcp.inputSpec` points to an existing OpenAPI 3.x file.
- `springMcp.generatorConfig` points to an existing YAML file.
- for scan goals, `springMcp.controllerScanPath` / `springMcp.serviceScanPath` points to existing source/classes directories.

Use absolute paths when in doubt.

```bash
pwd
ls -la examples/minimal-order-api
```

## 2) Unsupported controller/service patterns

### Symptoms

- controller/service analysis reports unsupported methods
- generation fails with unsupported pattern messages

### Why this happens

Controller/service flows intentionally support conservative subsets and fail fast on unsupported mapping shapes.

### What to do

- run analysis goal first (`analyze-controllers` or `analyze-services`)
- inspect unsupported details in logs and generated analysis report
- simplify method signatures/annotations to supported shapes
- if needed, set `-DspringMcp.failOnUnsupported=false` to continue with supported operations only

## 3) Generated project build failures

### Symptoms

- generated project fails on `mvn package`

### What to check

- Java 17 and Maven 3.9+
- network access to download Spring/Maven dependencies
- corporate proxy/repository mirror settings (if applicable)

Build from generated project root:

```bash
mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml
```

If this fails in CI only, compare local and CI Java/Maven versions.

## 4) Regeneration expectations mismatch

### Symptoms

- user expects files to be written by planning goals
- unexpected skipped/conflict entries in merge-safe mode

### Clarification

- `plan-regeneration*` goals only preview changes.
- `generate*` goals apply changes.
- merge-safe mode may mark protected files as conflicts instead of overwriting them.

### What to do

- use planning goals first to inspect impact
- run generate goals when ready to apply
- review merge-safe summary output for managed/protected/conflict file ownership

## 5) Override/governance validation failures

### Symptoms

- unknown operation/tool selectors in override config
- invalid `maskFields` errors

### Why this happens

The project validates overrides against effective canonical tool/input state and fails fast for misleading configuration.

### What to do

- confirm `operationId`/tool names match discovered operations
- ensure `audit.maskFields` reference real input field names for that operation
- use analysis output and governance manifest to inspect effective naming
