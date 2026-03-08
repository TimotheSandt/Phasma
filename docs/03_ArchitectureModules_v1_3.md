**CustomLauncher**

Application Android --- Launcher & Lock Screen personnalisés

**Architecture des Modules**

Version 1.3 · Mars 2025

**Vue d\'ensemble**

Ce document décrit l\'architecture interne de chaque module de
CustomLauncher. Les modules sont conçus pour être indépendants : chaque
module expose une interface claire et communique avec les autres via
injection de dépendances (Hilt).

**Dépendances entre modules**

┌─────────────┐

│ core │

└──────┬──────┘

┌──────────────────┼─────────────────┐

┌──────▼──────┐ ┌──────▼───────┐ ┌─────▼──────────┐

│ launcher │ │ lockscreen │ │ wallpaper │

└──────┬──────┘ └──────┬───────┘ └─────┬──────────┘

│ ┌──────▼───────┐ │

│ │ aod │◄────────┘

│ └──────┬───────┘

└──────────┬─────┘

▼

┌───────────┐

│ widgets │◄── JSON / APK SDK

└─────┬─────┘

▼

┌───────────────────────────┐

│ screenstates │

│ ScreenStateManager │

│ DefaultStateManager │

│ NavigationEngine │

└───────────────────────────┘

**Module 1 · core**

  ----------------------- -----------------------------------------------
  **Fichier**             **Responsabilité**

  App.kt                  Application Hilt, initialisation des singletons

  CoreModule.kt           Fournit Context, DataStore\<Preferences\>

  NetworkModule.kt        Fournit OkHttpClient, Retrofit, WebSocket
                          factory

  DatabaseModule.kt       Fournit AppDatabase (Room), tous les DAOs ---
                          migrations manuelles versionnées

  SecurityModule.kt       Fournit EncryptedSharedPreferences (Keystore)
                          pour le TokenRepository

  theme/                  MaterialTheme, couleurs, typographie
  ----------------------- -----------------------------------------------

**Module 2 · launcher --- Écran d\'accueil**

  ----------------------- -----------------------------------------------
  **Fichier**             **Responsabilité**

  LauncherActivity.kt     HOME Activity, enregistrement dynamique
                          ScreenEventReceiver

  HomeScreen.kt           Compose UI principale : wallpaper, widgets,
                          dock, navigation pages (gauche + droite), zones
                          de geste

  HomeViewModel.kt        État de l\'écran, coordination
                          LockScreenManager, NavigationEngine

  AppDrawer.kt            Tiroir d\'applications avec recherche (accès
                          via swipe haut zone haute)

  AppRepository.kt        Liste des apps installées via PackageManager

  GestureZoneHandler.kt   Détection des zones de geste : swipe haut zone
                          haute (80%) vs zone basse (20%)
  ----------------------- -----------------------------------------------

HomeViewModel expose : isLockScreenEnabled: Flow\<Boolean\>, apps:
Flow\<List\<AppInfo\>\>, pageLayout: StateFlow\<PageLayout\>

**Système de gestes --- implémentation :**

GestureZoneHandler calcule la zone de geste en fonction de la hauteur de
l\'écran. Un swipe haut dont l\'origine est dans les 20% inférieurs
déclenche le menu Screen State (si un Screen State est actif). Un swipe
haut depuis le reste de l\'écran ouvre le tiroir d\'apps.

// Dans HomeScreen.kt

Modifier.pointerInput(Unit) {

awaitEachGesture {

val down = awaitFirstDown()

val isBottomZone = down.position.y \> size.height \* 0.80f

// \... détecter swipe vers le haut

if (isSwipeUp && isBottomZone && screenStateActive) {

showScreenStateMenu()

} else if (isSwipeUp) {

openAppDrawer()

}

}

}

**Module 3 · lockscreen**

  ----------------------------- -----------------------------------------------
  **Fichier**                   **Responsabilité**

  LockScreenManager.kt          Singleton --- gestion des 2 modes, état dans
                                DataStore, synchronisation avec Screen States

  LockScreenOverlayService.kt   Service foreground, ComposeView sur
                                WindowManager

  LockScreenActivity.kt         Activity mode Device Admin
                                (FLAG_SHOW_WHEN_LOCKED)

  LockScreenUI.kt               Compose UI partagée : horloge, swipe unlock,
                                widgets

  Receivers.kt                  ScreenEventReceiver, CustomDeviceAdminReceiver,
                                BootReceiver
  ----------------------------- -----------------------------------------------

