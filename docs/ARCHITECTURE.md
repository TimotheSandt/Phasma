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

The app is a single-module Android project (`app/`) using **Jetpack Compose + Hilt + Room + DataStore**. All dependencies are declared in `gradle/libs.versions.toml` (version catalog). Room schemas are exported to `app/schemas/` for migration tracking.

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
The central contextual engine. All surfaces (home, lock, AOD) observe `ScreenStateManager.activeState: StateFlow<ScreenStateEntity?>`.

**Navigation model** (unified horizontal axis managed by `NavigationEngine`):
```
[SS_F1] ← [SS_Bourse] ← [Home default] → [Page 2] → [Page 3]
index -2    index -1       index 0         index 1     index 2
```
- Negative indices: synthetic `SuspendedStatePage` views (compact widgets, reactivate/deactivate buttons).
- Index 0: current Default State home page.
- Positive indices: additional Default State pages.

Suspended pages survive reboots via `SuspendedStateEntity` in Room. `DefaultStateManager` handles switching Default States (right pages replaced, suspended pile preserved). `ScreenStateTriggerEvaluator` evaluates conditions (`eq`, `gt`, `lt`, `contains`) on API fields and schedules; it also drives the animated badge (scale 1.0→1.2 pulse) when a suspended state's event becomes active again.

### AOD (`aod/`)
`CustomDreamService` extends `DreamService` and attaches a `ComposeView`. Two display modes: **Shared** (mirrors active Screen State) and **Minimal** (`AodMinimalScreen`: large clock, date, max 2 widgets, black OLED background). `BurnInProtection` shifts content ±8 dp every 60 s.

## Key Conventions

- **DI**: Every singleton is `@Singleton` + `@Inject constructor`. No manual instantiation. New services belong in a Hilt `@Module`.
- **State**: Expose state as `StateFlow` or `Flow` from repositories/managers; consume in Compose via `collectAsState()` (use `collectAsStateWithLifecycle()` for lifecycle-aware collection).
- **Room migrations**: All schema changes require a manually written `Migration` object. Export schema to `app/schemas/` (`ksp { arg("room.schemaLocation", ...) }` already configured). Test migrations with `MigrationTestHelper` before merging.
- **Compose performance**: Use `Modifier.graphicsLayer{}` (render thread) instead of `Modifier.offset{}` (recomposition) for parallax and animations driven by sensor/flow data.
- **Wallpaper depth processing**: Each wallpaper is processed once; results are cached. The MiDaS model is absent on first launch — `HomeScreen` must observe `ModelDownloadManager`'s `Flow<DownloadState>` to show onboarding progress and gracefully degrade (no parallax) when offline.
- **Lock screen overlay**: `SYSTEM_ALERT_WINDOW` permission is required. Onboarding must request permissions in order: `SYSTEM_ALERT_WINDOW` → `BIND_APPWIDGET` → Device Admin → MiDaS download.
