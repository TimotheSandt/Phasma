**CustomLauncher**

*Roadmap de développement & Kanban par version*

Version 1.0 · Mars 2025

**Vue d\'ensemble des versions**

  ------------- ------------------------------- ----------- ------------------
  **Version**   **Titre**                       **Sprint    **Livrable clé**
                                                estimé**    

  **v0.1**      Squelette & Launcher de base    \~2         *APK installable,
                                                semaines    launcher par
                                                            défaut, grille
                                                            d\'apps, dock,
                                                            lock screen
                                                            overlay avec
                                                            horloge.*

  **v0.2**      Visuel & Navigation multi-pages \~2         *Navigation fluide
                                                semaines    entre pages,
                                                            tiroir d\'apps,
                                                            fond d\'écran
                                                            statique, base
                                                            Room & DataStore
                                                            en place.*

  **v0.3**      Profondeur IA & Parallax        \~3         *Fond d\'écran
                                                semaines    avec parallax 3D,
                                                            modèle MiDaS
                                                            téléchargé,
                                                            inpainting
                                                            adaptatif au GPU.*

  **v0.4**      Widgets --- Système complet     \~3         *Widgets Android
                                                semaines    standards, import
                                                            JSON fonctionnel,
                                                            tokens chiffrés,
                                                            polling
                                                            WorkManager.*

  **v0.5**      Screen States & Navigation      \~4         *Screen States
                avancée                         semaines    fonctionnels,
                                                            navigation
                                                            gauche/droite
                                                            complète, Default
                                                            States multiples,
                                                            badge animé.*

  **v0.6**      Énergie & Polling temps réel    \~2         *Polling adaptatif
                                                semaines    fonctionnel,
                                                            WebSocket
                                                            opérationnel,
                                                            consommation
                                                            batterie
                                                            optimisée.*

  **v0.7**      AOD, Settings & Finitions       \~3         *Application
                                                semaines    complète, AOD
                                                            fonctionnel,
                                                            onboarding poli,
                                                            Device Admin,
                                                            tests
                                                            instrumentés,
                                                            prête pour
                                                            sideload.*
  ------------- ------------------------------- ----------- ------------------

