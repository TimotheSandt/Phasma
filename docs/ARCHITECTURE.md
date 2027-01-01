# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**PHASMA** is a custom Android launcher (`com.phasma.launcher`) with an integrated lock screen, AOD (Always On Display), depth-based parallax wallpapers, and a contextual state engine ("Screen States"). It is a sideload-only app targeting Android 8.0+ (API 26), compiled against API 35.

## Build Commands

```bash
# Assemble debug APK
./gradlew :app:assembleDebug

# Assemble release APK (minified + resources shrunk)
./gradlew :app:assembleRelease

# Run unit tests
./gradlew :app:test

# Run instrumented tests (requires connected device/emulator)
./gradlew :app:connectedAndroidTest

# Run a single unit test class
./gradlew :app:test --tests "com.phasma.launcher.ExampleClass"

# Clean build
./gradlew clean

# Check lint
./gradlew :app:lint
```

## Architecture

The launcher lives in `app/`; per-app sound control lives in `volume/`, `volume-app/` and `volume-api-cachees/` (see `docs/VOLUME.md`); `app/` depends on `volume/`, never the reverse; both take the typefaces from `polices/` (resources only, no code). `app/` uses **Jetpack Compose + Hilt + Room + DataStore**. All dependencies are declared in `gradle/libs.versions.toml` (version catalog). Room schemas are exported to `app/schemas/` for migration tracking.

### Module dependency graph

```
core (DI, DB, Theme)
├── launcher   (HOME activity, HomeScreen, AppDrawer, GestureZones)
├── lockscreen (Overlay service, Device Admin activity, BootReceiver)
└── wallpaper  (TFLite depth, LayerSplitter, Parallax, Inpainting)
         └── aod  (DreamService + ComposeView)
              └── widgets (AppWidgetHost, JSON widgets, SDK bridge, polling)
                       └── screenstates  ← central engine
```

### Layering rule (decided 2026-11-30, docs/QUESTIONS.md Q-09)

The tree above describes features, not the import direction. The enforced rule is:

- `core` is the bottom layer: it imports no feature package (`CoreLayeringTest`).
- `launcher` is the top layer (HOME activity, composition root): it may import every feature package
  (`wallpaper`, `widgets`, `screenstates`, `lockscreen`, `aod`, `settings`) to assemble the home screen.
- No feature package imports `launcher` (`LauncherLayeringTest`).
- Between feature packages, follow the tree (e.g. `widgets` may use `wallpaper` for `depthLayerIndex`,
  `screenstates` may use `widgets`), never the reverse.

### Core (`core/`)
- `PhasmaApp` — `@HiltAndroidApp` entry point; all singletons are wired by Hilt modules.
- `DatabaseModule` — provides `AppDatabase` (Room) and all DAOs; migrations must be manually versioned and tested with `MigrationTestHelper`.
- `SecurityModule` — provides `SecretStore` (`core/security/`): AES-256-GCM key in the Android Keystore, values sealed as Base64(IV + ciphertext) in the `phasma_secrets` preferences file (used by `TokenRepository`). `LegacyTokenMigration` moves tokens out of the old `EncryptedSharedPreferences` file; it is the only user of the deprecated `security-crypto` library.
- `NetworkModule` — provides `OkHttpClient`, Retrofit, and WebSocket factory.

### Launcher (`launcher/`)
- `LauncherActivity` — declared with `HOME` intent-filter; registers `ScreenEventReceiver` dynamically (required since Android 8).
- `HomeScreen` — root Composable: wallpaper layer → `HorizontalPager` (pages) → `Dock` → `PageIndicator`. Gesture routing lives here.
- `GestureZoneHandler` — swipe-up origin in the **top 80%** → opens AppDrawer; in the **bottom 20%** → opens Screen State menu (if a Screen State is active).

### Lock Screen (`lockscreen/`)
Two modes, selected at runtime and persisted in DataStore:
- **Overlay mode** — `LockScreenOverlayService` (foreground service) adds a `ComposeView` via `WindowManager` on `SCREEN_ON`.
- **Device Admin mode** — `LockScreenActivity` launched with `FLAG_SHOW_WHEN_LOCKED` / `FLAG_TURN_SCREEN_ON`.

`LockScreenManager` exposes `isLockScreenEnabled: Flow<Boolean>` and `useDeviceAdminMode: Flow<Boolean>`, observed by `HomeViewModel`. `StateTransitionEngine` calls `applyScreenState()` to push the active Screen State visual to the lock screen.

### Wallpaper (`wallpaper/`)
Pipeline: user photo → `DepthEstimator` (TFLite MiDaS, ~30 MB model downloaded on first launch by `ModelDownloadManager`) → `LayerSplitter` (N bitmaps with alpha masks) → `WallpaperRenderer` (Compose, `Modifier.graphicsLayer{}` for render-thread parallax driven by `ParallaxController`). `InpaintingEngine` fills holes adaptively based on `GpuBenchmark` score persisted in DataStore (LaMa full / low / edge-blur).

