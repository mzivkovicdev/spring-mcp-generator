# Releasing

Use this checklist when preparing a tagged public release.

## Required before public release

A version should not be called a public release unless all of the following are true:

- CI is green on `main`.
- `mvn -B clean verify` passes locally from a clean checkout.
- The documented OpenAPI examples generate; the minimal example generated project builds.
- The documented controller example generates with expected manifest output.
- README + docs reflect the real maturity/support state (no over-claims).
- `CHANGELOG.md` includes accurate user-visible changes.

## 1) Confirm repository health

- CI is green on `main`.
- No must-merge release blockers remain open.
- High-severity issues are triaged with explicit release decision.

## 2) Prepare version and changelog

- Ensure release version is set in root/module POMs.
- Remove snapshot markers for release artifacts.
- Update [CHANGELOG.md](../CHANGELOG.md):
  - move release-ready items from `Unreleased` into a dated version section
  - keep entries factual and user-visible

## 3) Run full local verification

From repository root:

```bash
mvn -B clean verify
```

## 4) Verify documented example flows

```bash
RELEASE_VERSION=1.0.0

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"

mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/advanced-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/advanced-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-advanced-mcp-server"

mvn -q -DskipTests compile -f "$(pwd)/examples/controller-order-api/pom.xml"

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate-from-controllers \
  -DspringMcp.controllerScanPath="$(pwd)/examples/controller-order-api/target/classes" \
  -DspringMcp.controllerScanMode=compiled \
  -DspringMcp.generatorConfig="$(pwd)/examples/controller-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-controller-order-mcp-server"
```

## 5) Final documentation pass

- README reflects current maturity accurately.
- Any behavior changes include matching docs updates.
- Unsupported or not built-in integrations remain explicit.
- Troubleshooting guidance covers common failures for external users.

## 6) Tag and publish GitHub release

- Create a Git tag for the release version (for example `v1.0.0`).
- Push the tag.
- Create a GitHub release with concise notes linked to changelog entries.

## 7) Release notes guidance

Keep release notes honest and practical:

- Highlight what became safer or easier to use.
- Call out important limitations (for example controller/service subset boundaries).
- Include at least one known limitation section.
- Avoid promising integrations that are not implemented.
- Start the body from [`.github/RELEASE_TEMPLATE.md`](../.github/RELEASE_TEMPLATE.md) and trim as needed.

## 8) Post-release follow-up

- Open/refresh roadmap items for deferred work.
- Document known limitations honestly in release notes.
- Monitor early bug reports and prioritize regressions.

## Intentionally not included here

- Maven Central publication steps are not documented yet.
- Signed artifacts and full release automation are deferred until publishing workflow is finalized.
