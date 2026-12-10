# Project Workflow

## Guiding Principles

1. **The Plan is the Source of Truth:** All track work is tracked in `plan.md`.
2. **The Tech Stack is Deliberate:** Changes to the tech stack must be documented in `conductor/tech-stack.md` and `AGENTS.md` *before* implementation.
3. **Test-Driven Development:** Write unit tests (`JUnit 4`, `mockito-kotlin`, `transformTest`, `kotlinx-coroutines-test`) before implementing functionality.
4. **Enforced Coverage & Quality Gates:** Maintain per-module Kover coverage floors (`:app` >= 20% line/branch/instruction; `:transaction` >= 28% line, 23% branch, 19% instruction) and aim for high coverage (>80%) on new Kotlin domain and ViewModel code.
5. **Android-First UX & Architecture:** Build new features in Kotlin, Jetpack Compose, Koin, and MVI/Jetpack AppState (`androidx.appstate.transform`).
6. **Non-Interactive & CI-Aware:** Use `--console=plain` and deterministic Gradle tasks (`./gradlew verifyAll`) matching `.github/workflows/android.yml`.

## Task Workflow

All tasks follow a strict lifecycle:

### Standard Task Workflow

1. **Select Task:** Choose the next available task from `plan.md` in sequential order.

2. **Mark In Progress:** Before beginning work, edit `plan.md` and change the task from `[ ]` to `[~]`.

3. **Write Failing Tests (Red Phase):**
   - Create or update a JUnit 4 / Robolectric / `transformTest` unit test file for the feature or bug fix (and `@PreviewTest` fixtures in `transaction/src/screenshotTest/` for Compose UI changes).
   - Write one or more unit tests that clearly define the expected behavior and acceptance criteria for the task.
   - **CRITICAL:** Run the module test task (e.g., `./gradlew :transaction:testDebugUnitTest --console=plain`) and confirm the new tests fail as expected before implementing.

4. **Implement to Pass Tests (Green Phase):**
   - Write the minimum amount of Kotlin application code necessary to make the failing tests pass.
   - Re-run the module test suite and confirm that all tests pass.

5. **Refactor & Format:**
   - With passing tests as a safety net, refactor implementation and test code for clarity, shallow nesting, and zero duplication.
   - Run `./gradlew detektFormat` to apply ktlint formatting across all modules, then run `./gradlew verifyAll --console=plain` to verify all unit tests, screenshot tests, read-only Detekt checks, and Kover bounds pass.

6. **Verify Coverage:** Inspect Kover HTML coverage reports for the touched modules:
   ```bash
   ./gradlew :app:koverHtmlReport :transaction:koverHtmlReport --console=plain
   ```
   Reports are written to `app/build/reports/kover/html/index.html` and `transaction/build/reports/kover/html/index.html`. Ensure per-module Kover verification bounds pass (`:app`: 20% line/branch/instruction; `:transaction`: 28% line, 23% branch, 19% instruction) and aim for >80% coverage on new Kotlin code.

7. **Document Deviations:** If implementation differs from the documented tech stack:
   - **STOP** implementation.
   - Update `conductor/tech-stack.md` with the new design.
   - Add a dated note explaining the change.
   - Resume implementation.

8. **Commit Code Changes:**
   - Stage all code changes related to the task.
   - Propose a clear, concise commit message, e.g. `feat(transaction): Add split allocation validation`.
   - Perform the commit.

9. **Attach Task Summary with Git Notes:**
   - **Step 9.1: Get Commit Hash:** Obtain the hash of the *just-completed commit* (`git log -1 --format="%H"`).
   - **Step 9.2: Draft Note Content:** Create a detailed summary for the completed task including the task name, a summary of changes, a list of all created/modified files, and the core "why" for the change.
   - **Step 9.3: Attach Note:** Use `git notes` to attach the summary to the commit:
     ```bash
     git notes add -m "<note content>" <commit_hash>
     ```

10. **Get and Record Task Commit SHA:**
    - **Step 10.1: Update Plan:** Read `plan.md`, find the line for the completed task, update its status from `[~]` to `[x]`, and append the first 7 characters of the *just-completed commit's* commit hash.
    - **Step 10.2: Write Plan:** Write the updated content back to `plan.md`.

11. **Commit Plan Update:**
    - Stage the modified `plan.md` file.
    - Commit with a descriptive message (e.g., `conductor(plan): Mark task 'Add split validation' as complete`).

### Phase Completion Verification and Checkpointing Protocol

**Trigger:** Executed immediately after completing a task that concludes a phase in `plan.md`.