### Widgets (`widgets/`)
Three widget types:
1. **Android standard widgets** — managed by `WidgetHostManager` (`AppWidgetHost`).
2. **JSON widgets** — `.json` files parsed by `JsonWidgetParser` (schema v1: `api.url`, `api.headers` with `{{TOKEN}}` references, `fields[]`, `screenStateTrigger`, `layouts.compact/full`). Tokens stored via `TokenRepository` in `SecretStore` (Keystore AES-GCM).
3. **SDK widgets** — external APKs bound via `WidgetSdkBridge.connect()`; the signing certificate SHA-256 must be in the DataStore allowlist before every bind. Messenger protocol v1: `docs/SDK_WIDGETS.md`.

`ApiPollingManager` switches between WorkManager (idle, 15 min) and coroutines + partial WakeLock (event mode, 1–60 s) based on whether a Screen State is active. WebSocket support via OkHttp.

`WidgetCanvas` — drag & drop with magnetic grid and `depthLayerIndex` (Z-order across wallpaper depth layers).

### Screen States (`screenstates/`)
The central contextual engine. All surfaces (home, lock, AOD) observe `ScreenStateManager.activeState: StateFlow<ScreenState?>` (null = the Default State is shown).

**Navigation model** (unified horizontal axis managed by `NavigationEngine`):
```
[SS_F1] ← [SS_Bourse] ← [Home default] → [Page 2] → [Page 3]
index -2    index -1       index 0         index 1     index 2
```
- Negative indices: synthetic `SuspendedStatePage` views (compact widgets, reactivate/deactivate buttons).
- Index 0: current Default State home page.
- Positive indices: additional Default State pages.

`DefaultStateManager` (on `DefaultStateRepository`) handles switching Default States (right pages replaced, suspended pile preserved).

#### Engine API (v0.5, T-41 / T-45 / T-51 / T-52, navigation T-43 / T-44 / T-47 / T-48)
- **Model** — `ScreenState` (`ScreenState.kt`): `id`, `name`, `trigger: StateTrigger`, `priority` (higher wins), `displayMode` (`FULL_REPLACE` | `OVERLAY_LEFT`, overlay not implemented yet), `wallpaperId`, `accentColor`, `lockScreenOnSuspend`, `widgetIds`, `pagesJson` (format to define). Stored in `screen_states` (schema v4); `trigger` is JSON in `triggerJson`:
  ```
  {"type":"manual"}                       // also the legacy "{}"
  {"type":"api","condition":{"widgetId":"w1","field":"status","operator":"eq","value":"active"}}
  {"type":"schedule","slots":[{"days":["SATURDAY","SUNDAY"],"start":"13:30","end":"16:00"}]}
  {"type":"combined","slots":[…],"condition":{…}}   // schedule opens the window, API confirms
  {"type":"calendar","calendar":{"keyword":"réunion, cours","lead":10,"allDay":false,"calendars":[3,7]}}   // T-93, agendas T-103
  {"type":"all","conditions":[{"type":"api",…},{"type":"schedule",…}]}   // T-102 ; "any" = OU
  ```
  Calendar (T-93): active while an event of the phone's calendar whose title or location contains one of the comma-separated keywords (blank = any) is in progress, or starts within `lead` minutes (0 to 240); all-day events only with `allDay`. Events come from `core/calendar/CalendarRepository` (`CalendarEventSource`, READ_CALENDAR), read by the evaluator only when a state has a calendar trigger. Like a schedule, it has a window (`StateTrigger.hasWindow`): a suspended state ends with its event.
  `widgetId` is a `widgets.widgetId`; the condition reads that widget's `widget_data.valuesJson[field]`. Slots are weekly, local time, end excluded, end ≤ start crosses midnight. Unreadable JSON gives `StateTrigger.Invalid` (never evaluated).
