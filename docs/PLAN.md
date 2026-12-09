# Life OS — Plan & Phase Status

**Current phase:** Phase 1 (Foundation) — In progress (Spike A, Spike F, and Optional Spike G complete; Spike B provisional; Spikes C, D, E deferred to their respective phases)
**Target device:** Samsung Galaxy M35 5G (`minSdk 33`)
**Stack:** Kotlin, Jetpack Compose (Material 3), Hilt, Room, WorkManager, CameraX, Media3 Transformer, Coil, `kotlinx.serialization`, Drive REST API, Google Identity Services authorization, `androidx.biometric`. Single Gradle module, package `app.lifeos`.

## 1. Locked Decisions

| Area | Decision |
| --- | --- |
| Goal | Private Android lifelogging app: sleep, screen time, websites, tasks, journal, check-ins and media, with a calm Mindful-style dashboard, automatic Google Drive backup, and full export, built for future data and AI analysis. |
| Platform | Android only (`minSdk 33`). Test device: Samsung Galaxy M35 5G. |
| Source of truth | Room database on the phone. Per-day raw mirror (JSONL and JSON) generated from Room, with identical folder layout locally and on Drive. |
| Delete | Real delete with confirmation. Queued in `pending_drive_deletes` so changes reach Drive at next sync. |
| Lock | Biometric prompt (phone PIN fallback) on open and after 60s in background (`FLAG_SECURE`). Collectors keep running while locked. |
| Drive | Backup only. One folder named `LifeLog`, `days/` subfolder per day, only changed files uploaded (per-file hashes), on Wi-Fi while charging or via Sync now. `drive.file` scope. |
| Encryption | Phase 8, last. Google Tink (`StreamingAead` keyset in `LifeLog/_meta` encrypted by 256-bit master key; 24-word BIP-39 recovery phrase + passphrase-wrapped copy). `StorageCipher` interface with `NoOpCipher` from Phase 1. |
| Sleep | Fully passive. Google Sleep API + screen/unlock events from `UsageStatsManager`, fused by pure Kotlin engine. Morning Confirm/Edit notification; unverified nights saved as estimates. |
| Websites | Own `AccessibilityService` reading browser URL bar (`findAccessibilityNodeInfosByViewId` only). Best effort. Chrome and Samsung Internet first. |
| Tasks | User-defined default tasks, editable any time, regenerate daily + extras. Missed recurring defaults stay `missed` on their own day (Today shows a read-only Missed yesterday strip). One-off/extra tasks carry forward with `origin_date` and `days_overdue`. Logical day starts at configurable cutoff hour (default `04:00`). |
| Journal | User-defined default questions (editable), free text, photo, video and file attachments. |
| Check-ins | 2–3 one-tap mood, energy and stress prompts a day, plus context tags. |
| Export | Per-stream CSV and JSON, full ZIP, date ranges, media optional, data dictionary included, and import/restore from the same format. |
| Performance | Dashboard reads `daily_rollups` only. No heavy work on the main thread. |
| Not in v1 | iOS, sonar sleep tracking, YouTube history import, background location and places, notification content, call and SMS logs, Play Store release. |

## 2. Phase Roadmap & Status

### Phase 0: Risk spikes (Status: Not started)
Goal: prove the risky platform integrations on the real M35 in a throwaway `spikes/` folder/branch before building the app.
- **Spike A — Usage events:** Read screen, keyguard, and activity events via `UsageStatsManager`; compare totals with Digital Wellbeing (within a few percent).
- **Spike B — Sleep API:** Register, log segment/classification events to file, survive reboot & `adb install -r`, test `FLAG_MUTABLE` vs `FLAG_IMMUTABLE`, use `goAsync` or immediate WorkManager, run 2 nights and note segment arrival latency.
- **Spike C — URL reader:** `AccessibilityService` using `findAccessibilityNodeInfosByViewId` only in Chrome and Samsung Internet; test incognito heuristics and scroll CPU.
- **Spike D — Drive:** Authorize `drive.file`, create `LifeLog`, upload/download, reinstall and confirm folder visibility, verify token after 8+ days in production mode, test debug & release OAuth clients, check HTTP 401 re-auth token caching.
- **Spike E — Background reliability:** WorkManager 15-minute heartbeat for 24h on M35 with Unrestricted battery; verify catch-up after Doze gaps.
- **Spike F — Biometric:** `BiometricPrompt` with PIN fallback + `FLAG_SECURE`.
- **Optional Spike G — UI reference:** Capture Mindful app screenshots and design notes (colours, card shapes, charts, navigation) in `docs/UI_REFERENCE.md` during Phase 0 to guide Phase 1 and Phase 6 Compose UI.

