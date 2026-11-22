---
name: test-strategy
description: >-
  Runbook and patterns for writing unit, slice, security, ArchUnit, and Testcontainers
  integration tests in Spring Boot 4 with JUnit 6 (org.junit.jupiter). Use this skill
  when writing or debugging tests, verifying 401/403 ApiResponse JSON errors in
  SecurityFilterChain, testing @PreAuthorize RBAC rules, or testing PostgreSQL
  migrations and concurrency.
---

# Spring Boot 4 Testing Strategy (`test-strategy`)

This codebase uses **JUnit 6 (`org.junit.jupiter`)**, **AssertJ**, **ArchUnit**, and **Testcontainers (`@ServiceConnection`)**. Place every test in the lowest tier that accurately verifies the behavior.

## Tier 1. Pure Domain & Service Unit Tests (Fastest)

- **When to use**: Entity state transitions, `JwtTokenProvider` (`NimbusJwtEncoder`/`Decoder`), tree assembly (`MenuService`), business policy branches.
- **Rules**:
  - Do **not** load Spring context (`@SpringBootTest` forbidden here).
  - Use JUnit 6 `@Test`, `@Nested`, `@DisplayName`, and Mockito (`@ExtendWith(MockitoExtension.class)`) only at repository/external boundaries.
  - Assert outcomes and `BusinessException` `ErrorCode`s with AssertJ (`assertThatThrownBy(...)`).

## Tier 2. Web & Security Slice Tests

- **When to use**: Request validation (`MethodArgumentNotValidException` field details), `GlobalExceptionHandler` mapping, `JwtAuthenticationFilter`, `AuthenticationEntryPoint` (`401`), `AccessDeniedHandler` (`403`), and `@PreAuthorize` RBAC rules.
- **Rules**:
  - Import security configuration (`SecurityConfig`, `JwtAuthenticationFilter`, `CustomAuthenticationEntryPoint`, `CustomAccessDeniedHandler`) and `JsonMapper` (`tools.jackson.databind.json.JsonMapper`) into the web slice so filter-chain responses are tested identically to production.
  - Verify that **both** `401 Unauthorized` (missing/expired/tampered token) and `403 Forbidden` (insufficient permission) return the standard `ApiResponse` JSON structure (`success = false`, `error.code`, `traceId`).
  - Use custom security test support (e.g., `@WithMockAuthenticatedUser(userId = 1L, authorities = {"ROLE_MANAGE"})`) so `SecurityContext` holds `AuthenticatedUser` rather than Spring's default `User`.

## Tier 3. PostgreSQL Integration & Concurrency Tests (`@ServiceConnection`)

- **When to use**: Flyway `V1`–`V4` schema validation (`ddl-auto: validate`), JPA Auditing (`AuditorAware`), Partial Unique Index soft-delete re-signup, Refresh Token Rotation reuse detection, and concurrent signup race conditions.
- **Rules**:
  - Share a single PostgreSQL 17 Testcontainer configuration using Spring Boot's **`@ServiceConnection`** (do not hand-write `@DynamicPropertySource` boilerplate unless testing custom non-datasource properties).
  - Activate `@ActiveProfiles("test")`.
  - **Concurrency tests** (e.g., simultaneous `/api/v1/auth/signup` with the same email):
    - Do **not** annotate the test method itself with `@Transactional` (threads cannot see uncommitted test transactions, and `DataIntegrityViolationException` marks a shared transaction rollback-only).
    - Use `ExecutorService` + `CountDownLatch` across multiple threads, assert exactly 1 success (`201`/`200`) and `N - 1` `USER_DUPLICATE_EMAIL` (`409 Conflict`) responses, and clean up persisted rows explicitly afterward.

## Tier 4. Architecture Boundary Tests (ArchUnit)

Keep package architecture tests green in `src/test/java/.../architecture/`:
1. Classes in `..global..` must never depend on classes in `..domain..`.
2. Classes in `..domain..` outside `..domain.menu..` must never depend on `..domain.menu..`.

## Verification Commands

- Run a single test class while iterating:
  ```bash
  ./gradlew test --tests "*UserConcurrencyIntegrationTest"
  ```
- Run the complete suite before finishing any task:
  ```bash
  ./gradlew check
  ```
