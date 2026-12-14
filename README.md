# Life OS

[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![API](https://img.shields.io/badge/API-33%2B-brightgreen.svg)](https://developer.android.com/about/versions/13)

**Life OS** is a local-first, privacy-first Android lifelogging application built with Kotlin, Jetpack Compose, Room, Hilt, and WorkManager. It passively captures sleep, screen time, app usage, and daily context, combines them with intentional daily tasks, journaling, and check-ins, and backs up end-to-end encrypted daily mirrors to your own Google Drive (`drive.file` scope).

---

## Key Features

- **Passive Sleep Tracking & Fusion Engine**
  - Combines Google Sleep API classifications/segments with `UsageStatsManager` screen/unlock events in a pure Kotlin sleep engine.
  - Supports morning confirm/edit notifications, sleep quality ratings (1–5), calibration from verified nights, and weekly sleep charts.
- **Screen Time & Phone Behavior**
  - 15-minute periodic WorkManager collector + catch-up on open via `UsageStatsManager`.
  - Precomputed `daily_rollups` for fast dashboard rendering (~1s cold start) without querying raw events on the main thread.
  - Notification counts (never notification content) and daily step tracking.
- **Daily Tasks, Rituals & Reminders**
  - User-defined recurring default tasks and one-off extras with carry-over (`origin_date`, `days_overdue`), drag-and-drop ordering, and exact per-task AM/PM alarm reminders.
  - Configurable logical day cutoff hour (default `04:00`).
- **Journal, Check-ins & Encrypted Media**
  - Editable daily reflection prompts, free-text journaling, and one-tap mood/energy/stress check-ins with context tags.
  - Photo (WebP 2000px), video (Media3 1080p H.264), and file attachments encrypted at rest via `StorageCipher`.
- **End-to-End Encrypted Google Drive Backup**
  - Uses Google Identity Services (`drive.file` scope — access limited to files created by the app).
  - Content-hash-tracked per-day JSONL/JSON mirror (`LifeLog/days/`) and `pending_drive_deletes` queue.
  - Google Tink `StreamingAead` encryption with a 256-bit master key, 24-word BIP-39 recovery phrase, passphrase-wrapped key backup, and a standalone Python disaster-recovery tool (`tools/recovery/decrypt_lifelog.py`).
- **Full Data Portability**
  - Streaming CSV, JSON, and ZIP export (with optional media, `data_dictionary.md`, and checksum manifest) plus full import/restore.

---

## Privacy & Security Architecture

- **Zero third-party telemetry:** No analytics, crash reporting, or ad SDKs.
- **Strict network boundary:** No network calls other than user-authorized Google Drive backup/restore (`drive.file`).
- **On-device protection:** Biometric lock (`androidx.biometric` with device PIN fallback) and `FLAG_SECURE` on sensitive screens.
- **Notification privacy:** Records notification counts only—never notification titles or text.
- **Open disaster recovery:** Your encrypted Drive backups can always be decrypted independently of the app using the Python recovery tool in [`tools/recovery/`](tools/recovery/README.md).

---

## Tech Stack

| Layer | Technology |
| --- | --- |
| Language | Kotlin `2.0.21` |
| UI | Jetpack Compose (Material 3), Coil |
| DI | Hilt (`2.52`) |
| Persistence | Room (with exported schemas & migration tests), `kotlinx.serialization` |
| Background Work | WorkManager |
| Media | CameraX, Media3 Transformer |
| Security | Google Tink (`StreamingAead`), Android Keystore, `androidx.biometric` |
| Cloud Sync | Google Drive REST API, Google Identity Services |
| Min / Target SDK | `minSdk 33` (Android 13) / `targetSdk 35` (Android 15) |

---

## Repository Structure

```text
life-os/
├── app/
│   └── src/main/java/app/lifeos/
│       ├── collectors/   # UsageStats, Sleep API, notifications, steps
│       ├── core/         # Room DB, migrations, rollups, day writer, models
│       ├── export/       # CSV / JSON / ZIP export & import
│       ├── features/     # Sleep engine, tasks, journal, check-ins, reminders
│       ├── security/     # Tink StorageCipher, BIP-39 recovery, biometric lock
│       ├── sync/         # Google Drive REST client & WorkManager sync
│       └── ui/           # Compose screens, theme, navigation
├── docs/
│   ├── PLAN.md           # Phase roadmap and locked architectural decisions
│   ├── DATA_SCHEMA.md    # Room tables, event envelope, and file formats
│   ├── DECISIONS.md      # Technical decision log
│   └── UI_REFERENCE.md   # UI design notes
├── tools/
│   └── recovery/         # Standalone Python Tink disaster-recovery CLI & tests
├── DESIGN_SYSTEM.md      # Calm OLED UI v2 design system
└── AGENTS.md             # Project conventions & invariants
```

---

## Getting Started

### Prerequisites

- **JDK 17**
- **Android SDK** with Platform 35 (`compileSdk = 35`)
- **Gradle** (via included `./gradlew` wrapper)

### Build & Verify

Run lint, unit tests, and assemble the debug APK:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Run the Python disaster-recovery tests:

```bash
cd tools/recovery
pip install -r requirements.txt
python -m unittest test_decrypt_lifelog.py
```

---

## Documentation

- [Project Plan & Architecture Decisions](docs/PLAN.md)
- [Data Schema & Event Envelope](docs/DATA_SCHEMA.md)
- [Design System](DESIGN_SYSTEM.md)
- [Decision Log](docs/DECISIONS.md)
- [Disaster Recovery CLI](tools/recovery/README.md)

---

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) before opening a pull request.

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
