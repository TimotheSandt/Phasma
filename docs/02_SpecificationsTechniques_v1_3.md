**CustomLauncher**

Application Android --- Launcher & Lock Screen personnalisés

**Spécifications Techniques**

Version 1.3 · Mars 2025

**1. Stack technologique**

  ----------------- ---------------------------- ------------------------------
  **Catégorie**     **Technologie /              **Justification**
                    Bibliothèque**               

  Langage           Kotlin 2.x                   Null-safety, coroutines
                                                 natives

  UI                Jetpack Compose (BOM)        UI déclarative, animations
                                                 fluides

  DI                Hilt (Dagger)                Injection compile-time,
                                                 intégration Compose/ViewModel

  IA / Depth        TFLite + GPU Delegate        Inférence on-device, modèle
                                                 MiDaS optimisé (téléchargé au
                                                 1er lancement)

  Réseau            Retrofit 2 + OkHttp 4        REST client typé,
                                                 intercepteurs

  WebSocket         OkHttp WebSocket             Réutilise le client HTTP,
                                                 faible overhead

  Background        WorkManager 2.x              Polling battery-friendly,
                                                 compatible Doze

  Persistence       Room 2.x                     ORM Android officiel, Flow
                                                 support, migrations manuelles
                                                 versionnées

  Préférences       DataStore Preferences        Remplacement de
                                                 SharedPreferences, Flow-based

  Sécurité tokens   EncryptedSharedPreferences   Stockage sécurisé (Android
                                                 Keystore) des Bearer tokens
                                                 des widgets

  Images            Coil 3 (Compose)             Lazy loading, cache, support
                                                 Compose natif

  Parallax          SensorManager (SDK)          Accès accéléromètre sans
                                                 dépendance externe

  Widgets hôtes     AppWidgetHost (SDK)          Hébergement de widgets tiers
  ----------------- ---------------------------- ------------------------------

**1.1 Versions cibles**

  ----------------------- -----------------------------------------------
  **Paramètre**           **Valeur**

  minSdk                  API 26 (Android 8.0)

  targetSdk               API 35 (Android 15)

  Kotlin                  2.x (avec K2 compiler)

  Compose BOM             Dernière version stable (2025.x)

  Java                    17
  ----------------------- -----------------------------------------------

**2. Architecture**

**2.1 Structure des packages**

com.customlauncher/

├── core/ → App, DI modules, DataStore, thème, utils

├── launcher/ → LauncherActivity, HomeScreen, ViewModel, AppDrawer

├── lockscreen/ → Manager, Service overlay, Activity, Receivers, UI

├── wallpaper/ → WallpaperRenderer, DepthEstimator, LayerSplitter,
Parallax

├── widgets/ → WidgetHost, ApiPollingManager, JSON, SDK bridge

│ └── custom/ → F1Widget, WeatherWidget\...

├── screenstates/ → ScreenStateManager, DefaultStateManager,
NavigationEngine

└── settings/ → SettingsActivity, écrans de configuration

**2.2 Modules Hilt**

  ----------------------- -----------------------------------------------
  **Module**              **Dépendances injectées**

  CoreModule              DataStore\<Preferences\>, Context

  NetworkModule           OkHttpClient, Retrofit, WebSocketFactory

  DatabaseModule          AppDatabase (Room), tous les DAOs

  SecurityModule          EncryptedSharedPreferences (Keystore-backed)
                          pour les tokens API

  LockScreenModule        LockScreenManager, DevicePolicyManager

  WallpaperModule         DepthEstimator, InpaintingEngine,
                          LayerSplitter, ParallaxController,
                          ModelDownloadManager

  WidgetModule            AppWidgetManager, AppWidgetHost,
                          ApiPollingManager, WidgetSdkBridge,
                          TokenRepository

  ScreenStateModule       ScreenStateManager, DefaultStateManager,
                          NavigationEngine, TriggerEvaluator,
                          StateTransitionEngine
  ----------------------- -----------------------------------------------

