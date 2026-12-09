# Life OS: Full Execution Plan for Antigravity

Prepared for Ashith, 9 December 2026. Target: Android app on a Samsung M35 5G. Stack: Kotlin and Jetpack Compose.

## 0. How to use this plan

- This document is the single source of truth. Sections marked FILE are meant to be saved into the repo as-is.
- Work one phase at a time. Do not start phase N+1 until phase N passes its Done-when list on your real phone.
- Anything marked ASSUMPTION is a default I chose. Change it before Phase 1 if you disagree.
- Prompts are written to be pasted straight into Antigravity. They avoid apostrophes and quotes on purpose. Status: version 2, locked on 9 December 2026. Next step: Day 0 setup, then Phase 0, Spike A.

## 1. What we are building (locked decisions)

| Area | Decision |
| --- | --- |
| Goal | A private Android lifelogging app: sleep, screen time, websites, tasks, journal, check-ins and media, with a calm Mindful-style dashboard, automatic Google Drive backup, and full export, built for future data and AI analysis. |
| Platform | Android only (iOS blocks this data). Test device: Samsung Galaxy M35 5G. minSdk 33 (one personal device, so older Android branches are dropped). |
| Stack | Kotlin, Jetpack Compose (Material 3), Hilt, Room, WorkManager, CameraX, Media3 Transformer, Coil, kotlinx.serialization, Drive REST API, Google Identity Services authorization, androidx.biometric. ASSUMPTION: single Gradle module, package app.lifeos. |
| Source of truth | The Room database on the phone. A per-day raw mirror (JSON Lines and JSON) is generated from it, with the same folder layout locally and on Drive. This replaces my earlier append-only segment idea: since you want real delete, regenerating a day file is simpler and safer. |
| Delete | Real delete with a confirmation. The change reaches Drive at the next sync. |
| Lock | Biometric prompt (phone PIN fallback) on open and after 60 seconds in the background. Collectors keep running while locked. |
| Drive | Backup only. One folder named LifeLog, a days folder with one subfolder per day, only changed files uploaded (hashes tracked per file), on Wi-Fi while charging or via Sync now. drive.file scope. |
| Encryption | Phase 8, last. Tink, random master key, a 24-word BIP-39 recovery phrase that is the exact encoding of the 256-bit master key, shown once at setup, plus a passphrase-wrapped copy of the key kept in Drive. Room stays on Android file-based encryption and the biometric lock (no SQLCipher). A StorageCipher interface with a no-op version exists from Phase 1, so Phase 8 swaps Tink in without rewriting earlier phases. The master key is never fed directly into Tink's streaming cipher: a Tink StreamingAead keyset stored in LifeLog/\_meta is encrypted by the master key, so the recovery phrase and the passphrase both unlock the same keyset. |
| Sleep | Fully passive. Google Sleep API plus screen and unlock events from UsageStatsManager, fused by our own engine. Morning Confirm or Edit notification. Unverified nights are saved as estimates. |
| Websites | Own Accessibility service reading the browser URL bar, modelled on Curbox and ActivityWatch. Best effort. Chrome and Samsung Internet first. |
| Tasks | User-defined default tasks, editable any time, regenerate every day, plus extras. ASSUMPTION: a missed recurring default stays Missed on its own day and is never copied onto today (Today shows a read-only Missed yesterday strip). One-off and extra tasks carry forward as a single moving task with an origin date and days overdue. The logical day starts at a configurable cutoff hour (default 04:00). |
| Journal | User-defined default questions (editable), free text, photo, video and file attachments. |
| Check-ins | 2-3 one-tap mood, energy and stress prompts a day, plus context tags. |
| Export | Per-stream CSV and JSON, full ZIP, date ranges, media optional, data dictionary included, and import/restore from the same format. |
| Performance | The dashboard reads precomputed rollups only. No heavy work on the main thread. |
| Not in v1 | iOS, sonar sleep tracking, YouTube history import, background location and places, notification content, call and SMS logs, Play Store release. |

## 2. Critical review of the Antigravity playbook

The PDF is a useful map, but I treat it as secondary. It is compiled from blogs, forum threads and community posts, and its versions, prices, quotas and model names change fast. I could not verify them here, so confirm anything you depend on in the official docs (antigravity.google/docs) first.

**Adopt**

- Spec first: run /plan together with /grill-me before code. The risky parts of this project are design decisions, not typing.
- A short AGENTS.md (about 30 lines) plus a few narrow rules. The guide warns that rules are silently dropped when frontmatter is wrong or the 20,000-token budget is exceeded.
- Git discipline: commit after every thin slice, because the repo is the memory. The guide also reports that quota exhaustion can wipe CLI context.
- Deterministic gates (hooks and test commands) instead of trusting the model.
- /goal for evidence-verified completion, /learn after non-obvious fixes, /compact to control context.
- Orchestrator as the default model, and a stronger standalone model only for hard debugging.

**Skip for this project**

- /swarm, /teamwork, Remote Agents, sidecars, automations, /run-workflow, the Python SDK and CI autofix. Parallel agents burn compute-based quota (the guide says the free tier exhausts quickly), and this is a sequential one-developer build.
- Large third-party skill packs and community plugins. They bloat the shared context budget and are a supply-chain and prompt-injection risk. The guide itself lists injection and sandbox-escape disclosures. Write four tiny skills yourself.
- Extra MCP servers beyond the one bundled in the official Google Developer Knowledge plugin.
- Custom subagents, except possibly one read-only reviewer later.

