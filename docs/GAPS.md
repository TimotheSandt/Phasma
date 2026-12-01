# Manques, TODO et points non vérifiés

Tout stub ou TODO du code doit figurer ici. Une ligne disparaît quand le manque est comblé et prouvé (`STATUS.md`).

## Outillage et qualité
- Peu de tests JVM (évaluateur de triggers, seuils GPU) et aucun test instrumenté.
- **Tests instrumentés non exécutables en CI** pour l'instant (émulateur non configuré) ; `connectedAndroidTest` non vérifié.
- `assembleRelease` (R8) compile ; aucun test d'exécution de l'APK release (appareil requis).
- La dépendance `security-crypto` 1.1.0-alpha06 (dépréciée) reste au build, uniquement pour `core/security/LegacyTokenMigration.kt` qui relit l'ancien fichier de tokens (`@Suppress("DEPRECATION")` ciblé, plus d'avertissement Kotlin). Quand la retirer : Q-12.
- 73 avertissements lint, dont 51 dépendances périmées (`GradleDependency`), 3 `LockedOrientationActivity`, 3 `DiscouragedApi`.
- Pas de formateur ni d'analyse statique Kotlin (ktlint / detekt) configurés.
- Pas de contrôle automatique des couches entre paquets (proposé : test Konsist).
- Aucune vérification sur appareil réel : pas d'appareil branché lors de l'inventaire.

## Pipeline de profondeur (v0.3, `feat/v0.3-profondeur`)
- Convention : carte de profondeur normalisée avec 0 = le plus proche (couche 0 = premier plan, dessinée en dernier). `MidasTensors.inverseDepthToNormalizedDepth` inverse la sortie MiDaS (testé).
- Inférence TFLite (T-24) **jamais exécutée** : aucun modèle téléchargé ni appareil. À vérifier sur téléphone : forme du tenseur d'entrée (attendue [1,256,256,3] float32), durée CPU/GPU, repli CPU si le délégué GPU échoue.
- Pas de test du pipeline complet : `LayerSplitter` et l'écriture des PNG dépendent de `android.graphics.Bitmap` (test instrumenté ou Robolectric requis).

- Inpainting (T-26) : seul le remplissage rapide sans modèle existe (`EdgeFill`) ; les niveaux LaMa retombent dessus (Q-05). Le score `GpuBenchmark` est encore une valeur fixe (500 ms) : il n'a donc aucun effet réel aujourd'hui.

## Réseau
- Téléchargement du modèle MiDaS : `ModelDownloader` testé, déclenché seulement depuis le menu de l'appui long (onboarding complet en T-63).

