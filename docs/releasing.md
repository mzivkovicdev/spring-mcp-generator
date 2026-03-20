# Releasing

Use this checklist when preparing a public release.

## 1) Confirm repository health

- CI is green on `main`.
- No failing tests in open PRs that must be included.
- Open high-severity issues are reviewed and triaged.

## 2) Prepare version and changelog

- Set release version in root and module POMs (if not already set).
- Remove snapshot markers for release builds.
- Update [CHANGELOG.md](../CHANGELOG.md):
  - move release-ready items from `Unreleased` into a dated version section
  - keep wording factual and user-visible

## 3) Run full local verification

From repository root:

```bash
mvn -B clean verify
```

## 4) Verify documented example flow

```bash
RELEASE_VERSION=1.0.0

mvn -pl spring-mcp-generator-maven-plugin -am \
  dev.markozivkovic:spring-mcp-generator-maven-plugin:${RELEASE_VERSION}:generate \
  -DspringMcp.inputSpec="$(pwd)/examples/minimal-order-api/openapi.yaml" \
  -DspringMcp.generatorConfig="$(pwd)/examples/minimal-order-api/mcp-generator.yaml" \
  -DspringMcp.outputDirectory="$(pwd)/target/generated-mcp-server"

mvn -q -DskipTests package -f target/generated-mcp-server/pom.xml
```

## 5) Final documentation pass

- README reflects current maturity accurately.
- Any behavior changes include matching docs updates.
- Unsupported or not built-in integrations remain explicit.

## 6) Tag and publish GitHub release

- Create a Git tag for the release version (for example `v1.0.0`).
- Push the tag.
- Create a GitHub release with concise notes linked to changelog entries.

## 7) Post-release follow-up

- Open/refresh roadmap items for deferred work.
- Document known limitations honestly in release notes.
- Monitor early bug reports and prioritize regressions.

## Intentionally not included here

- Maven Central publication steps are not documented yet.
- Signed artifacts and full release automation are deferred until publishing workflow is finalized.
