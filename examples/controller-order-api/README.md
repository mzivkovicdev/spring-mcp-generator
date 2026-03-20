# Controller Order Example

This example demonstrates Spring MVC controller scanning and generation (`generate-from-controllers`).

## What it demonstrates

- scanning compiled controller classes in `compiled` mode
- deterministic mapping from controller methods to tools
- controller-flow overrides in `mcp-generator.yaml`
- generated governance manifest for controller source type

## Run generation

```bash
RELEASE_VERSION=1.0.0

mvn -q -DskipTests compile -f "$(pwd)/examples/controller-order-api/pom.xml"

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate-from-controllers \
  -DspringMcp.controllerScanPath="$(pwd)/examples/controller-order-api/target/classes" \
  -DspringMcp.controllerScanMode=compiled \
  -DspringMcp.generatorConfig="$(pwd)/examples/controller-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-controller-order-mcp-server"
```

Optional analysis-first run:

```bash
mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:analyze-controllers \
  -DspringMcp.controllerScanPath="$(pwd)/examples/controller-order-api/target/classes" \
  -DspringMcp.controllerScanMode=compiled \
  -DspringMcp.controllerAnalysisOutputFile="$(pwd)/target/controller-order-analysis.json"
```

## What output to expect

- generated project at `target/generated-controller-order-mcp-server`
- governance manifest at `src/main/resources/governance-manifest.json`
- manifest includes `"sourceType": "controller"`
- manifest includes `"toolCount": 2`
