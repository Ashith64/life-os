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

## Open-Source Governance & AI Review Guardrails (Antigravity & OpenAI Codex)
- **Truthfulness & Verifiability:** Never fabricate stars, downloads, benchmarks, contributors, or test counts. Use live Shields.io badges or explicit `[REPLACE_WITH_VERIFIED_DATA]` placeholders for external metrics.
- **Scoped Changes:** Work in cohesive, reviewable units (`1 issue -> 1 branch -> 1 PR`). Never silently alter existing app functionality or public schemas without documenting breaking changes in `CHANGELOG.md`.
- **Verification Gate:** Any Android change must pass `./gradlew lintDebug testDebugUnitTest assembleDebug`; any change under `tools/recovery/` must pass `python -m unittest discover -s tools/recovery -p "test_*.py" -v`.
- **Workflow Security:** Keep all GitHub Actions least-privilege (`permissions: contents: read` at top level, `persist-credentials: false`, fork PRs gated from secrets) and never configure autonomous auto-merge for AI-generated patches.
- **Human-in-the-Loop:** AI assists with planning, coding, testing, triage, and PR review; the human maintainer approves all plans, architecture, releases, and merges.

## Map
- app/src/main/java/app/lifeos/: core, collectors, features, sync, export, security, ui
- tools/recovery/: standalone Python Tink disaster-recovery CLI and unit tests
- Rules in .agents/rules, procedures in .agents/skills, decisions in docs/DECISIONS.md