+---------+------------------------------------------------------------+
| *       | **Squelette & Launcher de base**                           |
| *v0.1** |                                                            |
|         | *L\'application se lance et se pose comme launcher par     |
|         | défaut*                                                    |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   Obtenir une app qui se déclare comme HOME, s\'ouvre au démarrage, |
|     affiche une grille d\'icônes et un dock. Lock screen en mode      |
|     overlay fonctionnel.                                              |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-01 --- Choisir CustomLauncher comme launcher par défaut        |
|                                                                       |
| -   US-02 --- Activer le lock screen mode overlay                     |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-01**                         |   | **T-06**                         |
|                                  |   |                                  |
| Créer le projet Android (Kotlin  |   | AppRepository --- liste des apps |
| 2.x, Compose BOM)                |   | via PackageManager               |
+----------------------------------+---+----------------------------------+
| **T-02**                         |   | **T-07**                         |
|                                  |   |                                  |
| Configurer Hilt (App.kt,         |   | ScreenEventReceiver              |
| CoreModule)                      |   | (SCREEN_ON/OFF dynamique)        |
+----------------------------------+---+----------------------------------+
| **T-03**                         |   | **T-08**                         |
|                                  |   |                                  |
| Déclarer LauncherActivity avec   |   | LockScreenOverlayService         |
| intent-filter HOME               |   | (ComposeView + WindowManager)    |
+----------------------------------+---+----------------------------------+
| **T-04**                         |   | **T-09**                         |
|                                  |   |                                  |
| Implémenter HomeScreen basique   |   | LockScreenUI : horloge, date,    |
| (grille 4×5, icônes)             |   | swipe unlock + haptic            |
+----------------------------------+---+----------------------------------+
| **T-05**                         |   | **T-10**                         |
|                                  |   |                                  |
| Implémenter le Dock fixe (4--6   |   | BootReceiver --- relancer le     |
| apps)                            |   | service lock screen              |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   APK installable, launcher par défaut, grille d\'apps, dock, lock  |
|     screen overlay avec horloge.                                      |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **Visuel & Navigation multi-pages**                        |
| *v0.2** |                                                            |
|         | *Fond d\'écran, navigation par swipe et AppDrawer*         |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   L\'utilisateur peut naviguer entre plusieurs pages par swipe,     |
|     ouvrir le tiroir d\'apps, et définir un fond d\'écran (sans IA    |
|     pour l\'instant).                                                 |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-04 --- Sélectionner un fond d\'écran depuis la galerie         |
|                                                                       |
| -   US-13 --- Accéder aux pages globales par swipe haut zone haute    |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-11**                         |   | **T-16**                         |
|                                  |   |                                  |
| WallpaperRenderer basique (image |   | Transitions entre pages (fondu / |
| sans depth, Coil 3)              |   | slide configurable)              |
+----------------------------------+---+----------------------------------+
| **T-12**                         |   | **T-17**                         |
|                                  |   |                                  |
| Navigation multi-pages           |   | DatabaseModule --- Room          |
| (LazyRow + snapFlingBehavior)    |   | AppDatabase v1 + exportSchema    |
+----------------------------------+---+----------------------------------+
| **T-13**                         |   | **T-18**                         |
|                                  |   |                                  |
| Indicateur de pages animé (barre |   | DataStore Preferences (thème,    |
| de points)                       |   | config de base)                  |
+----------------------------------+---+----------------------------------+
| **T-14**                         |   | **T-19**                         |
|                                  |   |                                  |
| AppDrawer --- tri alpha +        |   | WallpaperRepository (CRUD Room + |
| recherche                        |   | fichiers locaux)                 |
+----------------------------------+---+----------------------------------+
| **T-15**                         |   | **T-20**                         |
|                                  |   |                                  |
| GestureZoneHandler --- zones 80% |   | Lock screen : fond d\'écran      |
| / 20%                            |   | partagé ou distinct              |
|                                  |   |                                  |
| *swipe haut zone haute →         |   |                                  |
| AppDrawer*                       |   |                                  |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Navigation fluide entre pages, tiroir d\'apps, fond d\'écran      |
|     statique, base Room & DataStore en place.                         |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **Profondeur IA & Parallax**                               |
| *v0.3** |                                                            |
|         | *Effet de profondeur 3D animé par l\'accéléromètre*        |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   Une photo est analysée par MiDaS pour générer des couches de      |
|     profondeur animées par l\'accéléromètre. Inpainting adaptatif     |
|     selon le GPU.                                                     |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-04 --- Sélectionner photo galerie                              |
|                                                                       |
| -   US-05 --- IA génère les couches de profondeur                     |
|                                                                       |
| -   US-06 --- depthLayerIndex pour les widgets                        |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-21**                         |   | **T-26**                         |
|                                  |   |                                  |
| ModelDownloadManager ---         |   | InpaintingEngine --- sélection   |
| téléchargement MiDaS \~30MB      |   | adaptative (LaMa                 |
|                                  |   | full/low/edge-blur)              |
+----------------------------------+---+----------------------------------+
| **T-22**                         |   | **T-27**                         |
|                                  |   |                                  |
| Onboarding : barre de            |   | ParallaxController ---           |
| progression + gestion offline    |   | SensorManager TYPE_ACCELEROMETER |
+----------------------------------+---+----------------------------------+
| **T-23**                         |   | **T-28**                         |
|                                  |   |                                  |
| GpuBenchmark --- score persisté  |   | WallpaperRenderer ---            |
| dans DataStore                   |   | superposition couches + parallax |
|                                  |   |                                  |
|                                  |   | *Modifier.graphicsLayer{} pour   |
|                                  |   | perf Compose*                    |
+----------------------------------+---+----------------------------------+
| **T-24**                         |   | **T-29**                         |
|                                  |   |                                  |
| DepthEstimator --- wrapper       |   | Mise en cache du résultat        |
| TFLite GPU Delegate              |   | (traitement une seule fois)      |
+----------------------------------+---+----------------------------------+
| **T-25**                         |   | **T-30**                         |
|                                  |   |                                  |
| LayerSplitter --- depth map → N  |   | Z-order widgets × couches depth  |
| Bitmaps avec masques alpha       |   | (depthLayerIndex)                |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Fond d\'écran avec parallax 3D, modèle MiDaS téléchargé,          |
|     inpainting adaptatif au GPU.                                      |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **Widgets --- Système complet**                            |
| *v0.4** |                                                            |
|         | *Widgets système, import JSON et SDK maison*               |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   L\'utilisateur peut placer des widgets Android standard, importer |
|     un widget JSON (avec token sécurisé) et utiliser un widget SDK    |
|     dédié.                                                            |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-06 --- depthLayerIndex widget                                  |
|                                                                       |
| -   Widgets JSON importables                                          |
|                                                                       |
| -   Stockage sécurisé des tokens                                      |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-31**                         |   | **T-36**                         |
|                                  |   |                                  |
| WidgetHostManager ---            |   | JsonWidgetParser --- parser +    |
| AppWidgetHost lifecycle          |   | validateur schéma v1             |
+----------------------------------+---+----------------------------------+
| **T-32**                         |   | **T-37**                         |
|                                  |   |                                  |
| AndroidView wrapper Compose pour |   | Import de fichier .json depuis   |
| AppWidgetHostView                |   | l\'interface                     |
+----------------------------------+---+----------------------------------+
| **T-33**                         |   | **T-38**                         |
|                                  |   |                                  |
| WidgetCanvas --- drag & drop +   |   | ApiPollingManager ---            |
| grille magnétique                |   | WorkManager mode veille (15min)  |
+----------------------------------+---+----------------------------------+
| **T-34**                         |   | **T-39**                         |
|                                  |   |                                  |
| SecurityModule ---               |   | WidgetSdkBridge --- bindService  |
| EncryptedSharedPreferences       |   | APK externe + vérif. signature   |
| (Keystore)                       |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-35**                         |   | **T-40**                         |
|                                  |   |                                  |
| TokenRepository --- get/set      |   | Migrations Room manuelles        |
| tokens Bearer                    |   | versionnées                      |
|                                  |   | (MigrationTestHelper)            |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Widgets Android standards, import JSON fonctionnel, tokens        |
|     chiffrés, polling WorkManager.                                    |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **Screen States & Navigation avancée**                     |
| *v0.5** |                                                            |
|         | *États contextuels, pages gauches/droites, Default States  |
|         | multiples*                                                 |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   Le moteur d\'états complet : activation manuelle/auto de Screen   |
|     States, suspension avec pages gauches synthétiques, Default       |
|     States multiples, badge animé.                                    |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-07 à US-17 --- Screen States, navigation, Default States       |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-41**                         |   | **T-47**                         |
|                                  |   |                                  |
| ScreenStateManager ---           |   | Swipe haut zone basse → menu     |
| singleton, activeState:          |   | Screen State actif               |
| StateFlow                        |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-42**                         |   | **T-48**                         |
|                                  |   |                                  |
| DefaultStateManager ---          |   | Badge animé pulsant (scale       |
| switchTo(), préservation pile    |   | 1.0→1.2, vibration EFFECT_CLICK) |
| gauche                           |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-43**                         |   | **T-49**                         |
|                                  |   |                                  |
| NavigationEngine --- axe unifié  |   | Lock screen × Screen States      |
| (index négatif/0/positif)        |   | (lockScreenOnSuspend)            |
+----------------------------------+---+----------------------------------+
| **T-44**                         |   | **T-50**                         |
|                                  |   |                                  |
| Pages gauches synthétiques       |   | Sélecteur Default States         |
| (SuspendedStatePage)             |   | (long-press indicateur pages)    |
+----------------------------------+---+----------------------------------+
| **T-45**                         |   | **T-51**                         |
|                                  |   |                                  |
| TriggerEvaluator --- conditions  |   | ScreenStateRepository +          |
| API (eq/gt/lt/contains) +        |   | DefaultStateRepository (Room)    |
| planning                         |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-46**                         |   | **T-52**                         |
|                                  |   |                                  |
| StateTransitionEngine ---        |   | Persistance pile gauche (survie  |
| transitions animées, notif.      |   | aux reboots)                     |
| home/lock/AOD                    |   |                                  |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Screen States fonctionnels, navigation gauche/droite complète,    |
|     Default States multiples, badge animé.                            |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **Énergie & Polling temps réel**                           |
| *v0.6** |                                                            |
|         | *Mode événement, WebSocket et gestion intelligente des     |
|         | ressources*                                                |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   Basculement automatique WorkManager (veille) ↔                    |
|     coroutines+WakeLock (événement). WebSocket pour les sources push. |
|     Arrêt propre à la sortie du Screen State.                         |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   Widgets JSON avec eventIntervalSec                                |
|                                                                       |
| -   WebSocket push serveur                                            |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-53**                         |   | **T-56**                         |
|                                  |   |                                  |
| ApiPollingManager --- mode       |   | Arrêt automatique polling à la   |
| événement (coroutines + WakeLock |   | sortie du Screen State           |
| partiel)                         |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-54**                         |   | **T-57**                         |
|                                  |   |                                  |
| Arbre de décision polling :      |   | Compatibilité Doze Mode ---      |
| WorkManager ↔ coroutine ↔        |   | fenêtres de maintenance          |
| WebSocket                        |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-55**                         |   | **T-58**                         |
|                                  |   |                                  |
| OkHttp WebSocket --- intégration |   | Tests : polling veille 15min,    |
| NetworkModule                    |   | événement 1--60s                 |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Polling adaptatif fonctionnel, WebSocket opérationnel,            |
|     consommation batterie optimisée.                                  |
+-----------------------------------------------------------------------+

