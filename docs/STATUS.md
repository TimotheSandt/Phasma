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

## 2026-11-30 — pont des widgets SDK (T-39)

| Vérification | Commande | Résultat |
|---|---|---|
| Signature, machine d'états du bind, liste d'autorisation, filtrage des réponses | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 172 tests, 0 échec, dont `SdkSignaturePolicyTest` (14), `SdkBindingMachineTest` (15), `SdkAllowlistRepositoryTest` (4), `SdkReplyFieldsTest` (3) ; 0 erreur lint, aucun nouvel avertissement Kotlin. Bind réel, `Messenger` et lecture des certificats jamais exécutés (aucun APK SDK, aucun appareil). |
| Remarques CodeRabbit #29 (erreur de vérification, contournement à la reconnexion) | `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL ; 184 tests, 0 échec. `SdkAccessCheckTest` : 2 échecs sur 5 avant correction. `SdkBindingMachineTest` : le scénario « révocation → onServiceDisconnected → onServiceConnected » échouait (canal rouvert sans vérification) avant correction, 22 tests verts après. 0 erreur lint. |
