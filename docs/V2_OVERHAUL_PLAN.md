# Life OS V2 Overhaul Plan (Phone-Only Accuracy, Media Capture & Mindful-Style Smoothness)

## Goals
1. **12:00 AM Midnight Reset**: Remove the 4:00 AM day-cutoff concept (`DayCutoff.DEFAULT_CUTOFF_HOUR = 0`) and remove the Day Cutoff setting from `More`.
2. **Digital Wellbeing-Accurate Screen Time + Persisted App Names**: Re-architect usage collection & daily screen-time calculation using a clean `UsageStatsManager.queryEvents()` state machine (matching ActivityWatch `aw-android` / Mindful / Digital Wellbeing midnight boundaries) and persist resolved app display names in Room (`app_metadata`, Room `v1 -> v2`) so uninstalled apps never lose their readable name.
3. **Reliable Website Tracking**: Upgrade `WebAccessibilityService` and `web_accessibility_service_config.xml` using ActivityWatch / Mindful patterns (100ms timeout, `flagRetrieveInteractiveWindows`, multi-browser package support, multiple candidate URL-bar view IDs + safe top-toolbar `EditText` fallback, while still skipping incognito & `isPassword` nodes).
4. **System-Backed Steps & Phone-Only Sleep (`Health Connect` + 4-Signal Fusion)**:
   - **Health Connect first**: Read daily `StepsRecord` and any `SleepSessionRecord` from Health Connect (`androidx.health.connect:connect-client:1.1.0`) on app open/resume so Steps match Samsung Health and any synced sleep record is imported automatically.
   - **Upgraded phone-only sleep engine (primary fallback when Health Connect has no sleep record)** fusing 4 passive, zero-extra-battery signals:
     1. Google Sleep API (`SleepClassifyEvent` light/motion/confidence samples + `SleepSegmentEvent`).
     2. `UsageStatsManager` screen-off / unlock timeline (treat brief `< 5 min` mid-night unlocks as awakenings, not wake-up).
     3. Scheduled alarm context (`AlarmManager.getNextAlarmClock()`) and overnight charging state to anchor the real sleep window and avoid evening desk-idle false positives.
     4. Personal bed/wake offset calibration trained **only** on user-confirmed or user-edited nights (`verified == true`).
   - **Verification + Auto-Log**: Send one morning Confirm / Edit notification once wake-up is detected; if not verified by end of day, keep it automatically logged as an unverified estimate so there are no gaps; late Health Connect or Sleep API updates may refine unverified nights but never overwrite confirmed or edited nights.
5. **Journal Direct Camera & In-App Audio Recording**: Add system Camera photo capture (`TakePicture` via `FileProvider`) and an in-app **Audio Recorder** (`MediaRecorder` AAC/M4A + inline playback), both encrypted at rest via `DelegatingStorageCipher`.
6. **Mindful-Style Smoothness & Simplified 4-Card Dashboard**: Simplify `TodayScreen` to 4 clean cards (Screen Time + top apps, Body & Rest, Today's Tasks, Daily Check-In & Journal), trim clutter from `More`, and add spring-based animations, animated counters/progress rings, and smooth Compose navigation transitions.
7. **Drive Backup & Encryption**: Preserve all existing Tink `StreamingAead` encryption and Google Drive backup/restore invariants.