**3. Lock Screen --- Points techniques**

**3.1 Mode Overlay · TYPE_APPLICATION_OVERLAY**

  ---------------------------- ------------------------------------------
  **Flag**                     **Rôle**

  FLAG_SHOW_WHEN_LOCKED        Autorise la fenêtre à s\'afficher
                               par-dessus le keyguard

  FLAG_DISMISS_KEYGUARD        Bypass le swipe initial du keyguard
                               système

  FLAG_KEEP_SCREEN_ON          Maintient l\'écran allumé tant que
                               l\'overlay est visible

  FLAG_LAYOUT_IN_SCREEN        S\'étend dans les zones de status bar /
                               navigation bar

  FLAG_LAYOUT_NO_LIMITS        Ignore les insets pour couvrir tout
                               l\'écran
  ---------------------------- ------------------------------------------

*\> Depuis Android 8.0 (API 26), SCREEN_ON, SCREEN_OFF et USER_PRESENT
ne peuvent plus être déclarés statiquement dans le manifest.
Enregistrement obligatoire via registerReceiver() depuis un composant
actif.*

**3.2 Mode Device Admin · DevicePolicyManager**

*\> Sur Android 14+, certains OEM peuvent bloquer FLAG_DISMISS_KEYGUARD.
Fallback automatique vers le mode overlay prévu.*

**3.3 Relation Lock Screen × Screen States**

Le lock screen suit dynamiquement le Screen State actif. Lors de
l\'activation d\'un Screen State, le fond d\'écran et les widgets du
Screen State sont appliqués au lock screen.

**Comportement lors de la suspension d\'un Screen State :**

Le comportement est configurable par Screen State via le champ
lockScreenOnSuspend :

  ---------------------------- ------------------------------------------
  **Valeur**                   **Comportement**

  KEEP_SCREEN_STATE            Le lock screen conserve le visuel du
                               Screen State suspendu

  REVERT_TO_DEFAULT            Le lock screen revient au visuel du
                               Default State actif
  ---------------------------- ------------------------------------------

Ce paramètre est défini dans la configuration du Screen State et
persisté dans Room (ScreenStateRepository).

**4. Depth Layers & Parallax**

