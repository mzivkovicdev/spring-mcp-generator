# Roadmap

This roadmap is intentionally short and conservative.

## Implemented today

- OpenAPI generation path with validation, dry-run, generation, and regeneration planning.
- Controller flow with analysis, generation, and regeneration planning.
- Service flow with analysis, generation, and regeneration planning.
- Shared canonical model across all three flows.
- Deterministic override/governance config with validation.
- Generated runtime governance hooks and governance manifest export.
- Incremental and merge-safe regeneration behavior.
- Multi-module Maven path/module support.

## Current priorities

1. Expand supported schema/type patterns without reducing determinism.
2. Improve generated project ergonomics and extension points.
3. Harden scanner edge cases and error reporting.
4. Continue improving regeneration UX for real mixed-generated/manual repositories.

## Not implemented yet

- Full enterprise policy-engine/IAM integration.
- Distributed built-in rate-limit and audit infrastructure backends.
- Non-Maven build-system support.
- Dashboard/UI features.

## Notes on maturity

- OpenAPI remains the primary and most mature path.
- Controller/service flows are practical but intentionally conservative in supported pattern coverage.
