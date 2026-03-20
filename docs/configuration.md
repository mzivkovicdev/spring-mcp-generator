# Configuration

This guide explains configuration in the order most users need it:

1. Project metadata
2. Input selection
3. Output location
4. Scan settings
5. Regeneration behavior
6. Overrides and governance

## Configuration sources and precedence

### Sources

- Maven plugin defaults
- Maven `-DspringMcp.*` properties
- `mcp-generator.yaml` file (optional)

### Precedence

Project metadata (`groupId`, `artifactId`, `version`, `basePackage`, `projectName`, `description`):

1. plugin defaults
2. `-DspringMcp.*`
3. `generator.*` in `mcp-generator.yaml` (highest)

MCP server metadata (`name`, `version`):

1. derived from resolved project metadata
2. overridden by `mcp.server.*` in `mcp-generator.yaml`

## 1) Project metadata

Maven properties:

- `springMcp.groupId` (default `dev.markozivkovic`)
- `springMcp.artifactId` (default `generated-mcp-server`)
- `springMcp.version` (default `0.1.0-SNAPSHOT`)
- `springMcp.basePackage` (default `dev.markozivkovic.generated`)
- `springMcp.projectName` (default `Generated MCP Server`)
- `springMcp.description` (default `Generated Spring Boot MCP server`)

YAML equivalent:

```yaml
generator:
  groupId: dev.markozivkovic
  artifactId: order-mcp-server
  version: 0.1.0-SNAPSHOT
  basePackage: dev.markozivkovic.generated.orders
  projectName: Order MCP Server
  description: Generated MCP server for order operations
```

## 2) Input selection

### OpenAPI flow

Required property:

- `springMcp.inputSpec` (path to OpenAPI 3.x file)

Optional:

- `springMcp.generatorConfig` (path to `mcp-generator.yaml`)

### Controller flow

Properties:

- `springMcp.controllerScanPath` (optional explicit scan path)
- `springMcp.controllerScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.failOnUnsupported` (default `true`)

Goals:

- `analyze-controllers`
- `generate-from-controllers`
- `plan-regeneration-from-controllers`

### Service flow

Properties:

- `springMcp.serviceScanPath` (optional explicit scan path)
- `springMcp.serviceScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.failOnUnsupported` (default `true`)

Goals:

- `analyze-services`
- `generate-from-services`
- `plan-regeneration-from-services`

### Multi-module input selection

- `springMcp.inputModule` selects the reactor module used as input context.
- If run from a multi-module root without explicit module/path for scan goals, execution fails with an ambiguity error.

## 3) Output location

Properties:

- `springMcp.outputDirectory` (optional)
- `springMcp.outputModule` (optional module-aware output context)

Default output directory:

- single module: `target/generated-mcp-server`
- with `outputModule`: `<outputModule>/target/generated-mcp-server`

Rules:

- Relative paths resolve within selected module context.
- If `outputModule` is set, an output directory outside that module is rejected.

## 4) Scan settings and analysis export

### Scan mode behavior (`auto` / `compiled` / `source`)

With explicit scan path:

- `auto`: detect `.class` first, then `.java`
- `compiled`: treat path as compiled input
- `source`: treat path as source input

Without explicit scan path:

- `compiled`: `<inputModule>/target/classes`
- `source`: `<inputModule>/src/main/java`
- `auto`: compiled first, source fallback

### Analysis report settings

Controller analysis:

- `springMcp.writeControllerAnalysis` (default `true`)
- `springMcp.controllerAnalysisOutputFile` (default `${project.build.directory}/controller-analysis.json`)
- `springMcp.controllerAnalysisExportFormat` (currently `json`)

Service analysis:

- `springMcp.writeServiceAnalysis` (default `true`)
- `springMcp.serviceAnalysisOutputFile` (default `${project.build.directory}/service-analysis.json`)
- `springMcp.serviceAnalysisExportFormat` (currently `json`)

Analysis export schema version: `analysis-export-v1`.

## 5) Regeneration behavior

Properties:

- `springMcp.overwriteChangedFiles` (default `true`)
- `springMcp.mergeSafe` (default `false`)
- `springMcp.logUnchangedFiles` (default `false`)

Related goals:

- OpenAPI: `plan-regeneration`
- Controller flow: `plan-regeneration-from-controllers`
- Service flow: `plan-regeneration-from-services`

For detailed behavior, see [Regeneration](regeneration.md).

## 6) Overrides and governance (`mcp-generator.yaml`)

### Minimal server section

```yaml
mcp:
  server:
    name: order-mcp-server
    version: 1.0.0
```

### Recommended modern DSL

```yaml
mcp:
  toolDefaults:
    authRequired: true
    tags: [default]
    audit:
      enabled: true
    rateLimit:
      requestsPerMinute: 60

  toolOverrides:
    byToolName:
      list_orders:
        exposedName: list_orders_public
    byOperationId:
      createOrder:
        enabled: true
        exposure:
          exposed: true
          level: internal
        audit:
          enabled: true
          maskFields: [customerId]

  selection:
    include:
      operationIds: [createOrder, listOrders]
    exclude:
      toolNames: [delete_order]
```

### Legacy format (still supported)

```yaml
mcp:
  tools:
    - operationId: createOrder
      authRequired: true
      audit:
        enabled: true
        maskFields: [creditCardNumber]
```

Legacy `mcp.tools` operation IDs are also treated as implicit include-selection.

### Supported governance metadata per tool

- `enabled`
- `exposure.exposed`, `exposure.level`
- `authRequired` or `security.authRequired` / `security.authenticated`
- `audit.enabled`, `audit.maskFields`
- `rateLimit.requestsPerMinute`
- `tags` (or `classification` alias)

### Generated governance/runtime outputs

- runtime governance hooks in generated `governance/` package
- deterministic governance manifest in generated output:
  - path: `src/main/resources/governance-manifest.json`
  - schema: `governance-manifest-v1`
  - content: effective post-override tool inventory/governance state

## Validation behavior

The plugin fails fast with clear messages for invalid configuration or unsupported input. Typical examples:

- missing input file/path
- unknown override selectors or invalid tool names
- duplicate resulting tool names
- invalid audit/rate-limit values
- unknown `maskFields` for selected/enabled tools
- unsupported schema/pattern shapes in readers/scanners
- ambiguous module selection in multi-module scan execution
