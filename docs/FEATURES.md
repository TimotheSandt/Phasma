# Checklist des fonctionnalités

Identifiants repris de `docs/CustomLauncher_Roadmap_Kanban.md` (`T-xx` = tâche, `US-xx` = user story du cahier des charges). Ils servent dans les noms de commits : `feat(T-24): …`.

Statuts : **Fait** (fichier + symbole + test ou démo avec résultat), **Partiel** (code présent mais incomplet ou non prouvé), **Absent**, **Non audité**.

> Au 2026-11-30, aucune ligne n'a encore été auditée : l'audit est le premier travail après la mise en place de la méthode (voir `MILESTONES.md`). Seuls le build et le lint sont prouvés (`STATUS.md`).

## v0.1 — Squelette & launcher de base (US-01, US-02)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-01 | Créer le projet Android (Kotlin 2.x, Compose BOM) | Non audité | |
| T-02 | Configurer Hilt (App, CoreModule) | Non audité | |
| T-03 | Déclarer LauncherActivity avec intent-filter HOME | Non audité | |
| T-04 | HomeScreen basique (grille 4×5, icônes) | Non audité | |
| T-05 | Dock fixe (4–6 apps) | Non audité | |
| T-06 | AppRepository : liste des apps via PackageManager | Non audité | |
| T-07 | ScreenEventReceiver (SCREEN_ON/OFF dynamique) | Non audité | |
| T-08 | LockScreenOverlayService (ComposeView + WindowManager) | Non audité | |
| T-09 | LockScreenUI : horloge, date, swipe unlock + haptique | Non audité | |
| T-10 | BootReceiver : relancer le service lock screen | Non audité | |

## v0.2 — Visuel & navigation multi-pages (US-04, US-13)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-11 | WallpaperRenderer basique (image sans profondeur, Coil 3) | Non audité | |
| T-12 | Navigation multi-pages (snap) | Non audité | |
| T-13 | Indicateur de pages animé | Non audité | |
| T-14 | AppDrawer : tri alphabétique + recherche | Non audité | |
| T-15 | GestureZoneHandler : zones 80 % / 20 % | Non audité | |
| T-16 | Transitions entre pages (fondu / slide configurable) | Non audité | |
| T-17 | DatabaseModule : Room AppDatabase v1 + exportSchema | Non audité | |
| T-18 | DataStore Preferences (thème, config de base) | Non audité | |
| T-19 | WallpaperRepository (CRUD Room + fichiers locaux) | Non audité | |
| T-20 | Lock screen : fond d'écran partagé ou distinct | Non audité | |

## v0.3 — Profondeur IA & parallax (US-04, US-05, US-06)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-21 | ModelDownloadManager : téléchargement MiDaS ~30 Mo | Non audité | |
| T-22 | Onboarding : barre de progression + gestion hors ligne | Non audité | |
| T-23 | GpuBenchmark : score persisté dans DataStore | Non audité | |
| T-24 | DepthEstimator : wrapper TFLite GPU Delegate | Non audité | |
| T-25 | LayerSplitter : depth map → N bitmaps avec masques alpha | Non audité | |
| T-26 | InpaintingEngine : sélection adaptative (LaMa full / low / edge-blur) | Non audité | |
| T-27 | ParallaxController : accéléromètre | Non audité | |
| T-28 | WallpaperRenderer : superposition des couches + parallax (graphicsLayer) | Non audité | |
| T-29 | Cache du résultat (traitement une seule fois) | Non audité | |
| T-30 | Z-order widgets × couches (depthLayerIndex) | Non audité | |

## v0.4 — Widgets (US-06, widgets JSON, tokens)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-31 | WidgetHostManager : cycle de vie AppWidgetHost | Non audité | |
| T-32 | AndroidView Compose pour AppWidgetHostView | Non audité | |
| T-33 | WidgetCanvas : drag & drop + grille magnétique | Non audité | |
| T-34 | SecurityModule : EncryptedSharedPreferences (Keystore) | Non audité | |
| T-35 | TokenRepository : get/set tokens Bearer | Non audité | |
| T-36 | JsonWidgetParser : parseur + validateur schéma v1 | Non audité | |
| T-37 | Import d'un fichier .json depuis l'interface | Non audité | |
| T-38 | ApiPollingManager : WorkManager mode veille (15 min) | Non audité | |
| T-39 | WidgetSdkBridge : bindService APK externe + vérification de signature | Non audité | |
| T-40 | Migrations Room manuelles versionnées (MigrationTestHelper) | Non audité | |

## v0.5 — Screen States & navigation avancée (US-07 à US-17)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-41 | ScreenStateManager : singleton, activeState StateFlow | Non audité | |
| T-42 | DefaultStateManager : switchTo(), préservation de la pile gauche | Non audité | |
| T-43 | NavigationEngine : axe unifié (index négatif / 0 / positif) | Non audité | |
| T-44 | Pages gauches synthétiques (SuspendedStatePage) | Non audité | |
| T-45 | TriggerEvaluator : conditions API (eq/gt/lt/contains) + planning | Non audité | |
| T-46 | StateTransitionEngine : transitions animées, notification home/lock/AOD | Non audité | |
| T-47 | Swipe haut zone basse → menu du Screen State actif | Non audité | |
| T-48 | Badge animé pulsant (1.0→1.2, vibration EFFECT_CLICK) | Non audité | |
| T-49 | Lock screen × Screen States (lockScreenOnSuspend) | Non audité | |
| T-50 | Sélecteur de Default States (appui long sur l'indicateur) | Non audité | |
| T-51 | ScreenStateRepository + DefaultStateRepository (Room) | Non audité | |
| T-52 | Persistance de la pile gauche (survit aux redémarrages) | Non audité | |

## v0.6 — Énergie & polling temps réel

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-53 | ApiPollingManager : mode événement (coroutines + WakeLock partiel) | Non audité | |
| T-54 | Arbre de décision polling : WorkManager ↔ coroutine ↔ WebSocket | Non audité | |
| T-55 | OkHttp WebSocket intégré au NetworkModule | Non audité | |
| T-56 | Arrêt automatique du polling à la sortie du Screen State | Non audité | |
| T-57 | Compatibilité Doze (fenêtres de maintenance) | Non audité | |
| T-58 | Tests : polling veille 15 min, événement 1–60 s | Non audité | |

## v0.7 — AOD, réglages & finitions (US-01, US-03)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-59 | CustomDreamService : DreamService + LifecycleOwner + ComposeView | Non audité | |
| T-60 | AodMinimalScreen : grande heure, date, 2 widgets, fond noir OLED | Non audité | |
| T-61 | BurnInProtection : décalage ±8 dp toutes les 60 s | Non audité | |
| T-62 | LockScreenActivity : mode Device Admin (FLAG_SHOW_WHEN_LOCKED) | Non audité | |
| T-63 | Onboarding : ordre des permissions (overlay → widgets → Device Admin → MiDaS) | Non audité | |
| T-64 | SettingsActivity : toutes les sections | Non audité | |
| T-65 | Compatibilité OEM : Samsung, Xiaomi, Huawei | Non audité | |
| T-66 | Tests instrumentés complets (migration Room, navigation, Screen States) | Non audité | |
| T-67 | Optimisations Compose (collectAsStateWithLifecycle, graphicsLayer) | Non audité | |
| T-68 | Indicateur visuel zone basse (visible / minimal / masqué) | Non audité | |

## Hors roadmap Android

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| LNX-01 | Version Linux (cible à préciser, voir `QUESTIONS.md` Q-01) | Absent | |