+---------+------------------------------------------------------------+
| *       | **AOD, Settings & Finitions**                              |
| *v0.7** |                                                            |
|         | *Always On Display, onboarding complet et polish final*    |
+---------+------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **🎯 Objectif**                                                       |
|                                                                       |
| -   Application complète et publiable : AOD DreamService, settings    |
|     complets, onboarding des permissions dans l\'ordre défini, Device |
|     Admin, mode Device Admin lock screen.                             |
+-----------------------------------------------------------------------+

+-----------------------------------------------------------------------+
| **📋 User Stories couvertes**                                         |
|                                                                       |
| -   US-03 --- Mode Device Admin                                       |
|                                                                       |
| -   US-01 --- Onboarding complet                                      |
+-----------------------------------------------------------------------+

**Kanban --- Tâches à planifier**

+----------------------------------+---+----------------------------------+
| **T-59**                         |   | **T-64**                         |
|                                  |   |                                  |
| CustomDreamService ---           |   | SettingsActivity --- toutes les  |
| DreamService + LifecycleOwner +  |   | sections configurables           |
| ComposeView                      |   |                                  |
+----------------------------------+---+----------------------------------+
| **T-60**                         |   | **T-65**                         |
|                                  |   |                                  |
| AodMinimalScreen --- heure       |   | Compatibilité OEM : Samsung,     |
| large, date, 2 widgets, fond     |   | Xiaomi, Huawei (guides +         |
| noir OLED                        |   | fallbacks)                       |
+----------------------------------+---+----------------------------------+
| **T-61**                         |   | **T-66**                         |
|                                  |   |                                  |
| BurnInProtection --- pixel-shift |   | Tests instrumentés complets      |
| ±8dp toutes les 60s              |   | (migration Room, navigation,     |
|                                  |   | Screen States)                   |
+----------------------------------+---+----------------------------------+
| **T-62**                         |   | **T-67**                         |
|                                  |   |                                  |
| LockScreenActivity --- mode      |   | Optimisations Compose :          |
| Device Admin                     |   | collectAsStateWithLifecycle,     |
| (FLAG_SHOW_WHEN_LOCKED)          |   | graphicsLayer                    |
+----------------------------------+---+----------------------------------+
| **T-63**                         |   | **T-68**                         |
|                                  |   |                                  |
| Onboarding : ordre permissions   |   | Indicateur visuel zone basse     |
| (SYSTEM_ALERT_WINDOW →           |   | (configurable :                  |
| BIND_APPWIDGET → Device Admin →  |   | visible/minimal/masqué)          |
| MiDaS)                           |   |                                  |
+----------------------------------+---+----------------------------------+

