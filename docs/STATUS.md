# État prouvé

Ne figure ici que ce qui a été vérifié, avec la commande et son résultat. Le reste est dans `GAPS.md`.

## 2026-12-31 — Volume, étape 0 : appli de test (T-140)

| Vérification | Commande | Résultat |
|---|---|---|
| Modules `:volume` et `:volume-app` | `./gradlew :volume:testDebugUnitTest :volume-app:assembleDebug :volume:lintDebug :volume-app:lintDebug` | 14 tests, 0 échec ; lint sans erreur |
| Volume par appli, deux applis ensemble, deux sorties, sur émulateurs Android 15 et 17 | Commandes JSON envoyées à `com.phasma.volume.shell.Main` par adb, puis écran de l'appli avec Shizuku 13.6.0 | Détail et limites : `docs/VOLUME.md`, « Essais sur émulateur » |
| R-121 sur le Nothing Phone (3a), Android 17 (rapport de Timothe) | Appli de test 0.0.1 | Volume par appli et deux applis ensemble : MARCHE. Deux sorties : MARCHE au troisième rapport, avec une règle unique (`docs/VOLUME.md`) |
| Étapes 1 et 2 (T-141, T-142) sur émulateurs Android 15 et 17 | Touches par `sendevent`, `dumpsys audio`, captures | Panneau, volumes mémorisés, muet, verrouillage, sonnerie, deux applis ensemble : détail dans `docs/VOLUME.md` |
| Étapes 3 et 4 (T-143, T-144) sur émulateur Android 15 | `dumpsys audio`, captures | Sortie par appli, styles et aperçu : détail dans `docs/VOLUME.md` |
| Guide Shizuku dans l'écran de réglages (0.5.2) | Lecture du code (`reglages/EcranVolume` `GuideShizuku`), lint sans erreur | Pas à pas affiché tant que Shizuku n'est pas connecté |
| Sortie « PC (OpenDesk) » par appli (T-146, 0.5.0) | `./gradlew :volume:testDebugUnitTest` (40 tests, 0 échec), lint sans erreur, liaison testée sur émulateur Android 17 (OpenDesk sans `RoutingService` : PC masqué, pas de plantage) | Modèle pur `SortieAppli` prouvé ; liaison réelle avec PC relié à confirmer (R-128) |
| Panneau façon Android et styles de PHASMA (T-144, 0.4.0) sur émulateur Android 15 | `./gradlew :volume:testDebugUnitTest` (35 tests, 0 échec), touches et gestes par adb, `dumpsys audio`, captures | Liste de ce qui est vu et de ce qui ne l'est pas : `docs/VOLUME.md`, « Étape 4 » |
| 0.2.0 sur le Nothing Phone (3a), retour de Timothe : « ok ca fonctionne » | Étapes d'essai de R-124 | Sortie par appli confirmée dans l'ensemble, sans détail étape par étape |

Non confirmé un par un : la reconnexion de l'enceinte (R-124), le plein écran (R-122), les appels pendant que l'arbitre du focus est actif.

## 2026-12-29 — revue de code par Revuo

| Vérification | Commande | Résultat |
|---|---|---|
| Revue par l'app GitHub `revuo-ia` (choix de Timothe) ; `.github/workflows/claude-review.yml` retiré (jeton expiré, en échec depuis le 2026-12-17) | `gh pr view 153 --json reviews --jq '[.reviews[] \| select(.author.login=="revuo-ia")] \| length'` | `1` : Revuo a revu #153 ; ses revues de #156, #157 et #155 sont sur les PR |

## 2026-12-29 — fin du jalon Retours refonte 2 (`milestone/retours-refonte-2`)

