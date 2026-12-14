# Life OS

[![CI](https://github.com/Ashith64/life-os/actions/workflows/ci.yml/badge.svg?branch=ui-v2)](https://github.com/Ashith64/life-os/actions/workflows/ci.yml)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/Ashith64/life-os/badge)](https://scorecard.dev/viewer/?uri=github.com/Ashith64/life-os)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Ashith64/life-os?include_prereleases)](https://github.com/Ashith64/life-os/releases)
[![Stars](https://img.shields.io/github/stars/Ashith64/life-os?style=social)](https://github.com/Ashith64/life-os/stargazers)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![API](https://img.shields.io/badge/API-33%2B-brightgreen.svg)](https://developer.android.com/about/versions/13)

**Life OS** is a local-first, zero-telemetry Android lifelogging platform built with Kotlin, Jetpack Compose, Room, Hilt, and WorkManager—paired with a standalone Python disaster-recovery CLI. It fuses passive sleep, screen time, and daily context with intentional tasks and journaling, while backing up end-to-end encrypted daily mirrors to your own Google Drive (`drive.file` scope) using Google Tink `StreamingAead` and 24-word BIP-39 recovery keys.

---

## Why Life OS?

Most personal tracking apps lock behavioral, sleep, and journal data inside proprietary clouds with third-party analytics SDKs. **Life OS** gives Android users and quantified-self builders complete data ownership:

- **Zero telemetry & strict network boundary:** No analytics, crash reporting, or ad SDKs—only user-authorized `drive.file` sync.
- **Cryptographic independence:** Encrypted Drive backups can always be decrypted offline without the app using [`tools/recovery/decrypt_lifelog.py`](tools/recovery/README.md).
- **Verifiable engineering:** Exported Room schemas with explicit migrations, pure-Kotlin sleep fusion replay tests, and automated CI + OpenSSF Scorecard checks.

---

## Key Features

- **Passive Sleep Tracking & Fusion Engine**
  - Combines Google Sleep API classifications/segments with `UsageStatsManager` screen/unlock events in a pure Kotlin sleep engine.
  - Supports morning confirm/edit notifications, sleep quality ratings (1–5), calibration from verified nights, and weekly sleep charts.
- **Screen Time & Phone Behavior**
  - 15-minute periodic WorkManager collector + catch-up on open via `UsageStatsManager`.
  - Precomputed `daily_rollups` for fast dashboard rendering (~1s cold start) without querying raw events on the main thread.
  - Notification counts (never notification content) and Health Connect / daily step tracking.
- **Daily Tasks, Rituals & Reminders**
  - User-defined recurring default tasks and one-off extras with carry-over (`origin_date`, `days_overdue`), drag-and-drop ordering, and exact per-task AM/PM alarm reminders.
  - Configurable logical day cutoff hour (default `04:00`).
- **Journal, Check-ins & Encrypted Media**
  - Editable daily reflection prompts, free-text journaling, and one-tap mood/energy/stress check-ins with context tags.
  - Photo (WebP 2000px), video (Media3 1080p H.264), and file attachments encrypted at rest via `StorageCipher`.
- **End-to-End Encrypted Google Drive Backup**
  - Uses Google Identity Services (`drive.file` scope — access limited to files created by the app).
  - Content-hash-tracked per-day JSONL/JSON mirror (`LifeLog/days/`) and `pending_drive_deletes` queue.
  - Google Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`) with a 256-bit master key, 24-word BIP-39 recovery phrase, and `scrypt` passphrase-wrapped key backup.
- **Full Data Portability**
  - Streaming CSV, JSON, and ZIP export (with optional media, `data_dictionary.md`, and checksum manifest) plus full import/restore.

---

## 60-Second Quickstart

### Prerequisites
- **Android app:** JDK 17, Android SDK Platform 35 (`compileSdk = 35`), included `./gradlew` wrapper
- **Disaster Recovery CLI:** Python 3.10+

### Verify Locally

```bash
# 1. Run Android lint, unit tests, and assemble debug APK
./gradlew lintDebug testDebugUnitTest assembleDebug

# 2. Run offline Tink disaster-recovery CLI tests
pip install -r tools/recovery/requirements.txt
python -m unittest discover -s tools/recovery -p "test_*.py" -v
```

For a step-by-step reproducible smoke test (including editable `lifeos-decrypt` CLI installation), see [examples/recovery-smoke-test/README.md](examples/recovery-smoke-test/README.md).

---

## Privacy & Security Architecture

- **Zero third-party telemetry:** No analytics, crash reporting, or ad SDKs.
- **Strict network boundary:** No network calls other than user-authorized Google Drive backup/restore (`drive.file`).
- **On-device protection:** Biometric lock (`androidx.biometric` with device PIN fallback) and `FLAG_SECURE` on sensitive screens.
- **Notification privacy:** Records notification counts only—never notification titles or text.
- **Open disaster recovery:** Independent decryption via [`tools/recovery/`](tools/recovery/README.md).
- **Security disclosures:** See [SECURITY.md](SECURITY.md) for private reporting and our 72-hour acknowledgment SLA.

---

## Tech Stack

| Layer | Technology |
| --- | --- |
| Language | Kotlin `2.0.21` (Android) / Python `3.10+` (Recovery CLI) |
| UI | Jetpack Compose (Material 3), Coil (`2.7.0`) |
| DI | Hilt (`2.52`) |
| Persistence | Room (`2.6.1`, exported schemas & migrations), `kotlinx.serialization` (`1.7.3`) |
| Background Work | WorkManager (`2.9.1`) |
| Media | Media3 Transformer (`1.4.1`) |
| Security | Google Tink (`1.15.0` `StreamingAead`), BouncyCastle `scrypt` (`1.79`), Android Keystore, `androidx.biometric` |
| Cloud Sync | Google Drive REST API (`drive.file`), Google Identity Services (`play-services-auth`) |
| Min / Target SDK | `minSdk 33` (Android 13) / `targetSdk 35` (Android 15) |

---

## Repository Structure

```text
life-os/
├── app/
│   └── src/main/java/app/lifeos/
│       ├── collectors/   # UsageStats, Sleep API, notifications, Health Connect steps
│       ├── core/         # Room DB, migrations, rollups, day writer, models
│       ├── export/       # CSV / JSON / ZIP export & import
│       ├── features/     # Sleep engine, tasks, journal, check-ins, reminders
│       ├── security/     # Tink StorageCipher, BIP-39 recovery, biometric lock
│       ├── sync/         # Google Drive REST client & WorkManager sync
│       └── ui/           # Compose screens, theme, navigation
├── tools/
│   └── recovery/         # Standalone Python Tink disaster-recovery CLI (`lifeos-recovery`) & tests
├── examples/
│   └── recovery-smoke-test/ # 60-second reproducible verification guide
├── docs/
│   ├── PLAN.md           # Phase roadmap and locked architectural decisions
│   ├── DATA_SCHEMA.md    # Room tables, event envelope, and file formats
│   ├── DECISIONS.md      # Technical decision log
│   ├── UI_REFERENCE.md   # UI design notes
│   └── codex-for-oss-evidence.md # Maintainer evidence & CI/security posture
├── DESIGN_SYSTEM.md      # Calm OLED UI v2 design system
├── CHANGELOG.md          # Semantic release history
└── AGENTS.md             # Project conventions & AI review invariants
```

---

## Roadmap

- [x] Core passive sleep fusion engine, `daily_rollups`, tasks, journaling, and encrypted media
- [x] End-to-end Tink `StreamingAead` + BIP-39 encryption with `drive.file` mirror and Python recovery CLI
- [x] Automated CI, OpenSSF Scorecard, Dependabot, and human-in-the-loop Codex PR review workflows
- [ ] Publish `lifeos-recovery` package to PyPI and tag `v0.1.0-alpha01` GitHub Release
- [ ] Expand sleep replay fixture coverage across OEM battery profiles and DST/timezone transitions
- [ ] On-device encrypted search and additional open export templates

---

## Documentation & Governance

- [Project Plan & Architecture Decisions](docs/PLAN.md)
- [Data Schema & Event Envelope](docs/DATA_SCHEMA.md)
- [Design System](DESIGN_SYSTEM.md)
- [Decision Log](docs/DECISIONS.md)
- [Disaster Recovery CLI](tools/recovery/README.md)
- [Maintainer Evidence & Security Posture](docs/codex-for-oss-evidence.md)
- [Contributing Guide](CONTRIBUTING.md) | [Security Policy](SECURITY.md) | [Code of Conduct](CODE_OF_CONDUCT.md) | [Changelog](CHANGELOG.md)

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE). See [NOTICE](NOTICE) for attribution details.
