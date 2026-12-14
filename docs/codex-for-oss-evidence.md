# Open-Source Maintainer Evidence — Life OS (`Ashith64/life-os`)

[![CI](https://github.com/Ashith64/life-os/actions/workflows/ci.yml/badge.svg?branch=ui-v2)](https://github.com/Ashith64/life-os/actions/workflows/ci.yml)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/Ashith64/life-os/badge)](https://scorecard.dev/viewer/?uri=github.com/Ashith64/life-os)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](../LICENSE)
[![Release](https://img.shields.io/github/v/release/Ashith64/life-os?include_prereleases)](https://github.com/Ashith64/life-os/releases)
[![Stars](https://img.shields.io/github/stars/Ashith64/life-os?style=social)](https://github.com/Ashith64/life-os/stargazers)

This document consolidates verifiable repository, security, testing, and maintenance evidence for **Life OS** (`https://github.com/Ashith64/life-os`), maintained by **Ashith Naren Makanahalli** (`@Ashith64`).

---

## 1. Project Scope & Ecosystem Value

- **Repository:** `https://github.com/Ashith64/life-os` (License: Apache-2.0)
- **Role:** Primary Maintainer (`@Ashith64`)
- **Problem Solved:** Provides a local-first, zero-telemetry Android lifelogging app (Kotlin 2.0.21, Jetpack Compose, Room, Hilt, WorkManager) paired with an independent Python 3 disaster-recovery CLI (`lifeos-recovery`) so users can capture sleep, screen time, tasks, and encrypted media with full cryptographic ownership.
- **Public Verification Metrics (verify live before submitting forms):**
  - GitHub Stars: `[REPLACE_WITH_VERIFIED_DATA]`
  - PyPI (`lifeos-recovery`) Monthly Downloads: `[REPLACE_WITH_VERIFIED_DATA]`
  - Tagged Releases: `[REPLACE_WITH_VERIFIED_DATA]`
  - PRs / Issues Handled (Last 90 Days): `[REPLACE_WITH_VERIFIED_DATA]`
  - OpenAI Organization ID (if requesting API credits): `[REPLACE_WITH_VERIFIED_DATA]`

---

## 2. Verification & Code Quality Posture

- **Android Verification Gate:** `./gradlew lintDebug testDebugUnitTest assembleDebug`
  - Lint configured with `abortOnError = true`.
  - 30+ JVM unit test files covering collectors, pure-Kotlin sleep fusion engine, `daily_rollups`, tasks/reminders, CSV/JSON/ZIP export & import, Tink/BIP-39 cryptography, and Google Drive sync.
  - Room schema export enabled (`app/schemas/`) with explicit migrations (no destructive fallback).
- **Python Recovery CLI Verification:** `python -m unittest discover -s tools/recovery -p "test_*.py" -v` (3 passing unit tests covering BIP-39 checksums, key unwrapping, and Tink `StreamingAead` decryption).
- **Automated CI:** `.github/workflows/ci.yml` executes both Android and Python verification suites on every push and pull request.

---

## 3. Security Surface & Supply-Chain Hygiene (Codex Security Relevance)

Life OS maintains a real, auditable security surface:
1. **End-to-End Cryptography:** Google Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`), 256-bit master key, 24-word BIP-39 recovery phrase, and BouncyCastle `scrypt` passphrase-wrapped key backup (`app/src/main/java/app/lifeos/security/` and `tools/recovery/decrypt_lifelog.py`).
2. **OAuth & Cloud Boundary:** Least-privilege Google Drive `drive.file` scope with zero third-party analytics/crash SDKs.
3. **Device Hardening:** `androidx.biometric` lock and `FLAG_SECURE` on sensitive UI screens.
4. **Repository Supply-Chain Controls:**
   - OpenSSF Scorecard workflow (`.github/workflows/scorecard.yml`) publishing SARIF to GitHub Code Scanning.
   - Weekly Dependabot updates (`.github/dependabot.yml`) across `github-actions`, `gradle`, and `pip`.
   - Least-privilege workflow permissions (`permissions: contents: read`), `persist-credentials: false`, and untrusted fork PR gating.
   - Private vulnerability disclosure policy (`SECURITY.md`) with 72-hour acknowledgment SLA.

---

## 4. Human-in-the-Loop Codex Maintainer Workflows

Codex is integrated strictly under human review (`.github/workflows/codex-review.yml` + `.github/codex/review-guidelines.md`):
1. **Read-Only PR Diff Review:** Automatically flags privacy leaks, Tink/BIP-39 cross-platform incompatibilities (Kotlin vs Python), missing Room migrations, Main-thread I/O, and missing unit tests on same-repo PRs.
2. **Regression & Fixture Generation:** Accelerates writing deterministic sleep-fusion replay fixtures and Room migration tests from user bug reports.
3. **Release Automation:** Assists in drafting semantic release notes and migration guides while keeping final approval, signing, and merge strictly human.

---

## 5. Manual Maintainer Checklist (Execute Before Applying)

1. **Grant GitHub CLI `workflow` scope and push workflows:**
   ```bash
   gh auth refresh -s workflow
   git push -u origin chore/oss-hardening
   ```
   Then open and merge the PR into `ui-v2` so `.github/workflows/*` run on the default branch.
2. **Enable Branch Protection on `ui-v2` (after merging the PR):**
   - **Settings -> Branches -> Add branch protection rule** for `ui-v2`: require status checks (`Android Lint, Unit Tests & Debug Build`, `Python Disaster Recovery CLI Tests`), disallow force pushes and branch deletion.
   - *(Already enabled via GitHub API: GitHub Discussions, Dependabot vulnerability alerts, Dependabot automated security updates, and Private Vulnerability Reporting; all GitHub Actions in `.github/workflows/` are already pinned to verified commit SHAs.)*
3. **Publish First Release & Python CLI:**
   ```bash
   git tag -a v0.1.0-alpha01 -m "Life OS v0.1.0-alpha01"
   git push origin v0.1.0-alpha01
   ```
   Optional PyPI release of `lifeos-recovery`:
   ```bash
   python -m build tools/recovery
   twine upload tools/recovery/dist/*
   ```
4. **Confirm Pre-Application Hygiene:**
   - Verify your GitHub profile (`Ashith64`) and `Ashith64/life-os` are **Public**.
   - Verify your ChatGPT account (`ashithnaren9@gmail.com`) is on the **Free** tier before applying to OpenAI to avoid the existing-subscriber promo activation bug.
   - Submit both `https://openai.com/form/codex-for-oss/` and Anthropic's `https://claude.com/contact-sales/claude-for-oss` (Section 2.2 Ecosystem Impact Track) once CI, Scorecard, and `v0.1.0-alpha01` are green.