**4.1 Modèle MiDaS --- Distribution et inférence**

  ----------------------- -----------------------------------------------
  **Aspect**              **Détail**

  Modèle                  MiDaS v2.1 Small (\~30 MB)

  Runtime                 TFLite avec GPU Delegate

  Distribution            Téléchargement au 1er lancement (non inclus
                          dans l\'APK)

  Onboarding              Barre de progression, gestion offline (feature
                          désactivée, relance depuis settings)

  Cache                   Stocké localement après téléchargement, aucun
                          re-téléchargement ultérieur

  Input                   Image RGB 256×256

  Output                  Float array 256×256 --- depth map normalisée
                          \[0.0--1.0\]

  Durée CPU               10-30s selon l\'appareil

  Durée GPU               1-3s avec GPU Delegate

  Threading               Dispatchers.IO, résultat sur Main
  ----------------------- -----------------------------------------------

**4.2 Paramètres parallax**

  ---------------------------- ------------------------------------------
  **Paramètre parallax**       **Valeur recommandée**

  Capteur                      TYPE_ACCELEROMETER ou TYPE_GRAVITY

  Fréquence                    SENSOR_DELAY_GAME (\~20ms)

  Lissage                      Filtre passe-bas alpha 0.1 à 0.4

  Amplitude max                ±20dp par couche (configurable)

  Facteur par couche           Couche N × 0.5
  ---------------------------- ------------------------------------------

**4.3 Seuils GpuBenchmark**

Le benchmark tourne une seule fois au premier lancement et détermine le
niveau d\'inpainting. Le résultat est persisté dans DataStore.

  ----------------------------------- -----------------------------------
  **Score benchmark (rendu 256×256)** **Inpainting utilisé**

  \< 200ms                            LaMa TFLite qualité maximale

  200ms -- 800ms                      LaMa TFLite basse résolution

  \> 800ms                            Edge-blur (rapide, moins précis)
  ----------------------------------- -----------------------------------

**5. Widgets --- Points techniques**

**5.1 AppWidgetHost --- Widgets système et tiers**

  ---------------------------- ------------------------------------------
  **Classe**                   **Rôle**

  AppWidgetManager             Lister les widgets disponibles, récupérer
                               leurs métadonnées

  AppWidgetHost                Héberger et gérer le cycle de vie des
                               widgets

  AppWidgetHostView            View Android affichant les RemoteViews du
                               widget

  AndroidView (Compose)        Wrapper Compose pour intégrer
                               l\'AppWidgetHostView
  ---------------------------- ------------------------------------------

**5.2 Schéma JSON des widgets importables**

Le fichier .json définit la source de données, les champs affichés, le
style, le polling et optionnellement un déclencheur de Screen State.

{

\"id\": \"widget_f1_session\",

\"label\": \"F1 Session Status\",

\"api\": {

\"url\": \"https://api.example.com/f1/session\",

\"method\": \"GET\",

\"headers\": { \"Authorization\": \"Bearer {{TOKEN_F1}}\" },

\"pollingIntervalSec\": 30,

\"eventIntervalSec\": 5,

\"webSocketUrl\": \"wss://api.example.com/f1/ws\"

},

\"fields\": \[

{ \"id\": \"status\", \"jsonPath\": \"\$.session.status\",

\"label\": \"État\", \"style\": { \"fontSize\": 18, \"color\":
\"#FFFFFF\", \"bold\": true } },

{ \"id\": \"lap\", \"jsonPath\": \"\$.session.currentLap\", \"label\":
\"Tour\" }

\],

\"screenStateTrigger\": {

\"stateId\": \"ss_f1_race\",

\"condition\": { \"field\": \"status\", \"operator\": \"eq\", \"value\":
\"active\" }

},

\"layouts\": { \"compact\": \[\"status\"\], \"full\": \[\"status\",
\"lap\"\] }

}

**Règles du schéma :**

-   Les tokens sont référencés par nom ({{TOKEN_F1}}) --- jamais stockés
    dans le JSON

-   Opérateurs de condition supportés : eq, gt, lt, contains

-   Un widget peut déclencher au maximum un Screen State

-   Layout compact = affiché sur la page gauche synthétique d\'un état
    suspendu

-   Layout full = affiché sur les pages internes du Screen State actif

**5.3 Stockage sécurisé des tokens**

Les Bearer tokens référencés dans les fichiers JSON ({{NOM_TOKEN}}) sont
stockés dans EncryptedSharedPreferences (Android Keystore-backed). Ils
ne sont jamais écrits dans les fichiers JSON ni dans la base Room.

// Injection via SecurityModule (Hilt)

\@Singleton

class TokenRepository \@Inject constructor(

private val encryptedPrefs: SharedPreferences

) {

fun getToken(key: String): String? = encryptedPrefs.getString(key, null)

fun setToken(key: String, value: String) =
encryptedPrefs.edit().putString(key, value).apply()

}

**5.4 ApiPollingManager --- Arbre de décision**

Est-on dans une fenêtre d\'événement définie ?

-   OUI → L\'API supporte WebSocket ? → OUI : WebSocket (push) / NON :
    Coroutine loop (eventIntervalSec)

-   NON → WorkManager (normalIntervalMin, min 15min)

*\> Android impose 15 minutes minimum pour les PeriodicWorkRequest.
Impossible de poller plus fréquemment sans foreground service.*

**5.5 Z-order widgets × couches depth**

Chaque widget possède un depthLayerIndex qui détermine entre quelles
couches du fond d\'écran il s\'insère. Index 0 = premier plan (devant
toutes les couches), index N = derrière la couche N.

data class WidgetPlacement(

val widgetId: String,

val depthLayerIndex: Int, // 0 = premier plan, N = derrière couche N

val x: Float,

val y: Float,

val width: Int,

val height: Int,

)