Done when: each spike has a written result (`works`, `partly works`, `fails`) in `docs/DECISIONS.md`, and the plan is adjusted for any failure.

### Phase 1: Foundation (Status: In progress)
- Android project (`minSdk 33`), Hilt, Room with Section 5.2 tables + `room.schemaLocation` + `MigrationTestHelper` harness, event envelope, `StorageCipher` (`NoOpCipher`), pure Kotlin `DayFileWriter`, `android:allowBackup=false`, bottom nav (`Today`, `Sleep`, `Screen`, `Journal`, `More`), Material 3 light/dark theme, biometric lock + `FLAG_SECURE`, Setup health check screen (stubs), Diagnostics screen, day cutoff hour setting (`04:00`), unit tests for writer, envelope, cutoff.

### Phase 2: Tasks, journal, check-ins and media (Status: Not started)
- Task templates CRUD, idempotent daily generator & carry-over logic, Today screen + Missed yesterday strip + extras, journal questions CRUD, daily journal entry screen, one-tap check-ins + context tags, photo/video/file attachments with WorkManager compression pipeline (WebP 2000px q80, Media3 1080p H.264 ~5 Mbps) via `StorageCipher` + `FileProvider` + cached thumbnails.

### Phase 3: Screen time and phone behaviour (Status: Not started)
- 15-min periodic WorkManager collector + catch-up on open (`UsageStatsManager` watermark, open-session persistence, shutdown/startup handling, charging snapshot, heartbeat), usage access flow + real Setup health check, Screen time UI + hidden debug screen, nightly rollup worker, unit tests.

### Phase 4: Sleep (Status: Not started)
- Pure Kotlin sleep engine (`engine_version`), Sleep API registration & `sleep_api` stream, late segment refinement for unverified nights, replay fixtures & unit tests (`sleep-replay` skill), morning Confirm/Edit notification + midday reminder, Edit screen, calibration from >=5 verified nights, Sleep screen + weekly chart + confidence badges, rollup rebuild.

### Phase 5: Drive backup (Status: Not started)
- GIS `AuthorizationClient.authorize` (`drive.file`), Drive REST API (multipart + resumable), per-file content hash tracking, `pending_drive_deletes`, exponential backoff WorkManager sync (unmetered + charging + Sync now), storage meter (15 GB), restore from Drive, sync planner unit tests.

### Phase 6: Dashboard, export and import (Status: Not started)
- Mindful-style Today dashboard (`daily_rollups` only, ~1s cold start), weekly view & trends, Data & Export screen (SAF streaming CSV/JSON/ZIP with optional media, `data_dictionary.md`, checksum manifest), Import/restore + round-trip test, baseline profile & macrobenchmark.

### Phase 7: Websites and extras (Status: Not started)
- Browser `AccessibilityService` (`findAccessibilityNodeInfosByViewId` with per-browser config map, debounce/throttle, skip password nodes, `url_unavailable`, best-effort incognito), Websites tab, `NotificationListener` (counts only), daily steps, per-stream on/off switches, rollups & export updates.

### Phase 8: Encryption, recovery and release hardening (Status: Not started)
- Replace `NoOpCipher` with Tink `StorageCipher`, 256-bit master key + 24-word BIP-39 recovery phrase + Argon2id/scrypt passphrase wrapper, encrypted `StreamingAead` keyset in `LifeLog/_meta`, resumable migration + rollback, new-phone restore flow, Python `tink-py` disaster-recovery script + cross-language test vectors, R8 release build signed with backed-up keystore.
