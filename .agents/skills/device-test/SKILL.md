---
name: device-test
description: Install debug APK on the Samsung M35 via adb, inspect filtered logcat and dumpsys for jobs and battery, and print the human verification checklist from docs/DEVICE_CHECKLIST.md.
---
# Device Test (Samsung M35 5G)

Run on-device installation and diagnostics, then present the manual checklist for the human.

## Steps
1. Confirm the device is connected:
   ```powershell
   adb devices
   ```
2. Install the debug APK:
   ```powershell
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. Check recent logs filtered to the app tag (adjust tag as needed, never print personal data):
   ```powershell
   adb logcat -d -s LifeOS:* AndroidRuntime:E
   ```
4. Inspect scheduled WorkManager jobs and battery/idle state:
   ```powershell
   adb shell dumpsys jobscheduler | Select-String -Pattern "app.lifeos" -Context 2,5
   adb shell dumpsys deviceidle whitelist
   ```
5. Read `docs/DEVICE_CHECKLIST.md` and print the exact manual steps the human needs to perform on the phone.
