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

## 2026-12-01 — revue CodeRabbit complémentaire de la PR #48 sur le code de `dev` (`fix/v04-revue-complementaire`)

| Vérification | Commande | Résultat |
|---|---|---|
| Corrections de la revue #48 (dock en RTL et relecture après erreur, comptage des cellules libres, `addPage` sous verrou et `AddPageResult`, coordonnées stockées gardées par `deletePage`, barre d'édition étroite, carte de téléchargement, masquage des noms, ID de widget sur annulation, vue hôte unique, padding de la vue hôte, minimum accepté, aperçus hors thread principal) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain --rerun-tasks` | BUILD SUCCESSFUL ; 386 tests, 0 échec ; aucun avertissement Kotlin ; lint 0 erreur, aucun avertissement sur les fichiers touchés. Tests rouges avant correction (commits séparés) : `DockLayoutTest` (gauche / droite en RTL), `DockSettingsTest` (erreur passagère), `HomeAppGridTest` (cellule couverte deux fois), `HomeAppsRepositoryTest` (ajouts simultanés, coordonnées stockées, échec ≠ limite), `WidgetSizingTest` (minimum accepté, padding). Le reste (UI, ViewModel, vue hôte) est à vérifier sur appareil : R-29 |
