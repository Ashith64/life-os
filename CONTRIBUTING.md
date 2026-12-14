# Contributing to Life OS

Thank you for your interest in contributing to **Life OS**!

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
   - Any Room table change requires an exported schema, a `Migration`, and a migration unit/instrumentation test.
3. **Performance**
   - Keep heavy work off the main thread (`Dispatchers.IO` / `Dispatchers.Default` / `WorkManager`).
   - Dashboard queries should read from `daily_rollups`, not raw event streams.
4. **Testing**
   - Pure Kotlin logic (sleep engine, task generation, rollups, export, encryption wrappers) must include unit tests.

## Development Workflow

1. Fork the repository and create a feature branch from `ui-v2` (or the target branch).
2. Make focused, well-scoped commits with clear messages.
3. Verify locally before opening a pull request:
   ```bash
   ./gradlew lintDebug testDebugUnitTest assembleDebug
   ```
4. If you modify `tools/recovery/`, also run:
   ```bash
   cd tools/recovery
   python -m unittest test_decrypt_lifelog.py
   ```
5. Open a pull request describing the motivation, changes, and verification results.
