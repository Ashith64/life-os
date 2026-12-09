# Life OS — Decisions Log

## Accepted Defaults (from Execution Plan Section 1)

| Date | Area | Decision | Status |
| --- | --- | --- | --- |
| 2026-12-09 | Module & package | Single Gradle module, package `app.lifeos` | Accepted default (changeable before Phase 1) |
| 2026-12-09 | Recurring tasks | Missed recurring default tasks stay `missed` on their own day and are never copied onto today; Today shows a read-only Missed yesterday strip | Accepted default (changeable before Phase 1) |
| 2026-12-09 | `QUERY_ALL_PACKAGES` | Used in `spikes/spike-a` only to resolve app labels; the real Life OS app (`app/`) must **not** copy `QUERY_ALL_PACKAGES` without an explicit decision | Approved (2026-12-09): private personal app not targeting Play Store; approved for resolving app labels/icons in Screen tab |

## Phase 0 Spike Results

Record each spike's outcome (`works`, `partly works`, `fails`), key measurements, and any plan adjustments below.

- **Spike A (Usage events):** `works` — Tested on Samsung M35 5G (`user 0`, Yesterday `00:00–24:00`). All 9 event types captured (`SCREEN_INTERACTIVE` 167, `SCREEN_NON_INTERACTIVE` 166, `KEYGUARD_SHOWN` 111, `KEYGUARD_HIDDEN` 111, `ACTIVITY_RESUMED` 1302, `ACTIVITY_PAUSED` 1303, `ACTIVITY_STOPPED` 1198, `DEVICE_SHUTDOWN` 2, `DEVICE_STARTUP` 1). App-Foreground (`6h 34m 31s` = `394.5 min`) matched Digital Wellbeing (`6h 40m` = `400.0 min`) within **`-5.5 min` (`-1.4%`)**; Screen-On (`7h 12m 06s` = `432.1 min`) was `+32.1 min` (`+8.0%`). Note: Samsung Dual App (`user 95`) isolates `UsageStatsManager` app events, so always install/run in `user 0` (`adb install --user 0`).
- **Spike B (Sleep API):** `partly works` (provisional — moving forward without 2-day wait) — Tested on Samsung M35 5G (`user 0`). `ACTIVITY_RECOGNITION` + `PendingIntent.FLAG_MUTABLE` + `goAsync()` delivered `SLEEP_CLASSIFY` within 3s (`confidence=92, motion=1, light=3`), and `RE_REGISTER_ON_LAUNCH` succeeded after `adb install --user 0 -r`. `FLAG_IMMUTABLE`, `WorkManager` handoff, `BOOT_COMPLETED`, and 2-night `SLEEP_SEGMENT` arrival latency left unverified/running passively; Phase 4 sleep engine remains safe via its inactivity-only fallback.
- **Spike C (URL reader):** Pending
- **Spike D (Drive):** Pending
- **Spike E (Background reliability):** Pending
- **Spike F (Biometric):** `works` — Tested on Samsung M35 5G (`user 0`, One UI). `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` unlocked via fingerprint and device PIN fallback cleanly, `WindowManager.LayoutParams.FLAG_SECURE` blocked hardware screenshots and hid the Recents preview when enabled, and `5s`/background re-lock + rotation checks passed.
- **Optional Spike G (UI reference):** `works` — Inspected `akaMrNagar/Mindful` (read-only) and documented Compose Material 3 tokens (`#3F51B5` seed + AMOLED dark option, `24.dp`/`6.dp` grouped card radii with `4.dp` gaps, `80.dp` auto-hiding `NavigationBar`, `232.dp` gradient bar chart, and `350 ms` motion specs) in `docs/UI_REFERENCE.md`.