**6. Screen States & Navigation --- Moteur d\'états**

**6.1 Architecture du moteur**

  ----------------------------- ------------------------------------------
  **Composant**                 **Rôle**

  ScreenStateManager            Singleton --- état actif courant,
                                activation/désactivation, Flow public

  DefaultStateManager           Singleton --- Default State actif, liste
                                des configurations, changement de Default
                                State

  NavigationEngine              Gestion de la pile de pages : pages
                                Default State (droite) + pages Screen
                                States suspendus (gauche)

  ScreenStateTriggerEvaluator   Boucle d\'évaluation : conditions API,
                                planning, combiné. Gère aussi les états
                                suspendus.

  StateTransitionEngine         Anime la transition entre états, notifie
                                les surfaces (home, lock, AOD)

  ScreenStateRepository         Room : persistance des définitions
                                d\'états et déclencheurs

  DefaultStateRepository        Room : persistance des Default States et
                                de l\'état actif

  GlobalPageRegistry            Pages déclarées globales dans le Default
                                State actif
  ----------------------------- ------------------------------------------

**6.2 Système de gestes --- Zones et actions**

  -------------------- ---------------------- ----------------------------
  **Zone**             **Geste**              **Action**

  Toute la largeur     Swipe gauche / droite  Navigation entre pages

  80% supérieur de     Swipe vers le haut     Tiroir d\'applications /
  l\'écran                                    pages globales

  20% inférieur de     Swipe vers le haut     Menu Screen State
  l\'écran                                    (Désactiver temporairement /
                                              définitivement)

  Indicateur de pages  Long press             Sélecteur de Default States
  -------------------- ---------------------- ----------------------------

Implémentation : GestureDetector avec zones définies par pourcentage de
la hauteur écran. La zone basse (20%) est active uniquement si un Screen
State est actif.

**6.3 Modèle de navigation --- Pages gauches et droites**

Le NavigationEngine gère un axe de navigation horizontal unifié. Les
pages du Default State sont à droite (index 0, 1, 2\...). Chaque Screen
State suspendu occupe une page à gauche (index -1, -2\...).

data class PageLayout(

val suspendedPages: List\<SuspendedStatePage\>, // index négatif

val defaultPages: List\<DefaultPage\>, // index positif ou zéro

)

data class SuspendedStatePage(

val screenStateId: String,

val suspendedAt: Long,

val eventStillActive: Boolean,

)

**6.4 Badge animé --- Spécification**

Lorsqu\'un Screen State suspendu voit sa condition de déclenchement à
nouveau remplie (eventStillActive repasse à true après une interruption)
:

-   Badge circulaire coloré affiché en haut à droite de la page gauche
    synthétique

-   Animation : pulsation scale 1.0 → 1.2 en 1 seconde, repeat infini

-   Vibration haptique courte (EFFECT_CLICK) unique à l\'apparition du
    badge

-   Le badge disparaît dès que l\'utilisateur consulte la page gauche
    (scroll vers index négatif correspondant)

-   Couleur du badge : couleur accent du Screen State (configurable)

// Détection dans TriggerEvaluator

if (wasInactive && nowActive && page.eventStillActive == false) {

// Mettre à jour eventStillActive = true

// Déclencher badge + haptic

}

**6.5 Logique de suspension**

suspend fun suspendScreenState(stateId: String) {

val suspended = SuspendedStatePage(stateId, now(), eventActive = true)

\_pageLayout.update { layout -\>

layout.copy(suspendedPages = layout.suspendedPages + suspended)

}

navigationEngine.scrollTo(pageIndex = 0, animate = true)

// polling widget maintenu, TriggerEvaluator continue

}

**6.6 Changement de Default State**

suspend fun switchDefaultState(newStateId: String) {

defaultStateRepository.setActive(newStateId)

// Screen States actifs : non affectés

// Pile gauche (suspendus) : préservée

globalPageRegistry.update(newStateId)

\_pageLayout.update { it.copy(defaultPages =
loadDefaultPages(newStateId)) }

}

