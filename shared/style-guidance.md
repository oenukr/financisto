# Financisto Coding & Style Guide

## Introduction
This style guide outlines the architectural and coding conventions for Kotlin code in Financisto (MVI, Jetpack Compose, Jetpack AppState, Koin, and Coroutines).

## Enforced by Tooling
Automated checks handle formatting, forbidden APIs, and repo-level guardrails—avoid duplicating these manually during review:
- **Detekt (`config/detekt.yml`)**: Enforces ktlint formatting (`./gradlew detektFormat` across all 4 modules; `:app:detektFormat` also supports `-PdetektFormatFiles=<comma-separated-paths>` for targeted files), Compose rules (`Compose:` via `io.nlopez.compose.rules:detekt`), `UnsafeCallOnNullableType` (`!!`), `TooGenericExceptionCaught`, `GlobalCoroutineUsage` (`GlobalScope`), `InjectDispatcher`, `SuspendFunInFinallySection`, `CoroutineLaunchedInTestWithoutRunTest`, `RedundantSuspendModifier`, `ReturnCount`, and `ForbiddenImport` (`android.os.AsyncTask`, `android.app.ListActivity`, `android.util.Log`, `dagger.*`, `javax.inject.*`, `jakarta.inject.*`).
- **Architecture Tests (`ArchitectureKonsistTest`)**: Enforces Koin ViewModel registration and module linkage, Jetpack AppState vs. allowlisted `StateFlow` (`MonthlyViewViewModel`, `PlannerViewModel`), no `Activity`/`View`/`Dialog` types in `ViewModel` or `Repository` classes, and matching `*Test` classes for every `ViewModel`.
- **Kover**: Enforces per-module coverage verification floors on `:app` and `:transaction`.
- **CI Guardrails (`scripts/ci-guardrails.sh`)**: Blocks newly added `.java` files, newly added `*/src/main/res/layout/*.xml` files, unapproved changes under `app/src/main/assets/database/`, Gradle modules missing `financisto.detekt`, and added lines containing absolute local paths or OS usernames.
- **Verification**: Run `./gradlew verifyAll` before committing.

## Architecture & Development Conventions
- **Language & UI Paradigm**: Write all new code in Kotlin and all new UI in Jetpack Compose. Keep edits to legacy Java files or existing XML layouts minimal and localized, or migrate touched screens to Kotlin/Compose when changes are substantial.
- **MVI & State Management**: Follow Unidirectional Data Flow (MVI/MVVM).
  - For Compose screens, use Jetpack AppState: `androidx.appstate.transform` exposing Compose `State<T>` with `SavedStateContainer` bridged to `SavedStateHandle`, `Snapshot.withMutableSnapshot` for atomic writes, `androidx.appstate.statestore` (`PersistToDataStore` / `syncToDataStore`) for shared cross-component state, and `transformTest` for ViewModel unit tests.
  - Retain `StateFlow` for legacy XML ViewModels (`MonthlyViewViewModel`, `PlannerViewModel`) and `Channel`/`Flow` for one-shot effects.
  - Surface failures as explicit UI state rather than silent catches; when collecting `StateFlow` in lifecycle-aware observers, consume one-shot errors (e.g., `onErrorShown()`) so replay on restart does not re-trigger dialogs or toasts.
- **Dependency Injection**: Use Koin (`JavaAppKoin.kt` or feature Koin modules like `TransactionKoinModule.kt`). Prefer constructor injection—including `CoroutineDispatcher`s—over manual service location (`DependenciesHolder`), and ensure new bindings are verified by `KoinInjectionTest`.
- **Database**: Database schema and migrations live in `app/src/main/assets/database/`. Do not modify SQL scripts without explicit architectural review.

## Concurrency & Database Safety
- **Scope Ownership**: Select coroutine scopes based on work lifetime—`viewModelScope` for screen/ViewModel work, `lifecycleScope` for `LifecycleOwner`-bound work, and `applicationScope` (via Koin) for app-level work that must outlive a screen.
- **`dbMutex` Scoping**: Hold `dbMutex` *only* around local SQLite operations (`db.open()`, query/write, `db.close()`). Never perform network downloads or remote uploads inside `dbMutex.withLock`; stream large remote backups through temporary files in `context.cacheDir` with `finally` cleanup instead of buffering full payloads in memory.
- **Serializing Non-Thread-Safe SQLite Helpers**: Legacy helpers such as `DatabaseAdapter.getTotalInHomeCurrency()` are not thread-safe. Serialize access via a shared `Dispatchers.IO.limitedParallelism(1)` dispatcher or a `Mutex`, because `Job.cancel()` does not wait for an in-flight replacement job's predecessor to finish.
- **Cooperative Cancellation Before State Writes**: Blocking legacy Java helpers (`DatabaseAdapter`, `FuturePlanner`, `MonthlyViewPlanner`) do not suspend. Call `coroutineContext.ensureActive()` immediately before writing UI state in both `try` and `catch` blocks so a cancelled job cannot overwrite newer state.
- **`CancellationException` & `runCatching`**: Because type-resolved `SuspendFunSwallowedCancellation` is not yet active in CI, always rethrow `CancellationException` when catching exceptions or using `runCatching` inside coroutines.

## Logging & Comments
- **Contextual Logging**: Use `Timber` (directly or via an injected `Logger` interface) with relevant identifiers, parameters, and timing context at appropriate levels (`d`, `i`, `w`, `e`, `v`, `wtf`).
- **Explain "Why", Not "What"**: Write concise comments explaining intent, invariants, or non-obvious workarounds rather than restating the code. Keep code expressive so comments remain sparse, and use sentence case.
