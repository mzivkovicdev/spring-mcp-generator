# Configuration

## Maven plugin goals

Implemented goals:
- `generate`
- `validate`
- `dry-run`
- `plan-regeneration`
- `analyze-controllers`
- `generate-from-controllers`
- `plan-regeneration-from-controllers`
- `analyze-services`
- `generate-from-services`
- `plan-regeneration-from-services`

## Shared Maven parameters

General execution:
- `springMcp.inputModule` (optional): reactor module containing input files/scan roots
- `springMcp.outputModule` (optional): reactor module used as output context
- `springMcp.generatorConfig` (optional): path to `mcp-generator.yaml`
- `springMcp.outputDirectory` (optional): output directory override

OpenAPI flow:
- `springMcp.inputSpec` (required for `generate`, `validate`, `dry-run`, `plan-regeneration`)

Generated project defaults (used unless overridden by config):
- `springMcp.groupId` (default `dev.markozivkovic`)
- `springMcp.artifactId` (default `generated-mcp-server`)
- `springMcp.version` (default `0.1.0-SNAPSHOT`)
- `springMcp.basePackage` (default `dev.markozivkovic.generated`)
- `springMcp.projectName` (default `Generated MCP Server`)
- `springMcp.description` (default `Generated Spring Boot MCP server`)

Regeneration behavior:
- `springMcp.overwriteChangedFiles` (default `true`)
- `springMcp.mergeSafe` (default `false`)
- `springMcp.logUnchangedFiles` (default `false`)

## Configuration precedence

Project metadata precedence (`groupId`, `artifactId`, `version`, `basePackage`, `projectName`, `description`):
1. Maven plugin defaults
2. Maven `-DspringMcp.*` values
3. `generator.*` values in `mcp-generator.yaml` (highest precedence)

MCP server metadata precedence:
1. server name/version derived from resolved project metadata
2. `mcp.server.name` and `mcp.server.version` in `mcp-generator.yaml` override derived values

## Spring-native scan parameters

Controller goals (`analyze-controllers`, `generate-from-controllers`, `plan-regeneration-from-controllers`):
- `springMcp.controllerScanPath` (optional)
- `springMcp.controllerScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.failOnUnsupported` (default `true`)

Controller analysis export:
- `springMcp.writeControllerAnalysis` (default `true`)
- `springMcp.controllerAnalysisOutputFile` (default `${project.build.directory}/controller-analysis.json`)
- `springMcp.controllerAnalysisExportFormat` (supported: `json`)

Service goals (`analyze-services`, `generate-from-services`, `plan-regeneration-from-services`):
- `springMcp.serviceScanPath` (optional)
- `springMcp.serviceScanMode` (`auto` | `compiled` | `source`, default `auto`)
- `springMcp.failOnUnsupported` (default `true`)

Service analysis export:
- `springMcp.writeServiceAnalysis` (default `true`)
- `springMcp.serviceAnalysisOutputFile` (default `${project.build.directory}/service-analysis.json`)
- `springMcp.serviceAnalysisExportFormat` (supported: `json`)

## Module-aware path behavior

- Relative paths resolve within the selected input/output module context.
- If `outputModule` is set, relative `outputDirectory` resolves under that module.
- If `outputModule` is set, an `outputDirectory` outside that module fails validation.
- Default output directory:
  - `target/generated-mcp-server` in execution module
  - or `<outputModule>/target/generated-mcp-server` when `outputModule` is set
- For scan goals run from a reactor root with multiple modules, you must set `springMcp.inputModule` or provide an explicit scan path to avoid ambiguous module resolution.

## Scan mode resolution (`auto` / `compiled` / `source`)

With an explicit scan path:
- `auto`: path must be a directory; resolver detects `.class` first, then `.java`
- `compiled` or `source`: selected mode is used directly for that path

Without an explicit scan path:
- `compiled`: uses `<inputModule>/target/classes`
- `source`: uses `<inputModule>/src/main/java`
- `auto`: prefers compiled classes when `.class` files are found, otherwise falls back to source when `.java` files are found

## `mcp-generator.yaml`

### Project metadata

```yaml
generator:
  groupId: dev.markozivkovic
  artifactId: order-mcp-server
  version: 0.1.0-SNAPSHOT
  basePackage: dev.markozivkovic.generated.orders
  projectName: Order MCP Server
  description: Generated MCP server for order operations
```

### Modern override DSL (recommended)

```yaml
mcp:
  server:
    name: order-mcp-server
    version: 1.0.0

  toolDefaults:
    authRequired: true
    tags: [default, mcp]
    audit:
      enabled: true
    rateLimit:
      requestsPerMinute: 60

  toolOverrides:
    byToolName:
      create_order:
        exposedName: create_order_public
        description: Public create order tool
    byOperationId:
      OrdersService.create:
        enabled: true
        exposure:
          exposed: true
          level: public
        audit:
          enabled: true
          maskFields: [customer.email]

  selection:
    include:
      operationIds: [OrdersService.create, OrdersService.get]
    exclude:
      toolNames: [orders_service_internal]
```

### Legacy list format (still supported)