**Interface publique de LockScreenManager :**

  ----------------------------- -----------------------------------------
  **Méthode / Propriété**       **Description**

  isLockScreenEnabled:          Lock screen activé ou non
  Flow\<Boolean\>               

  useDeviceAdminMode:           Mode Device Admin ou Overlay
  Flow\<Boolean\>               

  suspend                       Active le lock screen
  enable(useDeviceAdmin:        
  Boolean)                      

  suspend disable()             Désactive le lock screen

  lockNow()                     Verrouille immédiatement (Device Admin
                                uniquement)

  applyScreenState(state:       Applique le visuel d\'un Screen State au
  ScreenState?)                 lock screen (null = revenir au Default
                                State)
  ----------------------------- -----------------------------------------

**Relation avec les Screen States :**

LockScreenManager observe le StateFlow\<ScreenState?\> de
ScreenStateManager. Lors d\'un changement d\'état actif,
applyScreenState() est appelé automatiquement par StateTransitionEngine
pour mettre à jour fond d\'écran et widgets du lock screen.

Lors d\'une suspension de Screen State, le comportement dépend du champ
lockScreenOnSuspend de la configuration du Screen State :

-   KEEP_SCREEN_STATE → applyScreenState(suspendedState) maintenu

-   REVERT_TO_DEFAULT → applyScreenState(null) pour revenir au Default
    State

**Module 4 · aod**

  ----------------------- -----------------------------------------------
  **Fichier**             **Responsabilité**

  CustomDreamService.kt   DreamService + LifecycleOwner + ComposeView

  AodContent.kt           Composable racine : mode Partagé ou Minimal

  AodMinimalScreen.kt     UI épurée : heure large, date, 2 widgets max,
                          fond noir

  AodViewModel.kt         Mode sélectionné, configuration widgets AOD

  BurnInProtection.kt     Pixel-shift ±8dp toutes les 60s sur 5s de
                          transition
  ----------------------- -----------------------------------------------

**Module 5 · wallpaper**

  ------------------------- -----------------------------------------------
  **Fichier**               **Responsabilité**

  WallpaperRepository.kt    CRUD wallpapers + layers (Room + fichiers
                            locaux)

  ModelDownloadManager.kt   Téléchargement MiDaS au 1er lancement,
                            progression, gestion offline, cache local

  DepthEstimator.kt         Wrapper TFLite : image → depth map
                            float\[\]\[\]

  LayerSplitter.kt          depth map + image → N Bitmaps avec masques
                            alpha

  ParallaxController.kt     SensorManager → offsets X/Y par couche

  WallpaperRenderer.kt      Composable : superpose les N couches avec
                            parallax et Z-order widgets (depthLayerIndex)

  InpaintingEngine.kt       Sélection adaptative selon GpuBenchmark : LaMa
                            TFLite full / low / edge-blur

  GpuBenchmark.kt           Benchmark au 1er lancement → score persisté
                            dans DataStore → niveau inpainting
  ------------------------- -----------------------------------------------

**Flux de téléchargement MiDaS (ModelDownloadManager) :**

-   1er lancement → vérification présence modèle dans le cache local

-   Absent → démarrage du téléchargement avec progression exposée via
    Flow\<DownloadState\>

-   HomeScreen observe le Flow et affiche une barre de progression dans
    l\'onboarding

-   Pas de réseau → feature désactivée (WallpaperRenderer affiche fond
    sans profondeur), relance depuis Settings

-   Modèle présent → DepthEstimator initialisé normalement

**Module 6 · widgets**

  ------------------------- ---------------------------------------------
  **Fichier**               **Responsabilité**

  WidgetHostManager.kt      AppWidgetHost lifecycle : créer, lier,
                            supprimer des widgets standard

  JsonWidgetParser.kt       Parser + validateur .json → ApiWidget
                            générique (schéma v1)

  TokenRepository.kt        Lecture/écriture des tokens dans
                            EncryptedSharedPreferences

  WidgetSdkBridge.kt        bindService() vers APK SDK, vérification
                            signature

  ApiPollingManager.kt      WorkManager + coroutines + WebSocket,
                            résolution des tokens via TokenRepository

  WidgetCanvas.kt           Composable drag & drop avec Z-order
                            (depthLayerIndex), grille magnétique

  custom/F1Widget.kt        Widget F1 préconfiguré avec Screen State
                            trigger
  ------------------------- ---------------------------------------------