**Gaps (the guide is web-centric, this project is Android)**

- /browser verification, Zod and Postgres examples do not apply. Our gates are Gradle tasks and adb on a real phone.
- Nothing about OEM battery behaviour, special permissions or on-device testing. Phase 0 and the device checklists cover that.
- The Antigravity App has no code editor, and the Android SDK and Gradle must be installed locally. Use Android Studio with the Antigravity extension (the guide lists Android Studio as supported) or the agy CLI in a terminal beside it.
- Hook examples use bash scripts. On Windows, write PowerShell scripts or run through Git Bash.
- The guide says the CLI terminal sandbox is off by default outside auto mode. Do not use fully automatic permission modes in early phases. Use deny hooks and an allow-list.

**Risks from the guide to plan around**

- Quotas are compute-based and unpublished. Keep prompts narrow, one agent at a time, and set AI credit overages to Never on a paid plan.
- The guide reports account lockouts and long appeal queues, and suggests isolating Antigravity on a secondary Google account. Consider that, and keep the Life OS Drive on a stable account you will never lose.

**Update after checking official Google pages.** The Android gap above is smaller than I first wrote. Antigravity has an official Android CLI plugin. Google's Android documentation says it adds Compose Previews, a Device Hub for physical devices, and search of the official Android knowledge base. There is also an official Google Developer Knowledge plugin for current API documentation. Install those two, keep refusing community packs, and confirm in Phase 0 that they work on your setup.

## 3. Day 0 setup checklist

1. **Windows tools.** Android Studio (stable), bundled JDK, SDK for the latest stable API level, platform-tools with adb on PATH, and Git.
2. **Repo first.** Run git init and make an initial commit before attaching the folder to Antigravity. The guide says an uninitialized folder disables New Worktree Mode.
3. **Antigravity.** Install the App, the agy CLI and the Android Studio extension, then the two official Google plugins: the Android CLI plugin (agy plugin install android-cli-plugin@antigravity-plugins-official) and the Google Developer Knowledge plugin, both from the Build with Google shelf. Sign in, run agy --version, and turn on the context and quota indicator. Free works but has a weekly quota. Pro helps if you hit it.
4. **Phone.** Turn on Developer options, USB debugging and Wireless debugging. Turn Samsung Auto Blocker off while developing (as far as I know it can block USB commands and sideloading). Confirm adb devices lists the phone.
5. **Samsung battery (every new install).** Set the app to Unrestricted, remove it from Sleeping apps and Deep sleeping apps, and turn off Put unused apps to sleep.
6. **Release keystore.** Create it now. Store it in a password manager and in two offline places. Never put it in the repo. Keep passwords in \~/.gradle/gradle.properties. If you lose it, Drive access for the app breaks.
7. **Google Cloud.** Create a project, enable the Drive API, set the OAuth consent screen to External and publish it to In production (as far as I know, Testing-mode tokens expire after about 7 days). Use only the drive.file scope (Google classifies it as non-sensitive, which needs only basic app verification). An Android OAuth client takes a single SHA-1, so create two Android OAuth clients in the same project (one with the debug SHA-1, one with the release SHA-1), or sign debug builds with the permanent keystore.
8. **.gitignore.** local.properties, \*.jks, \*.keystore, build/, .gradle/, any file with secrets.
9. **Branches.** main plus one branch per phase, and a tag phase-N-done when a phase passes.

## 4. Repo and harness (FILE)

```
lifeos/
  AGENTS.md
  .agents/
    rules/        android-kotlin.md  data-and-sync.md  performance.md  privacy-security.md
    skills/       verify-android/  device-test/  schema-change/  sleep-replay/
    hooks.json
  scripts/        guard-shell.ps1
  docs/           PLAN.md  DATA_SCHEMA.md  DECISIONS.md  DEVICE_CHECKLIST.md
  app/
```

### AGENTS.md (FILE, keep it this short)

```
# Life OS
Android-only private lifelogging app (Kotlin, Compose, Room, Hilt, WorkManager). Device: Samsung M35 5G.
Read docs/PLAN.md for the current phase and docs/DATA_SCHEMA.md before touching data code.

## Always
- One phase at a time. Do only what the current phase in docs/PLAN.md lists.
- Plan first (/plan), then implement. Commit after every thin slice with a clear message.
- Verify before reporting done: ./gradlew lintDebug testDebugUnitTest assembleDebug must pass.
- Never run long work on the main thread. Never read raw events on the dashboard; use daily_rollups.
- Never log or print personal data. Never commit secrets, keystores or google-services files.
- Do not add libraries without asking. Prefer androidx and Google libraries.
- Every event and exported file carries schema_version. Changing a table needs a Room migration and a test.
- Pure logic (sleep engine, task generation, rollups, export) must have unit tests.
- If a task needs a real phone check, stop and list the exact steps for the human.

## Map
- app/src/main/java/app/lifeos/: core, collectors, features, sync, export, security, ui
- Rules in .agents/rules, procedures in .agents/skills, decisions in docs/DECISIONS.md
```

### Rules (FILE, frontmatter must be exact)

`.agents/rules/android-kotlin.md`

```
---
trigger: glob
globs: '**/*.kt'
description: Kotlin and Compose conventions for Life OS.
---
- Compose: stateless composables, state hoisted to ViewModels, collectAsStateWithLifecycle, stable keys in lazy lists.
- Coroutines: inject dispatchers, no GlobalScope, no blocking calls on Main.
- Room: DAOs return Flow for UI; heavy queries paged; indexes on date and type.
- No Android Context in ViewModels except via Application-scoped Hilt bindings.
```

