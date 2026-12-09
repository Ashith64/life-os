---
trigger: always_on
description: Privacy and security invariants for Life OS.
---
- No network calls except Drive. No analytics or crash SDKs.
- Notification counts only, never content. No personal data in logs.
- FLAG_SECURE on sensitive screens. Never read or commit keystores or secrets.
