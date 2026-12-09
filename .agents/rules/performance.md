---
trigger: model_decision
description: Performance budgets and background-work rules for Life OS.
---
- Dashboard reads daily_rollups only. Batch inserts in one transaction. Nothing heavy on Main.
- Heavy work runs in WorkManager with charging and network constraints. Measure before optimizing.