**Schéma JSON v1 --- champs supportés par JsonWidgetParser :**

-   id, label --- identification du widget

-   api.url, api.method, api.headers (tokens par référence {{NOM}}),
    api.pollingIntervalSec, api.eventIntervalSec, api.webSocketUrl

-   fields\[\] --- id, jsonPath, label, style (fontSize, color, bold)

-   screenStateTrigger --- stateId + condition (field, operator, value).
    Opérateurs : eq, gt, lt, contains

-   layouts --- compact (liste de field ids) et full (liste de field
    ids)

**Module 7 · screenstates --- Moteur d\'états contextuels**

**7.1 Composants**

  -------------------------------- ---------------------------------------------
  **Fichier**                      **Responsabilité**

  ScreenStateManager.kt            Singleton --- état actif courant,
                                   activation/désactivation, Flow public

  DefaultStateManager.kt           Singleton --- Default State actif, liste des
                                   configurations, changement

  NavigationEngine.kt              Axe de navigation unifié : pages gauches
                                   (états suspendus) + pages droites (Default
                                   State actif)

  ScreenStateTriggerEvaluator.kt   Boucle d\'évaluation : conditions API,
                                   planning, combiné. Surveille états en pile
                                   gauche, gère badge animé.

  StateTransitionEngine.kt         Anime les transitions, notifie home
                                   (NavigationEngine), lock (LockScreenManager),
                                   AOD

  ScreenStateRepository.kt         Room : CRUD définitions d\'états,
                                   déclencheurs, lockScreenOnSuspend

  DefaultStateRepository.kt        Room : CRUD Default States, persistance de
                                   l\'état actif

  GlobalPageRegistry.kt            Pages globales du Default State actif ---
                                   accessibles via swipe haut zone haute
  -------------------------------- ---------------------------------------------

**7.2 Modèle de données**

\@Entity data class DefaultState(

\@PrimaryKey val id: String,

val name: String,

val wallpaperId: Int,

val isActive: Boolean,

val pageLayoutJson: String,

val dockAppsJson: String,

val globalPageIds: String,

val orderIndex: Int,

)

\@Entity data class ScreenStateConfig(

\@PrimaryKey val id: String,

val name: String,

val wallpaperId: Int,

val lockScreenOnSuspend: LockScreenSuspendBehavior, // KEEP_SCREEN_STATE
\| REVERT_TO_DEFAULT

val accentColor: Long, // pour le badge animé

// \... autres champs

)

data class PageLayout(

val suspendedPages: List\<SuspendedStatePage\>, // triés par suspendedAt
croissant

val defaultPages: List\<DefaultPage\>,

)

data class SuspendedStatePage(

val screenStateId: String,

val suspendedAt: Long,

val eventStillActive: Boolean,

)

**7.3 Navigation --- Axe horizontal unifié**

Le NavigationEngine maintient un axe de pages unique. Les pages du
Default State sont navigables vers la droite (swipe left → page
suivante). Les Screen States suspendus occupent chacun une page
synthétique à gauche.

*\> Schéma de navigation (2 états suspendus, 3 pages Default) :*

*\> \[SS_F1\] ← \[SS_Bourse\] ← \[Home défaut\] → \[Page 2\] → \[Page
3\]*

*\> index -2 index -1 index 0 index 1 index 2*

**7.4 Interface publique de ScreenStateManager**

  ------------------------------- ---------------------------------------
  **Propriété / Méthode**         **Description**

  activeState:                    État actif courant (null = Default
  StateFlow\<ScreenState?\>       State en cours)

  suspend activateState(stateId:  Active un état (évaluation automatique
  String)                         ou manuel)

  suspend deactivateState(reason: Désactive l\'état actif
  DeactivationReason)             

  allStates:                      Tous les états configurés
  Flow\<List\<ScreenState\>\>     
  ------------------------------- ---------------------------------------

**7.5 Interface publique de DefaultStateManager**

  --------------------------------- ---------------------------------------
  **Propriété / Méthode**           **Description**

  activeDefaultState:               Default State actuellement actif
  StateFlow\<DefaultState\>         

  allDefaultStates:                 Liste complète pour le sélecteur
  Flow\<List\<DefaultState\>\>      

  suspend switchTo(stateId: String) Changer le Default State (Screen States
                                    actifs/suspendus préservés)

  suspend createDefaultState(name:  Créer un nouveau Default State
  String): String                   

  suspend                           Supprimer (interdit si c\'est le seul
  deleteDefaultState(stateId:       restant)
  String)                           

  suspend                           Dupliquer un Default State existant
  duplicateDefaultState(sourceId,   
  newName): String                  
  --------------------------------- ---------------------------------------

