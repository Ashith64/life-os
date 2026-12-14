# Changelog

All notable changes to **Life OS** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Open-source governance and community standards (`CODE_OF_CONDUCT.md`, `.github/CODEOWNERS`, structured GitHub Issue Forms, enhanced PR checklist).
- Continuous integration workflow (`.github/workflows/ci.yml`) running Android lint, unit tests, debug APK assembly, and Python disaster-recovery unit tests.
- OpenSSF Scorecard workflow (`.github/workflows/scorecard.yml`) and Dependabot configuration (`.github/dependabot.yml`) for Gradle, GitHub Actions, and Python dependencies.
- Tag-driven release workflow (`.github/workflows/release.yml`) with SHA-256 checksums.
- Hardened, human-in-the-loop OpenAI Codex PR review workflow (`.github/workflows/codex-review.yml`) and review invariants (`.github/codex/review-guidelines.md`).
- Installable packaging metadata (`tools/recovery/pyproject.toml`) for the standalone `lifeos-recovery` CLI and a 60-second verification smoke test (`examples/recovery-smoke-test/README.md`).

## [0.1.0-alpha01] - 2026-12-14

### Added
- **Passive Sleep Fusion Engine:** Pure Kotlin engine fusing Google Sleep API segments/classifications with `UsageStatsManager` screen/unlock events, morning confirm/edit notifications, quality ratings, and calibration.
- **Screen Time & Daily Rollups:** 15-minute WorkManager collector, notification counts (content never read), Health Connect / step tracking, and precomputed `daily_rollups` for fast dashboard rendering.
- **Tasks, Rituals & Reminders:** Recurring default tasks, one-off extras with carry-over (`origin_date`, `days_overdue`), drag-and-drop ordering, exact per-task alarm reminders, and configurable day cutoff hour.
- **Journal, Check-ins & Encrypted Media:** Daily prompts, mood/energy/stress check-ins, and WebP/H.264/file attachments encrypted at rest via `StorageCipher`.
- **End-to-End Encrypted Google Drive Backup:** `drive.file`-scoped per-day JSONL/JSON mirror with content hashing, `pending_drive_deletes`, Google Tink `StreamingAead` encryption, 24-word BIP-39 recovery phrase, and `scrypt` passphrase backup.
- **Offline Disaster Recovery CLI:** Standalone Python 3 tool (`tools/recovery/decrypt_lifelog.py`) with unit tests for independent backup decryption.
- **Full Data Portability:** Streaming CSV, JSON, and ZIP export/import with `data_dictionary.md` and checksums.
