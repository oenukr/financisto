# Financisto AGENTS.md

## 🤖 Agent Directives
*You are assisting with Financisto, an open-source personal finance tracker for Android. When writing or modifying code, strictly adhere to these rules:*

- **Language:** Always use Kotlin for new files. Do not write new Java code *(new `.java` files are blocked in PR CI by `scripts/ci-guardrails.sh`)*. When modifying legacy Java files, keep changes localized or offer to convert them to Kotlin if the change is extensive.
- **UI Paradigm:** Use Jetpack Compose for all new UI components. Only modify legacy XML layouts if fixing a bug in an existing screen *(new `*/src/main/res/layout/*.xml` files are blocked in PR CI by `scripts/ci-guardrails.sh`)*.
- **Architecture:** We are transitioning from a legacy multi-activity architecture to MVI with unidirectional data flow. Apply the modern approach to all new features.
- **Dependency Injection:** Use Koin. Refer to `JavaAppKoin.kt` for existing module configurations *(Dagger, `javax.inject`, and `jakarta.inject` imports are forbidden by Detekt)*.
- **Database:** We use legacy SQLite with SQL scripts in `assets/database`. Do not modify any SQL as of now *(protected in PR CI by `scripts/ci-guardrails.sh` unless `allow-db-schema-change` is set)*.
- **State Management:** For Compose screens, use Jetpack AppState (`androidx.appstate.transform` exposing Compose `State<T>` with `SavedStateContainer` bridged to `SavedStateHandle`, `Snapshot.withMutableSnapshot` for atomic writes, `androidx.appstate.statestore` + DataStore persistence for shared cross-component state, and `transformTest` for ViewModel unit tests). Keep `StateFlow` for legacy XML ViewModels (`MonthlyViewViewModel`, `PlannerViewModel`) and `Channel`/`Flow` for one-shot effects.
- **Deterministic Enforcement:** Detekt (`config/detekt.yml`, including `ForbiddenImport` banning `android.os.AsyncTask`, `android.app.ListActivity`, `android.util.Log`, and Dagger/JSR-330 annotations, `GlobalCoroutineUsage`, and `Compose:` rules from `io.nlopez.compose.rules:detekt`), Konsist architectural tests (`ArchitectureKonsistTest`: Koin ViewModel/module registration, AppState vs. allowlisted `StateFlow`, no `Activity`/`View`/`Dialog` types in `ViewModel`/`Repository`, matching `*Test`), `verifyDetektConvention` (verifying every module applies `financisto.detekt`), Kover coverage floors (`:app`, `:transaction`), and `scripts/ci-guardrails.sh` (also blocking absolute local paths, OS usernames, and modules missing `financisto.detekt` in diffs) enforce these directives automatically in CI.
- **Verification:** After modifying code, always verify changes by running `./gradlew verifyAll` (all modules' unit tests, `:transaction` screenshot tests, read-only Detekt across all 4 modules, and Kover verification on `:app` and `:transaction`). Run `./gradlew detektFormat` to auto-format Kotlin files across all 4 modules (or `./gradlew :app:detektFormat -PdetektFormatFiles=<comma-separated-paths>` for targeted `:app` files).
- **Ambiguity Protocol:** If a user request conflicts with core architectural guidelines (e.g. asking for new Java code or legacy XML layouts), clarify with the user before proceeding.

## 🧠 Dynamic Agent Skills
We maintain specific operational procedures and expert personas in the `.agents/skills/` directory. Do not load these unless relevant to the user's current request.

**Instruction:** Before executing a task or writing code, review the trigger conditions below. If your task matches a trigger, you MUST read the corresponding skill file to gather your operational directives before proceeding.

### Available Skills & Triggers:
* **Trigger:** Reviewing dependency or library updates, inspecting changelogs/release notes for breaking or behavioral changes, evaluating codebase impact, or generating migrations.
    * **Action:** Read `@./.agents/skills/dependency-update-analyzer/SKILL.md`
* **Trigger:** The user asks about codebase architecture, file relationships, project content, or knowledge graph queries.
    * **Action:** Read `@./.agents/skills/graphify/SKILL.md`

---

## 📖 Project Overview
Financisto allows users to manage multiple accounts, currencies, budgets, and transactions (transfers, scheduled, split). It supports QIF/CSV imports/exports, cloud backups (Dropbox/Google Drive), and visual reporting.

## 🛠 Tech Stack
- **Languages:** Kotlin (Primary), Java (Legacy).
- **Build System:** Gradle (Kotlin DSL).
- **UI:** Jetpack Compose (Modern), XML (Legacy).
- **Dependency Injection:** [Koin](https://insert-koin.io/).
- **Networking:** [Ktor](https://ktor.io/) (CIO engine).
- **Logging:** [Timber](https://github.com/JakeWharton/timber).
- **State Management:** Jetpack AppState (`androidx.appstate.transform`, `androidx.appstate.statestore` + DataStore persistence) for Compose screens; `StateFlow` for legacy XML ViewModels; `Channel`/`Flow` for one-shot effects.
- **Data Persistence:** SQLite (legacy transactions/accounts), Jetpack AppState `StateStore` (`PersistToDataStore` / `syncToDataStore`), and DataStore (preferences).
- **Static Analysis:** [Detekt](https://detekt.dev/) (`ktlint` + `io.nlopez.compose.rules`) - Read-only checks (`detekt`) and automatic ktlint formatting (`detektFormat`).
- **Testing:** JUnit 4, mockito, Konsist (`ArchitectureKonsistTest`), `androidx.appstate.transform:transform-testing` (`transformTest`). Code coverage via [Kover](https://github.com/Kotlin/kotlinx-kover) (`:app` 20% bounds, `:transaction` 28% line / 23% branch / 19% instruction bounds).

## 🚀 Building and Running
- **Install Git Pre-Commit Hook:** `./scripts/install-git-hooks.sh` (symlinks `.git/hooks/pre-commit` without overwriting Graphify hooks; runs staged guardrails including relative-path/no-username checks, YAML validation, and scoped read-only Detekt/ktlint checks)
- **Clean:** `./gradlew clean`
- **Build (Debug):** `./gradlew assembleDebug`
- **Full Verification:** `./gradlew verifyAll` (runs `verifyDetektConvention`, `testDebugUnitTest` across `:app`, `:transaction`, `:appfunctions`, `:core:designsystem`; `:transaction:testDebugScreenshotTestDefaultTestSuite`; read-only `detekt` across all 4 modules; and `koverVerify` on `:app` and `:transaction`)
- **Auto-Format Kotlin:** `./gradlew detektFormat` (auto-formats all 4 modules; `:app:detektFormat` also supports `-PdetektFormatFiles=<comma-separated-paths>` for targeted files)
- **Run Unit Tests:** `./gradlew :app:testDebugUnitTest` (or `./gradlew testDebugUnitTest` across all modules)
- **Generate Coverage Reports:** `./gradlew :app:koverHtmlReport :transaction:koverHtmlReport` (or `koverXmlReport`)
- **Install Debug App:** `./gradlew app:installDebug`
- **Update Screenshot Baselines:** `./gradlew :transaction:updateDebugScreenshotTestDefaultTestSuite` (reference PNGs in `transaction/src/screenshotTestDefaultDebug/reference/`)
- **Run Screenshot Tests:** `./gradlew :transaction:testDebugScreenshotTestDefaultTestSuite` (HTML diff report in `transaction/build/reports/tests/testDebugScreenshotTestDefaultTestSuite/index.html`)

## 📂 Project Structure
- `app/src/main/java`: Source code.
- `app/src/main/res`: Android resources (legacy XML layouts, values, drawables).
- `app/src/main/assets/database`: SQL scripts for DB creation/migration.
- `build-logic/`: Shared Gradle convention plugins (`financisto.detekt`).
- `config/detekt.yml`: Linting and formatting rules.
- `gradle/libs.versions.toml`: Dependency version management.

## 📚 Extended Context
Read these files for further context before generating extensive logic:
@./shared/style-guidance.md
