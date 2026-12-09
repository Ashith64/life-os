---
name: sleep-replay
description: Run the pure Kotlin sleep engine against fixtures in app/src/test/resources/sleep and print a table of expected versus produced bed and wake times.
---
# Sleep Replay

Run the sleep engine replay suite and compare expected vs. produced bed/wake times.

## Steps
1. Ensure fixtures exist under `app/src/test/resources/sleep/` (covering normal night, late scrolling, 3 AM phone check, no phone use, powered off, nap, time-zone change, DST).
2. Run the sleep engine replay unit tests:
   ```powershell
   ./gradlew testDebugUnitTest --tests "*Sleep*Replay*" --info
   ```
3. Parse the test output and print a summary table comparing for each fixture:
   - Fixture name
   - Expected bed / wake times
   - Produced bed / wake times
   - Confidence & awakenings
   - Pass / Fail status