`data-and-sync.md` (trigger: glob on data, sync and export packages): UTC epoch millis plus tz offset on every record, day boundaries use local date, day files are regenerated from the database and are idempotent, uploads compare content hash before sending.

`performance.md` (trigger: model\_decision): budgets from section 8 of this plan, no work in Application.onCreate beyond Hilt and WorkManager setup, measure before optimizing.

`privacy-security.md` (trigger: always\_on, 6 lines): no network calls except Drive, no analytics SDKs, FLAG\_SECURE on sensitive screens, notification counts only never content, no secrets in logs.

Full frontmatter for the other three rules (exact snake\_case trigger values, glob patterns in quotes):

```
---
trigger: glob
globs: '**/sync/**/*.kt, **/export/**/*.kt, **/core/**/*.kt'
description: Data, day-file and Drive sync invariants.
---
- UTC epoch millis plus tz offset on every record; local_date uses the day-cutoff setting.
- Day files are regenerated from the database, idempotent, and every file read or write goes through StorageCipher.
- Hash and upload each file separately; queue Drive deletes in pending_drive_deletes.
```

```
---
trigger: model_decision
description: Performance budgets and background-work rules for Life OS.
---
- Dashboard reads daily_rollups only. Batch inserts in one transaction. Nothing heavy on Main.
- Heavy work runs in WorkManager with charging and network constraints. Measure before optimizing.
```

```
---
trigger: always_on
description: Privacy and security invariants for Life OS.
---
- No network calls except Drive. No analytics or crash SDKs.
- Notification counts only, never content. No personal data in logs.
- FLAG_SECURE on sensitive screens. Never read or commit keystores or secrets.
```

### Skills (FILE, one SKILL.md each, short)

- **verify-android**: run ./gradlew lintDebug testDebugUnitTest assembleDebug, summarise failures only. Negative trigger: do not use for on-device checks (use device-test).
- **device-test**: adb install -r, adb logcat filtered to the app tag, adb shell dumpsys for jobs and battery, and a printed checklist for the human steps. Reads docs/DEVICE\_CHECKLIST.md.
- **schema-change**: checklist for any DB change: update DATA\_SCHEMA.md, Room entity, migration, migration test, day-file writer, importer, export dictionary.
- **sleep-replay**: runs the sleep engine against fixtures in app/src/test/resources/sleep and prints a table of expected versus produced bed and wake times.

Keep every description under 1,024 characters and every body under 500 lines.

### Hooks and permissions (FILE)

`.agents/hooks.json` (Windows: scripts are PowerShell, so the command calls powershell):

```
{
  "block-destructive": {
    "PreToolUse": [
      { "matcher": "run_command",
        "hooks": [{ "type": "command", "command": "powershell -NoProfile -ExecutionPolicy Bypass -File scripts/guard-shell.ps1", "timeout": 10 }] }
    ]
  }
}
```

- **guard-shell.ps1** denies: rm -rf and Remove-Item -Recurse on anything outside build folders, git push --force, git reset --hard, reading or copying \*.jks or \*.keystore, piping curl or irm into a shell.
- **stop-gate.ps1** is not used. Do not add a Stop hook that runs Gradle: Stop fires at the end of every agent turn, so it would build after every reply and burn quota. Gradle runs only at the /goal gate and in the verify-android skill. Hook scripts must print only their JSON decision on stdout and send all other output to stderr.
- **Permissions allow-list** (CLI settings): gradlew, adb, and git status, diff, log, add, commit, branch, checkout, worktree. Everything else asks.
- Check the exact hook and settings file locations in the official docs for your installed version before relying on them.

## 5. Specs the agent must follow

Save this section as docs/DATA\_SCHEMA.md and docs/PLAN.md (decisions plus phase status).

### 5.1 Event envelope (every raw record)

id (UUID), ts\_utc (epoch millis), tz\_offset\_min, local\_date (derived with the day-cutoff hour, stored at write time, yyyy-MM-dd), stream, type, payload (JSON), source, schema\_version, app\_version.

### 5.2 Tables

- **events**: append-only logs. Streams: screen, app\_session, web, battery, sleep\_api, heartbeat, notif\_count, steps, checkin, place. Indexed on (local\_date, stream) and (stream, ts\_utc).
- **task\_templates**: title, recurrence (daily or weekdays), active\_from, active\_to, sort\_order, archived flag.
- **task\_instances**: date, template\_id (nullable for extras), title snapshot, status (open, done, missed, done\_late), completed\_ts, origin\_date, days\_overdue, carry\_over flag, is\_extra.
- **journal\_questions**: text, sort\_order, active flag. **journal\_entries**: local\_date, answers (JSON keyed by question id, with the question text snapshot), free\_text, mood. **attachments**: entry id, relative path, mime, size, sha256.
- **sleep\_nights**: night\_date, bed\_ts, wake\_ts, source (auto, edited), confidence 0-1, verified flag, awakenings, nap flag, engine\_version.
- **daily\_rollups**: local\_date, metrics (JSON), rollup\_version. Rebuildable at any time from raw tables.
- **sync\_state**: one row per file with relative\_path, content\_hash, drive\_file\_id, last\_success\_ts, last\_error. pending\_drive\_deletes: drive\_file\_id, queued\_ts, cleared only after Drive returns 204 or 404, so hard deletes never leave orphaned Drive files.