- **Repositories** — `ScreenStateRepository`: `observeAll(): Flow<List<ScreenState>>` (priority desc), `get`, `save`, `delete` (also removes its left page), `loadSuspendedStack` / `observeSuspendedStack` / `saveSuspendedStack` (stack written only by the manager, one transaction, `suspended_states.position`). `DefaultStateRepository`: `observeAll`, `observeActive`, `ensureActive`, `create`, `setActive` (exactly one active), `delete` (never the last one; deleting the active one activates the first left, in one transaction), `duplicate` (new ones go after the highest `orderIndex`). `DefaultStateManager` serialises its operations (`Mutex`).
- **Manager** — `ScreenStateManager` (`@Singleton`): `activeState`, `engineState: StateFlow<EngineState>` (`active` with its `ActivationSource` USER/TRIGGER, `suspended` oldest first — the last one is index -1 —, `dismissed`), `activate(id)` (user, sticky), `deactivate(DeactivationReason)`, `suspendActive()`, `resume(id)`, `dismissSuspended(id)`, and `command(EngineCommand)` for the evaluator. Each call returns a `TransitionResult` (`Applied` / `Unchanged` / `Rejected(reason)`), never throws for a refused transition. Transitions are the pure `ScreenStateMachine.reduce`; the stack is saved to Room before the new state is published.
- **Evaluator** — `ScreenStateTriggerEvaluator`, started at app start by an `AppStartupTask` (`screenstates/di/ScreenStatesModule`). It combines the `Flow`s of the states and of `widget_data` (written by widget polling) with a 30 s tick (schedules, debounce): `TriggerConditions.signal` → `TriggerDebouncer` (30 s) → `TriggerDecider.decide` → manager commands. Rules (priority, user activation wins, dismissal, suspended states flagged through `eventStillActive` and removed when their event ends, non-numeric values false in `gt`/`lt`) are in `docs/QUESTIONS.md` Q-16. Commands that touch the active state are wrapped in `EngineCommand.IfActive(expectedActiveId, …)`, so a user change made after the snapshot wins (`STALE_SNAPSHOT`). Time: `@ScreenStatesClock java.time.Clock` for the local time of schedule slots, `ElapsedRealtime` (monotonic) for the debounce and grace delays; a trigger edit restarts its debounce. Both injectable.
- **Navigation (T-43 / T-44 / T-47 / T-48)** — `NavigationAxis` (pure pager ↔ axis mapping, stable page keys), `NavigationEngine` (`@Singleton`, started by an `AppStartupTask`): drives the manager (`suspendActive`, `quitActive`, `reactivate`, `dismiss`; it never writes `suspended_states`), emits `scrollRequests` (axis index), tracks `badges` with the pure `SuspendedBadges` rule (memory only) and `badgeRaised` for the vibration. UI in `screenstates/ui/` (`ActiveScreenStatePage`, `SuspendedStatePage`, `PulsingBadge`, `ScreenStateMenuSheet`, `ScreenStatePagesViewModel`); `HomeScreen` only wires them. Debug builds add `ScreenStateDebugReceiver` (adb, `DUMP` permission).
- **Surfaces (T-46 / T-49)** — `StateTransitionEngine` (started at app start) follows the manager and publishes `surfaces` (pure rule `SurfaceStates.resolve`: home = active; lock screen and AOD = active, else the latest suspended state if `KEEP_SCREEN_STATE`), the home's change of state is animated by `screenstates/ui/StateTransitionModifier.kt` `rememberScreenStateTransition` (fade + slide in `graphicsLayer`, on the page of axis index 0 drawn by the navigation lot), `lockScreenState` (pushed to `LockScreenManager.applyScreenState(LockScreenStateDisplay?)`, compact widgets) and `aodState` (not drawn yet).
- **Editor** — `screenstates/editor/` (`ScreenStateForms` pure validation and form ↔ trigger, `ScreenStateEditorViewModel`, `ScreenStatesEditorDialog`), opened from the home long-press menu.
- **Default States (T-50, schema v6)** — home apps belong to a Default State (`home_apps.defaultStateId`, Q-20); `HomeAppsRepository` reads and writes the active one, on the page grid shared with the widgets (Q-10); page count, page deletion and widgets are shared by every Default State. Picker: `screenstates/ui/DefaultStatePicker` (long press on the page indicator).
- Not wired yet (`docs/GAPS.md`): the overlay page; widgets, dock and page count per Default State.

### AOD (`aod/`)
`CustomDreamService` extends `DreamService` and attaches a `ComposeView`. Two display modes: **Shared** (mirrors active Screen State) and **Minimal** (`AodMinimalScreen`: large clock, date, max 2 widgets, black OLED background). `BurnInProtection` shifts content ±8 dp every 60 s.

## Key Conventions

- **DI**: Every singleton is `@Singleton` + `@Inject constructor`. No manual instantiation. New services belong in a Hilt `@Module`.
- **State**: Expose state as `StateFlow` or `Flow` from repositories/managers; consume in Compose via `collectAsState()` (use `collectAsStateWithLifecycle()` for lifecycle-aware collection).
- **Room migrations**: All schema changes require a manually written `Migration` object. Export schema to `app/schemas/` (`ksp { arg("room.schemaLocation", ...) }` already configured). Test migrations with `MigrationTestHelper` before merging.
- **Compose performance**: Use `Modifier.graphicsLayer{}` (render thread) instead of `Modifier.offset{}` (recomposition) for parallax and animations driven by sensor/flow data.
- **Wallpaper depth processing**: Each wallpaper is processed once; results are cached. The MiDaS model is absent on first launch — `HomeScreen` must observe `ModelDownloadManager`'s `Flow<DownloadState>` to show onboarding progress and gracefully degrade (no parallax) when offline.
- **Lock screen overlay**: `SYSTEM_ALERT_WINDOW` permission is required. Onboarding must request permissions in order: `SYSTEM_ALERT_WINDOW` → `BIND_APPWIDGET` → Device Admin → MiDaS download.
