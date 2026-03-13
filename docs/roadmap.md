# Roadmap

## Milestone 1 (current)

- OpenAPI-first input flow
- canonical model abstraction
- inspectable Spring Boot generation with handler-to-upstream-client delegation
- Spring MVC controller scanning mapped to canonical model
- Maven plugin controller analysis goal for Spring MVC scanning inspectability
- Maven plugin controller-driven generation goal (`generate-from-controllers`)
- shared governance/security metadata foundation across OpenAPI and controller inputs
- Maven plugin goals:
  - `generate`
  - `validate`
  - `dry-run`
  - `analyze-controllers`
  - `generate-from-controllers`

## Next milestones

1. Safer regeneration and diffing
   - `diff` goal
   - merge-safe file markers

2. Additional input sources
   - service-layer scanner module

3. Governance/security evolution
   - pluggable auth enforcement
   - audit logging implementation
   - rate-limit enforcement

4. Better generated code ergonomics
   - richer DTO generation
   - stronger schema support
   - package-by-feature refinements
