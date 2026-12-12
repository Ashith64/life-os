# Life OS — UI v2 Design System (`ui-v2`)

**Direction:** Strict Monochrome OLED + Semantic Status Only (Oura calm hierarchy × minimalist monochrome productivity)  
**Target Device:** Samsung Galaxy M35 5G (120Hz Super AMOLED, `minSdk 33`)  
**Stack:** Jetpack Compose (Material 3) — built-in Compose animations only (zero new dependencies).

---

## 1. Visual Audit of Current v1 UI (Top 4 Weaknesses)

1. **Generic Material 3 Indigo Card Stacking:** Default `#121318` / `#1E1F25` tonal surfaces with `#BAC3FF` Indigo containers look like template Material 3 instead of an intentional OLED experience.
2. **Bubbly Geometry & Box-Inside-Box Clutter:** `24.dp` outer / `6.dp` inner grouped shapes and inline forms (`TodayScreen` 21 check-in chips, `JournalScreen` `OutlinedTextField` boxes inside cards) crowd the screen.
3. **Unaligned Numeric Metrics & Vanity Noise:** `LifeOsTypography` lacked `fontFeatureSettings = "tnum"` on numeric stats, and `TodayScreen` displayed an `"unlocks"` subtitle on the Screen Time tile.
4. **Heavy Visual Chrome on 120Hz AMOLED:** Multi-level container tints without hairline `1.dp` borders flatten hierarchy, and interactive rows lacked tactile `0.97f` press feedback.

---

## 2. Color Palette (Strict Monochrome OLED + Semantic Status Only)

Dark / AMOLED is the primary experience. Primary chrome, buttons, active tabs, and headers are **strictly monochrome off-white (`#F0F0F2`) on pure black (`#000000`)**. Color is reserved exclusively for semantic status.

| Token | Hex | Usage |
| --- | --- | --- |
| `OledBlack` (`Background` / `Surface`) | `#000000` | Pure AMOLED black canvas, TopAppBar, Scaffold, Bottom Bar |
| `OledSurface` (`SurfaceContainerLow` / `SurfaceContainer`) | `#0E0E10` | Primary cards, grouped rows, modal sheet surface |
| `OledSurfaceElevated` (`SurfaceContainerHigh`) | `#161619` | Secondary surfaces, unselected pills, subtle nav indicator |
| `OledSurfacePressed` (`SurfaceContainerHighest`) | `#1E1E22` | Pressed states, focused containers |
| `OledBorder` (`OutlineVariant`) | `#222226` | Crisp `1.dp` hairline border on cards and pills |
| `OledDivider` | `#1C1C20` | Razor-thin `1.dp` section/row/bottom-bar hairline dividers |
| `OledTextPrimary` (`OnSurface` / `Primary`) | `#F0F0F2` | Soft off-white primary text, hero numbers, filled CTA buttons |
| `OledOnPrimary` (`OnPrimary`) | `#000000` | Text and icons on `#F0F0F2` filled buttons and active pills |
| `OledTextMuted` (`OnSurfaceVariant`) | `#8E8E93` | Labels, subtitles, timestamps, inactive nav icons |
| `SemanticSuccess` | `#4ADE80` | **Semantic ONLY:** verified sleep badge, completed task check |
| `SemanticSuccessContainer` | `#0D2618` | Subtle dark pill background for verified/done badges |
| `SemanticError` (`Error`) | `#F87171` | **Semantic ONLY:** overdue tasks, sync errors, recording dot |
| `SemanticErrorContainer` (`ErrorContainer`) | `#1F1214` | Subtle dark error banner background (with `#4C2024` border) |

---

## 3. Typography & Tabular Numbers (`tnum`)

System sans-serif (`FontFamily.SansSerif`) with **`fontFeatureSettings = "tnum"`** on all durations, counts, percentages, and timestamps.

| Role | Size / LineHeight | Weight | Tracking | `tnum` | Usage |
| --- | --- | --- | --- | --- | --- |
| `displaySmall` | `32.sp` / `38.sp` | `Bold` | `-0.5.sp` | Yes | Hero stat values (`7h 30m`, `4h 12m`) |
| `headlineMedium` | `24.sp` / `30.sp` | `SemiBold` | `-0.25.sp` | Yes | Secondary glance metrics |
| `headlineSmall` | `22.sp` / `28.sp` | `SemiBold` | `-0.2.sp` | No | TopAppBar titles (`Today`, `Sleep`, `Screen`, `Journal`, `More`) |
| `titleLarge` | `18.sp` / `24.sp` | `SemiBold` | `-0.1.sp` | Yes | Trailing numeric values (Steps count) |
| `titleMedium` | `15.sp` / `20.sp` | `Medium` | `0.sp` | No | Card titles, task titles, row titles |
| `bodyLarge` | `16.sp` / `24.sp` | `Normal` | `0.sp` | No | Journal writing canvas body text |
| `bodyMedium` | `14.sp` / `20.sp` | `Normal` | `0.sp` | No | Subtitles, descriptions, check-in history |
| `bodySmall` | `12.sp` / `16.sp` | `Normal` | `0.1.sp` | Yes | Timestamps, metadata, compact labels |
| `labelMedium` | `11.sp` / `14.sp` | `SemiBold` | `1.0.sp` | Yes | All-caps section headers (`SLEEP`, `TODAY'S TASKS`, `CHECK-IN`) |
| `labelLarge` | `13.sp` / `16.sp` | `SemiBold` | `0.2.sp` | Yes | Button labels, numeric badges |

