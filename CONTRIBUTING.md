# Contributing to Life OS

Thank you for your interest in contributing to **Life OS**! Please review our [Code of Conduct](CODE_OF_CONDUCT.md) and [Security Policy](SECURITY.md) before getting started.

## Ground Rules

Life OS is built around strict privacy, performance, and data-integrity invariants:

1. **Privacy & Security**
   - No network calls outside user-authorized Google Drive (`drive.file`).
   - No analytics, telemetry, or crash-reporting SDKs.
   - Never log personal data, notification text, or cryptographic material.
   - Never commit keystores, `google-services.json`, or secrets.
2. **Data & Schema Integrity**
   - Read [`docs/DATA_SCHEMA.md`](docs/DATA_SCHEMA.md) before modifying Room entities, DAOs, or JSONL/JSON event schemas.
   - Every event and exported file must preserve `schema_version`.
   - Any Room table change requires an exported schema JSON, an explicit `Migration`, and a `MigrationTestHelper` test (never destructive migration).
3. **Performance**
   - Keep heavy work off the main thread (`Dispatchers.IO` / `Dispatchers.Default` / `WorkManager`).
   - Dashboard queries must read from `daily_rollups`, not raw event streams.
4. **Testing**
   - Pure Kotlin logic (sleep engine, task generation, rollups, export, encryption wrappers) and Python recovery logic must include unit tests.
5. **Dependencies**
   - Do not introduce new third-party libraries without opening an issue to discuss them first. Prefer AndroidX and Google libraries.

## Development Workflow

1. **Issue First:** Open or comment on a GitHub issue before starting non-trivial changes so design and scope are aligned.
2. **Branch:** Fork the repository and create a focused branch from `ui-v2`.
3. **Local Setup:** Ensure **JDK 17**, **Android SDK Platform 35**, and **Python 3.10+** (if editing `tools/recovery/`) are installed.
4. **Verify Locally:** Run the full verification gate before opening a PR:
   ```bash
   ./gradlew lintDebug testDebugUnitTest assembleDebug
   ```
   If you modify `tools/recovery/`:
   ```bash
   python -m unittest discover -s tools/recovery -p "test_*.py" -v
   ```
5. **Pull Request:** Open a PR linking the issue, completing the PR template checklist, and pasting concise verification results.

## Policy on AI-Assisted Contributions

AI coding tools (such as OpenAI Codex, Claude Code, or Google Antigravity) are welcome as engineering accelerators, provided:
- You personally understand, review, and test every line of code in your pull request.
- All automated tests, lint checks, and Life OS privacy/schema invariants pass.
- Automated AI review comments on PRs are advisory only; final approval and merge are performed exclusively by human maintainers.
