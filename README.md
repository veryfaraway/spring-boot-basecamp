# Spring Boot Basecamp

**Java 25 LTS + Spring Boot 4 프로덕션 백엔드 템플릿**

새 프로젝트를 시작할 때마다 반복되는 **패키지 경계 설계, 공통 응답·예외 처리, JPA Auditing, 동시성 안전 회원가입, Spring Security 7 + JWT 회전(RTR), 3단 RBAC 권한, 계층형 메뉴**를 표준화한 클론형 베이스캠프입니다.

- **3분 내 기동**: `docker compose up -d` → `./gradlew bootRun` 두 줄이면 DB 마이그레이션부터 Swagger UI까지 즉시 동작합니다.
- **10초 만에 내 프로젝트로 전환**: `./scripts/init-project.sh` 실행 한 번으로 패키지(`one.eone.app`)·프로젝트명·메인 클래스를 일괄 치환합니다.
- **AI-Ready 워크스페이스**: [`AGENTS.md`](./AGENTS.md), [`CLAUDE.md`](./CLAUDE.md), [`.agents/skills/`](./.agents/skills)가 기본 탑재되어 AI 코딩 에이전트가 프로젝트 아키텍처 규칙을 그대로 따릅니다.
- **설계 배경 & 전체 아키텍처 해설**: [**Spring Boot 4 실전 베이스캠프 — 0편(프롤로그)**](https://blog.eone.one/dev/spring-boot-4-basecamp-prologue/)

---

## 왜 `*-starter` 라이브러리가 아닌 '클론형 템플릿'인가?

`User`, `Role`, `Menu`처럼 서비스마다 컬럼 추가와 정책 변경이 잦은 도메인 엔티티·스키마를 외부 `.jar` 의존성에 가두면 실무 커스터마이징 단계에서 곧바로 한계에 부딪힙니다.

`spring-boot-basecamp`는 **코드를 100% 소유하여 자유롭게 수정·삭제**할 수 있는 GitHub Template으로 제공하되, 내부적으로는 순수 기술 인프라(`global`)가 비즈니스 도메인(`domain`)을 절대 역참조하지 않도록 단방향 격리 원칙을 강제합니다.

---

## 기술 스택 (Tech Stack)

| 구분 | 기술 | 기준 / 비고 |
|---|---|---|
| **Language** | **Java 25 LTS** | Gradle Java Toolchain (`25`), `record`·Pattern Matching 적극 활용 |
| **Framework** | **Spring Boot 4** (`4.1.x`) | Spring Framework 7, Jakarta EE 11, 모듈형 Starter |
| **Build** | **Gradle 9.4 (Kotlin DSL)** | `gradle/libs.versions.toml` Version Catalog 중앙 관리 |
| **Null-Safety** | **JSpecify** | 패키지 단위 `@NullMarked` 및 `@Nullable` 표준 적용 |
| **JSON** | **Jackson 3** | `tools.jackson.*` (`JsonMapper`) 기본 엔진 |
| **Persistence** | **Spring Data JPA (Hibernate 7)** | `open-in-view: false` 고정, 도메인 행위 메서드 · Partial Unique Index |
| **Database & Migration** | **PostgreSQL 17 + Flyway** | `compose.yaml` 제공, `ddl-auto: validate`, 코어/메뉴 SQL 분리 |
| **Security & JWT** | **Spring Security 7 + `NimbusJwt`** | Lambda DSL, `spring-security-oauth2-jose`, 401/403 JSON 응답 통일 |
| **Cache** | **Spring Cache + Caffeine** | 권한·메뉴 로컬 캐싱 및 변경 시 즉시 무효화 (추후 Redis 전환 용이) |
| **API Docs** | **SpringDoc OpenAPI** (`3.2.x`) | Swagger UI + Bearer JWT 인증 연동 |
| **Testing** | **JUnit 6 + AssertJ + Testcontainers** | `@ServiceConnection`, 단위·슬라이스·통합·ArchUnit(`1.5.x`) 계층화 |

---

## 빠른 시작 (Quick Start)

### 사전 요구사항
- **JDK 25** 이상
- **Docker** (PostgreSQL 17 로컬 컨테이너 및 Testcontainers 실행용)

### 1. 저장소 복제 및 로컬 DB 기동
GitHub 상단의 **`Use this template`** 버튼을 눌러 새 저장소를 생성하거나 직접 클론합니다.

```bash
git clone https://github.com/veryfaraway/spring-boot-basecamp.git
cd spring-boot-basecamp

# PostgreSQL 17 컨테이너 백그라운드 실행
docker compose up -d
```

### 2. 애플리케이션 실행
```bash
./gradlew bootRun
```

- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **Health Check**: `http://localhost:8080/actuator/health`

> `./gradlew bootRun`은 `local` 프로파일을 기본으로 사용합니다(`SPRING_PROFILES_ACTIVE` 또는 `--args='--spring.profiles.active=...'`로 덮어쓰기 가능).
> `application.yml`에는 **의도적으로 기본 프로파일과 기본 JWT secret이 없습니다.** IDE나 `java -jar`로 실행할 때는 `--spring.profiles.active=local`을 직접 지정하세요. 프로파일 없이 실행하면 기동 단계에서 즉시 실패합니다(fail-fast).
> 로컬 DB 포트 변경이나 운영(`prod`) 환경에 주입할 환경변수 목록은 [`.env.example`](./.env.example)을 참고하세요.

### 운영(`prod`) 배포 전 체크
| 항목 | 설정 | 기본 동작 |
|---|---|---|
| JWT 서명 키 | `JWT_SECRET` (32바이트 이상) | **필수**. 없으면 기동 실패 |
| 프록시 뒤 클라이언트 IP | `SERVER_FORWARD_HEADERS_STRATEGY` | `native` (Tomcat `RemoteIpValve`, 사설 대역 프록시만 신뢰) |
| CORS 허용 Origin | `CORS_ALLOWED_ORIGINS` (쉼표 구분, `*` 금지) | 비어 있음 = 교차 출처 차단 |
| API 문서 | `SPRINGDOC_ENABLED` | `false` (운영에서 Swagger 비공개) |
| 만료 Refresh Token 정리 | `JWT_REFRESH_CLEANUP_CRON` | 매일 03:30 UTC |
| 권한 캐시 | Caffeine 로컬 캐시 | **단일 인스턴스 기준**. 다중 인스턴스는 Redis 전환 권장 |

### 3. 전체 테스트 실행 (단위 + 슬라이스 + Testcontainers + ArchUnit)
```bash
./gradlew check
```

---

## 내 프로젝트로 전환하기 (`init-project.sh`)

클론 직후 아래 스크립트를 실행하면 기본 패키지(`one.eone.app`), Gradle `group`·프로젝트명, 메인 클래스(`BasecampApplication`), `compose.yaml` 컨테이너 접두사, 에이전트 문서(`AGENTS.md`)까지 한 번에 치환됩니다.

```bash
./scripts/init-project.sh \
  --group com.acme \
  --package com.acme.commerce \
  --name commerce-api \
  --app-class CommerceApplication
```

### 선택 모듈(`menu`) 제거 방법
어드민·계층형 메뉴 기능이 필요 없는 서비스라면 아래 파일만 삭제하면 컴파일·마이그레이션 수정 없이 즉시 제거됩니다.
- `src/main/java/.../domain/menu/` 및 `src/test/java/.../domain/menu/`
- `src/main/resources/db/migration/V3__init_menu_schema.sql`
- `src/main/resources/db/migration/V4__seed_menu_data.sql`

> **Tip**: AI 코딩 에이전트에게 *"이 템플릿을 `com.acme.commerce` (`commerce-api`) 프로젝트로 초기화하고 메뉴 모듈은 제거해줘"*라고 요청하면 내장된 [`init-template`](./.agents/skills/init-template/SKILL.md) 스킬이 전환부터 `./gradlew check` 검증까지 자동으로 수행합니다.

---

## 아키텍처 및 패키지 구조

```mermaid
flowchart LR
    subgraph Domain["domain (비즈니스 도메인 계층)"]
        U["user"]
        A["auth"]
        R["role"]
        AU["audit"]
        M["menu (독립 탈착 모듈)"]
    end

    subgraph Global["global (순수 기술 인프라 계층)"]
        C["config / common / filter"]
        E["error (ErrorCode, GlobalExceptionHandler)"]
        S["security (NimbusJwt, AuthenticatedUser)"]
    end

    Domain -->|"단방향 참조"| Global
```

```text
src/main/java/one/eone/app/
├── BasecampApplication.java
├── global/                  # ⚠️ domain 패키지를 절대 import하지 않음 (ArchUnit 강제)
│   ├── config/              # Security, Jpa, Jackson, Cache, OpenApi 설정
│   ├── common/              # ApiResponse, PageResponse, BaseEntity, BaseTimeEntity
│   ├── error/               # ErrorCode, BusinessException, GlobalExceptionHandler
│   ├── filter/              # MdcTraceFilter (요청별 traceId 발급·응답 헤더/로그 주입)
│   ├── security/            # JwtTokenProvider(NimbusJwt), JwtAuthenticationFilter, EntryPoint, AccessDeniedHandler, AuthenticatedUser
│   └── audit/               # SecurityAuditorAware
└── domain/
    ├── user/                # 회원가입(동시성 방어), 내 프로필, 비밀번호 변경, 소프트 삭제 탈퇴
    ├── auth/                # 로그인, Refresh Token Rotation(RTR) & 재사용 탐지, 단일 세션 로그아웃
    ├── role/                # User-Role-Permission 3단 RBAC, Caffeine 권한 캐시 조회·무효화
    ├── audit/               # 주요 보안 이벤트(로그인 실패·잠금·토큰 탈취 탐지·권한 변경) 감사 로그
    └── menu/                # [선택 모듈] 자기 참조 계층형 메뉴 CRUD 및 O(N) 권한별 트리 조회
```

---

## 기본 제공 API 엔드포인트

| 도메인 | Method | URI | 권한 | 설명 |
|---|---|---|---|---|
| **Health** | `GET` | `/actuator/health` | Public | 서버 및 DB 상태 확인 |
| **Auth** | `POST` | `/api/v1/auth/signup` | Public | 신규 회원가입 (`409` 동시 가입 충돌 방어) |
| **Auth** | `POST` | `/api/v1/auth/login` | Public | 이메일/비밀번호 로그인 (Access + Refresh 발급, 연속 실패 잠금) |
| **Auth** | `POST` | `/api/v1/auth/refresh` | Public (Refresh Token) | 토큰 회전 갱신 (RTR & 재사용 탐지) |
| **Auth** | `POST` | `/api/v1/auth/logout` | Authenticated | 현재 기기 세션 Refresh Token 폐기 및 쿠키 만료 |
| **User** | `GET` | `/api/v1/users/me` | Authenticated | 내 프로필 및 보유 역할·권한 목록 조회 |
| **User** | `PATCH` | `/api/v1/users/me` | Authenticated | 내 이름·비밀번호 변경 (비밀번호 변경 시 전체 기기 Refresh Token 폐기) |
| **User** | `DELETE` | `/api/v1/users/me` | Authenticated | 회원 탈퇴 (소프트 삭제 + 전체 세션 폐기 + 기존 Access Token 즉시 거부, 추후 재가입 가능) |
| **Role** | `GET` | `/api/v1/admin/roles` | `ROLE_READ` | 전체 역할 및 권한 매핑 조회 |
| **Role** | `PUT` | `/api/v1/admin/roles/{roleId}/permissions` | `ROLE_MANAGE` | 역할별 권한 일괄 수정 (+ 권한 캐시 즉시 무효화) |
| **Menu** | `GET` | `/api/v1/menus/me` | Authenticated | 내 권한 기준 접근 가능 메뉴 트리 조회 |
| **Menu** | `POST` | `/api/v1/admin/menus` | `MENU_MANAGE` | 신규 메뉴 등록 (+ 메뉴 캐시 무효화) |
| **Menu** | `PATCH` | `/api/v1/admin/menus/{menuId}` | `MENU_MANAGE` | 메뉴 정보·순서·상위 메뉴 수정 (+ 메뉴 캐시 무효화) |
| **Menu** | `DELETE` | `/api/v1/admin/menus/{menuId}` | `MENU_MANAGE` | 메뉴 삭제 (하위 메뉴 존재 시 예외 처리 + 메뉴 캐시 무효화) |

---

## AI 에이전트 커스터마이징 (`AGENTS.md` & Skills)

이 템플릿은 Antigravity, Claude Code, Codex 등 AI 코딩 에이전트가 Spring Boot 4 최신 규칙과 프로젝트 아키텍처를 어기지 않도록 규칙 파일과 워크플로 스킬을 내장하고 있습니다.

- **[`AGENTS.md`](./AGENTS.md)** / **[`CLAUDE.md`](./CLAUDE.md)**: 패키지 단방향 경계, Jackson 3(`tools.jackson` vs 어노테이션 예외), JSpecify `@NullMarked`, JPA/Hibernate 7, Security 7 규칙 정의
- **[`.agents/skills/init-template/`](./.agents/skills/init-template/SKILL.md)**: 복제 직후 패키지 전환(`init-project.sh`) 및 선택 모듈(`menu`) 정리 런북
- **[`.agents/skills/add-domain/`](./.agents/skills/add-domain/SKILL.md)**: 표준 컨벤션(`BaseEntity`, `ErrorCode`, `ApiResponse`, RBAC, Flyway)에 맞춘 신규 도메인 스캐폴딩 런북
- **[`.agents/skills/test-strategy/`](./.agents/skills/test-strategy/SKILL.md)**: JUnit 6 + `@ServiceConnection` Testcontainers + Security 슬라이스·ArchUnit 테스트 작성 런북

---

## 설계 배경 & 연재 아티클 (`Spring Boot 4 실전 베이스캠프`)

이 템플릿의 모든 아키텍처 의사결정과 트레이드오프는 **[blog.eone.one](https://blog.eone.one)** 의 12부작 시리즈에서 단계별 Git 태그와 함께 상세히 다룹니다. 원하는 단계의 코드를 `git checkout <태그>`로 직접 확인하며 읽으실 수 있습니다.

| 편 | Git Tag | 주제 및 아티클 링크 |
|---|---|---|
| **0편** | `main` | [**프롤로그: 클론 후 3분 만에 도는 백엔드 템플릿 설계기**](https://blog.eone.one/dev/spring-boot-4-basecamp-prologue/) |
| **1편** | `step-01` | [**프로젝트 구조와 패키지 전략: `global`·`domain` 단방향 경계와 ArchUnit**](https://blog.eone.one/dev/spring-boot-4-project-package-structure/) |
| **2편** | `step-02` | [**공통 응답(`ApiResponse`)과 전역 예외 처리: `ErrorCode`와 Jackson 3**](https://blog.eone.one/dev/spring-boot-4-api-response-exception-handling/) |
| **3편** | `step-03` | [**JPA 기본 설계: `BaseEntity` 감사 자동화와 소프트 삭제 Partial Unique Index**](https://blog.eone.one/dev/spring-boot-4-jpa-auditing-soft-delete/) |
| **4편** | `step-04` | [**사용자 도메인과 회원가입: BCrypt 해싱과 동시 가입 충돌 방어**](https://blog.eone.one/dev/spring-boot-4-user-signup-concurrency/) |
| **5편** | `step-05` | [**Spring Security 7 동작 원리와 공식 `NimbusJwt` 로그인**](https://blog.eone.one/dev/spring-security-7-architecture-jwt-login/) |
| **6편** | `step-06` | [**JWT 검증 필터와 401·403 JSON 에러 응답 통일 · OpenAPI 연동**](https://blog.eone.one/dev/spring-security-7-jwt-filter-401-403/) |
| **7편** | `step-07` | [**Refresh Token Rotation(RTR)과 토큰 탈취 재사용 탐지 · 로그아웃**](https://blog.eone.one/dev/spring-boot-jwt-refresh-rotation-logout/) |
| **8편** | `step-08` | [**3단 RBAC 권한 설계: `Role`·`Permission` 분리와 Caffeine 캐시 즉시 무효화**](https://blog.eone.one/dev/spring-security-rbac-role-permission/) |
| **9편** | `step-09` | [**계층형 메뉴 관리: O(N) 인메모리 트리 조립과 완전 탈착형 모듈 설계**](https://blog.eone.one/dev/spring-boot-hierarchical-menu-tree-rbac/) |
| **10편** | `step-10` | [**4계층 테스트 전략과 운영 체크리스트: 계정 잠금 · 감사 로그 · CI**](https://blog.eone.one/dev/spring-boot-4-testing-production-checklist/) |
| **11편** | `v1.0.0` | [**에필로그: `init-project.sh` 전환 검증 회고와 확장 로드맵**](https://blog.eone.one/dev/spring-boot-4-basecamp-epilogue-roadmap/) |

---

## License

This project is licensed under the [MIT License](./LICENSE).