1. **Announce Protocol Start:** Inform the user that the phase is complete and the verification and checkpointing protocol has begun.

2. **Ensure Test Coverage for Phase Changes:**
   - **Step 2.1: Determine Phase Scope:** Read `plan.md` to find the Git commit SHA of the *previous* phase's checkpoint (or the initial commit if none exists).
   - **Step 2.2: List Changed Files:** Execute `git diff --name-only <previous_checkpoint_sha> HEAD`.
   - **Step 2.3: Verify and Create Tests:** Exclude non-code files (`.md`, `.yaml`, `.yml`, `.json`, `.png`, `.xml` resources). For each changed `.kt` (or touched `.java`) file, verify a corresponding unit test or screenshot test exists; if missing, analyze existing tests in that module for style and create tests validating the phase's behavior.

3. **Execute Automated Verification with Proactive Debugging:**
   - Announce the exact verification command before executing:
     "I will now run the full automated verification suite for the phase. **Command:** `./gradlew verifyAll --console=plain`"
   - Execute `./gradlew verifyAll --console=plain`.
   - If verification fails, inform the user and debug (up to two fix attempts). If still failing after two attempts, stop, report the failure, and ask the user for guidance.

4. **Propose a Detailed, Actionable Manual Verification Plan:**
   - Analyze `conductor/product.md`, `conductor/product-guidelines.md`, and `plan.md` to determine user-facing goals for the phase.
   - Present step-by-step Android device/emulator verification instructions:

     **For UI / Feature Changes (Android Device or Emulator):**
     ```
     The automated verification suite (`./gradlew verifyAll`) has passed. For manual verification on an Android device or emulator, please follow these steps:

     **Manual Verification Steps:**
     1. Ensure an Android emulator or device is connected (`adb devices`).
     2. Build and install the debug APK: `./gradlew :app:installDebug`
     3. Launch Financisto and navigate to `<Target Screen / Flow>`.
     4. Verify `<expected behavior, state persistence across rotation, dark/light theme, and IME/edge-to-edge layout>`.
     5. Confirm Logcat shows no uncaught exceptions or unexpected errors (`adb logcat -s AndroidRuntime:E`).
     ```

     **For Background / Database / Backup Changes:**
     ```
     The automated verification suite (`./gradlew verifyAll`) has passed. For manual verification on an Android device or emulator, please follow these steps:

     **Manual Verification Steps:**
     1. Ensure an Android emulator or device is connected (`adb devices`).
     2. Install the debug APK: `./gradlew :app:installDebug`
     3. Trigger `<backup/restore, scheduled transaction, or AppFunction flow>`.
     4. Confirm `<expected persisted state, UI feedback, and clean cancellation on navigation/stop>`.
     ```

5. **Await Explicit User Feedback:**
   - Ask for confirmation: "**Does this meet your expectations? Please confirm with yes or provide feedback on what needs to be changed.**"
   - **PAUSE** and await explicit confirmation before creating the checkpoint commit.

6. **Create Checkpoint Commit:**
   - Stage all changes (or create an empty commit if none remain) with message `conductor(checkpoint): Checkpoint end of Phase X`.

7. **Attach Auditable Verification Report using Git Notes:**
   - Draft a verification report containing the automated verification command (`./gradlew verifyAll --console=plain`), manual device/emulator steps, and user confirmation, and attach it with `git notes add -m "<report>" <commit_hash>`.

8. **Get and Record Phase Checkpoint SHA:**
   - Obtain `git log -1 --format="%H"`, update the completed phase heading in `plan.md` with `[checkpoint: <7-char-sha>]`, and write `plan.md`.

9. **Commit Plan Update:**
   - Stage `plan.md` and commit with `conductor(plan): Mark phase '<PHASE NAME>' as complete`.

10. **Announce Completion:** Inform the user that the phase is complete and the checkpoint commit and verification git note are recorded.

### Quality Gates

Before marking any task complete, verify:

- [ ] `./gradlew verifyAll --console=plain` passes (all module unit tests, `:transaction` screenshot tests, read-only Detekt across all 4 modules, and Kover verification on `:app` and `:transaction`)
- [ ] Kover coverage meets module floors (`:app` >= 20% line/branch/instruction; `:transaction` >= 28% line, 23% branch, 19% instruction) and new code has >80% unit test coverage
- [ ] Code follows `shared/style-guidance.md` and `AGENTS.md` (Kotlin-only new files, Compose-only new UI, Koin constructor DI, no new SQLite schema changes without approval)
- [ ] Screenshot baselines updated via `./gradlew :transaction:updateDebugScreenshotTestDefaultTestSuite` if Compose UI in `:transaction` changed intentionally
- [ ] Works cleanly on Android device/emulator (rotation, light/dark mode, font scaling, edge-to-edge/IME insets)
- [ ] Documentation updated if architecture or commands changed
- [ ] No Android security vulnerabilities introduced