### 5.3 Day files (same layout on phone and Drive)

```
LifeLog/
  days/2026-12-09/
    events_screen.jsonl   events_app_session.jsonl   events_web.jsonl
    events_sleep_api.jsonl   events_checkin.jsonl   events_misc.jsonl
    tasks.json   journal.json   sleep.json   rollup.json
    media/  photo_081500.webp  video_204200.mp4
  _meta/  manifest.json  data_dictionary.md  schema_version.txt
```

Files are regenerated for a day whenever any row for that day changes, and each file is uploaded only when its own content hash differs, so editing a journal line never re-uploads a video.

### 5.4 Collectors

- A WorkManager periodic job (15 minutes) reads UsageStatsManager events since a stored watermark, de-duplicates on (ts, type, package), and stores raw events. It also stores a charging snapshot and a heartbeat event each run. Android keeps these events for only a limited window, so the app also runs a catch-up when it is opened.
- Read SCREEN\_INTERACTIVE, SCREEN\_NON\_INTERACTIVE, KEYGUARD\_SHOWN, KEYGUARD\_HIDDEN, ACTIVITY\_RESUMED, ACTIVITY\_PAUSED, ACTIVITY\_STOPPED, DEVICE\_SHUTDOWN and DEVICE\_STARTUP (MOVE\_TO\_FOREGROUND and MOVE\_TO\_BACKGROUND are deprecated). Persist open-session state between runs so a session spanning a watermark or midnight is not lost. Close any open session at SCREEN\_NON\_INTERACTIVE or DEVICE\_SHUTDOWN, and ignore open events between DEVICE\_SHUTDOWN and DEVICE\_STARTUP, because the Android documentation says their closing time is unknown.
- Heartbeats are an app-health diagnostic only. Overnight Doze can delay periodic WorkManager jobs by hours, so a missing heartbeat never vetoes a sleep night. Real power-offs come from DEVICE\_SHUTDOWN and DEVICE\_STARTUP events.

### 5.5 Sleep engine v1 (pure Kotlin, fully unit tested)

1. Inputs for a night window (20:00 to 14:00 local): screen and keyguard events, app sessions, charging snapshots, heartbeats, and raw Sleep API segment and classification events.
2. Find inactivity gaps (no interactive screen or foreground app). Merge gaps separated by under 20 minutes of activity and count the interruptions as awakenings.
3. Pick the longest merged gap of at least 3 hours as the night. Gaps of 30 to 180 minutes between 11:00 and 19:00 are nap candidates and never auto-verified.
4. Bed estimate: gap start plus bed offset. Wake estimate: gap end minus wake offset (you wake before your first unlock). Offsets start at 0 and are learned.
5. If a Sleep API segment overlaps the gap by at least 70 percent, blend the two estimates and raise confidence. If they disagree strongly, lower confidence. No API data means gap-only with lower confidence.
6. If DEVICE\_SHUTDOWN and DEVICE\_STARTUP events show the phone was powered off for the window, write no data instead of sleep. Missing WorkManager heartbeats alone never discard a night.
7. Calibration: use the median of (confirmed minus estimated) over the last 5 or more verified nights, clipped to plus or minus 45 minutes, separately for bed and wake. Unverified nights never train it.
8. Morning notification at a user-set time: Confirm or Edit. No response saves the estimate as unverified with its confidence, and one reminder is sent at midday. A Sleep API segment can arrive hours after you wake, so a late segment silently refines an unverified night and never changes a confirmed or edited one. The notification fires at your set time, or on the first collector run after it.
9. Handle time-zone changes, daylight saving and midnight crossings explicitly in tests.

**Sleep API registration rules**

- Check the ACTIVITY\_RECOGNITION runtime permission before registering.
- Build the PendingIntent with FLAG\_MUTABLE so Play services can attach event data. I could not confirm this in the documentation I read, so Spike B must test mutable against immutable and keep whichever delivers events.
- Do no database work directly in onReceive. Use goAsync with short work, or hand off to WorkManager immediately.
- Make registration idempotent and run it on BOOT\_COMPLETED, MY\_PACKAGE\_REPLACED and every app launch. An adb install -r update may drop registrations, and guarding against that costs nothing.
- Google codelab timing: the first classification event appears after about 10 minutes, and segment events within a day.

### 5.6 Tasks

- At the logical day start (a configurable cutoff hour, default 04:00, so late-night work stays on the same day) and on first open, generate that day instances from active templates. Idempotent: never create duplicates.
- Yesterday open recurring defaults become missed on yesterday and are never copied onto today; Today shows a read-only Missed yesterday strip. One-off, extra and carry\_over-flagged tasks move forward as one task that keeps its origin\_date and a days\_overdue count; completing it later marks it done\_late.
- Editing a template changes future days only. Past instances keep their title snapshot.

### 5.7 Rollups and Drive sync

- Rollups per day: sleep duration and times, total screen time, per-app and per-site top lists, unlocks, tasks done and missed, mood and energy averages. A nightly worker computes them. Today is recomputed incrementally while the app is open.
- Sync: for each changed day, write day files, compare hash, upload to the LifeLog folder (multipart for small files, resumable for media), record Drive file ids, retry with exponential backoff, and show last successful sync on the dashboard. Local deletes are queued in pending\_drive\_deletes and cleared only after Drive confirms (204 or 404). Authorization uses AuthorizationClient.authorize with the drive.file scope, and the access token from the result is used directly with the Drive REST API; on HTTP 401, call authorize again and retry once; if Spike D shows it returns the same cached token, clear the cached token first (look up the exact call in the Identity documentation). Hash each file separately, never a whole day.

