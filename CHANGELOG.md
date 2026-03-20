# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Evaluator-oriented guide: [docs/evaluation-guide.md](docs/evaluation-guide.md).
- Controller-based repository example: `examples/controller-order-api`.
- GitHub release body template: `.github/RELEASE_TEMPLATE.md`.
- GitHub Actions CI workflow that runs full verification and validates documented example generation/build.
- Maintainer templates and repository policy docs (`CONTRIBUTING`, `SECURITY`, issue/PR templates).
- Additional integration verification for the repository example generation flow.

### Changed

- README status wording and command examples aligned with `1.0.0` release baseline.
- CI extended with controller example smoke generation + governance manifest checks.
- Repository metadata hardened for release readiness (SCM, developer, issue tracking metadata).
- README release signals clarified (status, maturity scope, compatibility).

## [1.0.0] - 2026-03-20

### Added

- Initial public release baseline.

[Unreleased]: https://github.com/mzivkovicdev/spring-mcp-generator/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/mzivkovicdev/spring-mcp-generator/releases/tag/v1.0.0