## Development Commands

### Setup & Build
```bash
# Install local pre-commit hook (coexists with `graphify hook install`; runs staged guardrails, YAML validation, and scoped Detekt/ktlint checks)
./scripts/install-git-hooks.sh

# Verify Android SDK / Gradle wrapper and assemble debug APK
./gradlew assembleDebug --console=plain
```

### Daily Development
```bash
# Auto-format Kotlin code via Detekt ktlint rules across all 4 modules
./gradlew detektFormat --console=plain
# Optional fast-path for specific :app files:
# ./gradlew :app:detektFormat -PdetektFormatFiles=src/main/java/.../MyFile.kt --console=plain

# Run unit tests for a single module during iteration
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :transaction:testDebugUnitTest --console=plain

# Update screenshot test baselines in :transaction when UI changes intentionally
./gradlew :transaction:updateDebugScreenshotTestDefaultTestSuite --console=plain

# Install debug build on connected Android device or emulator
./gradlew :app:installDebug --console=plain
```

### Before Committing
```bash
# Run full verification suite (unit tests, screenshot tests, read-only Detekt, Kover verify)
./gradlew verifyAll --console=plain

# Generate HTML / XML coverage reports
./gradlew :app:koverHtmlReport :transaction:koverHtmlReport --console=plain
./gradlew :app:koverXmlReport :transaction:koverXmlReport --console=plain

# Check PR architectural guardrails against main (new .java, new layout XMLs, database SQL edits)
./scripts/ci-guardrails.sh origin/main
```

> **Note:** Android Lint and type-resolved Detekt are currently deferred upstream due to AGP `9.6.0-alpha08` (`compileSdk 38.0-beta1` preview codename) and Detekt `2.0.0-alpha.7` type-resolution issues on Kotlin `2.5.0`.

## Testing Requirements

### Unit Testing
- Every module (`:app`, `:transaction`, `:appfunctions`, `:core:designsystem`) must keep its `testDebugUnitTest` suite green.
- Use JUnit 4, Robolectric (where Android framework classes are needed), `mockito-kotlin`, `kotlinx-coroutines-test` (`runTest`), and `transformTest` for Jetpack AppState ViewModels.
- Test success, failure, and cooperative cancellation edge cases, and verify Koin graphs via `KoinInjectionTest`.

### Screenshot & Integration Testing
- Update and run `:transaction:testDebugScreenshotTestDefaultTestSuite` for `:transaction` Compose UI changes (covers Light, Dark, and FontScale 1.5x previews).
- Verify AppFunction declarations and integrations (`TransactionAppFunctionsIntegrationTest`) and database/port round-trips.

### Android Device & Emulator Verification
- Test on an Android emulator or physical Android device (`./gradlew :app:installDebug`).
- Verify touch interactions, configuration changes (screen rotation), dark/light themes, font scaling (1.5x+), edge-to-edge system bars, and IME/keyboard inset handling.
- Check Logcat (`adb logcat`) for strict/runtime warnings, ANRs, or leaked dialogs/windows.

## Code Review Process

### Self-Review Checklist
Before requesting review:

1. **Functionality & Architecture**
   - Feature follows MVI / Jetpack AppState (`androidx.appstate.transform`) or legacy `StateFlow` conventions cleanly.
   - Edge cases and error states are surfaced gracefully to UI state without swallowing `CancellationException`.

2. **Code Quality & Tooling**
   - Follows `shared/style-guidance.md` and `AGENTS.md`.
   - `./gradlew detektFormat` and `./gradlew verifyAll` pass with zero Detekt or test failures.
   - Comments explain *why*, not *what*.

3. **Testing & Coverage**
   - Unit tests cover new domain/ViewModel logic (>80% target for new code).
   - Per-module Kover floors pass (`:app`: 20% line/branch/instruction; `:transaction`: 28% line, 23% branch, 19% instruction).
   - Screenshot tests pass (`:transaction:testDebugScreenshotTestDefaultTestSuite`).

