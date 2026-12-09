---
name: verify-android
description: Run ./gradlew lintDebug testDebugUnitTest assembleDebug and summarise failures only. Do not use for on-device checks (use device-test instead).
---
# Verify Android

Run the standard Android verification gate and report only failures or a concise pass confirmation.

## Steps
1. Run:
   ```powershell
   ./gradlew lintDebug testDebugUnitTest assembleDebug
   ```
2. If all tasks pass, report pass status concisely.
3. If any task fails, summarize only the failing tests, lint errors, or compilation errors with file paths and line numbers. Do not dump full passing logs.

## Negative trigger
Do NOT use this skill for on-device installation, logcat inspection, or Samsung battery/permission checks — use `device-test` for those.