```yaml
mcp:
  tools:
    - operationId: createOrder
      exposedName: create_order
      authRequired: true
      audit:
        enabled: true
        maskFields: [creditCardNumber]
```

Legacy `mcp.tools` entries also act as an implicit include list for `operationId` values.

## Override/selection semantics

Deterministic application order per tool:
1. discovered base tool
2. `toolDefaults`
3. `toolOverrides.byToolName`
4. `toolOverrides.byOperationId`

Additional rules:
- selection is applied with include/exclude matching on operationId and toolName
- include list is optional; when absent, all discovered tools are candidates
- exclude filters apply after include matching
- legacy `mcp.tools` operationIds are merged into include-operationIds
- disabled tools (`enabled: false`) are removed from generation
- unknown operationId/toolName selectors fail validation
- duplicate override selectors fail validation
- duplicate resulting tool names fail validation
- if no eligible tools remain, generation fails

## Governance/security metadata

Supported metadata per tool:
- `enabled`
- `exposure.exposed`, `exposure.level`
- `authRequired` (top-level) or `security.authRequired` / `security.authenticated`
- `audit.enabled`, `audit.maskFields`
- `rateLimit.requestsPerMinute`
- `tags` (and `classification` alias)

Runtime effect in generated projects:
- disabled/non-exposed tools are blocked
- auth-required tools call `ToolAuthorizer`
- audit-enabled tools call `ToolAuditHook` with masking support
- rate-limited tools call `ToolRateLimiter`

Default generated governance beans are safe to replace in Spring:
- `DefaultToolAuthorizer` is conditional on missing `ToolAuthorizer`
- `InMemoryToolRateLimiter` is conditional on missing `ToolRateLimiter`
- `LoggingToolAuditHook` is conditional on missing `ToolAuditHook`
- `JsonLinesFileToolAuditSink` is conditional on missing `ToolAuditSink`

This enables project-specific distributed/enterprise integrations by providing custom beans, while the generated defaults remain deterministic and local.

Generated governance manifest:
- path: `src/main/resources/governance-manifest.json`
- schema: `governance-manifest-v1`
- source: effective post-override canonical tool set used for generation
- per-tool fields include:
  - stable identity (`operationId`, `toolName`, `exposedName`)
  - origin (`sourceType`, `sourceReference`)
  - transport (`httpMethod`, `path`)
  - effective governance state (`enabled`, exposure, `authRequired`, audit, rate-limit, tags)
  - canonical input summary (`fieldNames`, input `sources`)

When multiple auth aliases are present (`authRequired`, `security.authRequired`, `security.authenticated`), conflicting values fail validation.

## Validation behavior

Validation fails clearly for cases such as:
- missing/invalid OpenAPI input
- unsupported schema shapes (`oneOf`, `anyOf`, `not`, and unsupported `allOf` variants)
- unsupported parameter locations
- unknown selectors in overrides/selection
- unsupported keys in strict sections (`mcp`, `toolDefaults`, `toolOverrides`, `selection`, nested policy blocks)
- include/exclude selection conflicts
- invalid tool names (`exposedName` pattern mismatch)
- non-positive rate limits
- invalid audit settings (including unknown `maskFields` for selected/enabled tools)
- duplicate operation identities or duplicate resulting tool names
  (overloaded controller/service methods are disambiguated with deterministic parameter-type suffixes)
- ambiguous module selection in multi-module scan execution

OpenAPI composition notes (current slice):
- supported: deterministic `allOf` flattening when every branch is an object schema with non-conflicting properties
- supported: `allOf` duplicate properties only when duplicate definitions are equivalent simple shapes
  (for example same scalar/array<scalar>/map<scalar> type metadata)
- supported: `oneOf` / `anyOf` only when they can be reduced to exactly one non-null branch
  (optionally with a `null` branch for nullable semantics)
- unsupported: `not`
- unsupported `allOf` variants include:
  - non-object branches
  - conflicting duplicate property definitions across branches
  - duplicate complex object-based property definitions across branches
  - branches using `additionalProperties`
- unsupported `oneOf` / `anyOf` variants include:
  - multiple non-null variant branches
  - discriminator-based polymorphic shapes

## Analysis outputs

Analysis export format is JSON (`analysis-export-v1`).

Controller analysis status values:
- `SUPPORTED`
- `UNSUPPORTED`

Service analysis status values:
- `EXPOSED`
- `NOT_EXPOSED`
- `UNSUPPORTED`

Reports include discovered source classes, summary counts, mapped schemas, and governance metadata for supported/exposed tools.

## Commands

OpenAPI generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

OpenAPI regeneration plan (no writes):

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml"
```

Controller-driven generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true
```

Service-driven generation:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:generate-from-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=true
```

Controller-driven regeneration plan (no writes):

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration-from-controllers \
  -DspringMcp.controllerScanMode=auto \
  -DspringMcp.failOnUnsupported=true
```

Service-driven regeneration plan (no writes):

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:0.1.0-SNAPSHOT:plan-regeneration-from-services \
  -DspringMcp.serviceScanMode=auto \
  -DspringMcp.failOnUnsupported=true
```
