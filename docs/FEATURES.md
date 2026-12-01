# Checklist des fonctionnalités

Identifiants repris de `docs/CustomLauncher_Roadmap_Kanban.md` (`T-xx` = tâche, `US-xx` = user story du cahier des charges). Ils servent dans les noms de commits : `feat(T-24): …`.

Statuts : **Fait** (fichier + symbole + test ou démo avec résultat), **À prouver** (code complet et branché, mais ni test ni démo sur appareil encore : voir `RECETTE.md`), **Partiel** (incomplet, stub ou non branché), **Absent**, **Non audité**.

> Audit du 2026-11-30 (lecture du code de `dev`, chemins relatifs à `app/src/main/java/com/phasma/launcher/`) : T-01 à T-20 audités — 1 Fait, 10 À prouver, 8 Partiel, 1 Absent (T-11 passé en « À prouver » après branchement de l'appui long). T-21 à T-30 mis à jour au fil de la v0.3 ; T-31 à T-68 : non audités. Une fonctionnalité visible sur appareil ne passe en « Fait » qu'avec une recette validée (`RECETTE.md`) ; une fonctionnalité de build ou de logique pure peut l'être par la CI ou un test JVM (ex. T-01).

## v0.1 — Squelette & launcher de base (US-01, US-02)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-01 | Créer le projet Android (Kotlin 2.x, Compose BOM) | Fait | `gradle/libs.versions.toml` (Kotlin 2.1.0, Compose BOM 2025.01.01) ; CI `assembleDebug` verte (run 46490703610) |
| T-02 | Configurer Hilt (App, CoreModule) | À prouver | `core/PhasmaApp.kt:11` `@HiltAndroidApp`, `core/di/CoreModule.kt` — Injection utilisée par HomeViewModel, services, activités. |
| T-03 | Déclarer LauncherActivity avec intent-filter HOME | À prouver | `AndroidManifest.xml:49-65` `LauncherActivity` MAIN/HOME/DEFAULT — Recette R-01. |
| T-04 | HomeScreen basique (grille 4×5, icônes) | À prouver | Remplacé par T-69 : `launcher/HomeAppsPage.kt` `HomeAppsGrid` (grille fixe 4 × 5, `HomeAppGrid.GRID`, apps épinglées seulement, message d'aide sur une page vide ; défile seulement si l'écran est trop court) ; appui long sur une zone vide branché (menu de la page). Test `HomeAppGridTest`. Recettes R-02 et R-19. |
| T-05 | Dock fixe (4–6 apps) | À prouver | `HomeViewModel.kt:24` `dockApps = take(5)`, `HomeScreen.kt:286` `Dock` — 5 premières apps alphabétiques, non configurable. |
| T-06 | AppRepository : liste des apps via PackageManager | À prouver | `launcher/AppRepository.kt` `getInstalledApps` — Une entrée par activité de lancement (`AppInfo.className`, intent explicite) ; relu à chaque `PACKAGE_ADDED` / `PACKAGE_REMOVED` (hors mise à jour, `EXTRA_REPLACING`) / `PACKAGE_CHANGED` via un récepteur dynamique (T-69). Récepteur jamais exécuté sur appareil : recette R-19. |
| T-07 | ScreenEventReceiver (SCREEN_ON/OFF dynamique) | À prouver | `LauncherActivity.kt:44` `registerScreenEventReceiver`, `ScreenEventReceiver.kt:24` — Actif seulement tant que l'activité vit. |
| T-08 | LockScreenOverlayService (ComposeView + WindowManager) | Partiel | `lockscreen/LockScreenOverlayService.kt:52` `showOverlay` — Aucune vérification `canDrawOverlays` ni demande de permission : `addView` plante sans elle, et `HomeViewModel.kt:44` active le lock screen dès le premier lancement. POST_NOTIFICATIONS non demandée. |
| T-09 | LockScreenUI : horloge, date, swipe unlock + haptique | À prouver | `lockscreen/LockScreenUI.kt:47` `LockScreenUI` — Pas de retour visuel pendant le glissement. |
| T-10 | BootReceiver : relancer le service lock screen | À prouver | `lockscreen/Receivers.kt:55` `BootReceiver`, manifeste l. 98 — L'overlay n'apparaît qu'au SCREEN_ON suivant. |

## v0.2 — Visuel & navigation multi-pages (US-04, US-13)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-11 | WallpaperRenderer basique (image sans profondeur, Coil 3) | À prouver | `HomeScreen.kt:91` `AsyncImage` (Coil 3) ; `wallpaper/WallpaperRenderer.kt:22` — Choix du fond : appui long sur une zone vide de la page (branché le 2026-11-30), recette R-09. |
| T-12 | Navigation multi-pages (snap) | À prouver | `HomeScreen.kt` `HorizontalPager` : pages d'accueil (1 à 9, 3 par défaut, `HomePageSettings`) puis la page « Toutes les apps » (T-69). |
| T-13 | Indicateur de pages animé | À prouver | `launcher/HomePagerUi.kt` `PageIndicator` (dessiné sur `Canvas`, lit `currentPage + currentPageOffsetFraction` à l'étape de dessin : taille 6 → 9 dp et couleur interpolées pendant le glissement ; « Toutes les apps » = petite grille 2 × 2) ; calculs `PageTransitions.kt` `PageIndicatorMath`, test `PageIndicatorMathTest` (5) — Recette R-23. |
| T-14 | AppDrawer : tri alphabétique + recherche | À prouver | `AppRepository.kt:37` tri, `AppDrawer.kt:41` recherche — Tri sans `Collator` (accents). |
| T-15 | GestureZoneHandler : zones 80 % / 20 % | Partiel | `GestureZoneHandler.kt` `zoneOf` / `swipeUpTarget` (test `GestureZoneHandlerTest`, 5), branché dans `HomeScreen.kt` (`pointerInput` du pager) : 80 % du haut → tiroir ; 20 % du bas → `HomeViewModel.onBottomZoneSwipeUp`, sans effet tant que le menu Screen State (T-47) n'existe pas (GAPS). Cohabitation avec le dock et la grille : Q-18. Recette R-23. |
| T-16 | Transitions entre pages (fondu / slide configurable) | À prouver | `PageTransitions.kt` `PageTransition` (Glissement par défaut, Fondu, Profondeur), appliquée par `HomePagerUi.kt` `Modifier.pageTransition` (`graphicsLayer`, sans recomposition par frame) ; préférence DataStore `PageTransitionSettings` ; entrée « Transition des pages » du menu de l'appui long. Tests `PageTransitionTest` (6), `PageTransitionSettingsTest` (3) — Recette R-23. |
| T-17 | DatabaseModule : Room AppDatabase v1 + exportSchema | À prouver | `core/data/AppDatabase.kt:15-23` v1 `exportSchema = true`, `app/schemas/.../1.json` — Aucun test de migration (pas encore de v2). |
| T-18 | DataStore Preferences (thème, config de base) | Partiel | `core/di/CoreModule.kt:14` `preferencesDataStore` — Pas de préférence de thème ; `SettingsScreen.kt:40` en TODO et jamais lancé. |
| T-19 | WallpaperRepository (CRUD Room + fichiers locaux) | Partiel | `wallpaper/WallpaperRepository.kt:62` `importFromUri`, `setActive`, `update`, `delete` — Pas d'UI de liste/suppression. (`importFromUri` ne crée plus d'entité pour une source illisible, #14.) |
| T-20 | Lock screen : fond d'écran partagé ou distinct | Partiel | `WallpaperRepository.kt:54` `isLockScreenWallpaperShared` (jamais lu) ; `LockScreenOverlayService.kt:101` — Toujours partagé, pas de fond distinct ni de réglage. |

## v0.3 — Profondeur IA & parallax (US-04, US-05, US-06)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-21 | ModelDownloadManager : téléchargement MiDaS ~30 Mo | À prouver | `wallpaper/ModelDownloader.kt` (`.part`, taille, SHA-256, annulation, remplacement atomique) ; `ModelDownloaderTest` 5/5 — vrai téléchargement non fait (R-10). Source à confirmer (Q-04). |
| T-22 | Onboarding : barre de progression + gestion hors ligne | Partiel | Menu de l'appui long + bandeau de progression/erreur (`HomeScreen.kt` `DepthModelStatus`) — l'onboarding complet est en T-63 ; R-10/R-11. |
| T-23 | GpuBenchmark : score persisté dans DataStore | Partiel | `GpuBenchmark.scoreToInpaintingLevel` testé (`GpuBenchmarkTest`) — la mesure elle-même est une valeur fixe (Q-05). |
| T-24 | DepthEstimator : wrapper TFLite GPU Delegate | À prouver | `wallpaper/DepthEstimator.kt` (TFLite, GPU sinon CPU, thread dédié) ; `MidasTensorsTest` 5/5 — jamais exécuté sur un vrai modèle (R-10). |
| T-25 | LayerSplitter : depth map → N bitmaps avec masques alpha | À prouver | `wallpaper/LayerSplitter.kt` `splitIntoLayers`, `DepthLayers.assign` ; `DepthLayersTest` 3/3. |
| T-26 | InpaintingEngine : sélection adaptative (LaMa full / low / edge-blur) | Partiel | `InpaintingEngine` → `EdgeFill` (remplissage plus proche couleur + flou, seulement derrière les couches plus proches) ; `EdgeFillTest` 5/5 — pas de LaMa (Q-05). |
| T-27 | ParallaxController : accéléromètre | À prouver | `wallpaper/ParallaxController.kt` (gravité/accéléromètre, passe-bas, ±20 dp) ; `layerFactor` testé — R-10. |
| T-28 | WallpaperRenderer : superposition des couches + parallax (graphicsLayer) | À prouver | `wallpaper/WallpaperRenderer.kt` (offset collecté, lu dans `graphicsLayer`, sur-cadrage, ordre arrière→avant) — R-10. |
| T-29 | Cache du résultat (traitement une seule fois) | À prouver | `WallpaperRepository.ensureDepthLayers` (cache vérifié sur disque, repli sans parallax), `DepthMapCodecTest` 4/4, `WallpaperSizingTest` 4/4. |
| T-30 | Z-order widgets × couches (depthLayerIndex) | À prouver | Logique pure `wallpaper/WidgetDepth.kt` `WidgetDepth` (`layersBackToFront`, `effectiveDepth` bornée à `0..couches-1`, `layersInFront` = couches k-1 … 0, `parallaxFactor` = facteur de la couche k ou 0 devant tout, `choices`, `label`) et `WallpaperLayerGeometry` (`overscanZoom`, `layerRect`, partagés avec `WallpaperRenderer`) — Test `WidgetDepthTest`. Rendu : `wallpaper/WallpaperDepthScene.kt` `Modifier.wallpaperDepth` (translation glisser + parallax dans `graphicsLayer {}`, couches plus proches redessinées par-dessus le widget dans `drawWithContent`, coupées à ses bords, voilées comme le fond ; offset lu au dessin seulement, aucun toucher capté), scène créée par `launcher/HomeScreen.kt` et passée à `HomeWidgetGrid`. Réglage : « Profondeur » dans la barre d'édition et action TalkBack « Changer la profondeur du widget » (`widgets/WidgetCanvas.kt`, visibles avec au moins 2 couches) → `SystemWidgetsViewModel.updateDepth` → `SystemWidgetRepository.updateDepth` (sous `WidgetPlacementLock`, Room hors thread principal) — Test `SystemWidgetRepositoryTest`. Choix de parallax : Q-17. Recette R-22 |

## v0.4 — Widgets (US-06, widgets JSON, tokens)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-31 | WidgetHostManager : cycle de vie AppWidgetHost | À prouver | `widgets/WidgetHostManager.kt` (`lifecycleObserver` branché dans `LauncherActivity`, allocation / libération d'id, `bindIfAllowed`) ; flux d'ajout `widgets/AddSystemWidgetLauncher.kt` (`rememberAddSystemWidgetLauncher`, décisions dans `AddWidgetFlow`, test `AddWidgetFlowTest`) ; persistance `SystemWidgetRepository`. Recette R-14 |
| T-32 | AndroidView Compose pour AppWidgetHostView | À prouver | `widgets/WidgetCanvas.kt` (`HomeWidgetGrid` → `SystemWidgetItem`, `AndroidView` + `createHostView`), posé sur chaque page dans `HomeScreen`. Recette R-14 |
| T-33 | WidgetCanvas : drag & drop + grille magnétique | À prouver | Logique pure `widgets/WidgetGrid.kt` `WidgetGrid` (`sizeFor` 4 colonnes × lignes de 80 dp sur la moitié de l'écran, `cellAt` / `pixelOf`, `snap`, `drop`, `canPlace` / `GridRect.overlaps`, `findFreeSpot`, `validSizes`, `moveBy`, `resolve` pour les positions invalides ou anciennes) — Tests `WidgetGridTest`, `SystemWidgetRepositoryTest`, `SystemWidgetPlacementTest`, `JsonWidgetImporterTest`. UI `widgets/WidgetCanvas.kt` `HomeWidgetGrid` (zone haute de chaque page, icônes dessous, Q-10 ; appui long → mode édition, glisser via `widgetGestures` + `graphicsLayer`, aimantation à la fin du geste, retour à la dernière position valide, barre « Redimensionner / Retirer / Terminé », actions TalkBack). Sauvegarde : `SystemWidgetsViewModel.updatePlacement` → `SystemWidgetRepository.updatePlacement` (revérifiée sous `WidgetPlacementLock` contre la disposition affichée, positions relogées enregistrées dans la même transaction `WidgetDao.updateAll`, Room hors thread principal) ; placements en attente `PendingPlacements` (test `PendingPlacementsTest`). Ajout : première zone libre (`SystemWidgetPlacement.newWidget` ; carte JSON pleine largeur sinon plus étroite jusqu'à 2 colonnes, `WidgetGrid.findJsonSpot`), sous le verrou partagé `WidgetPlacementLock`, sinon Toast « Plus de place sur cette page pour ce widget ». Recette R-16 |
| T-34 | SecurityModule : EncryptedSharedPreferences (Keystore) | À prouver | Remplacé par un stockage maison : `core/di/SecurityModule.kt` `provideSecretStore` → `core/security/PreferencesSecretStore.kt` (interface `SecretStore`, fichier `phasma_secrets`, Base64(IV 12 octets + texte chiffré + tag), nom de l'entrée en données associées) + `core/security/SecretCipher.kt` `AesGcmSecretCipher` + `core/security/KeystoreKeys.kt` `getOrCreateAesKey` (AES-256-GCM, Android Keystore, non exportable). Migration sans perte de l'ancien fichier : `core/security/LegacyTokenMigration.kt` `migrate` / `ensureMigrated` (appelée par `TokenRepository` au premier accès de chaque processus). Tests `AesGcmSecretCipherTest`, `PreferencesSecretStoreTest`, `LegacyTokenMigrationTest` (clé AES logicielle). Keystore réel et migration réelle : recette R-17 |
| T-35 | TokenRepository : get/set tokens Bearer | À prouver | `widgets/TokenRepository.kt` `resolveTokensFor` → `widgets/TokenPlaceholders.kt` `TokenPlaceholders.resolve` (clé `\w+`, inconnue conservée, toutes les occurrences, valeur insérée littéralement). Chaque token est lié à des origines (`allowedOrigins` / `isAllowed`, `widgets/TokenOrigins.kt`, Q-15) ; migration des anciens tokens `widgets/TokenOriginMigration.kt`. Tests `TokenPlaceholdersTest`, `TokenOriginsTest`, `JsonWidgetImporterTest`, `WidgetDataFetcherTest`, `WidgetDataRefresherTest` (faux `SecretStore` en mémoire). Stockage chiffré : T-34 ; chiffrement réel non testé sur appareil : recettes R-13 et R-17. |
| T-36 | JsonWidgetParser : parseur + validateur schéma v1 | Fait | `widgets/JsonWidgetParser.kt` `parse` — Test `JsonWidgetParserTest` ; tokens requis : `widgets/TokenPlaceholders.kt` `ApiWidgetConfig.requiredTokenKeys` (url, webSocketUrl, noms et valeurs des headers), test `TokenPlaceholdersTest`. |
| T-37 | Import d'un fichier .json depuis l'interface | À prouver | Appui long > « Importer un widget JSON » (`launcher/HomeScreen.kt`) → `widgets/JsonWidgetImportUi.kt` `rememberJsonWidgetImport` (OpenDocument, dialogue de tokens masqués et confirmation d'un token existant vers une nouvelle origine, Q-15, Toast) → `JsonWidgetImportViewModel` (lecture hors thread principal, 256 Ko max, puis `ApiPollingManager.refreshNow` : rafraîchissement unique immédiat) → `widgets/JsonWidgetImporter.kt` `check` / `commit` (copie dans `filesDir/widgets/`, `WidgetEntity(type = JSON)` pleine largeur dans la première zone libre de la grille, T-33) — Test `JsonWidgetImporterTest`. Affichage : `widgets/WidgetCanvas.kt` `HomeWidgetGrid` (même grille que les widgets Android, T-33) → `JsonWidgetsViewModel.display` (config lue sur IO par `JsonWidgetRepository.loadConfig`, données `WidgetDataDao.observe`) → règles pures `widgets/JsonWidgetDisplay.kt` (`rows` : `layouts.full` sinon tous les champs, `FieldStyle` ; `parseColor` ; `formatTime` ; `present` : en attente / mis à jour / erreur) — Tests `JsonWidgetDisplayTest`, `JsonWidgetRepositoryTest`, `SystemWidgetPlacementTest`. Retrait (mode édition ou action TalkBack) : `JsonWidgetRepository.remove` (entité, ligne `widget_data`, copie du fichier). Recettes R-13 et R-15. |
| T-38 | ApiPollingManager : WorkManager mode veille (15 min) | À prouver | `widgets/ApiPollingManager.kt` `startStandbyPolling` (travail périodique unique 15 min, réseau requis, lancé au démarrage par `widgets/di/WidgetsModule.kt` `provideWidgetPollingStartup` → `core/AppStartupTask`, exécuté dans `PhasmaApp.onCreate`), `widgets/WidgetPollingWorker.kt` (`@HiltWorker`) → `widgets/WidgetDataRefresher.kt` `refreshAll`, `widgets/WidgetDataFetcher.kt` `fetch` (tokens, GET, extraction), `widgets/JsonPathExtractor.kt` — Tests JVM `JsonPathExtractorTest`, `WidgetDataFetcherTest` (MockWebServer), `WidgetDataRefresherTest`. Recettes R-12a (job planifié) et R-12b (worker exécuté). Mode événement (1–60 s, WakeLock) absent (v0.6) ; données affichées sur l'accueil (T-37, R-15). |
| T-39 | WidgetSdkBridge : bindService APK externe + vérification de signature | Partiel | Pont côté hôte complet mais appelé par aucun écran : `widgets/WidgetSdkBridge.kt` (`connect` / `disconnect` / `requestRender` / `renders`, `StateFlow<SdkConnectionState>`) ; signature vérifiée avant chaque bind : `widgets/sdk/SdkPackageInspector.kt` `readSigners` (API 28+ `SigningInfo`, API 26–27 `GET_SIGNATURES`) → décision pure `widgets/sdk/SdkSignaturePolicy.kt` `SdkSignaturePolicy.decide` (rotation de clé, signataires multiples) — Tests `SdkSignaturePolicyTest`, `SdkAccessCheckTest` (erreur de lecture → refus `CHECK_FAILED`) ; liste d'autorisation DataStore `widgets/sdk/SdkAllowlistRepository.kt` — Test `SdkAllowlistRepositoryTest` ; bind et reconnexion bornée `widgets/sdk/SdkBindingMachine.kt` — Test `SdkBindingMachineTest` ; contrat Messenger v1 `widgets/sdk/SdkWidgetContract.kt`, `docs/SDK_WIDGETS.md` (à valider, Q-11) — Test `SdkReplyFieldsTest` ; `<queries>` dans le manifeste. Manquent : UI d'autorisation et d'ajout, affichage, APK SDK d'exemple (GAPS) ; jamais exécuté sur appareil. |
| T-40 | Migrations Room manuelles versionnées (MigrationTestHelper) | À prouver | `core/data/Migrations.kt` `MIGRATION_1_2` (table `widget_data`, entité `core/data/entity/WidgetDataEntity.kt`, DAO `WidgetDataDao`), enregistrée dans `core/di/DatabaseModule.kt` ; schéma `app/schemas/.../2.json` ; `MIGRATION_2_3` (table `home_apps`, T-69, schéma `3.json`) — Test JVM `core/data/MigrationsTest` (SQLite JDBC : schéma migré = schéma exporté, lignes conservées, une seule app par cellule). Test instrumenté `MigrationInstrumentedTest` (`MigrationTestHelper`) compilé mais jamais exécuté (appareil requis). |
| T-69 | Pages d'accueil personnalisables + page « Toutes les apps » | À prouver | Données : `core/data/entity/HomeAppEntity.kt` (table `home_apps`, index unique page + cellule), `core/data/dao/HomeAppDao.kt`, migration `MIGRATION_2_3` (test `MigrationsTest`) ; nombre de pages `launcher/HomePageSettings.kt` (DataStore, 1 à 9, 3 par défaut). Logique pure `launcher/HomeAppGrid.kt` `HomeAppGrid` (`firstFreeCell`, `pageOrder` / `placeNew` : page courante puis suivantes, `drop` / `moveBy` via `WidgetGrid`, `planPageCount` : réduction sans perte ou refus, `uninstalled`) — Test `HomeAppGridTest` (12). Dépôt `launcher/HomeAppsRepository.kt` (verrou lecture + écriture, refus si des widgets sont sur une page retirée, liste vide ignorée au nettoyage) — Test `HomeAppsRepositoryTest` (8, DAO factice + DataStore réel). UI : `launcher/HomeAppsPage.kt` `HomeAppsGrid` (glisser avec aimantation, menu Retirer / Infos de l'app / Désinstaller / Déplacer vers la page N, actions TalkBack), `AppDrawer` « Ajouter à l'accueil » (tiroir et dernière page), `HomeScreen` `PageCountDialog`, nettoyage `HomeViewModel` sur chaque liste d'apps. Recette R-19. |

## v0.5 — Screen States & navigation avancée (US-07 à US-17)

| ID | Fonctionnalité | Statut | Preuve |
|---|---|---|---|
| T-41 | ScreenStateManager : singleton, activeState StateFlow | Partiel | `screenstates/ScreenStateManager.kt` `ScreenStateManager` (`activeState`, `engineState`, `activate`, `deactivate(reason)`, `suspendActive`, `resume`, `dismissSuspended`, `command`), transitions pures `screenstates/ScreenStateMachine.kt` `ScreenStateMachine.reduce` (règles Q-16) — Tests `ScreenStateMachineTest` (10), `ScreenStateManagerTest` (8). Aucune UI ne l'appelle encore ; `StateTransitionEngine` non branché (GAPS). |
| T-42 | DefaultStateManager : switchTo(), préservation de la pile gauche | Non audité | |
| T-43 | NavigationEngine : axe unifié (index négatif / 0 / positif) | Non audité | |
| T-44 | Pages gauches synthétiques (SuspendedStatePage) | Non audité | |
| T-45 | TriggerEvaluator : conditions API (eq/gt/lt/contains) + planning | Partiel | Conditions pures `screenstates/TriggerConditions.kt` (`evaluate`, `isOpen`, `signal` ; non numérique = faux, Q-16), déclencheurs `StateTrigger.kt` (`StateTriggerCodec`), anti-rebond et décisions `TriggerDecisions.kt` (`TriggerDebouncer`, `TriggerDecider`), boucle `ScreenStateTriggerEvaluator.run` sur les `Flow` de `widget_data` et des états + tick 30 s, démarrée par `ScreenStatesModule.provideEvaluatorStartup` — Tests `TriggerConditionsTest` (11), `StateTriggerCodecTest` (4), `TriggerDecisionsTest` (11), `ScreenStateTriggerEvaluatorTest` (5). Aucun Screen State ne peut être créé sur téléphone (pas d'éditeur, GAPS). |
| T-46 | StateTransitionEngine : transitions animées, notification home/lock/AOD | Non audité | |
| T-47 | Swipe haut zone basse → menu du Screen State actif | Non audité | |
| T-48 | Badge animé pulsant (1.0→1.2, vibration EFFECT_CLICK) | Non audité | |
| T-49 | Lock screen × Screen States (lockScreenOnSuspend) | Non audité | |
| T-50 | Sélecteur de Default States (appui long sur l'indicateur) | Non audité | |
| T-51 | ScreenStateRepository + DefaultStateRepository (Room) | À prouver | `screenstates/ScreenStateRepository.kt`, `DefaultStateRepository.kt`, modèle `ScreenState.kt` (déclencheur, `priority`, `displayMode`, visuels, `widgetIds`) ; schéma v4 (`Migrations.MIGRATION_3_4`, `app/schemas/.../4.json`) — Tests `MigrationsTest` (5), `DefaultStateRepositoryTest` (5), `ScreenStateModelTest` (3) ; `MigrationInstrumentedTest.migrate3To4` non exécuté (appareil). Recette R-21. |
| T-52 | Persistance de la pile gauche (survit aux redémarrages) | À prouver | `suspended_states.position` (v4), `ScreenStateDao.replaceSuspended` (transaction), `ScreenStateRepository.saveSuspendedStack` / `loadSuspendedStack`, écrit par `ScreenStateManager` avant publication — Test `ScreenStateManagerTest` « suspended stack is persisted in order and survives a restart » (DAO factice, nouveau gestionnaire). Pas encore de page gauche visible (lot navigation). |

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
| T-70 | Tri intelligent des apps par catégorie (catégorie Android + modèle local), corrigeable par l'utilisateur, qui apprend de ses corrections (demande de Timothe, 2026-12-01) | Absent | Jalon ultérieur, voir `MILESTONES.md` et `QUESTIONS.md` Q-14 |
| LNX-01 | Version Linux (cible à préciser, voir `QUESTIONS.md` Q-01) | Absent | |
