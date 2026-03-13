# Configuration

## Maven plugin parameters

- `springMcp.inputSpec` (required): path to OpenAPI 3.x file
- `springMcp.generatorConfig` (optional): path to `mcp-generator.yaml`
- `springMcp.outputDirectory` (optional): output directory for generated project

Default generation values if not provided in config:

- `springMcp.groupId` default: `dev.markozivkovic`
- `springMcp.artifactId` default: `generated-mcp-server`
- `springMcp.version` default: `0.1.0-SNAPSHOT`
- `springMcp.basePackage` default: `dev.markozivkovic.generated`
- `springMcp.projectName` default: `Generated MCP Server`
- `springMcp.description` default: `Generated Spring Boot MCP server`

## Optional `mcp-generator.yaml`

```yaml
generator:
  groupId: dev.markozivkovic
  artifactId: order-mcp-server
  version: 0.1.0-SNAPSHOT
  basePackage: dev.markozivkovic.generated.orders
  projectName: Order MCP Server
  description: Generated MCP server for order operations

mcp:
  server:
    name: order-mcp-server
    version: 0.1.0
  tools:
    - operationId: createOrder
      enabled: true
      exposedName: create_order
      description: Create a new order
      tags: [orders, write]
      security:
        authenticated: true
      audit:
        enabled: true
        maskFields: [creditCardNumber]
      rateLimit:
        requestsPerMinute: 30
```

## Tool enablement rules (v1)

- No tool overrides present: all valid OpenAPI operations are generated
- Tool overrides present: only operations explicitly marked with `enabled: true` are generated
- Unknown override `operationId`: validation error
- Duplicate resulting tool names: validation error

## Build generated project

After running the `generate` goal, build generated output with Maven:

```bash
mvn -DskipTests package -f /path/to/generated-project/pom.xml
```

Run the generated Spring Boot skeleton:

```bash
mvn spring-boot:run -f /path/to/generated-project/pom.xml
```

Current generated runtime behavior is intentionally minimal:
- tool handler classes are stubs
- MCP runtime adapter wiring is left as an extension point
- policy metadata is modeled/generated but not fully enforced
