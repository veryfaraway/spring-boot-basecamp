# AGENTS.md — Project Rules & Architecture Guidelines

This repository (`spring-boot-basecamp`, base package `one.eone.app`, main class `BasecampApplication`) is a production-grade **Java 25 LTS + Spring Boot 4 (`4.1.x`)** backend template. Follow every rule below unconditionally when reading, adding, or refactoring code.

## 1. Architecture & Package Boundaries (Non-Negotiable)

- **Root Layout**: `one.eone.app.global` (pure technical infrastructure) and `one.eone.app.domain.<feature>` (business domains).
- **Unidirectional Dependency (`domain -> global` ONLY)**:
  - `one.eone.app.global..` MUST NEVER import anything from `one.eone.app.domain..`.
  - Cross-cutting contracts needed by `global` (e.g., `AuthenticatedUser`, `ErrorCode`, `SecurityAuditorAware`) must live in `global` as records or interfaces; `domain` adapts to them.
- **Detachable `menu` Module**:
  - `one.eone.app.domain.menu..` is an optional module. No other `domain.<feature>` package may import `domain.menu..`.
  - Keep menu schema and seed data isolated in `V3__init_menu_schema.sql` and `V4__seed_menu_data.sql` (`MENU_MANAGE` permission + menu rows), referencing `permissions.code` logically (`varchar required_permission` with no physical FK) so deleting `domain/menu` + `V3`/`V4` cleanly removes the module.
- **Automated Enforcement**: Keep ArchUnit boundary tests green whenever adding packages or classes.

## 2. Java 25 LTS & Spring Boot 4 Coding Rules

1. **Null-Safety with JSpecify (`org.jspecify.annotations`)**:
   - Every Java package must declare `@NullMarked` in `package-info.java`.
   - Annotate nullable fields, parameters, and return types explicitly with `org.jspecify.annotations.Nullable`.
   - Never use legacy `org.springframework.lang.Nullable`, `jakarta.annotation.Nullable`, or `javax.annotation.Nullable`.
2. **Jackson 3 (`tools.jackson` vs Annotation Package Exception)**:
   - Spring Boot 4 uses Jackson 3 by default. Inject `tools.jackson.databind.json.JsonMapper` and customize via `JsonMapperBuilderCustomizer`.
   - Never use legacy `com.fasterxml.jackson.databind.*` or `com.fasterxml.jackson.core.*`.
   - **Important Exception**: Jackson 3 intentionally keeps annotations (`@JsonInclude`, `@JsonIgnore`, `@JsonProperty`, `@JsonFormat`) in `com.fasterxml.jackson.annotation.*`. Keep `com.fasterxml.jackson.annotation.*` for annotations.
3. **Spring Security 7 & `NimbusJwt`**:
   - Configure `HttpSecurity` exclusively with Spring Security 7 Lambda DSL (`STATELESS` session, CSRF/FormLogin/HttpBasic disabled).
   - Sign and verify JWTs via `spring-security-oauth2-jose` (`NimbusJwtEncoder` / `NimbusJwtDecoder` with HMAC-SHA256 `SecretKey`) inside `JwtTokenProvider`. Do not add external `jjwt` dependencies.
   - Filter-level `401` (`AuthenticationEntryPoint`) and `403` (`AccessDeniedHandler`) responses must serialize `ApiResponse<Void>` via `JsonMapper` so filter errors match `@RestControllerAdvice` responses 100%.
   - Enforce fine-grained RBAC with `@EnableMethodSecurity` and `@PreAuthorize("hasAuthority('...')")`, backed by Caffeine-cached user permissions (`@CacheEvict(..., allEntries = true)` when role-permission mappings change).
4. **JPA / Hibernate 7 & Flyway**:
   - Keep `spring.jpa.open-in-view: false` and `spring.jpa.hibernate.ddl-auto: validate` across runtime profiles.
   - Entities: forbid `@Data`, indiscriminate `@Setter`, and `public` no-arg constructors. Use `protected` no-arg constructors, static factory methods or package-private builders, and expressive domain methods (`activate()`, `lockTemporarily()`, `withdraw()`, `changePassword()`).
   - Auditing inheritance:
     - `BaseEntity` (`createdAt`, `updatedAt`, `createdBy`, `updatedBy`): admin-managed entities (`Role`, `Menu`, etc.).
     - `BaseTimeEntity` (`createdAt`, `updatedAt`): entities created before authentication or by system seeds (`User`, `Permission`).
     - `createdAt` only: immutable event/token tables (`RefreshToken`, `AuditLog`).
   - Never edit already-committed Flyway migrations (`V1`..`V{N}`); create a new `V{N+1}__{snake_case_desc}.sql` script for schema changes.
5. **Modern Java 25 Idioms**:
   - Declare all Request/Response DTOs, `@ConfigurationProperties`, and `AuthenticatedUser` as immutable `record`s.
   - Prefer `switch` expressions, pattern matching (`instanceof`), and text blocks (`"""`).

## 3. API & Error Handling Conventions

- **Unified Envelope**: Return `ApiResponse<T>` (`success`, `data`, `error`, `timestamp`, `traceId` from `MDC`) across all controllers and security handlers.
- **Error Codes**: Implement domain-specific enums (`CommonErrorCode`, `AuthErrorCode`, `UserErrorCode`, etc.) implementing `ErrorCode` (`HttpStatus`, stable string code, default message) and throw `BusinessException(ErrorCode)`.
- **Concurrency & Persistence Exceptions**: Never leak raw `DataIntegrityViolationException` as `500` on user-facing unique constraints (e.g., concurrent email signup); translate to the appropriate `409 Conflict` `ErrorCode`.

## 4. Build, Verification & Git Safety

- **Commands**:
  - Start local PostgreSQL 17: `docker compose up -d`
  - Run full verification (compile + unit + slice + Testcontainers + ArchUnit): `./gradlew check`
  - Run app locally: `./gradlew bootRun --args='--spring.profiles.active=local'`
- **Testing Baseline**: Use **JUnit 6 (`org.junit.jupiter`)**, AssertJ, and Testcontainers with **`@ServiceConnection`**.
- **Git Hygiene Warning**: Never execute `git clean -x` or `git clean -fdx`—doing so deletes gitignored local directories (`/docs/`, `/drafts/`).

## 5. On-Demand Workspace Skills (`.agents/skills/`)

Read the matching `SKILL.md` before executing any of these workflows:
- **Project renaming / module cleanup**: [`.agents/skills/init-template/SKILL.md`](./.agents/skills/init-template/SKILL.md)
- **Scaffolding a new business domain / API**: [`.agents/skills/add-domain/SKILL.md`](./.agents/skills/add-domain/SKILL.md)
- **Writing or debugging JUnit 6 / Security / Testcontainers tests**: [`.agents/skills/test-strategy/SKILL.md`](./.agents/skills/test-strategy/SKILL.md)