## 6. The loop for every phase

1. **Branch.** Create branch phase-N-name (a worktree for anything risky). Start a fresh Antigravity chat. Never carry a long chat across phases.
2. **Plan.** Paste the kickoff prompt below, then the phase prompt. Answer the grill-me questions one at a time. Read the plan artifact and approve it only when it matches this document.
3. **Build in thin slices.** Orchestrator is the default model. Logic first with unit tests, UI second. Commit after every slice.
4. **Goal gate.** Use /goal with the phase Done-when list as the completion evidence, including the Gradle commands.
5. **Device check.** Install on the M35 with the device-test skill and walk through docs/DEVICE\_CHECKLIST.md yourself. The agent cannot judge Samsung battery behaviour.
6. **Learn.** After any non-obvious fix, run /learn and approve the proposed rule or skill. Add the decision to docs/DECISIONS.md.
7. **Close.** Update phase status in docs/PLAN.md, merge to main, tag phase-N-done, and run /compact or start fresh before the next phase.

**Kickoff prompt (paste at the start of every phase):**

```
/plan /grill-me
Read AGENTS.md, docs/PLAN.md and docs/DATA_SCHEMA.md first. We are starting the phase named below.
Interview me one question at a time about anything ambiguous, then write an implementation plan
with thin slices, files to touch, tests to write, and the exact gate commands. Do not write code
until I approve the plan.
```

**Quota habits.** One agent at a time. Reference exact paths with @. Pass single test classes to Gradle while iterating and run the full suite only at the gate. Keep MCP servers off. Use /compact when the chat grows. If you hit the quota wall, commit, note the next slice in docs/PLAN.md, and resume in a fresh chat later.

## 7. Phases

### Phase 0: Risk spikes (2-3 days, throwaway code)

Goal: prove the six risky things on your real M35 before building the app. Put them in a separate branch or folder named spikes. Nothing here is reused except what you copy deliberately.

| Spike | What to prove | Go or no-go rule |
| --- | --- | --- |
| A. Usage events | Read screen, keyguard and activity events with UsageStatsManager and compare the totals with Digital Wellbeing for the same day | Within a few percent, otherwise investigate before Phase 3 |
| B. Sleep API | Register, log segment and classification events to a file, survive a reboot and an adb install -r update, test a mutable versus immutable PendingIntent, write incoming events through goAsync or an immediate one-time WorkManager job, run two nights and note how late the segment event arrives | If it never fires, Phase 4 uses the inactivity engine only |
| C. URL reader | Accessibility service reads the URL with findAccessibilityNodeInfosByViewId only (no full tree walks) in Chrome and Samsung Internet; test incognito heuristics (Android has no incognito API, so best effort) and measure CPU while scrolling | If a browser fails, support only the one that works |
| D. Drive | Authorize drive.file, create LifeLog, upload, download, reinstall and confirm the app still sees the folder, confirm the token still works after 8 or more days in production mode, and test both the debug and release OAuth clients, and check whether calling authorize again after an HTTP 401 returns the same stale cached token | If this fails, Phase 5 ships export-to-share only until fixed |
| E. Background reliability | WorkManager 15-minute job with a heartbeat for 24 hours on the M35 with Unrestricted battery | Daytime runs should happen on time. Overnight gaps of a few hours are normal Doze behaviour, not a failure; the pass test is that every event is caught up after each gap |
| F. Biometric | BiometricPrompt with PIN fallback, plus FLAG\_SECURE | Must work on the M35 |

Prompt for each spike (change the letter and text):

```
Create a minimal throwaway Android project (Kotlin, Compose) in the spikes folder for spike B only:
register for the Google Play services Sleep API, write every segment and classification event
to a text file in app storage with timestamps, re-register after boot, and add a screen that
shows the last 50 lines. No other features. Explain which permissions I must grant on the phone.
```

Done when: each spike has a written result (works, partly works, fails) saved in docs/DECISIONS.md, and the plan below is adjusted for any failure. Optional Spike G (UI reference): clone the open-source Mindful app (Flutter, GPL) from GitHub, run it on the M35, screenshot every screen, and save the screenshots with notes on colours, card shapes, charts and navigation in docs/UI\_REFERENCE.md. Also read its native Android usage-stats code as a reference for Spike A. Check the repository LICENSE file before copying any code. The plan is to recreate the look in Compose, not to port its Flutter code.

### Phase 1: Foundation

Goal: a clean project with the data model, day-file writer, lock, navigation and diagnostics, so every later phase plugs in.

```
Phase 1 Foundation. Create the Life OS Android project exactly as described in AGENTS.md and
docs/DATA_SCHEMA.md: minSdk 33, Hilt, Room with the tables in section 5.2 and schema export
(room.schemaLocation) plus a MigrationTestHelper test harness, the event envelope, a StorageCipher
interface (wrapInputStream, wrapOutputStream) with a NoOpCipher that every file read and write goes
through, a pure Kotlin DayFileWriter that generates the day files in section 5.3 from the database,
android:allowBackup=false, a bottom navigation shell with Today, Sleep, Screen, Journal and More, a calm
Material 3 theme following docs/UI_REFERENCE.md when it exists (light and dark), a biometric lock on open and after 60 seconds in background with
FLAG_SECURE, a Setup health check screen listing every permission and Samsung battery setting with
green or red status (stubs for now), and a Diagnostics screen showing collector runs, sync results and
errors from a local log table. Add a setting for the day cutoff hour (default 04:00). Write unit tests
for the writer, the envelope and the cutoff logic. Do not build any collectors yet.
```

