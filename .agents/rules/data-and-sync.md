---
trigger: glob
globs: '**/sync/**/*.kt, **/export/**/*.kt, **/core/**/*.kt'
description: Data, day-file and Drive sync invariants.
---
- UTC epoch millis plus tz offset on every record; local_date uses the day-cutoff setting.
- Day files are regenerated from the database, idempotent, and every file read or write goes through StorageCipher.
- Hash and upload each file separately; queue Drive deletes in pending_drive_deletes.
