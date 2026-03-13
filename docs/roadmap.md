# Roadmap

## Milestone 1 (current)

- OpenAPI-first input flow
- canonical model abstraction
- inspectable Spring Boot generation with handler-to-upstream-client delegation
- Spring MVC controller scanning mapped to canonical model
- service-layer scanning foundation mapped to canonical model
- Maven plugin controller analysis goal for Spring MVC scanning inspectability
- Maven plugin controller-driven generation goal (`generate-from-controllers`)
- shared governance/security metadata foundation across OpenAPI, controller, and service-scan inputs
- minimal governance/security runtime hooks in generated projects (disabled/exposure guard, auth/audit/rate-limit extension points)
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
   - Maven plugin wiring for service-layer scanning and generation workflow

3. Governance/security evolution
   - framework-integrated auth enforcement
   - persistent audit sinks
   - distributed rate-limit enforcement

4. Better generated code ergonomics
   - richer DTO generation
   - stronger schema support
   - package-by-feature refinements