**6.7 Interface publique --- NavigationEngine**

  ---------------------------------- ---------------------------------------
  **Propriété / Méthode**            **Description**

  pageLayout:                        Layout complet : pages gauches
  StateFlow\<PageLayout\>            (suspendus) + pages Default State
                                     (droite)

  currentPageIndex: StateFlow\<Int\> Index courant (négatif = page gauche, 0
                                     = home, positif = pages droites)

  suspend                            Crée la page synthétique à gauche
  suspendScreenState(stateId)        (index -1), scroll vers index 0

  suspend                            Retire la page gauche, transition vers
  reactivateFromSuspended(stateId)   le Screen State complet

  suspend                            Retrait silencieux d\'un état suspendu
  autoDeactivateSuspended(stateId)   dont l\'événement est terminé

  suspend scrollTo(pageIndex,        Navigation programmatique vers un index
  animate)                           de page

  suspend applyDefaultState(stateId) Remplace les pages droites par celles
                                     du nouveau Default State
  ---------------------------------- ---------------------------------------

**7. Always On Display --- DreamService**

**7.1 Protection burn-in (OLED) --- pixel-shift**

val burnInOffset = remember { Animatable(Offset.Zero,
Offset.VectorConverter) }

LaunchedEffect(Unit) {

while (true) {

delay(60_000)

burnInOffset.animateTo(

Offset(Random.nextFloat() \* 16f - 8f, Random.nextFloat() \* 16f - 8f),

animationSpec = tween(5000, easing = LinearEasing)

)

}

}

**8. Stratégie Room --- Migrations**

Les migrations de schéma Room sont gérées manuellement avec fichiers
JSON de schéma versionnés. fallbackToDestructiveMigration() est
désactivé en production.

-   Activation du schéma export dès la Phase 4 : exportSchema = true
    dans \@Database

-   Chaque modification de schéma (ajout de colonne, nouvelle table) →
    migration numérotée

-   Fichiers de migration stockés dans assets/databases/

-   Tests de migration Room (MigrationTestHelper) intégrés aux tests
    instrumentés

\@Database(

entities = \[\...\],

version = 1,

exportSchema = true

)

abstract class AppDatabase : RoomDatabase()

**9. Points critiques et pièges connus**

**9.1 Compatibilité OEM**

  ----------------- -------------------------- --------------------------
  **OEM / ROM**     **Problème connu**         **Solution**

  Samsung (One UI)  Battery optimization tue   Guide : désactiver
                    les services foreground    l\'optimisation batterie
                                               pour l\'app

  Xiaomi / MIUI     Bloque                     Intent spécifique MIUI
                    TYPE_APPLICATION_OVERLAY   pour la permission overlay
                    par défaut                 

  Huawei (EMUI)     Tue les services           Démarrage automatique à
                    background rapidement      re-autoriser dans EMUI

  Android 14+       FLAG_DISMISS_KEYGUARD peut Fallback automatique vers
                    être refusé                mode overlay
  ----------------- -------------------------- --------------------------

**9.2 Navigation --- Limites de la pile gauche**

-   Limite recommandée : 3 Screen States suspendus simultanément
    maximum. Au-delà, alerte utilisateur.

-   La PageLayout est persistée dans Room --- la pile gauche survit aux
    reboots.

-   La page synthétique d\'un Screen State suspendu n\'affiche pas ses
    pages internes complètes.

**9.3 Performance Compose**

-   Offsets parallax : Modifier.graphicsLayer{} plutôt que
    Modifier.offset{} pour rester sur le thread de rendu

-   Widgets avec StateFlow : collectAsStateWithLifecycle() pour éviter
    les fuites mémoire

-   Navigation pages (gauche + droite) : LazyRow avec snapFlingBehavior
    pour une pagination fluide

-   Zones de geste swipe haut : PointerInputScope avec awaitEachGesture,
    calcul de zone par pourcentage de height