+-----------------------------------------------------------------------+
| **✅ Livrable de fin de version**                                     |
|                                                                       |
| -   Application complète, AOD fonctionnel, onboarding poli, Device    |
|     Admin, tests instrumentés, prête pour sideload.                   |
+-----------------------------------------------------------------------+

**Notes d\'organisation**

**Conventions Kanban**

Chaque tâche T-xx est une carte indépendante dans le board. Colonnes
suggérées :

-   📋 Backlog --- tâches non planifiées de la version courante

-   🔜 À faire (sprint) --- tâches de la semaine

-   ⚙️ En cours --- limité à 2 tâches par développeur (WIP limit)

-   🔍 Review / Test --- implémenté, en attente de validation

-   ✅ Terminé --- validé, mergé, documenté

**Règles de transition de version**

-   Toutes les tâches de la version courante sont en colonne Terminé
    avant de passer à la suivante

-   Chaque version se termine par un APK de recette fonctionnel

-   Les migrations Room (v0.4+) doivent être testées avec
    MigrationTestHelper avant merge

-   La version v0.5 est la plus risquée : prévoir une semaine de marge

**Dépendances critiques entre versions**

  --------------- ---------------------- ---------------------------------
  **Version**     **Dépend de**          **Raison**

  **v0.2**        v0.1 complète          *Navigation s\'appuie sur
                                         LauncherActivity*

  **v0.3**        v0.2                   *Profondeur étend le renderer
                  (WallpaperRenderer)    existant*

  **v0.4**        v0.2 + Room v1 (T-17)  *AppWidgetHost nécessite la base
                                         de données*

  **v0.5**        v0.4 (Widgets +        *TriggerEvaluator utilise
                  Polling)               ApiPollingManager*

  **v0.6**        v0.5                   *Mode événement lié aux Screen
                  (TriggerEvaluator)     States actifs*

  **v0.7**        v0.1 à v0.6 complètes  *Finitions et tests de bout en
                                         bout*
  --------------- ---------------------- ---------------------------------