4. **Android Security**
   - No hardcoded secrets or API keys (`dropboxAppKey` read via `local.properties`, Gradle property, or `DROPBOX_APP_KEY`).
   - Strict Intent, deep link, and URI validation (`WebViewAssetLoader` / safe schemes, explicit exported flags and permissions in `AndroidManifest.xml`).
   - Parameterized SQLite queries (prevent SQL injection; no unapproved changes under `app/src/main/assets/database/`).
   - Proper cryptography and authentication checks (`PinCodec` PBKDF2-HMAC-SHA256, `BiometricCryptoManager` Keystore Class 3 biometrics).

5. **Concurrency & Performance**
   - `dbMutex` locked *only* around local SQLite operations (no network I/O inside the lock; stream large backups via `context.cacheDir` temp files).
   - Non-thread-safe SQLite helpers serialized with `Dispatchers.IO.limitedParallelism(1)` or `Mutex`.
   - `coroutineContext.ensureActive()` checked before state writes after blocking legacy calls.
   - No main-thread disk/network I/O or unnecessary Compose recompositions.

## Commit Guidelines

### Message Format
```
<type>(<scope>): <description>

[optional body]

[optional footer]
```

### Types
- `feat`: New feature
- `fix`: Bug fix
- `docs`: Documentation only
- `style`: Formatting (`detektFormat`), missing semicolons, etc.
- `refactor`: Code change that neither fixes a bug nor adds a feature
- `test`: Adding or updating unit/screenshot tests
- `chore`: Build, Gradle, CI, or maintenance tasks

### Examples
```bash
git commit -m "feat(transaction): Add currency rate validation in Compose screen"
git commit -m "fix(backup): Move Dropbox upload outside dbMutex lock"
git commit -m "test(pin): Add PinViewModel biometric fallback unit tests"
git commit -m "chore(detekt): Enforce ForbiddenImport and register verifyAll"
```

## Definition of Done

A task is complete when:

1. All code is implemented in Kotlin / Compose (unless making a localized fix to legacy Java/XML).
2. Unit tests (and screenshot tests where applicable) are written and passing.
3. `./gradlew verifyAll --console=plain` passes, including Kover coverage floors.
4. `scripts/ci-guardrails.sh` rules are respected (no new `.java` files, no new layout XMLs, no unapproved SQL edits).
5. Manual verification on an Android device/emulator succeeds when UI or runtime flows changed.
6. Documentation is updated if needed.
7. Implementation notes are added to `plan.md`, changes are committed, and a git note summary is attached.

## Emergency Procedures

### Critical Bug in Production
1. Create a hotfix branch from `main`.
2. Write a failing unit test reproducing the bug.
3. Implement the minimal fix and verify with `./gradlew verifyAll --console=plain` and device testing.
4. Release an updated APK/AAB and document the fix in `plan.md`.

### Data Loss / Backup Regression
1. Halt any release rollout immediately.
2. Reproduce with backup/restore tests and verify SQLite integrity checks.
3. Patch the regression with unit tests covering corrupt/interrupted backup streams.
4. Document the incident and update verification steps.

### Security Vulnerability
1. Rotate any exposed keys/credentials immediately.
2. Audit `AndroidManifest.xml`, Intent handling, WebView configuration, and crypto/PIN paths.
3. Patch the vulnerability with regression tests and verify with `./gradlew verifyAll --console=plain`.
4. Notify affected users if applicable and document updated security checks.

## Release Workflow

### Pre-Release Checklist
- [ ] `./gradlew verifyAll --console=plain` passes
- [ ] Kover HTML/XML reports reviewed (`./gradlew :app:koverHtmlReport :transaction:koverHtmlReport`)
- [ ] Manual smoke testing complete on physical Android device / emulator (install, upgrade from previous version, backup/restore, PIN/biometrics)
- [ ] Release signing / `dropboxAppKey` environment properties verified
- [ ] Database migration scripts (`app/src/main/assets/database/`) reviewed if version bumped

### Release Steps
1. Merge feature/release branch to `main`.
2. Verify CI workflow (`.github/workflows/android.yml`) is green.
3. Build release artifact (`./gradlew :app:bundleRelease` or `assembleRelease` with release signing configured).
4. Tag the release commit with version (`versionName` / `versionCode` in `app/build.gradle.kts`).
5. Distribute via Google Play / release channel and monitor crash reports.

## Continuous Improvement

- Keep `AGENTS.md`, `shared/style-guidance.md`, and `conductor/workflow.md` aligned with `build.gradle.kts`, `config/detekt.yml`, and `.github/workflows/android.yml`.
- Re-enable Android Lint and type-resolved Detekt in `verifyAll` and CI once upstream AGP/Kotlin/Detekt compatibility is resolved.
- Keep things simple, modular, and maintainable.