## Widgets Android (T-31 à T-33, `feat/t31-widgets-systeme`)
- Flux d'ajout jamais exécuté sur appareil (recette R-14). Il dépend du sélecteur système `ACTION_APPWIDGET_PICK` : s'il manque sur un appareil, un message s'affiche et rien n'est ajouté. Pas encore de sélecteur de widgets propre à PHASMA.
- Activité de configuration non exportée : lancée par un `Intent` explicite (pas par `AppWidgetHost.startAppWidgetConfigureActivityForResult`, incompatible avec `rememberLauncherForActivityResult`). Si elle ne peut pas démarrer (`SecurityException`, `ActivityNotFoundException`), le widget n'est gardé que si son fournisseur déclare `WIDGET_FEATURE_CONFIGURATION_OPTIONAL` (Android 12+) ; sinon l'ajout est annulé avec un message. Ces widgets restent donc inutilisables tant que le lancement par `IntentSender` n'est pas fait. Remarque CodeRabbit #36 (`AddSystemWidgetLauncher.kt`) reportée : passer par `AppWidgetHost.startAppWidgetConfigureActivityForResult` exige de recevoir le résultat dans `LauncherActivity.onActivityResult` plutôt que par `rememberLauncherForActivityResult`.
- T-33 (grille magnétique, `HomeWidgetLayer` dans la grille commune `HomeAppsGrid`) jamais exécutée sur appareil (recettes R-16, R-27) : glisser par-dessus un `AppWidgetHostView`, rendu de la vue hébergée déplacée par `graphicsLayer`, et coexistence avec le pager et le geste du tiroir ne sont vérifiés que par la compilation. Pas d'animation pendant l'aimantation (le widget saute à sa cellule) ; seul le retour d'une position invalide est animé.
- T-33 : le nombre de lignes vient de la hauteur de l'écran (`homeGridSize`), pas de la page mesurée : sur un écran qui tourne ou change de taille, des widgets ou des apps peuvent se retrouver relogés (affichage seulement, `WidgetGrid.resolveHome`) ou « hors de la grille » (liste avec « Retirer », et « Déplacer vers la page N » pour une app). On ne peut pas déplacer un widget vers une autre page. Le redimensionnement par le coin garde le coin haut gauche (une seule poignée, en bas à droite, Q-22).
- T-33 : un widget Android dont la taille minimale dépasse la grille de la page (règle Android 70 × n − 30 dp) est refusé avec « Plus de place sur cette page pour ce widget », au lieu d'être réduit ; la largeur réelle d'une colonne n'est pas mesurée (la règle suppose des colonnes d'au moins 70 dp, soit un écran d'au moins 280 dp de large).
- T-33 : la hauteur par défaut d'un widget JSON est estimée depuis son nombre de champs (`WidgetGrid.jsonWidgetHeight`) ; un contenu plus haut est coupé (pas de défilement dans la carte).
- T-30 (`Modifier.wallpaperDepth`) jamais exécuté sur appareil (recette R-22) : superposition exacte des couches redessinées sur celles du fond (arrondis au pixel près), dessin par-dessus un `AppWidgetHostView`, suivi pendant le glisser entre pages (`onGloballyPositioned`) et fluidité ne sont vérifiés que par la compilation et `WidgetDepthTest`. La zone tactile d'un widget derrière une couche ne suit pas la parallax (au plus 20 dp d'écart avec l'image, comme pendant un glisser) ; les couches redessinées sont coupées au rectangle du widget, pas à ses coins arrondis (sans effet visible : ce sont les mêmes pixels que le fond). Le réglage n'existe pas pour les widgets SDK (non dessinés sur la grille). Depuis la fusion de `dev` (grille commune), le widget est dessiné par `HomeWidgetLayer` dans la grille de la page : même modificateur, non revérifié sur appareil.
- Grille commune et redimensionnement (Q-10, Q-22, `fix/v04-grille-unifiee`) jamais exécutés sur appareil (recette R-27) ; `MigrationInstrumentedTest.migrate3To4` écrit et compilé mais jamais lancé (migration validée sur JVM par `MigrationsTest`, R-27 étape 10) : poignée de coin (`ResizeHandle`, frère de l'élément pour que ses gestes ne la voient pas), mise à l'échelle d'un `AppWidgetHostView` par `ScaledContent` (`placeWithLayer`) et transmission des touchers à la vue agrandie, `updateAppWidgetSize` (`WidgetHostManager.reportSize`, taille de mise en page en dp, pas la taille agrandie), sens de la poignée et des dépôts en RTL (`GridResize.alongLayout`), barre d'icônes des apps dans une `Popup` non focalisable (accessible à TalkBack ? à vérifier), mode « Déplacer » (l'app suit le doigt sans appui long). Pas d'animation pendant le redimensionnement : un contour montre la taille visée, l'élément change de taille au relâcher.
- Grille commune et mode édition (#45) : le bouton « Supprimer la page » est posé par-dessus la grille, en haut de la page, car les lignes de la grille viennent de la hauteur de l'écran ; il couvre le milieu de la première ligne en mode édition (les éléments de cette ligne restent atteignables sur les côtés et par TalkBack). Non vérifié sur appareil (R-26, R-27).
- Grille commune : une app enregistrée par-dessus un autre élément (cas d'une ancienne mise en page) est affichée ailleurs, mais sa cellule enregistrée reste réservée aux nouvelles apps (index unique de `home_apps`) : elle peut paraître vide. Le déplacer ou le redimensionner l'enregistre à sa nouvelle place. Les widgets restent prioritaires : un widget enregistré sur une app valide la déplace à l'affichage.
- Migration 3 → 4 : sur un écran court, une page pleine avant la v0.4 (zone de widgets haute + 20 apps) ne tient plus dans la grille commune ; les apps en trop sont « hors de la grille » (listées, à déplacer ou retirer), rien n'est supprimé. Le décalage suppose que la zone des widgets était aussi haute que le widget le plus bas enregistré (un widget alors hors de la grille compte aussi).
- Carte JSON : le facteur d'échelle (`WidgetSizing.jsonCardScale`) suppose une taille d'import de 2 colonnes au moins et `jsonWidgetHeight` lignes ; une carte importée sur une grille plus petite (moins de lignes) peut apparaître un peu réduite.
- Ids orphelins : un appWidgetId alloué puis perdu (processus tué pendant le flux) n'est pas nettoyé au démarrage.
- Faire glisser une page ou ouvrir le tiroir en partant d'un widget dépend de la gestion du toucher du widget lui-même (non vérifié).

## Polling des widgets JSON (v0.4, `feat/t38-polling-widgets`)
- ~~Mode événement et WebSocket absents~~ Mode événement fait en v0.6 (T-53, voir « Polling temps réel » plus bas) ; WebSocket (T-55) pas encore branché. `ApiPollingManager` ne fait que le mode veille.
- WebSocket (T-55, v0.6) : `WidgetWebSocketClient` existe et est testé sur JVM (MockWebServer, en `ws://` autorisé pour le test seulement), mais **rien ne l'appelle** : le branchement à `ApiPollingManager` (ouvrir pendant un Screen State actif, écrire `WebSocketMessageValues.of` dans `widget_data`) attend le lot d'intégration. Non vérifié en `wss://` réel ni sur appareil. Backoff 1 s doublé, plafond 60 s, avec jitter (entre la moitié et la totalité du délai) ; ping toutes les 30 s (un pong manquant ferme et rouvre la connexion), valeur non mesurée sur appareil. Un message de plus de 1 Mio est d'abord reçu en entier par OkHttp (pas de limite à la lecture) puis rejeté, connexion fermée (1009). Messages binaires ignorés. Si le collecteur est lent, seuls les 64 derniers messages sont gardés.
- Le travail périodique est planifié à chaque démarrage de l'app (`AppStartupTask` fourni par `widgets/di/WidgetsModule.kt`, exécuté dans `PhasmaApp.onCreate`, politique UPDATE depuis v0.6 : la période n'est pas remise à zéro), même sans aucun widget JSON : il se termine alors immédiatement. ~~`ApiConfig.pollingIntervalSec` est ignoré~~ Depuis v0.6, il reste commun (toutes les 15 min) mais saute les widgets dont `pollingIntervalSec` (15 min au moins) n'est pas écoulé depuis la dernière tentative, à 5 min près (`PollingDecision.isStandbyDue`) : un widget à 1 h est rafraîchi toutes les 60 min environ (une exécution sur quatre), un widget à 1 ou 5 min toutes les 15 min.
- Seule la méthode `GET` est prise en charge ; réponse limitée à 1 Mio. Erreurs (réseau, HTTP, JSON, token manquant, fichier absent) stockées dans `widget_data.lastError`, en anglais, sans valeur de token.
- Les données sont affichées sur l'accueil (T-37) mais pas encore sur les pages suspendues, le lock screen ni l'AOD ; `layouts.compact` n'est utilisé nulle part.
- Pas de clé étrangère entre `widget_data` et `widgets` : le retrait (T-37) supprime la ligne lui-même, et un rafraîchissement n'écrit que si le widget existe encore, dans la même transaction (`WidgetDao.upsertDataIfPresent`). La requête réseau d'un widget retiré pendant son rafraîchissement part quand même (réponse ignorée).
- `HiltWorkerFactory` et le retrait de l'initialiseur WorkManager du manifeste ne sont vérifiés que par la compilation : exécution du worker jamais observée sur appareil.
- **Démo manuelle à faire sur téléphone** : R-12a (le job est planifié, `dumpsys jobscheduler`) puis R-12b (le worker a tourné : log `WidgetPolling`, ou ligne dans `widget_data` une fois T-37 fait). L'exécution n'a pas d'heure garantie : WorkManager et Doze peuvent la repousser bien au-delà de 15 min.
- Migrations Room : vérifiées sur la JVM (`MigrationsTest`, SQLite JDBC) ; la validation de Room à l'ouverture (`MigrationInstrumentedTest`, `MigrationTestHelper`) n'a jamais été exécutée (appareil ou émulateur requis, voir « Outillage »).

## Widgets JSON (v0.4, T-35 à T-37)
- Affichage (`HomeWidgetGrid`, `JsonWidgetDisplay`) jamais vérifié sur appareil (recette R-15). Rendu fixe : titre, champs de `layouts.full` (ou tous), heure de mise à jour ; pas de mise en page propre au widget (taille et position réglables depuis T-33). Les erreurs de polling sont affichées telles qu'enregistrées, en anglais.
- La config est relue chaque fois que la carte est composée (page du pager recréée) ou que le launcher revient au premier plan : fichier de quelques Ko, lu sur IO, pas de cache.
- Rafraîchissement immédiat après import (`ApiPollingManager.refreshNow`, travail unique, réseau requis) : délai réel non mesuré ; sans réseau, il attend le retour du réseau. Il rafraîchit tous les widgets JSON, pas seulement le nouveau.
- Import interrompu (erreur ou annulation) quand la base ne peut même pas être relue : la copie du fichier est gardée par prudence, même si la ligne n'a pas été écrite (fichier orphelin dans `files/widgets`, aucun nettoyage).
- Retrait : les tokens du widget restent dans `TokenRepository` (ils peuvent servir à d'autres widgets). Si le fichier copié ne peut pas être supprimé, le widget disparaît quand même et le fichier reste (log `JsonWidgetsViewModel`).
- Les widgets importés ou ajoutés avant T-33 (empilés, parfois `y = 0` et `width = 2`) gardent leur position si elle est valide dans la grille, sinon sont affichés dans la première zone libre (`WidgetGrid.resolve`) ; la base n'enregistre ces positions qu'au premier déplacement ou redimensionnement sur la page (`SystemWidgetRepository.updatePlacement`) ; ceux qui ne tiennent plus sont listés « hors de la grille ». Tant qu'un widget hors de la grille reste sur la page, un déplacement qui le laisserait reprendre sa zone stockée est refusé (Toast « Impossible de placer le widget ici ») : le retirer débloque la page.
- `pageId` des widgets importés : `home:<index de page>`, même convention provisoire que les widgets Android (Q-06).
- Pas de modification d'un token déjà enregistré : un token présent et lié à l'origine du widget n'est plus redemandé, même s'il est faux.
- Origines des tokens (Q-15) : pas d'écran pour voir ou retirer les origines liées à un token ; une origine acceptée reste liée après le retrait du widget. Le dialogue de confirmation n'est vérifié que par la compilation (recette R-13). `webSocketUrl` applique la même règle dans `WidgetWebSocketClient` (T-55, Q-27), pas encore branché.
- Si Android tue le processus pendant que le sélecteur de fichiers est ouvert, la page et la taille de grille notées par `JsonWidgetImportViewModel.prepare` sont perdues (pas de `SavedStateHandle`) : le widget est alors importé sur la page 1 avec une grille d'une ligne (remarque CodeRabbit #36, `JsonWidgetImportUi.kt`, reportée).
- Import non vérifié sur appareil (recette R-13), notamment le sélecteur de fichiers et le chiffrement réel des tokens.
- Stockage chiffré des tokens (T-34) : la clé Android Keystore (`KeystoreKeys`) et la migration depuis l'ancien EncryptedSharedPreferences (`LegacyTokenMigration.EncryptedPrefsSource`) ne sont testées que sur JVM avec une clé logicielle et un faux ancien fichier ; à vérifier sur appareil (recette R-17), y compris après une mise à jour depuis une version qui avait des tokens.
- Migration des anciens tokens : une fois la copie vérifiée, un marqueur durable (`LegacyTokenMigration.COPIED_MARKER`) empêche toute recopie tant que l'ancien fichier n'a pas pu être supprimé ; si l'écriture de ce marqueur elle-même échoue, un token retiré avant le démarrage suivant pourrait encore revenir (double échec disque, non traité).
- Les noms des tokens (ex. `API_KEY`) sont en clair dans `phasma_secrets` (seules les valeurs sont chiffrées) ; l'ancien format chiffrait aussi les noms.
- Si la clé Keystore est perdue (effacement des données de sécurité, restauration sur un autre appareil), les tokens deviennent illisibles : `SecretStore.get` renvoie null et l'import redemande le token ; aucun nettoyage des entrées illisibles.

## Widgets SDK (v0.4, T-39, `feat/t39-widgets-sdk`)
- `WidgetSdkBridge` n'est appelé par aucun écran : rien n'est visible sur téléphone, pas de recette possible pour l'instant.
- **Pas d'APK SDK d'exemple** (hors lot) : bind, `Messenger`, reconnexion et lecture des signatures n'ont jamais tourné. Seules la décision de signature, la machine d'états, la liste d'autorisation et le filtrage des champs sont testés (JVM). À faire : un petit module ou APK de test qui implémente `docs/SDK_WIDGETS.md`, puis une recette.
- Pas d'interface pour autoriser une signature (`SdkAllowlistRepository.allow` existe) ni d'entrée « Ajouter un widget SDK… » : proposé en Q-11 (lister les paquets qui déclarent l'action, afficher l'empreinte, « Faire confiance »).
- Les rendus reçus (`WidgetSdkBridge.renders`) sont vidés à chaque refus (`SdkConnectionState.dropsRenders`, dont la révocation) et gardés pendant une déconnexion ou une reconnexion. Un paquet déconnecté qui garde des rendus est revérifié à chaque changement de la liste d'autorisation (`needsIdleRecheck`) et les perd s'il n'est plus autorisé (`keepsRenders`). Non exécuté (pas d'APK SDK).
- Pas d'affichage : `SdkRenderResult` (`RemoteViews` ou champs) n'est rendu nulle part ; `WidgetEntity` n'a pas de colonne pour le paquet SDK (migration Room à prévoir) ; `requestRender` n'est jamais appelé (ni à la connexion, ni au changement de Screen State ou de thème).
- Le protocole v1 (action, numéros de messages, clés) est un choix de T-39 non validé (Q-11). Pas de négociation de version : le SDK reçoit `protocolVersion` et doit refuser lui-même une version inconnue.
- Pas de permission de signature sur le service SDK ni de vérification de l'appelant côté SDK : c'est au SDK de vérifier que l'appelant est PHASMA (`Binder.getCallingUid` + signature), à documenter avec l'APK d'exemple.
- Une mise à jour de l'APK pendant une connexion ouverte n'est pas surveillée par un récepteur de paquets : la signature est revérifiée quand Android coupe le canal (`onServiceDisconnected` ou `onBindingDied`, ce que la mise à jour provoque normalement), jamais avant. Une réinstallation avec une autre clé passe par une désinstallation, qui coupe le canal.

## Comportements discutables figés par des tests
- ~~`ScreenStateTriggerEvaluator.evaluateCondition` : en `gt` / `lt`, une valeur non numérique vaut 0.0.~~ Tranché en v0.5 (Q-16) : la condition est fausse. Test : `TriggerConditionsTest`.

## TODO présents dans le code (`main`, 2026-11-30)
- `aod/AodMinimalScreen.kt:37` : Apply BurnInProtection offset via graphicsLayer
- `aod/AodMinimalScreen.kt:61` : Up to 2 compact widgets
- `aod/AodViewModel.kt:18` : Read AOD mode from DataStore
- `screenstates/GlobalPageRegistry.kt:20` : Load global page IDs from the Default State configuration
- `lockscreen/LockScreenManager.kt:72` : (v0.5): Update lock screen wallpaper and widgets via overlay service
- `lockscreen/LockScreenManager.kt:79` : (v0.7): DevicePolicyManager.lockNow()
- `wallpaper/GpuBenchmark.kt:47` : Implement actual GPU render benchmark
- `screenstates/StateTransitionEngine.kt:21` : Animate transition (configurable: fade, slide, etc.)
- `screenstates/StateTransitionEngine.kt:22` : Notify home screen (NavigationEngine)
- `screenstates/StateTransitionEngine.kt:24` : Notify AOD
- `screenstates/StateTransitionEngine.kt:31` : Animate reverse transition
- `screenstates/StateTransitionEngine.kt:33` : Notify AOD to revert
- `aod/AodContent.kt:15` : Read mode preference from AodViewModel
- `widgets/WidgetCanvas.kt:54` : Render each widget at its position (SDK ; les widgets système et JSON passent par `HomeWidgetGrid`)
- `lockscreen/LockScreenUI.kt:127` : (v0.4): Compact widgets area
- `screenstates/NavigationEngine.kt:123` : Load page definitions from DefaultStateRepository (pages droites d'un Default State, lot Default States)
- `lockscreen/Receivers.kt:45` : (v0.7): Notify LockScreenManager to switch to overlay mode
- `wallpaper/LayerSplitter.kt:33` : Implement layer splitting
- `settings/SettingsScreen.kt:40` : Settings sections
wallpaper/WallpaperRenderer.kt:24:    layers: List<Any>, // TODO: Replace with actual layer Bitmap/ImageBitmap type
- `wallpaper/WallpaperRenderer.kt:41` : Draw the layer bitmap

## Remarques de revue reportées (v0.4)
- `JsonWidgetImporter` : si l'écriture de la copie `.json` échoue à mi-chemin, le fichier partiel n'est pas supprimé (remarque CodeRabbit #18). Sans effet sur la base (aucune entité créée).
- R-12b : l'observation d'une exécution du worker ne prouve pas la période de 15 min (remarque CodeRabbit #20) ; il faudrait deux exécutions espacées.

## Remarques de revue reportées (v0.4, suite)
- Widgets SDK (#29), robustesse sans impact de sécurité : crédit de reconnexion après une connexion stable, publication de `Connected` après activation du canal, délai maximal après un bind accepté, test de redémarrage avec un ancien `Allowed`. À traiter avec la première UI / le premier APK SDK.
- Grille (#31) : autoriser un redimensionnement qui rend visible un widget en débordement ; R-15 à revoir sur une grille de 4 lignes.
- Tokens (#30) : deux écritures concurrentes sur une même clé peuvent se perdre (dernier écrit gagne) — sans effet tant que l'import est séquentiel.

## Pages d'accueil (T-69, `feat/t69-pages-accueil`)
- Une app épinglée dont l'activité est désactivée garde sa cellule, cachée (`HomeAppGrid.uninstalled` + `AppRepository.componentExists`) : la cellule paraît vide mais reste prise (ajout et dépôt la sautent). Non vérifié sur appareil (désactiver une app dans les paramètres, puis la réactiver).
- Jamais exécuté sur appareil (recette R-19) : glisser une app (`HomeAppsPage.kt` `appGestures`), menus, actions TalkBack, page « Toutes les apps », dialogue « Nombre de pages », récepteur `PACKAGE_*` de `AppRepository`, `MigrationInstrumentedTest.migrate2To3` (écrit et compilé ; la migration 2 → 3 n'est validée que sur JVM par `MigrationsTest`, SQLite JDBC comparé au schéma exporté ; exécution sur appareil : R-19 étape 10).
- Accessibilité clavier (remarques CodeRabbit #36, reportées) : une app du tiroir avec « Ajouter à l'accueil » (`AppDrawer.kt` `AppGridItem`, `pointerInput` au lieu de `clickable`) et une app épinglée (`HomeAppsPage.kt` `PinnedAppCell`) ne prennent pas le focus au clavier ni au D-pad : impossible de les atteindre avec Tab et de les ouvrir. Les actions TalkBack marchent. À faire : `combinedClickable` (ou `focusable` + `onKeyEvent`) en gardant la distinction appui / appui long / glisser.
- Pas de glisser d'une app vers une autre page par le bord de l'écran : seulement « Déplacer vers la page N » (Q-13). Pas d'échange de deux apps : un dépôt sur une cellule occupée revient en arrière. Pas d'animation pendant l'aimantation (seul le retour est animé).
- Pas de dossiers, pas de raccourcis d'app (`LauncherApps.getShortcuts`), pas de profil professionnel (seules les activités du profil principal sont listées).
- Réduire le nombre de pages est refusé tant qu'une page retirée contient des widgets : les widgets ne sont pas déplacés automatiquement. À l'inverse, un ajout de widget (Android ou JSON) qui vise une page retirée entre-temps est refusé (`WidgetPageBounds`, Toast « Cette page n'existe plus : widget non ajouté ») ; non vérifié sur appareil.


## Remarques de revue reportées (#37)
- Pont SDK : la revérification d'un paquet déconnecté n'est pas encore liée à la reconnexion (`WidgetSdkBridge.kt:163`), et un contrôle d'arrêt obsolète peut vider les rendus d'une nouvelle connexion (`:208`). Sans effet tant qu'aucun écran n'utilise le pont SDK ; à traiter avec la première UI SDK.
- R-13 : pour rejouer la recette, réinitialiser aussi le token déjà enregistré (désinstaller ou effacer les données).

## Moteur des Screen States (v0.5, T-41 / T-45 / T-51 / T-52, `feat/t41-moteur-screen-states`)
- ~~**Aucune UI** dans ce lot : rien ne crée de Screen State (pas d'éditeur), rien n'affiche `activeState` ni la pile gauche.~~ Éditeur et affichage de l'état actif : lot `feat/t50-editeur-default-states` (voir plus bas) ; la pile gauche reste au lot navigation. Le moteur tourne au démarrage mais n'a rien à évaluer sur un téléphone. Tout le comportement n'est prouvé que par des tests JVM (DAO factices, horloge fixe).
- ~~`StateTransitionEngine` n'est pas appelé par `ScreenStateManager` (animations, lock screen, AOD)~~ (branché, lot `feat/t50-editeur-default-states`) ; `DefaultStateManager.switchTo` ne notifie ni `NavigationEngine` ni `GlobalPageRegistry` : lot navigation.
- `displayMode = OVERLAY_LEFT` existe dans le modèle (colonne v4) mais se comporte comme `FULL_REPLACE` : la page overlay de l'extension v1.4 (`overlayPages`, `compactWidgetIds`) est hors lot.
- L'état **actif** n'est pas persisté : après un redémarrage, seul un état dont le déclencheur est encore rempli revient (après l'anti-rebond, 30 s) ; une activation manuelle est perdue. La liste des états « désactivés définitivement » (pour ne pas les relancer tant que la condition tient) est aussi en mémoire seulement : après redémarrage, un état désactivé à la main pendant que sa condition tient revient.
- ~~Le `screenStateTrigger` d'un fichier de widget JSON (`stateId` + `condition` sans `widgetId`) n'est pas recopié dans le Screen State : il faudra le faire à l'import ou dans l'éditeur.~~ L'éditeur le propose (voir plus bas). Le moteur ne lit que `ScreenStateEntity.triggerJson`.
- Données périmées : si le polling échoue, `widget_data` garde les dernières valeurs et la condition reste évaluée dessus (un état peut rester actif indéfiniment). Option à trancher avec Q-16 : ignorer les valeurs plus vieilles qu'un délai.
- Limite recommandée de 3 états suspendus (spec 02 §9.2) : seulement la constante `ScreenStateManager.MAX_RECOMMENDED_SUSPENDED`, aucune alerte.
- Badge T-48 : fait en mémoire (lot navigation, voir plus bas) ; pas d'indicateur « vu » persisté.
- Le format de `pagesJson` (pages internes d'un Screen State) n'est pas défini par la spec : gardé tel quel.
- Le tick de 30 s tourne tant que le processus vit (calcul en mémoire, aucune lecture de base) ; en Doze il est gelé avec le processus, donc un créneau horaire peut s'ouvrir avec du retard. Pas de réveil `AlarmManager` (à voir avec l'énergie, v0.6).
- `MigrationInstrumentedTest.migrate4To5` (ex-`migrate3To4` du jalon, renuméroté à la fusion de `dev`) écrit mais non exécuté (appareil requis).


## Polling temps réel (v0.6, T-53 / T-54 / T-56 / T-57 / T-58, `feat/t53-polling-evenement`)
- **Jamais exécuté sur appareil** (recette R-31) : WakeLock réel (`AndroidPollingWakeLockFactory`), démarrage au lancement (`EventPollingManager.start`), écriture dans `widget_data` pendant un état actif. Prouvé seulement sur la JVM (temps virtuel, WakeLock compté).
- **WebSocket (T-55) non branché** : quand `PollingDecision.decide` répond `WEBSOCKET` (état actif et `webSocketUrl` présent), `PollingDecision.eventTarget` retombe sur la boucle de coroutines à `eventIntervalSec` ; sans intervalle valide, le widget reste en veille. Le branchement du client WebSocket est à faire au lot d'intégration v0.6.
- Widgets concernés : seulement les `widgetIds` de l'état actif (pas le widget de la condition `Api` s'il n'est pas affiché par l'état). Liste lue au début de l'état : un widget dont le fichier est modifié pendant l'état garde son ancien intervalle jusqu'au prochain changement d'état (l'URL et les champs, eux, sont relus à chaque tour).
- Le mode événement est explicite (Q-26) : un widget dont le fichier ne déclare pas `eventIntervalSec` (`ApiConfig.eventIntervalSec` nul), ou le déclare hors 1–60, reste en veille même pendant un état actif.
- Les tours d'événement passent par le même verrou que le tour périodique (`WidgetDataRefresher`) : un tour périodique lent retarde la boucle d'autant. Chaque échec réseau d'un tour est écrit dans `widget_data.lastError` (anciennes valeurs gardées).
- **Doze (T-57)** : le mode veille passe par WorkManager (fenêtres de maintenance). Le mode événement garde un WakeLock partiel par widget (délai max : intervalle + 60 s, relâché à l'arrêt) : écran éteint, le CPU reste éveillé et la boucle continue tant que le téléphone n'est pas en Doze. En Doze, Android ignore les WakeLocks et coupe le réseau : la boucle ne progresse plus qu'aux fenêtres de maintenance (tours en échec « Network error » entre-temps), comme le tick de 30 s des Screen States. Choix le plus simple : ni exemption d'optimisation de la batterie, ni service de premier plan, ni `AlarmManager` (Q-26). Coût batterie d'un état actif écran éteint non mesuré.
- Le processus tué (rare pour un launcher) arrête la boucle ; elle reprend au prochain démarrage si l'état redevient actif (l'état actif n'est pas persisté, voir « Moteur des Screen States »).

## Finitions de l'accueil (T-13, T-15, T-16, `feat/t16-finitions-accueil`)
- Menu Screen State : fait avec T-47 (lot navigation, voir plus bas) ; depuis la fusion de `dev` (Q-21), il s'ouvre par un bouton de la page de l'état actif et le glissement vers le haut ouvre toujours le tiroir.
- Jamais exécuté sur appareil (recette R-23) : indicateur animé, glyphe « + » de la page d'ajout (la page « Toutes les apps » n'existe plus depuis la fusion de `dev`), transitions Fondu et Profondeur, dialogue « Transition des pages », zones de geste. Seuls les calculs sont testés (JVM).
- La transition s'applique aussi à la page « + » du mode édition (la page « Toutes les apps » n'existe plus). En Fondu, les deux pages sont superposées pendant le glissement ; le fond d'écran (`WallpaperRenderer`) n'est pas concerné.
- ~~La zone basse se mesure sur la hauteur du pager (plein écran), pas sur la zone hors dock : voir Q-18.~~ Sans objet depuis la fusion de `dev` (Q-21) : le glissement vers le haut ouvre toujours le tiroir.
- **Avec les widgets entre les couches (T-30, #40)** : la transition s'applique à la page entière, donc aussi au premier plan redessiné par `wallpaperDepth` sur un widget placé derrière une couche. En Fondu, ce morceau s'efface avec le widget au-dessus du même fond (raccord attendu). En Profondeur, il est réduit avec la page pendant le glissement et ne coïncide plus exactement avec le fond (décalage visible pendant le geste seulement, aucun à l'arrêt). Non vérifié sur appareil (R-22 étape 4 avec chaque transition). Correction possible : exclure le morceau redessiné de la mise à l'échelle, dans `WallpaperDepthScene.kt` (hors de ce lot).

## Navigation et pages des Screen States (T-43 / T-44 / T-47 / T-48, `feat/t43-navigation-screen-states`)
- **Jamais exécuté sur appareil** (recette R-24) : pager sur l'axe, pages gauches, page de l'état actif, menu de l'état (bouton « Menu de l'état » depuis la fusion de `dev`), badge et vibration. Seuls l'axe, la règle du badge, le menu et le moteur sont testés (JVM). Aucun éditeur dans ce lot : un état de test s'injecte par `adb` dans le build debug (`app/src/debug/.../ScreenStateDebugReceiver.kt`).
- ~~**Badge en mémoire seulement** : pas d'indicateur « vu » persisté (pas de changement de schéma Room dans ce lot, Q-19). Un badge apparu puis un redémarrage du processus : le badge est perdu ; une reprise d'événement survenue pendant que le processus était arrêté ne donne pas de badge (la première pile lue sert de référence).~~ Persisté depuis la migration v5 (`suspended_states.badgePending`, `NavigationEngine.restoreBadges` / `persistBadges`, test `NavigationEngineTest`). Une écriture ratée garde le badge en mémoire jusqu'au changement suivant.
- **Vibration seulement launcher ouvert** : l'événement `NavigationEngine.badgeRaised` n'est écouté que par `HomeScreen` ; un badge apparu launcher fermé (ou en arrière-plan) s'affiche au retour, sans vibration.
- **Page de l'état actif minimale** : nom, widgets JSON liés (`ScreenState.widgetIds`, disposition complète), « Suspendre », « Quitter ». Pas de fond d'écran propre (`wallpaperId` ignoré), pas de pages internes (`pagesJson` sans format), pas de transition animée (`StateTransitionEngine` non branché). Les widgets Android et SDK liés à un état ne sont pas affichés (seuls les widgets `type = JSON` le sont), ni sur la page active ni sur les pages gauches.
- Les pages 1 et suivantes restent celles du Default State pendant un Screen State actif.
- `OVERLAY_LEFT` : même page que `FULL_REPLACE` (overlay non fait).
- **Pages gauches** : pas de fond d'écran du Screen State en arrière-plan (spec 01 §2.5) : le fond courant reste visible. Aucune alerte au-delà de `MAX_RECOMMENDED_SUSPENDED`.
- « Aller à l'accueil » du menu (T-47) ramène à l'index 0 de l'axe (la page de l'état actif) : sans effet visible si on y est déjà (Q-19).
- Un état supprimé pendant qu'il est suspendu : sa page affiche son identifiant tant que le moteur le garde dans la pile (`ScreenStateRepository.delete` ne passe pas par le gestionnaire).
- `DefaultStateManager.switchTo` ne notifie toujours pas `NavigationEngine` (`applyDefaultState` vide, lot Default States).

## Éditeur, Default States, transitions et lock screen (v0.5, T-42 / T-46 / T-49 / T-50, `feat/t50-editeur-default-states`)
- **Rien n'est vérifié sur appareil** (recette R-25) : éditeur, couche de l'état actif et son animation, bloc du lock screen, sélecteur de Default States, migration des Default States sur Room réel (`MigrationInstrumentedTest.migrate5To6`, ex-`migrate4To5`, et chaîne `migrate1To6`, écrits, non exécutés). Seuls la logique pure et les dépôts sont testés (JVM, DAO factices) ; `StateTransitionEngine` lui-même (flux, appel de `LockScreenManager`) n'a pas de test JVM (`LockScreenManager` demande un `Context`).
- **Affichage de l'état actif sur l'accueil** : c'est la page d'index 0 du lot navigation (`ActiveScreenStatePage`) ; ce lot n'y ajoute que l'animation (fondu + glissement) à chaque changement d'état actif. La couche plein écran de la première version de #43 a été retirée à la fusion de #42 (elle doublait cette page et bloquait les pages gauches). Pas encore : fond d'écran (`wallpaperId`) de l'état, pages internes (`pagesJson`), widgets Android ou SDK (seuls les widgets JSON sont proposés et affichés).
- **Transition** : un seul style (`StateTransitionStyle.FADE_SLIDE`, 350 ms), non réglable.
- **AOD** : `StateTransitionEngine.aodState` est publié mais aucun écran AOD ne le lit (mode partagé non fait).
- **Lock screen** : nom et widgets compacts seulement ; le fond d'écran de l'état n'est pas appliqué. Avec `KEEP_SCREEN_STATE`, seul l'état suspendu **le plus récent** est gardé (choix Q-20).
- **Default States** : seules les apps épinglées sont propres à chaque Default State (Q-20). Les widgets (`widgets.pageId`), le dock, le fond d'écran, le nombre de pages et les pages globales (`GlobalPageRegistry`) restent communs. Pas d'UI pour renommer, réordonner ni supprimer un Default State (le dépôt sait supprimer). `NavigationEngine.applyDefaultState` reste vide (lot navigation).
- **Éditeur** : un créneau se saisit en texte `HH:mm` (pas de sélecteur d'heure) ; la priorité va de 0 à 100 ; un widget retiré de l'accueil disparaît de la liste d'un état à sa prochaine ouverture dans l'éditeur, mais reste dans `widgetsJson` tant que l'état n'est pas réenregistré (ignoré à l'affichage). La proposition depuis `screenStateTrigger` utilise `stateId` comme identifiant de l'état ; elle disparaît dès qu'un état porte cet identifiant.
- **`suspended_states.badgePending`** (v6 depuis la fusion de `dev`, Q-19) : branché sur le badge de #42 après la fusion (relu au démarrage de `NavigationEngine`, écrit à chaque changement) ; `replaceSuspended` le conserve. Non vérifié sur appareil (R-24 avec un redémarrage du processus).

## Accueil après la recette v0.4 (`fix/v04-pages-edition`, Q-21)
- Jamais exécuté sur appareil (recette R-26) : mode édition, barre d'icônes, « Supprimer la page », page « + », dialogue « Réglages de l'accueil », glissement vers le haut depuis le dock et la zone basse, nom des apps masqué.
- Suppression d'une page : apps et widgets sont écrits dans une seule transaction Room (`HomeAppDao.deletePage`), puis le nombre de pages (DataStore) ; si seul ce dernier échoue, une page vide reste à la fin (message affiché). L'annulation en cas d'échec n'est testée que sur un DAO factice qui imite `@Transaction` (pas de Room réel dans les tests JVM).
- Une page qui contient des widgets ne peut pas être supprimée : les widgets ne sont pas déplacés (même règle que la réduction du nombre de pages, T-69).
- ~~« Screen States » n'est pas dans la barre du mode édition : aucune entrée n'existe encore (`HomeScreen.kt`, `onScreenStates = null`).~~ Branché à la fusion dans v0.5 (éditeur de Screen States). `onBottomZoneSwipeUp` n'est fourni par personne : T-47 passe par un bouton (Q-21).
- « Masquer le nom des apps » ne change rien au dock : le dock n'affiche pas de noms (y compris après Q-23 ; le nom reste annoncé par TalkBack). Un dock qui en afficherait doit lire `LocalHideAppLabels`.
- Pas d'animation d'entrée en mode édition (pas de tremblement des icônes), pas de réordonnancement des pages par glisser.
- `HomeAppGrid.kt` parle encore de la page « Toutes les apps » dans ses commentaires (fichier d'un autre lot, non modifié ici).

## Sélecteur de widgets et dock (Q-23, `fix/v04-selecteur-widgets-dock`)
- Jamais exécuté sur appareil (recette R-28) : `WidgetPickerDialog` (tuiles, retour, aperçus `loadPreviewImage` et `previewLayout` dans un `AppWidgetHostView` sans id, touches ignorées par `PreviewHostView`), `WidgetPickerRepository` (`getInstalledProvidersForProfile`, caches d'icônes et d'aperçus), gestes du dock (`Dock.kt` `dockGestureLoop`), menus et actions TalkBack du dock, « Ajouter au dock ».
- Onglets « Widgets PHASMA » (widgets JSON et SDK) et « Widgets supplémentaires » : seulement prévus (`WidgetPickerTab`, hors de `WidgetPickerTab.visible`), rien n'est affiché. À faire : leur contenu, puis les ajouter à `visible` (la barre d'onglets et le glissement gauche / droite apparaissent alors).
- Seul le profil principal est listé (`Process.myUserHandle()`) : pas de widgets du profil professionnel.
- Pas de glisser d'une app du tiroir vers le dock : l'ajout passe par « Ajouter au dock ». Pas d'échange entre le dock et la grille de la page. Pendant le glisser dans le dock, les autres icônes ne s'écartent pas (seule l'icône déplacée suit le doigt).
- En mode édition, la barre remplace le dock : le dock se modifie hors mode édition, par appui long (Q-23, point 3).
- Accessibilité clavier du dock : même limite que les apps de l'accueil (`pointerInput`, pas de focus au clavier ni au D-pad) ; les actions TalkBack marchent.
- Le sélecteur ne se met pas à jour s'il reste ouvert pendant l'installation d'une app : la liste est relue à chaque ouverture.

## Fusion de `dev` dans le jalon v0.5 (`chore/sync-dev-v0.5`, 2026-12-01)
- Rien n'est vérifié sur appareil : axe de navigation avec la page « + », bouton « Menu de l'état », icône « Screen States » de la barre d'édition, « Transition des pages » dans « Réglages de l'accueil », profondeur des widgets (T-30) dans la grille commune, apps par Default State avec leur taille. `MigrationInstrumentedTest` (`migrate3To4` à `migrate5To6`, `migrate1To6`) compilé, jamais lancé ; les migrations sont validées sur JVM (`MigrationsTest`).
- Grille commune et Default States : les widgets sont communs, les apps propres à chaque Default State. Un widget est placé (ajout, déplacement) autour des apps du Default State **actif** seulement (`HomeAppsRepository.appsOn`) : dans un autre Default State, une app peut alors se trouver sous ce widget ; elle est affichée ailleurs (le widget est prioritaire, `WidgetGrid.resolveHome`) ou listée « hors de la grille », rien n'est perdu. Option : vérifier les apps de tous les Default States au placement d'un widget.
- « Supprimer la page » compte et traite les apps de tous les Default States présentes sur la page (le dialogue ne dit pas lesquelles sont dans un autre Default State).
- `HomeScreen(onBottomZoneSwipeUp)` et `SwipeUpTarget.BottomZoneHandler` restent dans le code (crochet de `dev`) sans être utilisés.

## Revue complémentaire v0.4 (PR #48, `fix/v04-revue-complementaire`)
- Jamais exécuté sur appareil (recette R-29) : barre d'édition défilante avec « Terminé » fixe (`HomeEditBar`), place de la carte de téléchargement en mode édition, actions TalkBack gauche / droite en RTL (dock, apps, widgets), libération de l'ID d'un widget sur annulation (`SystemWidgetsViewModel.commit`), `movableContentOf` de la vue hôte (`SystemWidgetItem`), padding lu par `AppWidgetHostView.getDefaultPaddingForWidget`, `setExecutor` des aperçus. Le message d'échec de « Masquer le nom des apps » (`HomeViewModel.setHideAppLabels`) n'a pas de test JVM (ViewModel Android).
- Un widget dont la zone est sous son minimum accepté (cellules rétrécies) est dessiné plus petit (échelle < 1), pas agrandi : sa zone stockée n'est pas modifiée.

## Éditeur de widgets (T-75, `feat/t75-editeur-widgets`)
- Jamais exécuté sur appareil (recette R-30) : fenêtre de l'éditeur, arbre dépliable, glisser pour réordonner (et actions TalkBack « Monter » / « Descendre »), aperçu en direct, partage de l'export, bouton « Créer un widget » du sélecteur, « Modifier » de la barre d'un widget JSON sélectionné, proposition de créer le Screen State. `WidgetEditorViewModel` n'a pas de test JVM (ViewModel Android) ; sa logique est dans `WidgetDrafts`, `JsonTree`, `JsonWidgetImporter.replace` et `WidgetDataFetcher.fetchBody`, testés.
- ~~L'intervalle de rafraîchissement choisi est écrit dans le fichier mais pas appliqué.~~ Appliqué en mode veille depuis v0.6 (15 min minimum, voir « Polling des widgets JSON ») ; l'écran l'explique. L'éditeur ne permet pas de régler `eventIntervalSec` : un widget créé dans l'éditeur n'en déclare pas (pas de mode événement, Q-26) ; la valeur d'un fichier ouvert est gardée. Pour le mode événement, ajouter le champ à la main dans le fichier puis l'importer.
- Seule la méthode GET est proposée (comme le fetcher). Pas de corps de requête, pas de WebSocket dans l'éditeur (un `webSocketUrl` présent dans un fichier ouvert est gardé tel quel).
- Pas de choix d'un élément « quelconque » d'un tableau (`[*]`) depuis l'arbre : seulement des valeurs précises (`[0]`). Un `jsonPath` avec `[*]` d'un fichier ouvert est gardé, non modifiable. Une clé contenant les deux guillemets (`'` et `"`) ne peut pas être choisie (`JsonPathExtractor` ne sait pas la lire).
- L'arbre affiche 50 enfants par nœud et 2000 lignes au plus ; la réponse est limitée à 1 Mio (`WidgetDataFetcher.MAX_BODY_BYTES`).
- Le brouillon n'est pas gardé si Android tue le launcher pendant l'édition (mémoire du ViewModel seulement, volontairement : il peut contenir des tokens saisis).
- La valeur d'un token déjà enregistré ne peut pas être changée depuis l'éditeur (Q-25).
- Chaque export a son dossier `cache/widget-export/<uuid>/` ; ceux de plus d'un jour sont supprimés à l'export suivant (Android vide aussi le cache au besoin). Une app qui ouvrirait un export après ce délai ne le trouverait plus.
- Les corrections de la revue #52 côté ViewModel (lectures et sauvegardes d'une autre session ignorées, test d'une ancienne source non publié, tokens saisis et approbations effacés au changement d'origine) passent par les fonctions pures de `WidgetEditorState.kt`, testées ; leur appel depuis `WidgetEditorViewModel` n'a pas de test JVM.

## Widget « F1 en direct » (T-74, `feat/t74-widget-f1`, Q-29)
- **Pas de direct** : OpenF1 réserve les données pendant une session à l'offre payante avec authentification. Le widget rejoue la dernière course terminée, étiquetée « Relecture » (`OpenF1Access.LIVE = false`). Le chemin `F1Mode.Live` (horloge à 5 s du direct) n'a jamais tourné : il faudra un token, son en-tête et un test réel.
- **Jamais exécuté sur appareil** (recette R-33) : dessin du tracé et des points, lisibilité selon la taille, coût batterie de la relecture rapide (une image toutes les 100 ms), arrêt du réseau page quittée ou écran éteint. Prouvé seulement sur la JVM (fixtures OpenF1 réelles, MockWebServer, temps virtuel) et par un appel `curl` à l'API.
- **Screen State « F1 » non proposé** automatiquement quand une session est en cours (il faudrait un déclencheur sur les sessions OpenF1, et le direct est payant). On peut créer l'état à la main et y cocher le widget.
- Le widget officiel n'apparaît pas sur l'écran de verrouillage ni sur l'AOD (`ScreenStateWidgets` ne présente que les widgets JSON).
- Pas d'onglet « Widgets PHASMA » (T-72) : section en tête du sélecteur.
- Données à l'arrivée : en début de course, OpenF1 publie des positions en cascade (une même voiture passe de 2 à 15 en une seconde) ; le classement compact les montre telles quelles. Une voiture sans point depuis 5 s n'est plus dessinée.
- Délai de publication des données historiques après une course non documenté : marge d'une heure (`REPLAY_DELAY_MILLIS`) non vérifiée.
- **Retour arrière** (revue #57) : une version antérieure à ce lot lit `widgets.type` avec le convertisseur d'enum par défaut de Room ; une ligne `OFFICIAL` y lève une exception et toute la page de widgets ne se lit plus. Depuis ce lot, `WidgetTypeConverter` lit un type inconnu comme `UNKNOWN` (widget ignoré, ni dessiné ni interrogé) : la tolérance ne vaut que pour les versions futures. Avant de revenir à une version antérieure, retirer le widget F1 (ou effacer les données de l'app). Les lignes `UNKNOWN` restent en base ; une modification de la page ne les réécrit pas (seuls les widgets dessinés sont enregistrés).

