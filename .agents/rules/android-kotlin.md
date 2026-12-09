---
trigger: glob
globs: '**/*.kt'
description: Kotlin and Compose conventions for Life OS.
---
- Compose: stateless composables, state hoisted to ViewModels, collectAsStateWithLifecycle, stable keys in lazy lists.
- Coroutines: inject dispatchers, no GlobalScope, no blocking calls on Main.
- Room: DAOs return Flow for UI; heavy queries paged; indexes on date and type.
- No Android Context in ViewModels except via Application-scoped Hilt bindings.
