# 60-Second Reproducible Verification & Recovery Smoke Test

This guide verifies both core components of **Life OS** from a clean checkout without requiring an Android device, Google Drive credentials, or personal data.

## 1. Offline Cryptographic Recovery Smoke Test (~15 seconds)

The standalone Python recovery tool decrypts Life OS `StreamingAead` (`AES256_GCM_HKDF_4KB`) archives using either a 24-word BIP-39 phrase or an `scrypt`-wrapped recovery passphrase.

```bash
python3 -m venv .venv
# Linux / macOS:
source .venv/bin/activate
# Windows PowerShell:
# .\.venv\Scripts\Activate.ps1

pip install -r tools/recovery/requirements.txt
python -m unittest discover -s tools/recovery -p "test_*.py" -v
```

Expected output: All 3 recovery unit tests pass (`OK`), verifying key unwrapping, BIP-39 checksum validation, and Tink `StreamingAead` decryption round-trips against cross-language test vectors.

### Optional: Install `lifeos-decrypt` CLI Locally

```bash
pip install -e ./tools/recovery
lifeos-decrypt --help
```

## 2. Android Lint, Unit Tests & Debug APK Build (~45 seconds after Gradle cache warm-up)

Requires **JDK 17** and **Android SDK Platform 35**.

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Expected output:
- `lintDebug`: 0 errors (`abortOnError = true`).
- `testDebugUnitTest`: All unit test suites pass across collectors, sleep fusion engine, `daily_rollups`, tasks/reminders, export/import, Tink/BIP-39 security, and Drive sync.
- `assembleDebug`: Produces `app/build/outputs/apk/debug/app-debug.apk`.
