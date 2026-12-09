# Life OS — UI Reference (Compose Material 3 Tokens)

Extracted read-only from `akaMrNagar/Mindful` (`d:\mindful-ref`) during Phase 0 Optional Spike G to guide Life OS's Material 3 theme, grouped card geometry, dashboard layout, charts, and motion in Phase 1 and Phase 6.

> **Attribution & Scope:** No Dart/Flutter code is copied into Life OS. All values below are translated to native Jetpack Compose Material 3 tokens for `app.lifeos`.

---

## 1. Color & Theme (`AppTheme`)

Mindful uses Material 3 tonal palettes generated from a single seed color (`Colors.indigo`), with an optional pure-black AMOLED dark surface.

- **Seed Color:** `#3F51B5` (Material Indigo 500)
- **Light Theme:** Material 3 dynamic/tonal `lightColorScheme` seeded from `#3F51B5` (or `dynamicLightColorScheme(context)` on Android 12+ when enabled, falling back to `#3F51B5` seed).
- **Dark Theme:** Material 3 `darkColorScheme` seeded from `#3F51B5`.
  - **AMOLED Dark option:** override `background = Color(0xFF000000)` and `surface = Color(0xFF000000)`.
- **Key Semantic Roles Used:**
  - `surface` — Screen / scaffold background.
  - `surfaceContainer` — Default resting card & list-tile container fill (`RoundedContainer`).
  - `surfaceContainerHigh` — Bottom `NavigationBar` background.
  - `secondaryContainer` — Highlighted / primary glance cards, primary list tiles, `InkWell` ripple tint, collapsed top app bar tint target, and chart gradient base.
  - `primary` — Section headers (`ContentSectionHeader`) and selected bar-chart gradient peak.
  - `onSecondaryContainer` — Back navigation icon on detail screens.
  - `surfaceVariant` / `onSurfaceVariant` — Muted/disabled subtitle text.
  - **Shimmer placeholders:** base `Color(0x4D9E9E9E)` (`grey` @ `0.3f` alpha), highlight `Color(0x99FFFFFF)` (`white` @ `0.6f` alpha).

---

## 2. Shapes & Grouped Corner Geometry

Mindful's signature calm look comes from **grouped containers** with **24 dp outer corners**, **6 dp inner corners**, and **4 dp gaps** between adjacent items (zero elevation, tonal fill instead of shadows).

| Component / Position | Corner Radii (`RoundedCornerShape`) | Notes |
| --- | --- | --- |
| Standalone card (`RoundedContainer` default) | `18.dp` all | Used for isolated cards/dialogs |
| Single-item group (`none`) | `24.dp` all | 1-item list or standalone pill card |
| Vertical list — top item | `topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp` | Gap below: `4.dp` |
| Vertical list — middle item | `6.dp` all | Gap between items: `4.dp` |
| Vertical list — bottom item | `topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp` | — |
| 2-column grid — `topLeft` | `topStart = 24.dp`, others `6.dp` | Used in 2-col glance grid |
| 2-column grid — `topRight` | `topEnd = 24.dp`, others `6.dp` | — |
| 2-column grid — `left` / `right` | Outer side `24.dp`, inner side `6.dp` | Middle rows in 2-col grid |
| 2-column grid — `bottomLeft` | `bottomStart = 24.dp`, others `6.dp` | — |
| 2-column grid — `bottomRight` | `bottomEnd = 24.dp`, others `6.dp` | — |
| `elevation` | `0.dp` | Tonal `surfaceContainer` / `secondaryContainer` only |

---

## 3. Spacing, Scaffold & Navigation (`ScaffoldShell`)

- **Screen horizontal padding:** `12.dp` (`Modifier.padding(horizontal = 12.dp)`).
- **Grouped card / grid spacing:** `4.dp` (`Arrangement.spacedBy(4.dp)` vertically & horizontally in 2-column glance grids and grouped lists).
- **Large Collapsing Top App Bar (`LargeTopAppBar`):**
  - Expanded height: `200.dp` (or standard Material 3 `152.dp`–`200.dp`), collapsed height: `56.dp`–`64.dp`.
  - Title bottom padding: `13.dp`, expanded title scale `~1.75x`.
  - Background smoothly interpolates `surface` → `secondaryContainer` on scroll for detail screens.
