# Life OS — Data Schema & Core Specs

This document is the single source of truth for the data model, day-file mirror, collectors, sleep engine, task rules, rollups, and Drive sync.

## 1. Event Envelope (every raw record)

- `id` (UUID)
- `ts_utc` (epoch millis)
- `tz_offset_min` (integer minutes)
- `local_date` (derived with the day-cutoff hour, stored at write time, `yyyy-MM-dd`)
- `stream` (string)
- `type` (string)
- `payload` (JSON)
- `source` (string)
- `schema_version` (integer)
- `app_version` (string)

## 2. Room Tables

- **`events`**: append-only logs. Streams: `screen`, `app_session`, `web`, `battery`, `sleep_api`, `heartbeat`, `notif_count`, `steps`, `checkin`, `place`. Indexed on `(local_date, stream)` and `(stream, ts_utc)`.
- **`task_templates`**: `title`, `recurrence` (`daily` or `weekdays`), `active_from`, `active_to`, `sort_order`, `archived` flag, `reminder_enabled` flag, `reminder_hour` (`0..23`), `reminder_minute` (`0..59`).
- **`task_instances`**: `date`, `template_id` (nullable for extras), `title` snapshot, `status` (`open`, `done`, `missed`, `done_late`), `completed_ts`, `origin_date`, `days_overdue`, `carry_over` flag, `is_extra`.
- **`journal_questions`**: `text`, `sort_order`, `active` flag.
- **`journal_entries`**: `local_date`, `answers` (JSON keyed by question id, with question text snapshot), `free_text`, `mood`.
- **`attachments`**: `entry_id`, `relative_path`, `mime`, `size`, `sha256`.
- **`sleep_nights`**: `night_date`, `bed_ts`, `wake_ts`, `source` (`auto`, `health_connect`, `edited`), `confidence` (0–1), `verified` flag, `awakenings`, `nap` flag, `engine_version`, `quality` (`1..5`, nullable).
- **`daily_rollups`**: `local_date`, `metrics` (JSON), `rollup_version`. Rebuildable at any time from raw tables.
- **`sync_state`**: one row per file with `relative_path`, `content_hash`, `drive_file_id`, `last_success_ts`, `last_error`.
- **`pending_drive_deletes`**: `drive_file_id`, `queued_ts`, cleared only after Drive returns `204` or `404` so hard deletes never leave orphaned Drive files.

## 3. Day Files (same layout on phone and Drive)

```text
LifeLog/
  days/2026-12-09/
    events_screen.jsonl   events_app_session.jsonl   events_web.jsonl
    events_sleep_api.jsonl   events_checkin.jsonl   events_misc.jsonl
    tasks.json   journal.json   sleep.json   rollup.json
    media/  photo_081500.webp  video_204200.mp4
  _meta/  manifest.json  data_dictionary.md  schema_version.txt
```

- Files are regenerated for a day whenever any row for that day changes (idempotent).
- Every file read and write goes through `StorageCipher`.
- Each file is hashed and uploaded separately so editing a journal line never re-uploads a video.

## 4. Collectors

- A WorkManager periodic job (15 minutes) reads `UsageStatsManager` events since a stored watermark, de-duplicates on `(ts, type, package)`, and stores raw events. It also stores a charging snapshot and a heartbeat event each run.
- Because Android retains usage events for a limited window, the app also runs a catch-up on app open.
- Events read: `SCREEN_INTERACTIVE`, `SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN`, `KEYGUARD_HIDDEN`, `ACTIVITY_RESUMED`, `ACTIVITY_PAUSED`, `ACTIVITY_STOPPED`, `DEVICE_SHUTDOWN`, and `DEVICE_STARTUP` (`MOVE_TO_FOREGROUND` and `MOVE_TO_BACKGROUND` are deprecated).
- Persist open-session state between runs so a session spanning a watermark or midnight is not lost.
- Close any open session at `SCREEN_NON_INTERACTIVE` or `DEVICE_SHUTDOWN`, and ignore open events between `DEVICE_SHUTDOWN` and `DEVICE_STARTUP` (their closing time is unknown).
- Heartbeats are an app-health diagnostic only: overnight Doze can delay periodic WorkManager jobs by hours, so a missing heartbeat never vetoes a sleep night. Real power-offs come from `DEVICE_SHUTDOWN` and `DEVICE_STARTUP`.

## 5. Sleep Engine v1 (pure Kotlin, fully unit tested)

1. Inputs for a night window (`20:00` to `14:00` local): screen and keyguard events, app sessions, charging snapshots, heartbeats, and raw Sleep API segment and classification events.
2. Find inactivity gaps (no interactive screen or foreground app). Merge gaps separated by under 20 minutes of activity and count the interruptions as awakenings.
3. Pick the longest merged gap of at least 3 hours as the night. Gaps of 30 to 180 minutes between `11:00` and `19:00` are nap candidates and never auto-verified.
4. Bed estimate: gap start + bed offset. Wake estimate: gap end - wake offset (user wakes before first unlock). Offsets start at `0` and are learned.
5. If a Sleep API segment overlaps the gap by at least 70%, blend the two estimates and raise confidence. If they disagree strongly, lower confidence. No API data means gap-only with lower confidence.
6. If `DEVICE_SHUTDOWN` and `DEVICE_STARTUP` events show the phone was powered off for the window, write no data instead of sleep. Missing WorkManager heartbeats alone never discard a night.
7. Calibration: median of `(confirmed - estimated)` over the last 5 or more verified nights, clipped to `±45` minutes, separately for bed and wake. Unverified nights never train it.
8. Morning notification at user-set time: **Confirm** or **Edit**. No response saves the estimate as unverified with its confidence, and one reminder is sent at midday. A late Sleep API segment silently refines an unverified night and never changes a confirmed or edited one.
9. Handle time-zone changes, daylight saving, and midnight crossings explicitly in tests.

### Sleep API registration rules
- Check `ACTIVITY_RECOGNITION` runtime permission before registering.
- Build the `PendingIntent` with `FLAG_MUTABLE` (confirm in Spike B against `FLAG_IMMUTABLE`).
- Do no database work directly in `onReceive`; use `goAsync` with short work or hand off to WorkManager immediately.
- Make registration idempotent and run it on `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, and every app launch.

## 6. Tasks

- At the logical day start (configurable cutoff hour, default `04:00`) and on first open, generate that day's instances from active templates (idempotent: never create duplicates).
- Yesterday's open recurring defaults become `missed` on yesterday and are never copied onto today; Today shows a read-only **Missed yesterday** strip.
- One-off, extra, and `carry_over`-flagged tasks move forward as one task keeping `origin_date` and `days_overdue`; completing it later marks it `done_late`.
- Editing a template changes future days only. Past instances keep their `title` snapshot.

## 7. Rollups & Drive Sync

- **Rollups per day:** sleep duration and times, total screen time, per-app and per-site top lists, unlocks, tasks done and missed, mood and energy averages. Computed by a nightly worker; Today is recomputed incrementally while open.
- **Sync:** for each changed day, write day files, compare per-file hash, upload to `LifeLog` (multipart for small files, resumable for media), record Drive file ids, retry with exponential backoff, and show last successful sync on the dashboard.
- **Deletes:** local deletes are queued in `pending_drive_deletes` and cleared only after Drive returns `204` or `404`.
- **Auth:** `AuthorizationClient.authorize` with `drive.file` scope; access token used directly with Drive REST API. On HTTP 401, re-authorize and retry once (clearing cached token first if Spike D shows stale token caching).
