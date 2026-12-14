# Life OS — Codex Automated PR Review Guidelines

When reviewing pull requests in `Ashith64/life-os`, focus strictly on the PR diff and check these repository invariants:

1. **Privacy & Network Boundary (Critical)**
   - Flag any new outbound network call, HTTP client, telemetry library, or crash SDK outside user-authorized Google Drive (`drive.file`).
   - Flag any code that logs or serializes personal lifelog data, notification titles/content, recovery phrases, passphrases, or key material.
   - Verify `FLAG_SECURE` is not weakened on sensitive screens.

2. **Cryptography & Disaster Recovery (Critical)**
   - Scrutinize any edits under `app/src/main/java/app/lifeos/security/` and `tools/recovery/`.
   - Ensure Tink `StreamingAead` parameters, BIP-39 checksum validation, and `scrypt` key wrapping remain compatible between the Android app and `tools/recovery/decrypt_lifelog.py`.

3. **Data Integrity & Room Schema**
   - Any `@Entity` or `@Database` change must include an updated `schema_version` (where applicable), exported schema JSON, an explicit `Migration`, and a migration test. Never allow `fallbackToDestructiveMigration()`.
   - Verify UTC epoch millis + timezone offset handling and idempotent `DayFileWriter` regeneration through `StorageCipher`.

4. **Android Performance & Concurrency**
   - Flag blocking disk/DB/crypto I/O on the Main thread, `GlobalScope` usage, or dashboard queries reading raw events instead of `daily_rollups`.
   - Flag `Context` leaks in ViewModels.

5. **Testing & Scope**
   - Verify pure Kotlin logic changes and Python recovery changes include corresponding unit tests.
   - Keep feedback concise, actionable, and grounded in exact file paths and line numbers. Never recommend auto-merging.