Gates: lintDebug, testDebugUnitTest, assembleDebug. Device: app opens only after biometric, the lock returns after 60 seconds, recents screen shows no content.

Done when: the day-file writer produces correct files for fixture data, Room schema export and the MigrationTestHelper harness work (real version-to-version migration tests start when a table changes in Phase 2 or later), and file writes go through a StorageCipher with a no-op implementation, and the lock works on the M35.

### Phase 2: Tasks, journal, check-ins and media

Goal: the daily rhythm features, fully user-configurable.

```
Phase 2 Tasks, journal, check-ins and media. Build: (1) a screen to create, edit, reorder and archive
default task templates with daily or weekday recurrence; (2) a daily generator that creates task instances
for each logical day (day cutoff hour from settings, default 04:00), idempotent, run at the day start and on
first open, with the rules in section 5.6: a missed recurring default stays missed on its own day and is never
copied to today, while one-off and extra tasks carry forward as one task with origin_date and days_overdue;
(3) a Today screen showing today tasks, a read-only Missed yesterday strip, carried-over one-offs, an Add
extra task action, and completion; (4) a screen to create, edit and reorder default journal questions;
(5) a daily journal entry screen with those questions, free text and mood; (6) one-tap check-ins for mood,
energy and stress two or three times a day at user-set times, plus context tags (caffeine, gym, exam day,
sick), stored in the checkin stream; (7) attachments: photo picker, CameraX capture for photo and video, and
a file picker, branched by MIME type. Images and videos go through a background compression pipeline in
WorkManager that runs while charging (photos resized to 2000 px long side as lossy WebP quality 80, videos
transcoded with Media3 Transformer to 1080p H.264 at about 5 Mbps, original removed only after the compressed
file is verified). PDFs, audio and other files are stored untouched with a size warning above 50 MB. Open
attachments through a FileProvider and cache thumbnails once on attach. Files live under
days/yyyy-MM-dd/media, never in the database, and all file I/O goes through StorageCipher. Unit-test the
generator and carry-over logic including the day cutoff, daylight saving and a skipped week.
```

Device: capture a photo and a one-minute video, confirm compressed sizes, kill the app mid-compression and confirm it resumes.

Done when: a new day shows fresh defaults automatically, one-off tasks carry forward once while missed recurring defaults stay missed on their own day, and attachments open after compression.

### Phase 3: Screen time and phone behaviour

Goal: raw usage data you can trust.

```
Phase 3 Screen time. Implement the collector in section 5.4: a 15-minute periodic WorkManager job plus a
catch-up on app open that reads UsageStatsManager events from a stored watermark. Use SCREEN_INTERACTIVE,
SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, KEYGUARD_HIDDEN, ACTIVITY_RESUMED, ACTIVITY_PAUSED,
ACTIVITY_STOPPED, DEVICE_SHUTDOWN and DEVICE_STARTUP. Persist open-session state between runs so a session
spanning a watermark or midnight is not lost, close open sessions at SCREEN_NON_INTERACTIVE or
DEVICE_SHUTDOWN, and ignore open events between DEVICE_SHUTDOWN and DEVICE_STARTUP. Store raw events with
de-duplication, plus a charging snapshot and a heartbeat per run (heartbeats are diagnostics only, never proof
the phone was off). Never block the main thread. Add the usage access permission flow and make the Setup
health check real. Build the Screen time screen: today total, per-app list, hourly timeline, unlock count,
first and last phone use. Add the nightly rollup worker for daily_rollups. Unit-test session building with
fixture events, including events that cross midnight, a screen-off with no pause event, and a shutdown. Add
a hidden debug screen that prints raw totals so I can compare with Digital Wellbeing.
```

Device: compare a full day against Digital Wellbeing, reboot and confirm collection resumes, leave the phone untouched overnight and check heartbeats.

Done when: totals match Digital Wellbeing within the margin agreed in Spike A, and after a 24-hour run every heartbeat gap is explained by Doze, a reboot or a shutdown event, with no events lost.

### Phase 4: Sleep

Goal: automatic bed and wake times with an honest confidence score.

```
Phase 4 Sleep. Implement the sleep engine in section 5.5 as pure Kotlin with an engine_version. Register
for the Sleep API following the registration rules in section 5.5 (permission check, FLAG_MUTABLE as tested
in Spike B, no database work in onReceive, idempotent registration on boot, package replace and app launch)
and store raw segment and classification events in the sleep_api stream. A late segment event refines an
unverified night and never changes a confirmed or edited one. Create fixtures and unit tests for: normal
night, late scrolling, a phone check at 3 AM, no phone use at all, a phone powered off (shutdown and startup
events), a nap, a time-zone change and daylight saving. Build the sleep-replay skill. Add the morning
notification with Confirm and Edit actions, an Edit screen to correct bed and wake times for any past night,
the unverified-estimate rule, one midday reminder, calibration from verified nights only, a Sleep screen with
a weekly chart and confidence badges, and a clear label that sleep stages are not measured. Rebuild
daily_rollups for sleep.
```

