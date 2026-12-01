# État prouvé

Ne figure ici que ce qui a été vérifié, avec la commande et son résultat. Le reste est dans `GAPS.md`.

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
| Indicateur, transitions, zones, préférence | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 313 tests, 0 échec, dont `PageIndicatorMathTest` 5, `PageTransitionTest` 6, `GestureZoneHandlerTest` 5, `PageTransitionSettingsTest` 3 (DataStore réel) ; aucun avertissement Kotlin ; lint 0 erreur. UI non vérifiée sur appareil (R-23) ; menu Screen State absent (GAPS, T-47) |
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