| Vérification | Commande | Résultat |
|---|---|---|
| Clone propre de `chore/fin-retours-refonte-2` (953c0d8 : le jalon avec #148 à #151, #153, #156, #157, et la version 0.14.0) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : 1 296 tests, 0 échec ; lint sans erreur, aucun `w:` |
| Chaque lot | CI « Build, tests, lint » et revue sur chaque PR (revue Claude jusqu'à #153, Revuo pour #156 et #157) | Vert avant chaque fusion ; remarques triées dans un commentaire par PR |
| APK du jalon sur émulateur Android 15 (Pixel 7) | `adb install -r app/build/outputs/apk/debug/app-debug.apk` | Accueil, verrouillage, Taux de change, Données mobiles, Jours depuis, Habitudes vus à l'écran ; détail et défauts corrigés : ligne « Recette sur émulateur » de la section du 2026-12-05 ci-dessous |

Non vérifié : un vrai téléphone (R-97 à R-99, R-120) ; LaMa jamais lancé.

## 2026-12-05 — jalon Retours refonte 2 (`milestone/retours-refonte-2`)

| Vérification | Commande | Résultat |
|---|---|---|
| T-128 écran de verrouillage modifiable : fond à part choisi s'il existe, sinon celui de l'accueil (fond partagé, fond à part supprimé) ; fond à part remplacé supprimé, jamais celui de l'accueil ni le nouveau ; réglages de l'écran relus avec leurs valeurs par défaut et bornés (voile de 0 à 80 %) (`feat/t128-verrouillage`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `LockWallpaperTest` (4 tests), `LockLookTest` (3 tests), `LockLookSettingsTest` (3 tests : rien d'enregistré, aller-retour DataStore, deux changements rapprochés gardés) et toute la suite ; lint sans erreur, aucun `w:` |
| T-129 bords et zones sûres : grille de l'accueil à 16 dp des côtés au moins (8 avant), encoche latérale de son côté (droite à gauche compris), réserve du bas posée au-dessus de la barre de navigation ; fenêtre sans marges système qui garde ses marges d'avant, barres plus hautes qui poussent le contenu (`fix/t129-bords`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `ScreenEdgesTest` (5 tests) et toute la suite (1 215 tests) ; lint sans erreur, aucun `w:` |
| T-127 LaMa en option : zone autour du trou (marge de contexte, dans l'image), entrées RGB dans [0, 1] avec trou et pixels transparents noircis et masqués, réponse relue étirée et posée seulement sur les pixels à remplir, opaques ; zip du modèle vérifié par plage HTTP (liste, `metadata.json`) et SHA-256 en flux ; revue #150 : redécoupe dans des fichiers à part (une redécoupe ratée ne retire que les siens, une publiée retire seulement ce qu'elle n'utilise plus, jamais les fichiers d'un autre fond), LaMa mis de côté seulement après deux échecs de suite (`feat/t127-lama`) ; revue #151 : mémoire de LaMa libérée même quand une couche échoue (`DepthLayers.fillLayers`), compteur d'échecs (`LamaStrikes`) remis à zéro à la suppression (`fix/t127-liberation`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `LamaTensorsTest` (6 tests), `DepthOutputsTest` (5 tests), `LamaStrikesTest` (3 tests), `LayerFillTest` (2 tests) et toute la suite ; lint sans erreur, aucun `w:` |
| T-126 sélecteurs des widgets courants : aucun champ de Focus, forfait, habitudes, compteur, jours depuis, taux de change et crypto n'est plus un texte à format (le nom excepté) ; chaque nombre commence dans sa plage et ses bornes passent la validation ; les 30 monnaies de Frankfurter et les 20 cryptomonnaies proposées sont relues par `Rates.codes` et `CryptoPrices.ids`, dans l'ordre choisi, au plus 4 et 5 ; une monnaie de départ unique ; les réglages tapés avant relus quelle que soit leur casse, une valeur hors liste gardée pour être retirée ; noms d'habitudes écrits sans séparateur ; date de départ sans heure (`feat/t126-selecteurs`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `WidgetPickersTest` (10 tests) et toute la suite ; lint sans erreur, aucun `w:` |
| Recette sur émulateur (Android 15, Pixel 7, 2026-12-29), APK du jalon : premier lancement, accueil, écran de verrouillage PHASMA, widgets Taux de change (USD vers EUR, GBP, CHF, JPY ; la cinquième puce grisée), Données mobiles (« Sans limite » puis 20 Go), Jours depuis (calendrier sans heure : « 28 jours » depuis le 1/12/2026), Habitudes (deux lignes). Trouvé et corrigé (`fix/t126-recette`) : 30 monnaies en une puce par ligne, deux fois (repliées sur les 6 premières et les choisies, « Voir les 30 ») ; « Ajouter » laissait la saisie dans la première habitude ; « deverrouiller » sans accent ; la série des habitudes (« 0 j ») coupée en bas | `adb install -r app/build/outputs/apk/debug/app-debug.apk`, puis `adb shell uiautomator dump` et `adb exec-out screencap` | Vu à l'écran ; `WidgetPickersTest` (11 tests) et toute la suite verts |
| Revue de #159 (jalon → `dev`) : un nombre tapé avant T-126 est enregistré tel que le sélecteur l'affiche (`SettingPickers.storedNumber`, arrondi et borné, écrit à l'ouverture des réglages) ; LaMa ne tourne pas si son compteur d'échecs ne peut pas s'écrire (`LamaStrikes.begin` renvoie null, remplissage rapide ; compteur écrit à côté puis renommé, pour qu'un disque plein ne le remette pas à 0) ; « NaN » et « Infinity » sont illisibles | `./gradlew :app:testDebugUnitTest --tests '*WidgetPickersTest' --tests '*LamaStrikesTest'` | Avant la correction, la compilation des tests échouait (`storedNumber` absent) ; après, les nouveaux tests passent ; suite complète : 1 299 tests, 0 échec, lint sans erreur |

Non vérifié : un vrai téléphone (R-97 à R-99, R-120 ; l'émulateur n'a vu qu'une partie de R-97 et R-120) ; LaMa jamais lancé, son zip vérifié seulement (taille, SHA-256, `metadata.json` lu par plage HTTP).

## 2026-12-05 — fin du jalon Retours refonte (`milestone/retours-refonte`)

| Vérification | Commande | Résultat |
|---|---|---|
| Clone propre de `milestone/retours-refonte` (4dc855b, toutes les PR du jalon fusionnées : #140 à #144) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : 1 204 tests, 0 échec ; lint sans erreur, aucun `w:` |
| Chaque lot | CI « Build, tests, lint » et revue Claude sur chaque PR | Vert, revue « prêt à fusionner » avant chaque fusion ; remarques triées dans un commentaire par PR |

Non vérifié : tout le rendu et le comportement sur appareil (R-92 à R-96) ; aucun appareil ni émulateur disponible.

## 2026-12-05 — jalon Retours refonte (`milestone/retours-refonte`)

| Vérification | Commande | Résultat |
|---|---|---|
| T-120 page vide sans texte, T-121 parallax des pages léger et centré sur l'accueil : test d'abord rouge (`progress` par rapport à la page d'accueil, glissement léger), puis vert (`fix/t120-accueil`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `PageParallaxTest` (5 tests) et toute la suite ; lint sans erreur, aucun `w:` |
| T-122 remplissage de l'arrière-plan en pyramide : contrat de l'ancien remplissage gardé (pixels hors masque intacts, remplis opaques, îlot atteint, couche vide laissée telle quelle), fondu au lieu de la plus proche couleur, tailles impaires sans décalage, fond de 1080 × 2400 (`fix/t122-arriere-plan`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `PyramidFillTest` (9 tests, dont le fondu centré sur une taille impaire et les bords semi-transparents) et toute la suite ; lint sans erreur, aucun `w:` |
| T-123 boutons cachés (seul le calcul des marges est prouvé ici ; le comportement des fenêtres est à voir en R-94) : marges des éditeurs plein écran prises au plus grand, côté par côté, entre la fenêtre du dialogue et l'écran derrière (`SafeMargins`), clavier compris, sans double marge (`fix/t123-boutons`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `SafeMarginsTest` (4 tests) et toute la suite ; lint sans erreur, aucun `w:` |
| T-124 conditions sur un widget posé sur aucun écran : une source par famille de champs, id relu comme son type, sources trouvées dans les conditions enregistrées (imbriquées aussi), météo à la position du téléphone (`fix/t124-sources`) ; à la fusion des Widgets courants, douze sources de plus (soleil et air à la position du téléphone), les widgets à réglage ou à état propre restant exclus (`OfficialSourcesTest`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `OfficialSourcesTest` (6 tests, dont le choix d'un tour de lecture et le nettoyage) et toute la suite ; lint sans erreur, aucun `w:` |
| T-125 sélecteurs : heures lues dans tous les formats acceptés avant et écrites HH:mm, − / + sur la grille et dans les bornes, durées ajoutées ou retirées en minutes relues par le minuteur, dates du compte à rebours relues et écrites en ISO (`fix/t125-selecteurs`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL : `PickerValuesTest` (4 tests), `SettingPickersTest` (6 tests) et toute la suite ; lint sans erreur, aucun `w:` |

Non vérifié : le rendu sur appareil (R-92 à R-96).

## 2026-12-04 — fin du jalon Refonte DA (`milestone/refonte-da`)

| Vérification | Commande | Résultat |
|---|---|---|
| Clone propre de `milestone/refonte-da` (0617096, toutes les PR du jalon fusionnées : #110 à #128, #134) | `./gradlew :app:assembleDebug :app:test :app:lintDebug` | BUILD SUCCESSFUL (1 min 27 s, cache Gradle partagé), 1 180 tests JVM en debug et autant en release, 0 échec, lint sans erreur, aucun avertissement `w:` |
| Chaque lot | CI « Build, tests, lint » et revue Claude sur chaque PR | Vert, revue « prêt à fusionner » avant chaque fusion ; remarques triées dans la PR (corrigé, GAPS ou désaccord argumenté) |

Non vérifié : tout le rendu et le comportement sur appareil (R-77 à R-91), `MigrationInstrumentedTest` (appareil requis) ; aucun appareil ni émulateur disponible.

## 2026-12-03 — jalon Refonte DA (`milestone/refonte-da`, Q-52)

| Vérification | Commande | Résultat |
|---|---|---|
| T-109 (lot 1) styles Strates, Spectre, Instrument, Index : valeurs par défaut de chaque style, choix d'un style avec son apparence, couleurs et contraste AA du texte sur chaque surface, flou ; T-111 polices TY1 à TY5 : faces d'affichage et de légende, typographie Material, licences (`feat/t109-styles`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --rerun-tasks` | BUILD SUCCESSFUL (4 min 20 s) : `LauncherLookTest` (11 tests), `PhasmaThemeSettingsTest` (11), `ThemeSettingsRepositoryTest` (11), `FontLicensesTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` ; APK debug 40,9 Mo |
| Revue de #111 : cartes de Spectre et d'Index lisibles sur un fond blanc (test rouge puis vert), le style déjà actif recoché garde les choix faits à la main | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `LauncherLookTest` (`widget card text keeps a readable contrast even over a white wallpaper`), `ThemeSettingsRepositoryTest` (`choosing the current style again…`) ; aucun avertissement `w:` |
| T-110 style par Screen State : migration 8 → 9 (lignes gardées, style global par défaut, chaîne 1 → 9 sur le schéma exporté), modèle, formulaire, style imposé par l'état (`feat/t110-style-par-etat`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --rerun-tasks` | BUILD SUCCESSFUL (2 min 25 s) : `MigrationsTest` (19 tests), `ScreenStateFormTest` (12), `ScreenStateModelTest` (4), `PhasmaThemeSettingsTest` (12) et toute la suite ; tests instrumentés compilés ; lint sans erreur ; aucun avertissement `w:` |
| T-119 logo M4 et icône d'app M2 (couleur, monochrome) : VectorDrawables de l'icône adaptative, SVG du logo dans `docs/design/logo/` (`feat/logo-m4`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL, lint sans erreur (la couche `<monochrome>` passe), aucun avertissement `w:` ; icône redessinée dans Chrome sans tête avec la même géométrie, P dans le cercle de 66 dp ; rendu sur appareil non vu (R-81) |
| T-117 parallax des pages : avancement sur l'axe, vitesse par couche, sens (RTL compris), zoom qui couvre inclinaison et glissement sans découvrir de bord, réglage (`feat/t117-parallax-pages`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --rerun-tasks` | BUILD SUCCESSFUL (3 min 45 s) : `PageParallaxTest` (4 tests), `ParallaxSettingsTest` (4) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |

Non vérifié : le rendu sur appareil (R-77, R-78, R-79, R-81) et `MigrationInstrumentedTest` (appareil requis), aucun appareil ni émulateur disponible.

## 2026-12-03 — jalon Refonte DA, styles des widgets (T-112, `feat/t112-styles-widgets`)

| Vérification | Commande | Résultat |
|---|---|---|
| T-112 styles de widgets WS1 à WS4 : réglage (stocké, celui du style, repris au changement de style), contraste AA (4,5:1, texte principal, et texte secondaire mesuré une fois fondu dans la carte ; voiles verre et plat assombris, secondaire à 80 % de blanc, revue #115) de chaque style × chaque look sur un fond blanc, encre d'Instrument seulement sur carte ou module | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --rerun-tasks` | BUILD SUCCESSFUL (2 min 42 s) : `LauncherLookTest` (14 tests), `ThemeSettingsRepositoryTest` (13) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |

| T-112 icônes IC1 à IC5 : look de chaque style, choix stocké, interrupteur de T-107 repris, dessin choisi selon le dessin monochrome de l'app, initiales, couleur adoucie lisible sous un dessin blanc (3:1) (`feat/t112-icones`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `AppIconLookTest` (5 tests), `MonochromeIconsTest`, `PhasmaThemeSettingsTest`, `ThemeSettingsRepositoryTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-113 tiroir TI1 à TI3 : réglage stocké (tuiles par défaut, nom inconnu refusé), lettre de chaque app sans accent, ordre de A à Z avec « # » d'abord, sections, lettre sous le doigt (`feat/t113-tiroir`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `AlphabetIndexTest` (3 tests), `LauncherHomePreferencesTest` (4) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-113 accueil AC3 et dossiers DO2 : réglages stockés (grille et carte par défaut, noms inconnus refusés), ordre des apps d'une page index (`feat/t113-accueil`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `AlphabetIndexTest` (4 tests), `LauncherHomePreferencesTest` (5) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-113 pile de widgets AC2 : contenu par défaut (météo, F1, agenda) et au choix, ordre selon l'état actif (widgets et conditions), défilement 8 s / 15 s / au doigt, interrupteurs allumés par défaut, pile vide refusée (`feat/t113-pile`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `WidgetStackTest` (7 tests), `StackFocusTest` (2), `WidgetPickerCatalogTest` (la recherche « météo » trouve aussi la pile) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-116 animations MO1 à MO5 et transitions TR1 à TR4 : défauts de chaque style, choix stocké et effacé par un nouveau style ou la réinitialisation, état d'un autre style, durées (entrées dans 600 ms, transitions de 300 à 700 ms), vague de points, rayon de l'encre (`feat/t116-mouvement`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `MotionSpecTest` (5 tests), `PhasmaThemeSettingsTest`, `ThemeSettingsRepositoryTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-115 réglages RE1 et RE2 : ordre des groupes, résumé de chacun (style, police, icônes et animations réellement utilisés ; disposition et tiroir ; profondeur et parallax ; tokens ; états ; verrouillage) (`feat/t115-reglages`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `SettingsSummariesTest` (3 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-115 verrouillage VE1 et AOD VE2 : pastilles (batterie, réveil dans la journée ou plus loin, état), dispositions stockées (inconnues : celles d'avant), couche de chaque pixel et traits de niveau aux frontières (`feat/t115-verrouillage`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `LockPillsTest` (4 tests), `ContourLinesTest` (2), `SettingsSummariesTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-118 profondeur Depth Anything 3 avec repli MiDaS : choix du modèle (mémoire, échec), modèle en place, score ramené à MiDaS, entrée en [0, 1], sens de la sortie, rééchantillonnage 518 → 256, formes de sortie, entrée d'un zip gardée (taille, entrée absente), abandon après deux échecs de suite et nouvel essai à la version suivante (`feat/t118-profondeur`). Modèle lui-même vérifié sur PC avec LiteRT 2.4.1 (entrée `[1, 518, 518, 3]`, sortie `[1, 518, 518, 1]`, ciel plus loin que le sol sur deux paysages, 1 041 ms contre 142 ms pour MiDaS sur le même CPU) et ses opérateurs comparés à ceux de TFLite 2.16.1 | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `DepthModelsTest` (7 tests), `ModelDownloaderTest`, `MidasTensorsTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-114 éditeur de Screen States EE1 à EE3 : frise de la journée (priorité, égalité au premier id, créneaux après minuit, journée entière, groupes OU planifiés, états en direct), essai de 30 s (retour à l'accueil seul, retour à l'état choisi même après deux essais, arrêt, changement pendant l'essai, état déjà affiché, commande de retour), enregistrer puis essayer, essai refusé (`feat/t114-editeur`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `DayTimelineTest` (6 tests), `StateTrialTest` (5), `ScreenStateEditorTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-115 widgets SW1 et SW2 : tailles proposées (celles du widget ou courantes, limites, grille, plus petites d'abord), place gardée (coin haut gauche, recul au bord), place libre, style propre lu depuis les réglages, taille des aperçus (`feat/t115-widgets`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `WidgetTuneTest` (5 tests), `WidgetPickerCatalogTest` et toute la suite ; lint sans erreur ; aucun avertissement `w:` |

Non vérifié : le rendu sur appareil (R-80, R-82, R-83, R-84).

## 2026-12-02 — jalon Style Matrice (`milestone/style-matrice`)

| Vérification | Commande | Résultat |
|---|---|---|
| T-106 style Matrice : réglages (valeurs par défaut, accent rouge, police à points, icônes monochromes), surfaces, cartes, polices, trame de points (`feat/t106-style-matrice`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `LauncherLookTest` (6 tests), `PhasmaThemeSettingsTest` (8), `ThemeSettingsRepositoryTest` (7) et toute la suite ; rendu non vu (pas d'appareil, R-74) |
| T-107 icônes monochromes : choix du dessin, place de la couche monochrome (`feat/t107-icones-monochromes`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `MonochromeIconsTest` (3 tests) et toute la suite ; rendu non vu (R-75) |
| T-108 grands dossiers : grille, case du reste, appui sous le doigt (RTL compris), bascule 1 case ↔ 2 × 2 (`feat/t108-grands-dossiers`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `LargeFoldersTest` (9 tests) et toute la suite ; gestes et rendu non vus (R-76) |
| Fin du jalon : CI de #103, #104, #105 (`Build, tests, lint`), version 0.12.0 (versionCode 12), synchronisation de `milestone/widgets-base` (#102) | CI « Build, tests, lint » : `./gradlew :app:assembleDebug`, `:app:test`, `:app:lintDebug`, tests instrumentés compilés, release | Vert ; revue Claude « prêt à fusionner » sur #104 et #105, un point sur #103 (largeur de l'horloge) traité par argument (Doto à chasse fixe 0,6 em) |

Non vérifié : tout le rendu sur appareil (R-74 à R-76), aucun appareil ni émulateur disponible.

## 2026-12-02 — jalon Widgets de base (`milestone/widgets-base`)

Build local possible dans ce worktree (Linux, JDK 21, Gradle 8.11.1 du wrapper).

| Vérification | Commande | Résultat |
|---|---|---|
| T-90 widgets de base : logique des horloges, chronomètre, minuteur, compte à rebours, horloges du monde, lune, réveil, batterie, réglages par widget (`feat/t90-widgets-base`) | `./gradlew :app:testDebugUnitTest` puis `./gradlew :app:lintDebug` | Vert : `TimeWidgetsLogicTest` (13 tests), `OfficialSettingsTest` (8), `OfficialWidgetsTest` et toute la suite passent ; lint sans erreur ; `compileDebugKotlin --rerun` sans avertissement `w:` |
| T-91 météo : parseur Open-Meteo, codes WMO, pluie des deux heures, réglage du lieu, client (cache 15 min, erreurs HTTP, recherche en français) (`feat/t91-meteo`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `WeatherTest` (8 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-92 santé : base du podomètre (jour, redémarrage), formats, objectif, barres de la semaine ; compilation avec Health Connect 1.1.0-beta01 (`feat/t92-sante`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `HealthLogicTest` (7 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-93 agenda : règles (mots-clés sans accents, journées entières, prochains événements), condition « Agenda » (codec, fenêtre, formulaire), évaluateur de bout en bout avec un agenda factice (`feat/t93-calendrier`) | `./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin` | Vert : `CalendarTriggerTest` (7 tests) et toute la suite (dont `ScreenStateTriggerEvaluatorTest`, `TriggerDecisionsTest`) ; lint sans erreur ; aucun avertissement `w:` |
| T-94 F1 sans compte : parseur Jolpica (pilotes, prochain GP, dernier GP), formats, noms en français, client (cache 30 min, erreur 429) (`feat/t94-f1-classements`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `JolpicaTest` (6 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-95 F1 TV : extraction du jeton (cookie, jeton OAuth, jeton seul), trames SignalR et topics compressés, fusion des mises à jour, modèle (ordre, écarts, secteurs, pneus, points provisoires, début du tour), fenêtre de connexion, négociation + WebSocket contre un serveur factice (`feat/t95-f1-direct`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `F1LiveTest` (10 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-96 GitHub et T-97 Claude : parseur GraphQL et REST, requête, client (jeton, cache, 401, sans jeton), statut d'un dépôt, réglage du dépôt, liens Claude (`feat/t96-github-claude`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `GitHubTest` (8 tests) et toute la suite ; lint sans erreur ; aucun avertissement `w:` |
| T-98 onglet « PHASMA » en tuiles par catégorie (`feat/t98-selecteur-categories`) ; CI de la pile complète T-90 à T-97 | `./gradlew :app:testDebugUnitTest :app:lintDebug` ; CI « Build, tests, lint » lancée à la main (panne des déclencheurs GitHub), run 46936505178 sur `feat/t96-github-claude` | Vert : `WidgetPickerCatalogTest` ; CI verte, 0 avertissement `w:`, APK `phasma-debug-apk` produit |
| Revue Claude de #90 : compte à rebours passé en jours calendaires, durée du plus ancien tour au-delà de 99 tours, minuteur lancé seulement si l'horloge a pris le minuteur (tests rouges puis verts) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `TimeWidgetsLogicTest` (`a past countdown counts calendar days…`, `beyond the lap limit…`) |
| T-99 champs des widgets officiels pour les conditions : valeurs déclarées, comparaison par les opérateurs, F1 (séance en cours, week-end), agenda, GitHub, compte à rebours, cadence (`feat/t99-conditions-widgets`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `OfficialFieldsTest` (5 tests) et toute la suite ; graphe Hilt compilé ; lint sans erreur |
| Revue de #97 : champs périmés vidés (test rouge puis vert), verrou GitHub limité au cache, WebView F1 en https formula1.com seulement et sans cookies tiers, retrait de la permission Agenda journalisé | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `OfficialFieldsTest` (`stale fields are dropped…`), `GitHubTest` |
| Suivi de la revue de #97 : dépôt GitHub `.` / `..` refusé, jeton F1 TV refusé (401 / 403) = « jeton refusé » sans nouvel essai jusqu'à un nouveau jeton ou un « Tester le direct » réussi (revue de #98), connexion F1 par Google / Apple notée dans R-65 (`fix/revue-97`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `GitHubTest`, `F1LiveTest` (`a refused token is reported`, `a refused token is not tried again…`) |
| T-100 à T-103 : plus d'indication sous la barre d'édition ; conditions typées (oui/non, nombre, liste), plusieurs conditions en ET / OU (codec, signal, formulaire, erreurs par carte), agendas choisis (`feat/t100-conditions`) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `MultiConditionsTest` (7 tests) et toute la suite (1057 tests) ; lint sans erreur |
| T-104 page de gauche d'un état en grille : index de la page du nom distinct de toutes les pages d'état (`feat/t104-page-gauche`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `StatePagesTest` et toute la suite ; lint sans erreur |
| T-105 passe UI/UX : compilation, recherche du sélecteur testée (`feat/t105-ui-ux`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Vert : `WidgetPickerCatalogTest` (`PHASMA tab search…`) et toute la suite ; lint sans erreur ; rendu non vu (R-73) |
| Fin du jalon : CI de la tête du jalon après #99 (`feat/t105-ui-ux`, run 46984324630), version 0.11.0 (versionCode 11) | CI « Build, tests, lint » : `./gradlew :app:assembleDebug`, `:app:test`, `:app:lintDebug`, tests instrumentés compilés, release | Vert, 0 avertissement `w:` ; revue Claude « prêt à fusionner » sur #90, #97, #98, #99 |
| Revue de #101 : un jeton F1 TV trouvé mais non enregistré n'affiche plus « Connecté » (`fix/revue-101`, test rouge puis vert) | `./gradlew :app:testDebugUnitTest :app:lintDebug` | Vert : `F1LiveTest` (`a sign-in whose token could not be saved…`) |
| Fusion dans `dev` des jalons Widgets de base (#101) et Style Matrice (#107), avec l'accord de Timothe du 2026-12-03 malgré la règle « jalon précédent sur `main` » : une seule version v0.12.0 vers `main` | Clone propre de `dev` (28f98c0) : `./gradlew :app:assembleDebug :app:test :app:lintDebug` | BUILD SUCCESSFUL (7 min 31 s), APK debug produit ; 3 avertissements `w:` « Condition is always… » dans `HomeAppsPage.kt` (T-108, tests de nullité redondants), retirés dans la PR de préparation : `:app:compileDebugKotlin` sans `w:` |

Non vérifié : l'affichage et les gestes des widgets sur appareil (recettes R-60 à R-68, R-70 à R-73), la sonnerie du minuteur par l'horloge du téléphone, la demande de position, toute lecture Health Connect, la connexion F1 TV réelle.

## 2026-12-02 — jalon Retours v0.10 (`milestone/retours-v0.10`, Q-38)

Build local disponible (Linux, JDK 21, Gradle 8.11.1, `sdk.dir` corrigé dans `local.properties`) ; la CI fait foi pour la fusion.

| Vérification | Commande | Résultat |
|---|---|---|
| T-83 corrections v0.10 : dossier ouvert au lieu de sa première app, Retour dans le tiroir, couches redessinées sur un widget alignées (`fix/retours-v010-bugs`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 953 tests, 0 échec, dont `DrawerModeTest` (Retour) et `DepthPlacementTest` (3) ; aucun avertissement Kotlin (`w:`) ; lint 0 erreur, 74 avertissements. Affichage non vérifié sur appareil (R-51). |
| T-84 édition de l'accueil : bouton « Supprimer la page » conditionnel, zone « Retirer », barre d'icônes sous le widget, voisins poussés (`feat/t84-edition-accueil`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 966 tests, 0 échec, dont `GridPushTest` (6), `HomeAppsRepositoryTest` (+3 : app agrandie, widget déplacé, écriture ratée sans effet), `HomePagesTest`, `DragGeometryTest`, `WidgetActionBarPlacementTest` (2) ; aucun avertissement Kotlin ; lint 0 erreur, 74 avertissements. Affichage non vérifié sur appareil (R-52). |
| T-85 tiroir : tuiles 2 × 2 (trois grandes apps qu'on lance ou glisse, le reste), bords lumineux pendant un glisser, délais 250 / 600 ms, barre de recherche, insets, état vide (`feat/t85-tiroir-categories`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 967 tests, 0 échec, dont `CategoryTileLayoutTest` (3, remplace `CategoryPreviewLayoutTest`) et `DragEdgeHintsTest` (4) ; aucun avertissement Kotlin ; lint 0 erreur, 74 avertissements. Affichage non vérifié sur appareil (R-53). |
| T-86 Screen States : toutes les pages propres à l'état actif (ajout « + », suppression d'une page vide), nom et boutons de la page de l'état aimantés aux cases de la grille, quatre styles de boutons (`feat/t86-pages-screen-states`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 973 tests, 0 échec, dont `StatePagesTest` (+3 : pages et boutons stockés, indices des pages, aimantation), `StatePageStoreTest` (+1), `HomeAppsRepositoryTest` (+1 : page vide supprimée, pages suivantes décalées), `HomePagesTest` (+1) ; aucun avertissement Kotlin ; lint 0 erreur, 74 avertissements. Affichage non vérifié sur appareil (R-54). |
| T-87 polish UI d'après l'audit (`docs/AUDIT_UI.md`) : formes Material, launcher en thème sombre, contour de sélection commun, ombre des noms, haptique, app soulevée, icônes de la barre d'édition, poignée 48 dp, dialogue de suppression, feuilles des états (`chore/t87-polish-ui`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 973 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, 74 avertissements. Rendu non vérifié sur appareil (R-55). |

## 2026-12-02 — jalon Retours accueil (`milestone/retours-accueil`, Q-37)

Pas de build local dans l'environnement de travail (dépôt Google Maven injoignable) : la CI (`.github/workflows/ci.yml`) fait foi.

| Vérification | Commande | Résultat |
|---|---|---|
| T-80 barre d'édition à quatre boutons, validation par appui, page créée gardée (PR #74, `fix/t80-edition-simplifiee`, 8c60a4b) | CI « Build, tests, lint », run 46818871225 : `./gradlew :app:assembleDebug`, `:app:test`, `:app:lintDebug`, puis tests instrumentés compilés et release | Vert (BUILD SUCCESSFUL à chaque étape), aucun avertissement Kotlin (`w:`) dans le journal ; `HomeEditActionsTest` et `NavigationAxisTest` (clé de la page « + ») passent ; revue Claude « prêt à fusionner ». |
| T-77 tiroir par catégories avec aperçus (PR #76, `feat/t77-tiroir-categories`, b6c799a) | CI « Build, tests, lint », run 46823498765 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `CategoryPreviewLayoutTest` passe ; revue Claude « prêt à fusionner » (couleur du thème et conditions toujours vraies corrigées avant fusion). |
| T-78 glisser-déposer des apps (PR #77, `feat/t78-glisser-deposer`, 6c5cb36) | CI « Build, tests, lint », run 46825698127 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `DragGeometryTest`, `DockAppsTest`, `DrawerModeTest`, `AppDrawerFilterTest`, `HomeAppsRepositoryTest` (`addAt`) passent ; revue Claude « prêt à fusionner » après corrections (annulation du geste, état du tiroir sauvegardé, dépôt sur une place prise). |
| T-79 dossiers d'apps (PR #78, `feat/t79-dossiers`, 8cd9650) | CI « Build, tests, lint », run 46826833997 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `HomeFoldersTest`, `HomeAppsRepositoryTest` (dossiers), `DragGeometryTest` (`pinnedIdAt`) passent ; revue Claude « prêt à fusionner ». |
| T-81 page d'état comme une page normale, page de nom à gauche (titre déplaçable et restylable, boutons changer/quitter) (PR #79, `feat/t81-pages-etat`, b868ac9) | CI « Build, tests, lint », run 46828844182 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `StatePagesTest`, `StatePageStoreTest` (verrou partagé avec `ScreenStateRepository.save`), `HomeAppsRepositoryTest` (pages d'état données seulement) passent ; revue Claude « prêt à fusionner ». |
| T-82 widgets d'un état à leur cadence (ceux de sa page), « Widgets affichés » retiré, éditeur d'états revu (PR #81, `feat/t82-widgets-etat`, 5cd3cb1) | CI « Build, tests, lint », run 46829969229 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `StatePagesTest` (`pageWidgetOrder`, `effectiveWidgetIds`), `ScreenStateFormTest` (couleur, anciens widgets gardés) passent ; revue Claude « prêt à fusionner ». Lecture en base des widgets effectifs testée ensuite (`ScreenStateWidgetsTest`, PR de suivi). |
| T-82 suivi : widgets effectifs lus en base (PR #83, `chore/t82-suivi`, a66331b) | CI « Build, tests, lint », run 46831315546 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `ScreenStateWidgetsTest` (état sans page, page qui change ou se vide, seuls les widgets JSON) passe ; revue Claude « prêt à fusionner ». |
| Revue du jalon v0.5 (#53) : copie de page sous `WidgetPlacementLock` (T-50), transition illisible (T-16), badges écrits un par un (T-48), widgets gardés si illisibles (éditeur), message d'activation (T-50) (PR #84, `fix/revue-v05`, 54107a2) | CI « Build, tests, lint », run 46832480605 : mêmes commandes | Vert, aucun avertissement Kotlin (`w:`) ; `DefaultStateRepositoryTest`, `PageTransitionSettingsTest`, `SuspendedBadgesTest`, `ScreenStateEditorTest` (nouveaux cas) passent ; revue Claude « prêt à fusionner ». |

Non vérifié : tout l'affichage sur appareil (recettes R-45 à R-50, aucun appareil branché).

## 2026-12-02 — revue de code par Claude (remplace CodeRabbit)

| Vérification | Commande | Résultat |
|---|---|---|
| Revue automatique d'une PR | PR #73, workflow `Revue Claude` (`.github/workflows/claude-review.yml`), runs 46801913509 (annulé par le push suivant, comme prévu) et 46801966767 | Run 46801966767 vert ; commentaire de synthèse « Revue Claude » publié par `github-actions[bot]` sur la PR #73. Même workflow vérifié sur phasma-linux #5 (runs 46801779779 et 46801963256, deux synthèses publiées). |

Non vérifié : `@claude` dans un commentaire (job `mention`) ; dans la conversation d'une PR il ne marchera qu'une fois le workflow sur `main`.

## 2026-11-30 — inventaire initial (Linux, JDK 21, Gradle 8.11.1, SDK Android Platform 35 / Build-Tools 34)

| Vérification | Commande | Résultat |
|---|---|---|
| Build debug de `main` (9ea8551) | `./gradlew :app:assembleDebug` dans un clone propre | BUILD SUCCESSFUL ; 4 avertissements Kotlin de dépréciation (`MasterKeys`, `EncryptedSharedPreferences.create` dans `core/di/SecurityModule.kt`) |
| Tests JVM | `./gradlew :app:test` | Réussi mais **aucun test** (`testDebugUnitTest NO-SOURCE`) |
| Lint de `main` | `./gradlew :app:lintDebug` | **Échec** : 2 erreurs (`MissingSuperCall` dans `LauncherActivity.onBackPressed`, `ProtectedPermissions` sur `BIND_APPWIDGET`), 73 avertissements dont 51 `GradleDependency` |
| Lint après `fix/lint-erreurs` | `./gradlew :app:assembleDebug :app:lintDebug :app:test` | BUILD SUCCESSFUL, 0 erreur lint |

Aucune fonctionnalité n'est encore prouvée sur appareil : aucun appareil n'était branché (`adb devices` vide). Le statut fonction par fonction viendra de l'audit (`FEATURES.md`).

## 2026-11-30 — carte de profondeur (T-29)

| Vérification | Commande | Résultat |
|---|---|---|
| Sérialisation de la carte de profondeur | `./gradlew :app:testDebugUnitTest` | `DepthMapCodecTest` : 4 tests, 0 échec (4 octets par Float, little-endian, aller-retour sur 256×256). Avant correction : 3 tests sur 3 en échec. |
| Build + lint de `feat/v0.3-profondeur` | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | BUILD SUCCESSFUL, plus d'avertissement « shadowed by a member » |

## 2026-11-30 — parseur de widgets JSON (T-36)

| Vérification | Commande | Résultat |
|---|---|---|
| Parseur schéma v1 | `./gradlew :app:testDebugUnitTest` | `JsonWidgetParserTest` : 6 tests, 0 échec (avant correction : 3 échecs — `method` nul au lieu de `"GET"`, NPE et JsonSyntaxException au lieu d'IllegalArgumentException) |
| Build release minifié | `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL ; `mapping.txt` confirme que les champs lus par Gson ne sont pas renommés. Le parsing en release n'est pas testé à l'exécution (appareil requis). |

## 2026-11-30 — stockage chiffré des tokens (T-34)

| Vérification | Commande | Résultat |
|---|---|---|
| Chiffrement, stockage et migration | `./gradlew :app:testDebugUnitTest` | 154 tests, 0 échec, dont `AesGcmSecretCipherTest` 4 (format IV 12 octets + texte chiffré + tag, IV neuf à chaque chiffrement, altération / autre nom / autre clé refusés), `PreferencesSecretStoreTest` 4, `LegacyTokenMigrationTest` 10 (idempotence, échec de lecture, d'écriture partielle, de vérification et de suppression : ancien fichier gardé, aucun token dans le résultat) — clé AES logicielle sur JVM |
| Build + lint de `chore/t34-chiffrement-tokens` | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL, **0 avertissement Kotlin** (les 4 dépréciations `security-crypto` ont disparu), lint 0 erreur. Keystore réel et migration réelle non vérifiés (appareil requis, recette R-17) |

## 2026-11-30 — pont des widgets SDK (T-39)

| Vérification | Commande | Résultat |
|---|---|---|
| Signature, machine d'états du bind, liste d'autorisation, filtrage des réponses | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 172 tests, 0 échec, dont `SdkSignaturePolicyTest` (14), `SdkBindingMachineTest` (15), `SdkAllowlistRepositoryTest` (4), `SdkReplyFieldsTest` (3) ; 0 erreur lint, aucun nouvel avertissement Kotlin. Bind réel, `Messenger` et lecture des certificats jamais exécutés (aucun APK SDK, aucun appareil). |
| Remarques CodeRabbit #29 (erreur de vérification, contournement à la reconnexion) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 184 tests, 0 échec. `SdkAccessCheckTest` : 2 échecs sur 5 avant correction. `SdkBindingMachineTest` : le scénario « révocation → onServiceDisconnected → onServiceConnected » échouait (canal rouvert sans vérification) avant correction, 22 tests verts après. 0 erreur lint. |
| 2ᵉ revue CodeRabbit #29 (révocation pendant une vérification, surveillance arrêtée après une erreur) + fusion de `milestone/v0.4` (#30) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 210 tests, 0 échec ; 0 erreur lint, aucun avertissement Kotlin. Avant correction : 2 échecs dans `SdkBindingMachineTest`, 1 dans `SdkAllowlistWatchTest`. |

## 2026-12-01 — pages d'accueil personnalisables (T-69, `feat/t69-pages-accueil`)

| Vérification | Commande | Résultat |
|---|---|---|
| Logique, dépôt et migration | `./gradlew :app:testDebugUnitTest` | 205 tests, 0 échec, dont `HomeAppGridTest` 12 (première cellule libre, page courante puis suivantes, aimantation, réduction du nombre de pages sans perte ou refusée, apps désinstallées), `HomeAppsRepositoryTest` 8 (DAO factice avec index unique, DataStore réel, ajouts concurrents sans collision), `MigrationsTest` 4 (2 → 3 : schéma exporté, widgets conservés, deux apps refusées dans une même cellule) |
| Build + lint | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain --rerun-tasks` | BUILD SUCCESSFUL, aucun avertissement Kotlin, lint 0 erreur et aucun nouvel avertissement dans les fichiers touchés. UI, récepteur de paquets et migration sur Room réel non vérifiés (appareil requis, recette R-19, `MigrationInstrumentedTest.migrate2To3`) |
| Revue CodeRabbit #33 + fusion de `milestone/v0.4` (#29, #32) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 260 tests, 0 échec, dont `HomeAppGridTest` 14 (un relâchement d'annulation ne lance pas l'app : échouait avant correction) et `HomeAppsRepositoryTest` 9 (un widget ajouté pendant la réduction des pages : échouait avant la prise de `WidgetPlacementLock`) ; aucun avertissement Kotlin, lint 0 erreur |


## 2026-12-01 — revue CodeRabbit de la PR de jalon #36 (`fix/revue-v0.4`)

| Vérification | Commande | Résultat |
|---|---|---|
| Corrections de la revue : test rouge en commit séparé pour les bugs listés ci-contre ; corrigés sans test rouge préalable : conservation des activités désactivées, annulation du glisser des apps, nettoyage des rendus du pont SDK | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 291 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Tests rouges avant correction : `JsonWidgetImporterTest` (token existant vers une nouvelle origine, hauteur avec `full` inconnu, copie gardée si la base est illisible), `WidgetDataFetcherTest` (token envoyé à un autre hôte dès la première requête, noms d'en-têtes), `WidgetDataRefresherTest` (ligne `widget_data` recréée), `LegacyTokenMigrationTest` (token retiré qui revient), `HomeAppGridTest` (relâchement au-delà du seuil de mouvement, commit `bb6e470` ; l'annulation du glisser n'a pas eu de test rouge), `HomeAppsRepositoryTest` (IOException de DataStore, widget ajouté sur une page retirée), `SystemWidgetPlacementTest` (taille minimale réduite). Nouveaux : `TokenOriginsTest` 5. Dialogue de confirmation, gestes, désactivation d'app et pont SDK non vérifiés sur appareil (R-13, R-19, GAPS). |
| Revue CodeRabbit de #37 (userinfo dans l'URL, CWE-346 ; pont SDK déconnecté) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 294 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Tests rouges en commit séparé (`TokenOriginsTest`, `WidgetDataFetcherTest` : la requête partait vers l'hôte placé avant le `@`) ; pont SDK corrigé sans test rouge préalable (règles `needsIdleRecheck` / `keepsRenders` testées après coup). |

## 2026-12-01 — widgets entre les couches de profondeur (T-30, `feat/t30-widgets-profondeur`)

| Vérification | Commande | Résultat |
|---|---|---|
| Logique de profondeur et enregistrement | `./gradlew :app:testDebugUnitTest` | `WidgetDepthTest` 9 (ordre de dessin, profondeur bornée au nombre de couches, facteur de parallax, choix proposés, géométrie des couches), `SystemWidgetRepositoryTest` 11 dont 3 nouveaux. Test rouge en commit séparé (`0a533a1`) : un déplacement depuis une copie périmée réécrivait l'ancienne profondeur |
| Build + tests + lint | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 306 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun nouvel avertissement (79 avant et après). Rendu, gestes et parallax non vérifiés sur appareil (recette R-22, GAPS) |

## 2026-11-30 — moteur des Screen States (T-41, T-45, T-51, T-52, `feat/t41-moteur-screen-states`)

| Vérification | Commande | Résultat |
|---|---|---|
| Migration v3 → v4 et moteur | `./gradlew :app:testDebugUnitTest` | 347 tests, 0 échec, dont `MigrationsTest` 5 (schéma v4 identique à l'export, ordre de la pile conservé), `ScreenStateMachineTest` 10, `ScreenStateManagerTest` 8 (pile persistée et relue par un nouveau gestionnaire, écriture ratée = rien de publié), `TriggerConditionsTest` 11, `StateTriggerCodecTest` 4, `TriggerDecisionsTest` 11, `ScreenStateTriggerEvaluatorTest` 5 (anti-rebond, priorité, `eventStillActive`, boucle sur les `Flow`), `DefaultStateRepositoryTest` 5, `ScreenStateModelTest` 3 — DAO factices, horloge fixe |
| Build + lint | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL, aucun avertissement Kotlin, lint 0 erreur. Non vérifiés : `migrate3To4` instrumenté et démarrage sur téléphone (recette R-21) ; aucun comportement visible (pas d'UI) |
| Revue CodeRabbit de #41 (7 remarques) et fusion de `milestone/v0.5` (#40) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL, 366 tests, 0 échec (nouveaux : position après suppressions, `switchTo` concurrents, lecture ratée après écriture de la pile, changement d'heure pendant l'anti-rebond, déclencheur modifié, commande sur un ancien instantané, `IfActive`), aucun avertissement Kotlin, lint 0 erreur, build release OK. Chaque test a d'abord échoué (commit séparé). Atomicité des transactions Default State non testable sur JVM (Room) |


## 2026-12-01 — finitions de l'accueil (T-13, T-15, T-16, `feat/t16-finitions-accueil`)

| Vérification | Commande | Résultat |
|---|---|---|
| Indicateur, transitions, zones, préférence | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 314 tests, 0 échec, dont `PageIndicatorMathTest` 5, `PageTransitionTest` 6, `GestureZoneHandlerTest` 5, `PageTransitionSettingsTest` 3 (DataStore réel) ; aucun avertissement Kotlin ; lint 0 erreur. UI non vérifiée sur appareil (R-23) ; menu Screen State absent (GAPS, T-47) |
| Revue CodeRabbit #39 (Fondu en RTL, échec d'écriture DataStore) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 316 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur. Test rouge en commit séparé : `PageTransitionTest` (translation du Fondu non inversée en RTL). `PageTransitionSettingsTest` : une écriture qui échoue renvoie `false` sans exception (message « Transition non enregistrée » côté `HomeViewModel`), une annulation est relancée. RTL non vérifié sur appareil |
| Fusion de `milestone/v0.5` (#40, widgets entre les couches) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 328 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur. Conflit de `HomeScreen.kt` résolu en gardant `depthScene` et `pageTransition` ; interaction Profondeur × widgets derrière une couche notée dans GAPS |

## 2026-12-01 — navigation et pages des Screen States (T-43, T-44, T-47, T-48, `feat/t43-navigation-screen-states`)

| Vérification | Commande | Résultat |
|---|---|---|
| Axe, badge, menu, moteur de navigation, widgets compacts | `./gradlew clean` puis `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 404 tests, 0 échec, dont `NavigationAxisTest` 6, `SuspendedBadgesTest` 4, `NavigationEngineTest` 3 (passe par `ScreenStateManager`, pile persistée), `ScreenStateMenuTest` 2, `JsonWidgetDisplayTest` 10 (+1 compact) ; aucun avertissement Kotlin ; lint 0 erreur |
| Récepteur de test réservé au debug | `aapt2 dump xmltree app-debug.apk --file AndroidManifest.xml` | `ScreenStateDebugReceiver` exporté, protégé par `android.permission.DUMP` ; absent de `src/main` (pas dans la release) |
| Revue CodeRabbit de #42 (5 remarques : défilement interrompu, menu après fin d'état, axe périmé après Réactiver, erreur d'écriture, recette) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 412 tests, 0 échec, dont `ScrollRequestsTest` 3, `ScreenStateActionsTest` 3, `ScreenStateMenuTest` 3, `NavigationEngineTest` 4 ; aucun avertissement Kotlin ; lint 0 erreur |

Non vérifié : tout ce qui est visible (pager, pages, menu, badge, vibration) ; aucun appareil branché. Recette R-24.

## 2026-12-01 — éditeur de Screen States, Default States, transitions, lock screen (T-42 / T-46 / T-49 / T-50, `feat/t50-editeur-default-states`)

| Vérification | Commande | Résultat |
|---|---|---|
| Migration v4 → v5, formulaire, surfaces, changement de Default State | `./gradlew :app:testDebugUnitTest` | 417 tests, 0 échec, dont `MigrationsTest` 9 (schéma v5 identique à l'export ; « Principal » créé et reçoit les apps ; Default States existants gardés, apps à l'actif ; premier activé s'il n'y en a pas ; `badgePending` à 0), `ScreenStateFormTest` 11 (messages de validation, formulaire ↔ `StateTrigger` ↔ JSON pour les 4 types, réglages conservés, `screenStateTrigger`), `DefaultStateSwitchTest` 5, `SurfaceStatesTest` 4, `JsonWidgetCompactTest` 3, `DefaultStateNamesTest` 1, `SuspendedBadgeTest` 1 |
| Build + lint | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL, aucun avertissement Kotlin, lint 0 erreur, aucun nouvel avertissement (le `ModifierParameter` restant est celui de `Dock`, déjà là). Non vérifiés : UI et migration sur appareil (recette R-25, `migrate4To5`) |
| Revue CodeRabbit de #43 (11 remarques) et fusion de `milestone/v0.5` | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL, 424 tests, 0 échec, aucun avertissement Kotlin, lint 0 erreur (79 avertissements, comme avant), build release OK. Tests d'abord rouges (commits séparés) : `DefaultStateSwitchTest` (app orpheline), `ScreenStateEditorTest` 4 (widgets non encore lus, double sauvegarde, session du formulaire, erreurs d'activation), `ScreenStateWidgetsTest` 2 (widget supprimé, erreur de lecture). Sans test JVM : accessibilité de l'indicateur (TalkBack, clavier), collecte liée au cycle de vie du lock screen, erreur de changement de Default State (ViewModel) |
| Fusion de `milestone/v0.5` (#42 navigation) dans #43 | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL, 446 tests, 0 échec, aucun avertissement Kotlin, lint 0 erreur (78 avertissements), build release OK. Conflits : `ScreenStatesModule` (les trois tâches de démarrage gardées), docs (Q-19 avant Q-20, R-24 avant R-25). La couche `ActiveScreenStateLayer` (doublon de la page d'état de #42) est retirée, `JsonWidgetCompact` remplacé par `JsonWidgetDisplay.compactFields`. Badge persisté : `NavigationEngineTest` « a badge not seen yet survives a restart » d'abord rouge |

## 2026-12-01 — accueil après la recette v0.4 (`fix/v04-pages-edition`, Q-21, R-26)

| Vérification | Commande | Résultat |
|---|---|---|
| Logique des pages et des gestes | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 316 tests, 0 échec, dont `HomePagesTest` 14 (page « + » après la dernière en mode édition seulement, pas au-delà de 9 ; suppression sans confirmation si vide, confirmation avec « déplacer » seulement si les apps tiennent ; déplacement sans perte ni deux apps par cellule ; refus si widgets, page unique ou hors limites ; renumérotation des pages suivantes et de leurs widgets), `GestureZoneHandlerTest` 3 (tiroir depuis tout l'écran, dock compris ; zone basse vers `onBottomZoneSwipeUp` seulement s'il est fourni), `HomeAppsRepositoryTest` +5 (ajout de page, suppression d'une page du milieu avec widgets renumérotés, retrait des apps, refus, réglage « Masquer le nom des apps » en DataStore réel). Aucun avertissement Kotlin ; lint 0 erreur, aucun nouvel avertissement (le seul dans `HomeScreen.kt`, `ModifierParameter` sur `Dock`, existait avant). UI non vérifiée sur appareil : recette R-26. |
| Revue CodeRabbit #45 (transaction unique apps + widgets, confirmation liée à l'état de la page) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 318 tests, 0 échec ; le test « une confirmation ne vise pas une autre page » échouait avant la correction (commit rouge séparé) ; l'annulation sur échec des widgets n'est testée qu'avec un DAO factice qui imite `@Transaction`. Aucun avertissement Kotlin, lint 0 erreur. |

## 2026-12-01 — sélecteur de widgets intégré et dock modifiable (T-31, T-05, Q-23, `fix/v04-selecteur-widgets-dock`)

| Vérification | Commande | Résultat |
|---|---|---|
| Regroupement et tri des widgets par app, taille, source d'aperçu, onglets visibles, `AddWidgetFlow.afterChoose` ; dock (ajout, retrait, ordre, limite de 5, valeur initiale, nettoyage, format stocké), disposition selon le nombre d'apps, DataStore réel | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 317 tests, 0 échec, dont `WidgetPickerCatalogTest` 9, `DockAppsTest` 6, `DockLayoutTest` 4, `DockSettingsTest` 4 ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Fenêtre du sélecteur, aperçus, gestes et menus du dock non vérifiés sur appareil (recette R-28, GAPS). |
| Revue CodeRabbit #46 (RTL, nom accessible, lecture DataStore en erreur, dock par défaut avant initialisation, indice affiché, aperçu pendant le chargement, R-28) + fusion de `origin/dev` (#44) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; 323 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Tests rouges en commit séparé : `DockLayoutTest` (RTL), `DockSettingsTest` (lecture en erreur, modification avant initialisation), `DockAppsTest` (indice affiché), `WidgetPickerCatalogTest` (aperçu pendant le chargement). Nom accessible sans icône : sans test JVM (recette R-28 étape 9). |
| Fusion de `origin/dev` (#45, mode édition : la barre remplace le dock en édition ; dock modifiable hors édition, Q-23) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; 347 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Non vérifié sur appareil (R-26, R-28). |

## 2026-12-01 — grille commune et redimensionnement par le coin (Q-10, Q-22, `fix/v04-grille-unifiee`)

| Vérification | Commande | Résultat |
|---|---|---|
| Grille commune, redimensionnement, migration 3 → 4 | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 317 tests, 0 échec, dont `WidgetGridTest` 13 (une page widgets + apps, priorité aux positions valides, débordement), `GridResizeTest` 5 (coin aimanté aux cellules, limites, carré des apps, Agrandir / Réduire), `WidgetSizingTest` 7 (tailles minimales depuis `minResize*` / `resizeMode`, échelle au-delà de `maxResize*`, minimum respecté, carte JSON, icône), `HomeAppGridTest` 22 (cellules des widgets bloquées, redimensionnement d'une app, réduction des pages autour des widgets), `HomeAppsRepositoryTest` 14 (apps autour des widgets, carré refusé sur une autre app), `SystemWidgetRepositoryTest` 9 (widget refusé sur une app), `MigrationsTest` 5 (3 → 4 : schéma exporté, décalage par page, widgets SDK ignorés, index unique recréé) ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement dans les fichiers touchés. Pas de test rouge préalable : changement de comportement demandé, pas un bug isolé. UI (poignée, mise à l'échelle, barre d'icônes, `updateAppWidgetSize`) et `MigrationInstrumentedTest.migrate3To4` non vérifiés (appareil requis, recette R-27). |
| Revue CodeRabbit #47 + fusion de `dev` (#44) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; 322 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur. Tests rouges avant correction : `HomeAppGridTest` (réduction des pages refusée alors que tout tenait en 1 × 1), `HomeAppsRepositoryTest` et `SystemWidgetRepositoryTest` (déplacement accepté puis élément dessiné ailleurs). Ajoutés avec leur correction : `GridResizeTest` (RTL), `WidgetSizingTest` (mesure à la taille transmise). Non testables sur JVM : z-index de la poignée, grille relue à la confirmation d'un import JSON (R-27). |
| Fusion de `origin/dev` (#45 mode édition, page « + », suppression de page, noms masquables ; #46 sélecteur de widgets, dock) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; 376 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur. La suppression de page passe par la grille commune (`HomePages.planDelete` avec la vraie grille et les widgets des pages restantes, tailles gardées si possible) : nouveau test `HomeAppsRepositoryTest` « deleting a page keeps the size of the apps… ». UI du mode édition sur la grille commune non vérifiée sur appareil (R-26, R-27). |

## 2026-12-01 — fusion de `dev` (#44 à #47) dans le jalon v0.5 (`chore/sync-dev-v0.5`)

| Vérification | Commande | Résultat |
|---|---|---|
| Migrations renumérotées (v4 de `dev` prioritaire ; Screen States 4 → 5, Default States 5 → 6, base v6) | `./gradlew :app:testDebugUnitTest` | 529 tests, 0 échec, dont `MigrationsTest` 13 (chaque étape = schéma exporté, chaîne 1 → 6 = `6.json`, chaînes 3 → 6 et 4 → 6 avec lignes et tailles, 5 → 6 garde `spanX` / `spanY`), `NavigationAxisTest` 7 (plus de « Toutes les apps », page « + » en mode édition), `HomeAppsRepositoryTest` 25 (dont suppression de page et réduction pour tous les Default States) |
| Build complet | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; aucun avertissement Kotlin (recompilation `--rerun-tasks` de main, tests JVM et tests instrumentés) ; lint 0 erreur, 77 avertissements ; release OK. `4.json` identique à `dev`, `5.json` / `6.json` générés par KSP |

Non vérifié : tout l'affichage (aucun appareil branché), `MigrationInstrumentedTest` (compilé, non lancé). Recettes R-24 à R-27.

## 2026-12-01 — revue CodeRabbit complémentaire de la PR #48 sur le code de `dev` (`fix/v04-revue-complementaire`)

| Vérification | Commande | Résultat |
|---|---|---|
| Corrections de la revue #48 (dock en RTL et relecture après erreur, comptage des cellules libres, `addPage` sous verrou et `AddPageResult`, coordonnées stockées gardées par `deletePage`, barre d'édition étroite, carte de téléchargement, masquage des noms, ID de widget sur annulation, vue hôte unique, padding de la vue hôte, minimum accepté, aperçus hors thread principal) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 386 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement sur les fichiers touchés. Tests rouges avant correction (commits séparés) : `DockLayoutTest` (gauche / droite en RTL), `DockSettingsTest` (erreur passagère), `HomeAppGridTest` (cellule couverte deux fois), `HomeAppsRepositoryTest` (ajouts simultanés, coordonnées stockées, échec ≠ limite), `WidgetSizingTest` (minimum accepté, padding). Le reste (UI, ViewModel, vue hôte) est à vérifier sur appareil : R-29 |

## 2026-12-01 — fusion de `dev` (#49) dans le jalon v0.5 (`chore/sync-dev-v0.5-b`)

| Vérification | Commande | Résultat |
|---|---|---|
| Fusion (conflits `HomeAppsRepository`, `HomeEditMode`, docs) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain` | BUILD SUCCESSFUL ; 539 tests, 0 échec ; aucun avertissement Kotlin (recompilation `--rerun-tasks` de main, tests JVM et instrumentés) ; lint 0 erreur, 77 avertissements ; release OK. `addPage` (sous verrou, `AddPageResult`) et `deletePage` (cellules stockées gardées) de `dev` appliqués aux apps de tous les Default States ; profondeur T-30 gardée dans `HomeWidgetLayer`, `movableContentOf` de la vue hôte dans `SystemWidgetItem`. R-29 gardée avec son numéro |

Non vérifié : affichage sur appareil (recette R-29 et suivantes), tests instrumentés.

## 2026-12-01 — éditeur de widgets (T-75, `feat/t75-editeur-widgets`)

| Vérification | Commande | Résultat |
|---|---|---|
| Éditeur de widgets : arbre et jsonPath, brouillon ↔ config v1, « Tester », modification d'un widget existant, export sans token | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 564 tests, 0 échec, dont `JsonTreeTest` (7 : chemins `$.a.b[0].c`, clés spéciales `['a b']` / `["it's"]`, relecture de chaque chemin par `JsonPathExtractor`), `WidgetDraftsTest` (9 : config relue par `JsonWidgetParser`, ordre / style / vues, exemple Open-Meteo rouvert et modifié avec le même `id`, aucun token en clair dans l'export), `JsonWidgetImporterTest` (5 nouveaux : `replace` garde ID, page, position, taille, profondeur, change de fichier et supprime l'ancien ; échec = config inchangée), `WidgetDataFetcherTest` (4 nouveaux : `fetchBody`, token saisi envoyé sans être stocké, redirection vers une autre origine refusée, limite de taille) ; aucun avertissement Kotlin ; lint 0 erreur, 77 avertissements (aucun sur les fichiers touchés) |

Non vérifié : tout l'écran sur appareil (recette R-30), aucun appareil branché.

## 2026-12-01 — revue CodeRabbit de la PR #52 (éditeur de widgets, `feat/t75-editeur-widgets`)

| Vérification | Commande | Résultat |
|---|---|---|
| 11 remarques : limites de l'arbre avant parcours, tokens dans les noms d'en-têtes, valeur secrète jamais exportée, glisser sans retour arrière, statut « vérification… » d'un nouveau token, sessions, test invalidé par un changement de source, tokens et approbations liés à l'origine (éditeur et `fetchBody`), un fichier par export | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 576 tests, 0 échec (12 nouveaux : `FieldReorderTest`, `WidgetEditorStateTest`, 3 dans `WidgetDraftsTest`, 1 dans `WidgetDataFetcherTest`, rouges avant correction sauf un) ; aucun avertissement Kotlin ; lint 0 erreur, 77 avertissements (aucun sur les fichiers touchés). `JsonTree` : pas de test de coût (comportement inchangé, couvert par `JsonTreeTest`) |

| Deuxième passage de la revue #52 : clé de source structurée (`SourceKey`), préfixe secret limité aux schémas connus | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 578 tests, 0 échec (2 rouges avant correction) ; aucun avertissement Kotlin ; lint 0 erreur, 77 avertissements |

## 2026-12-01 — polling temps réel (T-53, T-54, T-56, T-57, T-58, `feat/t53-polling-evenement`)

| Vérification | Commande | Résultat |
|---|---|---|
| Arbre de décision, règle « dû » (15 min minimum), boucle événement (temps virtuel, WakeLock compté), arrêt à la sortie de l'état, tour périodique qui saute les widgets non dus | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 602 tests, 0 échec, dont `PollingDecisionTest` 11, `EventPollingLoopTest` 5, `EventPollingFollowerTest` 6, `WidgetDataRefresherTest` 9 (+2) ; aucun avertissement Kotlin ; lint 0 erreur |
| Revue #54 (WakeLock en échec isolé) et mode événement explicite (Q-26.1) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 604 tests, 0 échec (tests rouges d'abord : `EventPollingLoopTest` WakeLock, `PollingDecisionTest` widget sans `eventIntervalSec`) ; aucun avertissement Kotlin ; lint 0 erreur |

Non vérifié : WakeLock réel, comportement en Doze, recette R-31 (aucun appareil branché).

## 2026-12-01 — client WebSocket des widgets JSON (T-55, `feat/t55-websocket`)

| Vérification | Commande | Résultat |
|---|---|---|
| `WidgetWebSocketClient` : messages reçus avec tokens résolus (URL et en-têtes), reconnexion après fermeture par le serveur et après poignée de main refusée, fermeture (1000) à l'annulation du collecteur, messages non JSON et binaires ignorés, message trop gros (1009 puis reconnexion), arrêt si le token est délié, refus d'un token lié à une autre origine, redirection non suivie, refus de `ws://`, de l'userinfo et d'un token dans l'hôte, backoff plafonné ; `WebSocketMessageValues` (mêmes `jsonPath` que le polling) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 593 tests, 0 échec, dont `WidgetWebSocketClientTest` (15, MockWebServer, passé 3 fois de suite) ; aucun avertissement Kotlin ; lint 0 erreur, 77 avertissements (aucun sur les fichiers touchés) |

Non vérifié : `wss://` réel et appareil ; rien n'appelle encore le client (lot d'intégration, GAPS). Choix en Q-27.

| Revue CodeRabbit de la PR #55 : ping (réseau perdu sans signal), pas d'annulation d'une fermeture déjà engagée, test de révocation sans course, jitter du backoff | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 595 tests, 0 échec (2 nouveaux, rouges avant correction : connexion muette détectée par ping puis rouverte, jitter) ; aucun avertissement Kotlin ; lint 0 erreur, 77 avertissements (aucun sur les fichiers touchés) |

## 2026-12-01 — WebSocket branché au mode événement (T-54, T-55, T-56, `feat/t54-websocket-integration`)

| Vérification | Commande | Résultat |
|---|---|---|
| Cible `WEBSOCKET` : `EventPollingLoop` lance `WebSocketEventSession` (faux client), chaque message écrit par `WidgetDataRefresher.applyMessage` (valeurs, `fetchedAt` = `lastAttemptAt`, avertissements dans `lastError`, anciennes valeurs gardées si le message est illisible, rien pour un widget supprimé), lu par `WidgetDataDao.observeAll` ; WakeLock tenu seulement pendant l'écriture ; repli sur la boucle à `eventIntervalSec` (refus, flux en erreur) ou veille sans intervalle ; socket fermé à la sortie de l'état (T-56) et rouvert à l'activation suivante ; journal sans valeur de token ; exemples de la recette R-32 | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 639 tests, 0 échec, dont `WebSocketEventSessionTest` 10, `EventPollingWebSocketTest` 4, `WidgetDataRefresherTest` 12 (+3), `PollingDecisionTest` 12 ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements (aucun sur les fichiers touchés) |
| Serveur de la recette joignable et sans abonnement | `wscat -c wss://data-stream.binance.vision/ws/btcusdt@miniTicker` (depuis le PC) | Un message JSON `24hrMiniTicker` par seconde (`"c"` = prix) ; `wss://echo.websocket.org` n'envoie qu'un accueil non JSON |
| Q-28 tranchée : repli après 3 connexions échouées d'affilée sans connexion ouverte (`Policy.maxConsecutiveFailures`, `ConnectionsFailed`), compte remis à zéro par une connexion ouverte, pas de réouverture avant la fin de l'état | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 642 tests, 0 échec (rouges d'abord : `WidgetWebSocketClientTest` « gives up after 3 failed connections in a row », `WebSocketEventSessionTest` « repeated failed connections… » ; `an opened connection resets the failure count` vert dès le départ, il fige le comportement existant) ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements (aucun sur les fichiers touchés) |
| Revue CodeRabbit #56 : session rouverte quand l'éditeur remplace la configuration (`watchWidget`, `SessionConfig.path`), écriture refusée pour un ancien fichier (`WidgetDao.upsertDataIfConfig`, `MessageWrite.CONFIG_CHANGED`), socket ouvert fermé quand le token ou son origine est retiré (vérification à chaque message) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 647 tests, 0 échec (5 rouges d'abord, commit 3646f11 : 3 dans `WebSocketEventSessionTest`, 1 dans `WidgetDataRefresherTest`, 1 dans `WidgetWebSocketClientTest`, ce dernier passé 3 fois de suite) ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements (aucun sur les fichiers touchés) |
| Revue #56 (point Trivial) : le repli relit l'`eventIntervalSec` courant du widget à la fin du socket (`EventPollingLoop` `fallbackOf`, `PollingDecision.fallbackTarget`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 649 tests, 0 échec (2 rouges d'abord, commit 4d14e07) ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements (aucun sur les fichiers touchés) |

Non vérifié : `wss://` réel depuis l'app, appareil, WakeLock réel, Doze (recette R-32). Choix de repli en Q-28.

## 2026-12-01 — AOD / économiseur d'écran (T-59, T-60, T-61, `feat/t59-aod`)

| Vérification | Commande | Résultat |
|---|---|---|
| Décalage anti-marquage pur (±8 dp, période 60 s, glissement 5 s, pas de saut, déterminisme) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.aod.*'` | `BurnInShiftTest` : 5 tests, 0 échec |
| Heure et date selon la locale (24 h / 12 h, fuseau, fr / en-US / de / es / ja / ru / uk / lt / kk sans l'année ni son mot, tic à la minute) | idem | `AodTimeFormatTest` : 4 tests, 0 échec (revue #60 : le cas ru / uk / lt / kk échouait avant la correction, « вторник, 1 декабря  г. ») |
| Choix des 2 widgets (état de l'AOD, sinon accueil en ordre de lecture, Q-30) et couches (`aod` n'importe ni `widgets` ni `screenstates`) | idem | `AodWidgetChoiceTest` : 5 tests, `AodLayeringTest` : 1 test, 0 échec |
| Cycle de vie du DreamService (attaché / rêve / arrêt / détaché, ViewModels effacés, appels hors ordre ignorés) | idem | `DreamHostOwnerTest` : 3 tests, 0 échec |
| Build, tests, lint | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 666 tests JVM, 0 échec ; 0 erreur lint ; aucun avertissement Kotlin (`w:`) |

Non vérifié : tout ce qui demande un appareil (sélection dans Réglages > Économiseur d'écran, lancement, rendu, heure à la minute, décalage réel) : recettes R-34 et R-35.

## 2026-12-01 — onboarding et écran de verrouillage (T-62, T-63, `feat/t63-onboarding`)
| Vérification | Commande | Résultat |
|---|---|---|
| Onboarding : ordre accueil par défaut → overlay → widgets → modèle MiDaS (sans Device Admin, Q-32), « Plus tard », étape accordée ailleurs sautée, reprise après arrêt, « pas encore accordé » au retour, résumé, relance ; progression en DataStore réel. Lock screen : mode activité par défaut, rien pendant un appel, déverrouillage par le keyguard système quand il est verrouillé, fermeture sur `USER_PRESENT` après un keyguard sécurisé seulement | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 670 tests, 0 échec, dont `OnboardingFlowTest` 13, `OnboardingSettingsTest` 3, `LockScreenPolicyTest` 5 ; aucun avertissement Kotlin ; lint 0 erreur, 75 avertissements (aucun sur les fichiers touchés) |
| Revue #61 : l'écran de verrouillage ne rallume plus l'écran (`turnScreenOn` retiré du manifeste et de `LockScreenActivity`, `showWhenLocked` gardé) ; état « keyguard sécurisé verrouillé » relu à chaque `onStart` (`KeyguardWatch`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 674 tests, 0 échec (rouges d'abord, commit 8a72871 : `LockScreenScreenOnTest` échoue, `KeyguardWatchTest` ne compile pas) ; aucun avertissement Kotlin ; lint 0 erreur, 75 avertissements (aucun sur les fichiers touchés) |

Non vérifié : appareil (recettes R-38 et R-39), en particulier le lancement de `LockScreenActivity` depuis l'arrière-plan (GAPS). Choix en Q-32.

## 2026-12-01 — réglages, thème du launcher, indicateur de la zone basse (T-64, T-68, T-71, `feat/t64-reglages-theme`)

| Vérification | Commande | Résultat |
|---|---|---|
| Thème dans DataStore réel (défauts, lecture après écriture, bornes du rayon, valeurs stockées réparées, couleurs du système, remise à zéro), sérialisation de l'accent et du style, placement du fond flouté ; mode de l'indicateur et règle d'affichage ; parallax (bornes) ; réglages de l'accueil via `LauncherHomePreferences` | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 672 tests, 0 échec, dont `ThemeSettingsRepositoryTest` 7, `PhasmaThemeSettingsTest` 6, `BottomZoneIndicatorSettingsTest` 4, `ParallaxSettingsTest` 3, `LauncherHomePreferencesTest` 3 ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements, comme avant le lot (aucun sur `settings/` ni `core/theme/`) |
| Revue #62 : anciens tokens liés avant d'être listés (`StoredTokensReader`), token supprimé jamais recopié depuis l'ancien fichier (marqueur `LegacyTokenMigration.markRemoved`), `navigationBarsPadding` du dock, de la barre d'édition, de l'indicateur de pages et de la poignée, fond flouté décodé seulement en verre dépoli sur API 31+, thème lu avant le premier dessin | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 674 tests, 0 échec (tests rouges d'abord : `StoredTokensReaderTest`, `LegacyTokenMigrationTest` « a token removed before the copy is confirmed does not come back ») ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements |
| Intégration avec #60 et #61 (fusion de `milestone/v0.7`) : mode de l'écran de verrouillage dans les réglages (`LockScreenManager.setMode` / `enable`, sans Device Admin), « Relancer l'accueil de PHASMA » (`OnboardingRestarter`, `LauncherOnboardingRestarter`), roue de l'économiseur d'écran vers les réglages (`dream_config.xml`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 718 tests, 0 échec, dont `LauncherOnboardingRestarterTest` 1 ; aucun avertissement Kotlin ; lint 0 erreur, 74 avertissements (aucun sur `settings/`) |

Non vérifié : tout sur appareil (recettes R-36 et R-37), flou réel `BlurEffect`, aucun appareil branché. Choix en Q-31.

## 2026-12-01 — finitions v0.7 : tests instrumentés, optimisations Compose, compatibilité OEM (T-65, T-66, T-67, `chore/t66-t67-finitions`)

| Vérification | Commande | Résultat |
|---|---|---|
| T-67 : `collectAsStateWithLifecycle` pour le fond de l'écran de verrouillage, `ImageBitmap` des couches mémorisées, `otherPages` mémorisé, listes de déplacements constantes ; tests instrumentés T-66 compilés | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --console=plain` | BUILD SUCCESSFUL ; 718 tests JVM, 0 échec ; aucun avertissement Kotlin (y compris `androidTest`) ; lint 0 erreur, 74 avertissements (aucun sur les fichiers touchés) |
| Stabilité Compose (une exécution, bloc `composeCompiler` retiré ensuite) | `./gradlew :app:compileDebugKotlin --rerun-tasks` avec `reportsDestination` / `metricsDestination` | *strong skipping* actif ; 425 fonctions redémarrables, aucune composable nommée non « skippable » ; 167 classes inférées instables (GAPS) |

Non vérifié : les 15 tests instrumentés n'ont jamais tourné (aucun appareil ni émulateur ; recette R-40, CI en Q-33) ; aucun gain mesuré sur appareil ; compatibilité OEM seulement documentée (`docs/OEM.md`).

## 2026-12-01 — widget « F1 en direct » (T-74, `feat/t74-widget-f1`, Q-29)

| Vérification | Commande | Résultat |
|---|---|---|
| API OpenF1 : sessions, pilotes, positions, tours, race control, `location` (filtres `date>=` encodés), 404 « No results found », 422 « too much data », limites et direct payant (documentation) | `curl "https://api.openf1.org/v1/sessions?session_key=latest"` et suivants | Réponses réelles enregistrées en fixtures réduites (`app/src/test/resources/openf1/`, GP du Qatar 2026, session 11428) ; constats dans Q-29 |
| Parseur, tracé (Douglas-Peucker, proportions, axe y inversé) et cache disque, choix direct / relecture, horloge de relecture, interpolation, classement, drapeaux, cadence, client (MockWebServer : sans token, encodage des filtres, 404, 429, taille, serveur injoignable), budget de requêtes, chargement et lecture en temps virtuel, placement des widgets officiels | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 668 tests, 0 échec, dont `OpenF1ParserTest` 6, `OpenF1ClientTest` 8, `CircuitTracksTest` 8, `F1ReplayTest` 12, `F1RepositoryTest` 9, `OfficialWidgetsTest` 4 ; aucun avertissement Kotlin ; lint 0 erreur, 76 avertissements (aucun sur les fichiers touchés) |

Non vérifié : affichage sur appareil, arrêt du réseau widget caché, coût batterie (recette R-33, aucun appareil branché) ; direct OpenF1 (payant, jamais appelé).
| Revue CodeRabbit de la PR #57 : trou entre deux échantillons, voiture muette gardée 5 s, drapeaux de portée Driver/Sector, redirections refusées, appel HTTP annulé avec la coroutine, flux produit sur `Dispatchers.IO`, type de widget inconnu lu comme `UNKNOWN` (`WidgetTypeConverter`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 675 tests, 0 échec (6 rouges d'abord, commit séparé) ; aucun avertissement Kotlin ; schéma Room exporté inchangé ; lint 0 erreur, 76 avertissements |

## 2026-12-01 — jalon Widgets+ : widget F1 intégré, sélecteur en onglets, groupes favoris (T-74, T-72, T-73, `feat/t72-selecteur-widgets`, Q-34)

| Vérification | Commande | Résultat |
|---|---|---|
| Fusion de `milestone/f1-live` (T-74) dans le jalon (base v0.7) : conflits `WidgetDao` (`observeJsonWidgets` + `getOfficialWidgets`), faux DAO des tests, docs ; tuile F1 du sélecteur passée au thème (`pickerTile`) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL, 772 tests, 0 échec, aucun avertissement Kotlin |
| Onglets « PHASMA » / « Apps » / « Favoris », groupes favoris (Room v7), placement automatique, migration 6 → 7, `insertAt`, `commit(at = …)` | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --console=plain` | BUILD SUCCESSFUL, 799 tests, 0 échec (`FavoriteGroupsTest`, `FavoritePagePlannerTest`, `FavoriteGroupsRepositoryTest`, `MigrationsTest` 6 → 7 et chaîne 1 → 7, `SystemWidgetRepositoryTest.insertAt …`, `JsonWidgetImporterTest` `a favorite page gives the area itself…`, `WidgetPickerCatalogTest`) ; lint 0 erreur ; aucun avertissement Kotlin ; tests instrumentés compilés (`migrate6To7`, `LATEST = 7`) |

Non vérifié : tout l'affichage sur appareil (recettes R-41 et R-42, aucun appareil branché) ; tests instrumentés jamais lancés (R-40) ; liaison silencieuse des widgets Android sur une page de groupe.
| Revue indépendante de #66 : appWidgetId libéré même à l'annulation (`NonCancellable`), favori officiel posé d'abord à sa taille enregistrée (`OfficialWidgets.sizes`), index de la page créée rendu par `addPage` (`AddPageResult.Added(index)`), « pas de place » pour un JSON dont la zone est prise | tests rouges (compilation refusée, `wplus-r66-red.log`), puis `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --console=plain` | BUILD SUCCESSFUL, 800 tests, 0 échec, lint 0 erreur, aucun avertissement Kotlin |

## 2026-12-01 — Widget DSL v1 (T-76, `feat/widget-dsl`)

| Vérification | Commande | Résultat |
|---|---|---|
| Lexer, parser, évaluation, limites, arbre intermédiaire, exemples | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 763 tests, 0 échec, dont `DslLexerTest` (9), `DslParserTest` (9), `DslEvaluatorTest` (9), `DslWidgetTest` (14, dont les deux exemples de `docs/exemples/`), plus les tests DSL ajoutés à `JsonWidgetParserTest`, `JsonWidgetDisplayTest`, `WidgetDraftsTest` et `JsonWidgetImporterTest` ; 0 erreur lint, aucun avertissement Kotlin. Rendu Compose non vérifié sur appareil (recette R-43). |
| Revue indépendante de #67 (mémoire, calcul, imbrication, limites) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 775 tests, 0 échec. `DslHardeningTest` : 11 échecs sur 11 avant correction, 11 verts après (le widget coûteux de la revue, réduit, s'arrête en 0,16 s par le budget d'étapes) ; test `withDsl` dans `JsonWidgetDisplayTest`. 0 erreur lint, aucun avertissement Kotlin. |

## 2026-12-01 — tri intelligent des apps (T-70, `feat/t70-tri-apps`, Q-14 / Q-36)

| Vérification | Commande | Résultat |
|---|---|---|
| Règles de base, classifieur naïf bayésien, décision correction > règles > classifieur > « Autres », filtrage du tiroir, noms de catégories, dépôt (catégories par défaut, suppression, réentraînement seulement si les exemples changent, modèle sauvegardé et rechargé), migration 7 → 8 et chaîne 1 → 8 | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --console=plain` | BUILD SUCCESSFUL ; 892 tests, 0 échec, dont `AppCategoryRulesTest` (6), `NaiveBayesTest` (6), `AppCategorizerTest` (9, scénario R-44 compris), `AppDrawerFilterTest` (5), `AppCategoryRepositoryTest` (5), `MigrationsTest` (+2) ; lint 0 erreur, aucun avertissement dans les fichiers touchés ; aucun nouvel avertissement Kotlin ; schéma `app/schemas/…/8.json` exporté |

Non vérifié : tout l'affichage et le classement sur appareil (recette R-44, aucun appareil branché) ; `MigrationInstrumentedTest.migrate7To8` compilé, jamais lancé (R-40).
| Revue de #70 : catégorie par défaut recréée par son nom (test rouge puis vert), étape « app voisine d'une app corrigée » avant la catégorie déclarée (préfixes génériques exclus), poids d'une correction 5, noms de fabricants retirés des caractéristiques, modèle lu avant tout classement | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --console=plain` | BUILD SUCCESSFUL ; 900 tests, 0 échec, dont `RealisticPhoneTest` (7, téléphone de 102 apps : propagation à l'app du même éditeur, pas de propagation à travers `com.google` ni `com.samsung`, un mot de libellé partagé suffit au classifieur), `AppCategoryRepositoryTest` (6) ; lint 0 erreur (74 avertissements, aucun dans les fichiers touchés) |

## Widgets courants (`milestone/widgets-courants`, T-130 à T-137)

| Ce qui est prouvé | Commande | Résultat |
|---|---|---|
| T-130 temps et date : jours fériés (Pâques), faits du jour, heure en mots, grille du mois, progression, soleil (Paris été / hiver à 4 min près, nuit et jour polaires), Focus (pause, reprise, fin comptée une fois, jour suivant), respiration ; champs publiés = champs déclarés (`feat/t130-temps-date`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `TimeDateLogicTest` (10 tests) ; `WidgetPickerCatalogTest` mis à jour (« météo » trouve aussi « Soleil », rangé dans la section Météo) |
| T-131 appareil : pourcentages de stockage et de mémoire, Go libres, durée allumée, type de réseau d'après ses transports, cycle de la sonnerie (silencieux seulement avec l'accès Ne pas déranger), directions et lissage de la boussole ; champs publiés = champs déclarés (`feat/t131-appareil`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `DeviceLogicTest` (5 tests) |
| T-132 usage : temps d'écran depuis le journal d'utilisation (app déjà ouverte à minuit, app restée ouverte, événement de fermeture manquant, Android 8 sans événements d'écran), déverrouillages, plus longue pause, période du forfait, unités, limite ; champs publiés = champs déclarés (`feat/t132-usage`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `UsageLogicTest` (4 tests) |
| T-133 médias et personnes : choix de la session qui joue, avancement et durées, champs de la lecture, rotation des photos (heure, jour à minuit local, toucher), liste des photos, adresses des moteurs, apps trouvées en tapant (début, mot, contenu, accents), initiales et action des contacts (`feat/t133-medias`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `MediaLogicTest` (5 tests) |
| T-134 productivité : tâches (ajout avant les faites, coche, effacement, stockage), habitudes (noms, coche par jour, série, 60 jours gardés), compteur (remise à zéro du jour, plancher 0), jours depuis, arcs du cadran (évènement commencé la veille, journée entière exclue) ; champs publiés = champs déclarés (`feat/t134-productivite`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `ProductivityLogicTest` (5 tests) |
| T-135 en ligne : lecture des réponses d'Open-Meteo (qualité de l'air), Frankfurter (taux et historique), CoinGecko (prix), d'un fil RSS 2.0 et Atom (CDATA, balises, liens), de Wikipédia (ce jour-là, le plus lu, résumé), refus d'un fil avec entité externe ; formes des réponses relevées le 2026-12-04 avec `curl` ; champs publiés = champs déclarés (`feat/t135-en-ligne`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `OnlineLogicTest` (7 tests) |
| T-136 pour s'amuser : texte du panneau LED ({heure}, {date}, {jour}, longueur), lancers (bornes, faces, pièce, stockage par mode), points des faces du dé, serpent (avance, mange, grandit, meurt au mur et sur lui-même, suit sa queue, accélère, plateau plein), glissés, record ; champs publiés et clés hors dialogue (`feat/t136-amusants`) | `./gradlew :app:testDebugUnitTest --tests 'com.phasma.launcher.widgets.*'` | Vert : `FunLogicTest` (6 tests) |
| Fin du jalon : clone propre de `docs/fin-widgets-courants` (2e5fc4e, jalon + `dev` avec la Refonte DA) | `./gradlew :app:assembleDebug :app:test :app:lintDebug` | BUILD SUCCESSFUL en 7 min, 1 229 tests JVM (debug), 0 échec, lint sans erreur, aucun `w:` |

Non vérifié : l'affichage des widgets sur appareil (recettes R-100 à R-106). T-137 (Linux) reporté, voir FEATURES.