**7.6 Interface publique de NavigationEngine**

  ---------------------------------- ---------------------------------------
  **Propriété / Méthode**            **Description**

  pageLayout:                        Layout complet : suspendedPages
  StateFlow\<PageLayout\>            (gauche) + defaultPages (droite)

  currentPageIndex: StateFlow\<Int\> Index courant (négatif = suspendu, 0 =
                                     home, positif = droite)

  suspend                            Crée page synthétique index -1, scroll
  suspendScreenState(stateId)        vers index 0

  suspend                            Retire page gauche, transition vers
  reactivateFromSuspended(stateId)   Screen State complet

  suspend                            Retrait silencieux (événement terminé)
  autoDeactivateSuspended(stateId)   

  suspend scrollTo(pageIndex,        Navigation programmatique
  animate)                           

  suspend applyDefaultState(stateId) Remplace les pages droites par le
                                     nouveau Default State
  ---------------------------------- ---------------------------------------

**Flux de démarrage de l\'application**

**Premier lancement**

Android → LauncherActivity.onCreate()

↓ Hilt injecte LockScreenManager, HomeViewModel, DefaultStateManager,
NavigationEngine

↓ DefaultStateManager : Default State initial créé si inexistant

↓ NavigationEngine.applyDefaultState(initialId) → pages droites
initialisées

↓ ModelDownloadManager : modèle MiDaS absent → téléchargement +
progression onboarding

↓ GpuBenchmark : benchmark inpainting → niveau persisté dans DataStore

↓ HomeScreen affiché

**Après un reboot**

Android → BootReceiver.onReceive()

↓ Lecture prefs : lock_screen_enabled ? → startForegroundService si oui

Android → LauncherActivity

↓ DefaultStateManager restaure le Default State actif depuis Room

↓ NavigationEngine restaure la pile gauche depuis Room
(SuspendedStatePage persistées)

↓ TriggerEvaluator reprend l\'évaluation des conditions

↓ WorkManager reprend les PeriodicWorkRequests (auto)

**Cycle SCREEN_OFF → SCREEN_ON**

SCREEN_OFF → SensorManager suspendu

SCREEN_ON → MODE OVERLAY : windowManager.addView(ComposeView)

→ MODE ADMIN : startActivity(LockScreenActivity)

→ Lock screen applique visuel du Screen State actif (ou Default State)

USER_PRESENT → overlay retiré / LockScreenActivity.finish()

**Flux de suspension d\'un Screen State**

Swipe haut depuis zone basse (20%) → ShowScreenStateMenu

↓ Utilisateur choisit \'Désactiver temporairement\'

↓ NavigationEngine.suspendScreenState(stateId)

→ SuspendedStatePage ajoutée à l\'index -1

→ Anciens états décalent d\'un cran vers la gauche

→ scroll vers index 0 (Home Default State)

→ polling widgets maintenu (mode événement)

↓ StateTransitionEngine notifie LockScreenManager

→ LockScreenManager applique lockScreenOnSuspend du Screen State

Navigation résultante :

\[SS suspendu\] ← \[Home défaut\] → \[Page 2\] → \[Page 3\]

index -1 index 0 index 1 index 2

**Flux de changement de Default State**

Long-press sur indicateur de pages → Sélecteur de Default States → choix

↓ DefaultStateManager.switchTo(newStateId)

↓ NavigationEngine.applyDefaultState(newStateId)

→ Pages droites remplacées par celles du nouveau Default State

→ Pile gauche (états suspendus) : inchangée

→ Screen States actifs : inchangés

↓ GlobalPageRegistry.update(newStateId)

**Flux badge animé (événement reprenant sur état suspendu)**

TriggerEvaluator détecte : condition remplie sur état suspendu

↓ SuspendedStatePage.eventStillActive : false → true

↓ NavigationEngine émet mise à jour du PageLayout

↓ HomeScreen affiche badge pulsant (scale 1.0→1.2, 1s, repeat)

sur la page gauche correspondante

↓ Vibration haptique EFFECT_CLICK unique

↓ L\'utilisateur navigue vers la page gauche → badge retiré

(L\'utilisateur choisit Réactiver ou ignore)
