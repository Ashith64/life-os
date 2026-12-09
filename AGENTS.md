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