- **Bottom `NavigationBar`:**
  - Height: `80.dp` + `WindowInsets.navigationBars`.
  - Container color: `colorScheme.surfaceContainerHigh`.
  - Auto-hides on downward scroll past `200.dp` and reappears immediately on upward scroll (`300 ms` `EaseOut`).
  - Life OS 5 tabs (from `PLAN.md`): `Today`, `Sleep`, `Screen`, `Journal`, `More`.
- **Component Internal Padding:**
  - `UsageGlanceCard`: `16.dp` all sides; `14.dp` vertical spacing between icon and label.
  - `DefaultListTile`: `16.dp` horizontal, `12.dp` vertical; `16.dp` gap after leading icon; `4.dp` gap before trailing control/switch.
  - `ContentSectionHeader`: `padding(top = 18.dp, bottom = 12.dp)`, start-aligned.

---

## 4. Typography Scale

| Role | Size | Weight | Color / Behavior |
| --- | --- | --- | --- |
| App bar title | `24.sp` | `FontWeight.SemiBold` (`600`) | Max 2 lines, ellipsis |
| Glance metric value | `24.sp` | `FontWeight.Bold` (`700`) | 1 line, auto-shrink / ellipsis |
| Glance card label | `12.sp` | `FontWeight.Normal` (`400`) | `onSurface` |
| List tile title | `16.sp` | `FontWeight.Medium` (`500`) if primary, else `400` | `onSurface` |
| List tile subtitle | `14.sp` | `FontWeight.Normal` (`400`) | `onSurfaceVariant` (muted) |
| Section header | `12.sp` | `FontWeight.Bold` (`700`) | `colorScheme.primary` |

---

## 5. Weekly Bar Chart (`DefaultBarChart`)

- **Container:** `232.dp` height, `12.dp` vertical padding, full width.
- **Bars:** 7 vertical bars (Mon–Sun), `26.dp` bar width, normalized `0f..100f` against `(max + 1)` so all-zero days render cleanly.
- **Vertical Linear Gradient (bottom → top):**
  - **Unselected day:** `colorScheme.surfaceContainer` → `colorScheme.secondaryContainer`
  - **Selected day:** `colorScheme.secondaryContainer` → `colorScheme.primary`
- **Grid & Axes:**
  - Horizontal dashed lines only (~4 intervals, `0.5.dp` stroke, `8.dp` dash / `8.dp` gap, color `colorScheme.secondaryContainer`).
  - No vertical grid lines, no outer border.
  - Right-side Y-axis labels (`32.dp` reserved width); bottom X-axis short day labels.
- **Chart Animation:** `700 ms` (`2 × 350 ms`) with `FastOutSlowInEasing` / emphasized decelerate.

---

## 6. Motion & Compose Animation Specs

| Interaction | Duration | Compose Easing / Spec |
| --- | --- | --- |
| Default UI transition (`defaultAnimDuration`) | `350 ms` | `CubicBezierEasing(0.18f, 1.0f, 0.22f, 1.0f)` (or `FastOutSlowInEasing`) |
| Bottom `NavigationBar` hide/show | `300 ms` | `EaseOut` (show) / `EaseIn` (hide) |
| Selected nav icon bounce | `400 ms`–`1000 ms` | `scale` `0.5f → 1.05f → 1.0f` with `spring(dampingRatio = Spring.DampingRatioLowBouncy)` |
| Screen push / pop (`DefaultPageTransitionsBuilder`) | `350 ms` | Incoming `slideInHorizontally { it }` (`+100% → 0%`); outgoing parallax `slideOutHorizontally { -it / 3 }` (`0% → -33%`) |
| Entrance effects (`DefaultEffects.transitionIn`) | `500 ms`–`1000 ms` | `fadeIn(1000 ms, EaseOutSine)` + vertical slide `+100.dp → 0` (`750 ms`) + `scaleIn(0.8f → 1.0f, 500 ms)` |