Device: run for 14 real nights, confirm or correct each morning, and record the average error before and after calibration in docs/DECISIONS.md.

Done when: replay tests pass, 14 nights are logged, and the notification works on the M35 even after the phone sat idle all night.

### Phase 5: Drive backup

Goal: safe automatic backup of everything to the one LifeLog folder.

```
Phase 5 Drive backup. Implement Google Identity Services authorization with AuthorizationClient.authorize
for the drive.file scope and use the access token from the result directly with the Drive REST API (never
go through GoogleSignIn); on HTTP 401 call authorize again and retry once; if Spike D shows the same cached token comes back, clear the cached token first (check the Identity docs for the exact call). Create or find the single LifeLog
folder with a days folder inside it. Upload changed files per section 5.7, with content hashes and Drive file
ids tracked per file (never per day), so editing a journal line never re-uploads a video; use multipart for
small files and resumable upload for media. Add a pending_drive_deletes table so local deletes remove the
Drive file and are cleared only after Drive returns 204 or 404. Retry with exponential backoff, run on an
unmetered network while charging via WorkManager, add a Sync now button, show last successful sync and any
error on the dashboard and in Diagnostics, and show a storage meter against the 15 GB Drive limit. Add a
restore function that rebuilds the database from the Drive files. Unit-test the sync planner with a fake Drive.
```

Device: sync, toggle airplane mode mid-upload, reinstall with the same keystore, restore, and compare the data.

Done when: a fresh install restores your data from Drive and a deliberately interrupted sync completes later without duplicates.

### Phase 6: Dashboard, export and import

Goal: the Mindful-style home screen and data you can always take out.

```
Phase 6 Dashboard and export. Build the Today dashboard to match the Mindful app look captured in docs/UI_REFERENCE.md (large rounded
cards, soft colours, rings): sleep, screen time, tasks, mood and energy, sync status. It must read
only from daily_rollups and open in about a second. Add a weekly view and a simple trends screen.
Build a Data and Export screen: choose streams and a date range, export per-stream CSV and JSON or a
full ZIP with media optional, written as a stream through the Storage Access Framework so large
exports never run out of memory, include data_dictionary.md and a checksum manifest, and an Import
function that reads the same format. Add an export-then-import round-trip test.
```

Device: export a month, open the CSV on your laptop, import into a fresh install, and compare rollups.

Done when: the round trip reproduces identical rollups and the dashboard stays smooth with 6 months of generated test data.

### Phase 7: Websites and extras

Goal: the remaining streams, each optional and individually switchable.

```
Phase 7 Websites and extras. Add an AccessibilityService restricted to supported browser packages. Read
the URL bar with findAccessibilityNodeInfosByViewId using a per-browser view-id map kept in a config file
(never walk the whole node tree), debounce and throttle events, skip password nodes, and log web visit events
plus url_unavailable events. Android has no incognito API, so treat incognito handling as best effort using
the heuristics proven in Spike C, and document them. Model the approach on Curbox and ActivityWatch. Add a
Websites tab on the Screen screen. Add notification counts per app using a NotificationListener (counts only,
never content) and daily steps. Every stream gets an on/off switch, appears in export and the data dictionary,
and is rebuilt into rollups. No location or places in this version.
```

Device: browse in Chrome and Samsung Internet, check CPU and battery in Device care, and confirm incognito is skipped.

Done when: websites appear in the timeline and the battery cost stays low (see section 8).

### Phase 8: Encryption, recovery and release hardening

Goal: add encryption last, without risking your data.

```
Phase 8 Encryption. Using Google Tink only (no custom crypto), replace NoOpCipher with a Tink-based
StorageCipher. Room stays on Android file-based encryption plus the biometric lock (no SQLCipher). Add: a
random 256-bit master key and a 24-word BIP-39 recovery phrase that is the exact encoding of that key, shown
once at setup and confirmed by the user. Do not feed the master key into Tink streaming encryption directly:
create a standard Tink StreamingAead keyset, store it in LifeLog/_meta encrypted with the master key, and also
store the master key wrapped with a passphrase-derived key (Argon2id or scrypt), so both the recovery phrase
and the passphrase unlock the same keyset. Encrypt media and day files with that keyset and encrypt before
upload. Add a resumable and verifiable migration that encrypts existing data and keeps a rollback copy until
verified, and a restore flow for a new phone using either the recovery phrase or the passphrase. Provide a small
Python script using the tink package (tink-py publishes Windows wheels) that reads the keyset through a small
Aead adapter around AES-GCM and decrypts files for disaster recovery, with test vectors generated by the app
proving Kotlin and Python agree. Test the full restore on a clean install before deleting any old backup.
```

Done when: a new phone restores everything from Drive with only the passphrase, the Python script decrypts an export using the keyset in \_meta, and the release build is signed with the backed-up keystore.

## 8. Cross-cutting standards

### Performance budgets (targets to measure on the M35, not promises)

- Cold start to first frame in about one second. Dashboard opens from rollups only.
- No dropped-frame spikes while scrolling lists. Use paging, stable keys, thumbnails generated once, and Coil with downsampling.
- Dashboard queries well under 50 ms. Index by (local\_date, stream).
- Collectors batch inserts in single transactions and never run on the main thread. Total background cost should stay low in Device care battery stats; check it at the end of Phases 3, 4 and 7.
- Heavy work (compression, rollups, sync) runs in WorkManager with charging and network constraints.
- Add a baseline profile and a macrobenchmark in Phase 6 and release builds with R8.

