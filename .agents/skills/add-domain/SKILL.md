---
name: add-domain
description: >-
  Standard runbook for scaffolding a new business domain module under domain.<feature>
  following Spring Boot 4, JSpecify, JPA/Hibernate 7, Flyway, ErrorCode, ApiResponse,
  and Spring Security 7 RBAC conventions. Use this skill whenever adding a new domain
  package, JPA entity, CRUD REST API, Flyway migration, or permission-guarded endpoint.
---

# Add a Business Domain Module (`add-domain`)

Follow this checklist in order so every new domain integrates seamlessly with `global` infrastructure and passes ArchUnit boundary checks.

## Step 1. Create Package & `@NullMarked` Boundary

Create `domain/<feature>` under the project's base package (`one.eone.app.domain.<feature>` by default) and add `package-info.java` immediately:

```java
@NullMarked
package one.eone.app.domain.<feature>;

import org.jspecify.annotations.NullMarked;
```

- If you organize into subpackages (`entity`, `dto`, `repository`, `service`, `controller`, `error`), add `package-info.java` with `@NullMarked` to every subpackage as well.
- Never import this domain from `global..`, and never import `domain.menu..` from your new domain.

## Step 2. Add Flyway Migration (`V{N}__...sql`)

1. Check `src/main/resources/db/migration/` for the highest existing `V{N}` version and create `V{N+1}__create_<feature>_table.sql` (never modify existing `V1`..`V{N}` files).
2. Align columns with the chosen JPA auditing superclass:
   - **`BaseEntity`** (admin/authenticated actor tracking): `created_at TIMESTAMPTZ NOT NULL`, `updated_at TIMESTAMPTZ NOT NULL`, `created_by BIGINT`, `updated_by BIGINT`
   - **`BaseTimeEntity`** (system/public creation): `created_at TIMESTAMPTZ NOT NULL`, `updated_at TIMESTAMPTZ NOT NULL`
   - **Soft delete** (if required): `deleted_at TIMESTAMPTZ`, using PostgreSQL **Partial Unique Index** (`WHERE deleted_at IS NULL`) for any unique natural key so deleted records can be recreated cleanly.
3. If the domain introduces new RBAC permissions (e.g., `ORDER_READ`, `ORDER_MANAGE`), insert them into `permissions` (and map to `ROLE_ADMIN` in `role_permissions`) inside the new migration using `ON CONFLICT DO NOTHING`.

## Step 3. Model the JPA Entity (Hibernate 7 Rules)

- Annotate with `@Entity` and `@Table(name = "<plural_snake_case>")`.
- Use a `protected` no-arg constructor (`protected Order() {}`); forbid `@Data`, `public` no-arg constructors, and blanket `@Setter`.
- Provide a static factory method (`create(...)`) and explicit domain behavior methods (`cancel()`, `rename(...)`, `softDelete()`) that validate invariants and throw `BusinessException`.
- Default all `@ManyToOne` / `@OneToOne` associations to `FetchType.LAZY`.

## Step 4. Define Domain `ErrorCode`

Create `<Feature>ErrorCode implements ErrorCode` with stable prefixed codes:

```java
public enum OrderErrorCode implements ErrorCode {
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_001", "주문을 찾을 수 없습니다."),
    ORDER_ALREADY_CANCELED(HttpStatus.CONFLICT, "ORDER_002", "이미 취소된 주문입니다.");
    // fields +ErrorCode getters
}
```

## Step 5. Implement Service & DTO `record`s

- Define immutable `record` DTOs for requests and responses:
  - Annotate request constraints with `jakarta.validation.constraints.*` (`@NotBlank`, `@Size`, `@Positive`, etc.).
  - Mark optional fields with `org.jspecify.annotations.Nullable`.
  - If Jackson annotations are needed, import `com.fasterxml.jackson.annotation.*` (Jackson 3 retains this package for annotations).
- Service rules:
  - Put `@Transactional(readOnly = true)` at the class level and `@Transactional` on write methods.
  - Return DTOs from service methods (keep `open-in-view: false` safe—never rely on lazy loading in controllers).
  - If a write method checks uniqueness before insert, also catch `DataIntegrityViolationException` (or handle flush conflict) and translate to a `409 Conflict` `BusinessException` to avoid race-condition `500`s.

## Step 6. Expose REST Controller & Security Policy

- Map under `/api/v1/<plural-kebab-case>` and return `ApiResponse<T>` (`ApiResponse.ok(data)` / `ApiResponse.created(data)`).
- Guard endpoints at the method level with `@PreAuthorize("hasAuthority('<PERMISSION_CODE>')")` (or ensure `SecurityConfig` permits public endpoints explicitly if unauthenticated).
- Add `@Tag` and `@Operation` (SpringDoc OpenAPI 3.x) annotations for Swagger UI clarity.

## Step 7. Verify End-to-End

Write tests following [`.agents/skills/test-strategy/SKILL.md`](../test-strategy/SKILL.md) (domain unit tests + controller/security slice test + Testcontainers migration/query test) and run:

```bash
./gradlew check
```