---

## 4. Elevation, Borders, Corners & Navigation Chrome

* **Zero drop shadows.** Depth on AMOLED comes from `#000000` → `#0E0E10` → `#161619` surface contrast plus `1.dp` `#222226` hairline borders.
* **Tighter Corner Radii:**
  * Primary cards & standalone tiles: `16.dp` (`OledCard`).
  * Grouped list items (legacy/utility screens): `16.dp` outer / `6.dp` inner (`4.dp` gap).
  * Pills & rating dots: `RoundedCornerShape(50)` (`OledPill`).
* **Bottom `NavigationBar` (`LifeOsAppShell.kt`):**
  * Pure `#000000` background with `0.dp` tonal elevation and a `1.dp` `#1C1C20` top hairline divider.
  * Monochrome icons and labels (`#F0F0F2` selected, `#8E8E93` unselected, subtle `#161619` pill indicator).

---

## 5. Motion Language & 120fps Scroll Budget

### Strict Scroll Rules (Non-Negotiable)
* **NO `animateContentSize`** inside any `LazyColumn`.
* **NO staggered entrance animations** on `LazyColumn` rows.
* **NO per-row `animateFloatAsState`** inside recycled list rows.
* Stable `key` and `contentType` on every `LazyColumn` `item` and `itemsIndexed`.
* Async icon/image decoding off Main (`AppIconMemoryCache` + bounded Coil decode sizes).

### Allowed Motion Primitives
* **Tactile Press Scale:** `Modifier.pressScaleClickable()` (`0.97f` via `graphicsLayer` with `tween(120, easing = FastOutSlowInEasing)`).
* **Tab / Screen Transitions:** `fadeIn(tween(150))` / `fadeOut(tween(120))` with `FastOutSlowInEasing`.

---

## 6. Screen Specifications

### 6.1 `TodayScreen` (Slice 1)
1. **Top Hero Pair (`Sleep` + `Screen Time`):** Two `#0E0E10` cards (`16.dp`, `1.dp` `#222226` border) with `displaySmall` (`32.sp`, `tnum`) durations. Sleep shows a compact verified (`#4ADE80`) / estimate pill; Screen Time hides the `"unlocks"` subtitle.
2. **Compact Steps + Weekly Trends Strip:** Single `#0E0E10` card split by a `1.dp` `#1C1C20` hairline divider (Steps row + tappable Weekly Trends row), plus a compact Drive Backup status strip when present.
3. **Tasks (`TODAY'S TASKS`):** Conditional `Missed Yesterday` strip (`#1F1214` / `#4C2024` border), flat hairline-bordered task rows (`#4ADE80` completed check, `#F87171` overdue indicator), and an inline borderless quick-add bar with monochrome `+` button.
4. **Quick Check-In (`CHECK-IN`):** Single sleek `#0E0E10` row showing today's summary + monochrome `"Log"` pill that opens a `ModalBottomSheet` containing the 1–5 Mood/Energy/Stress circular selectors, context tags, and `"Log Check-In"` CTA, with today's check-in history rows listed below.

### 6.2 `JournalScreen` (Slice 2)
* Minimal `< YYYY-MM-DD >` header with monochrome `Save` pill pinned in the TopAppBar.
* Borderless `BasicTextField` prompt answers directly on `#000000` under muted prompt titles separated by `1.dp` `#1C1C20` hairline dividers, followed by open borderless free-text reflection.
* Single-row 1–5 circular monochrome mood selector.
* Docked monochrome icon toolbar (Camera, Gallery, Mic, File) morphing into a live recording strip (`● MM:SS` + Cancel + Save).
* Attachments split cleanly: horizontal `LazyRow` `104.dp` thumbnail strip for photos/videos (Coil `.size(320)`), inline play/pause cards for voice notes, and compact single-line rows for files.

---

## 7. Scope & Invariants

* **Untouched:** `core/`, `collectors/`, `features/`, `sync/`, `export/`, `security/`, Room DB, and all `*ViewModel.kt` files.
* **Rollout Order:** Slice 1 (`DESIGN_SYSTEM.md`, `ui/theme/`, `LifeOsAppShell.kt` bottom bar, `TodayScreen.kt`) → Slice 2 (`JournalScreen.kt`) → Slice 3 (`SleepScreen.kt`, `ScreenTimeScreen.kt`) → Slice 4 (`LockScreen.kt`, `MoreTabScreen`).
