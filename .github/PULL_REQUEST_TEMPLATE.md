## Summary
<!-- Briefly describe what this PR changes and why. Link the related issue below. -->
Closes #

## Type of Change
- [ ] Bug fix (non-breaking change fixing an issue)
- [ ] New feature (non-breaking change adding functionality)
- [ ] Breaking change (schema, export format, or public API change)
- [ ] Documentation / CI / Maintenance

## Verification
<!-- Paste exact local command results (no personal data). -->
- [ ] `./gradlew lintDebug testDebugUnitTest assembleDebug` passes locally
- [ ] `python -m unittest discover -s tools/recovery -p "test_*.py"` passes locally (if `tools/recovery/` was touched)
- [ ] Added or updated unit tests covering new behavior and edge cases

## Life OS Invariants & Security Checklist
- [ ] **Privacy:** No new network calls outside `drive.file`, no analytics/telemetry SDKs, no personal data or notification text logged.
- [ ] **Secrets:** No keystores, `google-services.json`, recovery phrases, or API keys committed.
- [ ] **Performance:** No heavy work on the Main thread; dashboard reads from `daily_rollups`.
- [ ] **Schema / Migrations:** If any Room entity or event schema changed, `docs/DATA_SCHEMA.md`, exported schema JSON, explicit `Migration`, and migration tests are all updated (or N/A).
- [ ] **Human Review:** If AI coding tools assisted with this PR, I have personally reviewed, tested, and verified every changed line.