### Permissions and special access

| Item | Used for | Note |
| --- | --- | --- |
| Usage access (special) | App and screen events | Granted in system settings; checked by the health screen |
| Accessibility service | URL bar reading | Needs Allow restricted settings if sideloaded; limited to browser packages |
| Notification listener | Notification counts | Counts only |
| ACTIVITY\_RECOGNITION | Sleep API and steps | Runtime permission |
| POST\_NOTIFICATIONS | Morning confirm, check-ins | Runtime permission on Android 13+ |
| CAMERA and RECORD\_AUDIO | Photo and video capture | Request only when used; prefer the system photo picker over storage permissions |
| Location | Not used in v1 | Left out until a later version |
| RECEIVE\_BOOT\_COMPLETED | Re-register Sleep API and workers |  |
| USE\_BIOMETRIC | App lock |  |
| INTERNET | Drive sync only | No other network calls |
| Battery Unrestricted | Reliable background work | Cannot be set by the app; the health screen guides you |

### Testing strategy

- **Unit tests** for all pure logic: sleep engine, task generator, session builder, rollups, day-file writer, sync planner, export and import.
- **Room migration tests** for every schema version.
- **Replay fixtures** for sleep, plus a synthetic data generator for 6 months of events to test speed and export.
- **A few instrumented tests** for the database and file writing, run on the phone.
- **Manual device checklist** for everything the emulator cannot judge.

### docs/DEVICE\_CHECKLIST.md (FILE)

- Install over USB, open, pass biometric, deny then grant each permission and confirm the health screen updates.
- Battery set to Unrestricted, then check the 15-minute heartbeat still runs after 2 hours with the screen off.
- Reboot: confirm workers and Sleep API are re-registered.
- Leave the phone idle overnight: confirm the morning notification and no gaps in heartbeats.
- Airplane mode during sync, then restore the network and confirm the retry succeeds.
- Kill the app from recents, then confirm collection catches up on the next open.
- Compare screen time with Digital Wellbeing for a full day.
- Check storage use and the Drive meter after a week.

### Privacy and safety

- The only network traffic is Drive sync. No analytics SDKs, no crash reporters that send data off the phone.
- Notification counts only. URLs are stored locally, and each stream has an on/off switch and a delete-by-date-range option.
- Never let the agent see secrets: keystore, passwords and OAuth clients stay outside the repo, and the guard hook blocks reading them.
- Review every dependency the agent adds.

## 9. Risk register and fallbacks

| Risk | Impact | Mitigation | Fallback |
| --- | --- | --- | --- |
| Samsung kills background work | Silent data gaps | Health screen, heartbeat, catch-up on open | Warn on the dashboard when a gap exceeds a threshold |
| Sleep API does not fire or is withdrawn | Lower sleep confidence | Raw events stored; inactivity engine works alone | Inactivity-only estimates, labelled as estimates |
| Accessibility URL reading breaks after a browser update | Missing websites | Per-browser id map in config; url\_unavailable events | Log app time only |
| Drive OAuth or token problems | Backups stop | Production consent screen, stable keystore, last-sync warning | Manual export to any folder |
| Losing the keystore or passphrase | Locked out of data | Backups in several places; recovery phrase; test restore | Keep a plain export copy until Phase 8 is verified |
| Scope too large for your time | Project stalls | Strict phases; use the app daily after Phase 3 | Stop after Phase 6; Phase 7 and 8 are optional |
| Antigravity quota or account issues | Build pauses | Thin slices, commits, docs/PLAN.md status | Resume later or use another model in the IDE |
| Raw data without outcomes teaches nothing | Weak insights | Check-ins and context tags from early on | Add labels first, analyse later |

## 10. Realistic timeline (estimates, part-time alongside studies)

| Phase | Estimate |
| --- | --- |
| 0 Risk spikes | 2-3 days |
| 1 Foundation | 3-4 days |
| 2 Tasks, journal, media | 5-7 days |
| 3 Screen time | 4-5 days |
| 4 Sleep | 5-7 days of work plus 14 nights of data |
| 5 Drive backup | 4-5 days |
| 6 Dashboard and export | 5-7 days |
| 7 Websites and extras | 4-6 days |
| 8 Encryption | 3-4 days |

That is roughly 7-10 weeks. Exams will stretch it. Phases 1 to 3 already give you a useful daily app.

## 11. After the build: analysis readiness

Write your questions down now so the data matches them. Seeds you can edit: what predicts my best days, how does sleep length affect next-day screen time, which habits move my mood, what time of day do I lose focus, how consistent is my bedtime, and which sites or apps precede late nights. Later, a small Python notebook can load the export (or the decrypted Drive folder), join daily rollups with check-ins, and test these.

Keep the habits that make the data useful: answer the check-ins, confirm sleep in the morning, and review Diagnostics weekly.

## 12. First 60 minutes checklist

1. Install Android Studio, Git and the Antigravity tools; run git init with a first commit.
2. Create the folders in section 4 and paste in AGENTS.md, the four rules and the hooks.
3. Save sections 1 and 5 as docs/PLAN.md and docs/DATA\_SCHEMA.md; start docs/DECISIONS.md with the ASSUMPTIONS you accepted or changed.
4. Create the keystore and back it up in three places.
5. Turn on Developer options on the M35, switch Auto Blocker off, and confirm adb devices.
6. Create the Google Cloud project and OAuth client.
7. Start Phase 0, spike A, with the kickoff prompt from section 6.
