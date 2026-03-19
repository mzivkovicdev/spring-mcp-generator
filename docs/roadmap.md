# Roadmap

## Completed in current codebase

- OpenAPI-first canonical mapping and generation flow
- Spring MVC controller scanning + analysis + generation (`analyze-controllers`, `generate-from-controllers`)
- Spring service scanning + analysis + generation (`analyze-services`, `generate-from-services`)
- shared canonical model across OpenAPI/controller/service inputs
- deterministic override/config DSL with legacy and modern selector forms
- governance/security metadata propagation and basic runtime enforcement hooks
- deterministic analysis export model (JSON)
- incremental regeneration reporting
- merge-safe generation with ownership/conflict reporting
- practical multi-module Maven support (`inputModule`, `outputModule`)
- generated-project smoke fixtures and integration-style verification
- dedicated regeneration planning goals (`plan-regeneration`, `plan-regeneration-from-controllers`, `plan-regeneration-from-services`)

## Current priorities

1. Improve schema/type coverage while keeping deterministic behavior and explicit unsupported reporting.
2. Improve generated project ergonomics (readability, extensibility, customization points).
3. Continue hardening regeneration and module UX for real-world repositories.
4. Expand test depth for edge-case scanner and override interactions.

## Future work (not implemented yet)

1. Richer governance integrations:
   - framework-level auth integration
   - persistent/distributed audit sinks
   - distributed rate-limiting
2. Broader schema/runtime support beyond current practical v1 constraints.
3. Non-Maven build-system support (only if explicitly prioritized).
