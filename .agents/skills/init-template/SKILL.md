---
name: init-template
description: >-
  Guides initializing and customizing a newly cloned spring-boot-basecamp repository
  into a target service. Use this skill when the user asks to rename the base package
  (one.eone.app), Gradle group, project name, or main application class, or wants to
  remove optional modules such as domain/menu after cloning the template.
---

# Initialize & Customize Template (`init-template`)

Follow this runbook to convert `spring-boot-basecamp` (`one.eone.app`) into the user's own project cleanly and verify that all builds and tests pass.

## 1. Confirm Target Identifiers

Gather or confirm these parameters from the user before modifying files:

1. **`--group`**: Gradle/Maven group ID (e.g., `com.acme`).
2. **`--package`**: Base Java package (e.g., `com.acme.commerce`).
   - Must contain only lowercase letters, digits, and dots; no hyphens (`-`) or Java reserved keywords (`int`, `package`, `import`, `switch`, etc.).
3. **`--name`**: Project / artifact / container prefix name (e.g., `commerce-api`, kebab-case allowed).
4. **`--app-class`**: `@SpringBootApplication` class name in `PascalCase` ending with `Application` (e.g., `CommerceApplication`).
5. **Optional `menu` module**: Ask whether hierarchical menu management (`domain/menu` + `V3`/`V4` migrations) should be kept or removed.

## 2. Run `scripts/init-project.sh`

1. Ensure the working tree has no uncommitted user changes that could be overwritten (`git status`).
2. Execute the POSIX initialization script from the repository root:
   ```bash
   ./scripts/init-project.sh \
     --group <group> \
     --package <package> \
     --name <project-name> \
     --app-class <AppClass>
   ```
3. Confirm that the script updated:
   - `settings.gradle.kts` (`rootProject.name`) and `build.gradle.kts` (`group`)
   - Source and test directory trees (`src/main/java/...`, `src/test/java/...`) with empty `one/eone/app` directories removed
   - Package imports, `@SpringBootApplication` class references, `application*.yml`, `compose.yaml`, `README.md`, and `AGENTS.md` / `.agents/skills/*`

## 3. Remove Optional `menu` Module (Only If Requested)

Because `domain/menu` is strictly isolated from all other domains and uses dedicated Flyway migrations, remove it by deleting only:

1. `src/main/java/<package-path>/domain/menu/`
2. `src/test/java/<package-path>/domain/menu/`
3. `src/main/resources/db/migration/V3__init_menu_schema.sql`
4. `src/main/resources/db/migration/V4__seed_menu_data.sql`

Also remove the `Menu` rows from the API table in `README.md` if desired. Do **not** edit `V1__init_schema.sql` or `V2__seed_data.sql`.

## 4. Mandatory Verification

Run full verification before reporting completion:

```bash
./gradlew clean check
```

Verify that:
- Zero references to `one.eone.app` or `BasecampApplication` remain in `src/`, `build.gradle.kts`, `settings.gradle.kts`, or `application*.yml`.
- All JUnit 6 unit, slice, Testcontainers integration, and ArchUnit boundary tests pass 100%.
