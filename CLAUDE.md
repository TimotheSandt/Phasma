# CLAUDE.md

**PHASMA** est un launcher Android (`com.phasma.launcher`) : fond d'écran découpé en couches de profondeur par IA (MiDaS) et animé en parallax, widgets branchés sur des API, lock screen et AOD, et un moteur d'états contextuels (« Screen States »). Distribution en sideload uniquement. Android 8.0+ (minSdk 26), compileSdk/targetSdk 35. Module principal `app/` ; contrôle du son par application dans `volume/` (code commun), `volume-app/` (appli seule) et `volume-api-cachees/` (voir `docs/VOLUME.md`) ; polices des styles dans `polices/`. Kotlin + Jetpack Compose + Hilt + Room + DataStore.

Cible : **Android d'abord**, une distribution Linux ensuite (voir `docs/MILESTONES.md`). iOS est hors périmètre pour l'instant.

## À lire avant de travailler
1. `docs/STATUS.md` : ce qui est prouvé, et comment.
2. `docs/GAPS.md` et `docs/QUESTIONS.md` : manques connus, points ouverts.
3. `docs/MILESTONES.md` et `docs/FEATURES.md` : jalon en cours, identifiants `T-xx` / `US-xx`.
4. `docs/ARCHITECTURE.md` : modules, flux, conventions techniques (DI, StateFlow, Room, Compose).
5. Référence de conception : `docs/01_Vision…`, `02_Specifications…`, `03_ArchitectureModules…`, `CustomLauncher_Roadmap_Kanban.md`.

## Commandes (vérifiées le 2026-11-30, Linux, JDK 21, Gradle 8.11.1 via le wrapper)
```bash
./gradlew :app:assembleDebug     # APK debug : app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:test              # tests JVM (aucun test pour l'instant : NO-SOURCE)
./gradlew :app:lintDebug         # lint Android, doit finir sans erreur
adb install -r app/build/outputs/apk/debug/app-debug.apk   # démo sur appareil (non vérifié : aucun appareil branché)
```
Non vérifiés ici : `./gradlew :app:connectedAndroidTest` (appareil ou émulateur requis), `./gradlew :app:assembleRelease`. Pas de formateur configuré (voir GAPS).

## Pièges de l'environnement
- Debug et release ont le même paquet (`com.phasma.launcher`). Les APK de la CI sont signés avec la clé de release (secrets `PHASMA_*`) et s'installent par-dessus ; un APK compilé en local (clé debug locale) exige de désinstaller d'abord.
- `local.properties` (non versionné) peut contenir le chemin du SDK Windows (`C:\Users\…`). Sous Linux, mettre `sdk.dir=/home/<user>/Android/Sdk`, sinon le build ne trouve pas le SDK.
- Le premier build télécharge Gradle 8.11.1, Android Platform 35 et Build-Tools 34 (plusieurs minutes, réseau requis).
- Les fichiers venus de Windows arrivent en CRLF : `.gitattributes` impose LF, ne pas le contourner.
- Les modèles de profondeur (Depth Anything 3 Small, zip de ~106 Mo de Qualcomm AI Hub ; MiDaS ~66 Mo en repli) ne sont pas dans le dépôt et ne doivent pas y entrer (téléchargés au premier lancement, T-118).

## Règles Git
- `main` : versions validées, **réservée à Timothe**. L'IA ne la modifie jamais (ni commit, ni push, ni PR fusionnée vers `main`).
- `dev` : intégration. Jamais de commit ni de push direct : tout passe par une PR.
- Branches courtes : `feat/`, `fix/`, `chore/`, `docs/`. Un jalon vit sur `milestone/vX.Y` (créée depuis `dev`). Les branches de sujet partent du jalon et y reviennent par PR.
- Fusions : l'IA fusionne les PR vers `milestone/*` et vers `dev` quand la CI et la revue sont vertes, **sauf** si la PR du jalon précédent n'est pas encore fusionnée sur `main`. La PR `dev` → `main` est ouverte et fusionnée par Timothe (merge commit, jamais squash), qui pose le tag.
- On peut avancer le jalon suivant avant la fusion du précédent sur `dev`, sauf si c'est bloquant ou source de conflits importants.
- Un jalon se découpe en lots, une PR par lot. Chaque lot compile, passe les tests et le lint, et laisse la branche cible utilisable.
- Commits petits : `type(ID): résumé` en français, `ID` = `T-xx`, `US-xx` ou un thème court (`lint`, `ci`, `git`). Les `git mv` vont dans des commits séparés.
- Interdits : push forcé, `--no-verify`, réécriture d'historique partagé, suppression d'une branche non fusionnée, secrets ou gros binaires (modèles, APK) dans le dépôt. Les protections GitHub ne sont pas modifiées sans demande (plan gratuit : de toute façon indisponibles sur ce dépôt privé).

## Revue de code
- Chaque PR est revue par **Revuo** (GitHub App `revuo-ia`, service auto-hébergé de Timothe), choix de Timothe le 2026-12-29. Elle remplace la revue Claude par workflow (`claude-review.yml`, retiré ; CodeRabbit avant elle, les remarques « CodeRabbit #xx » des docs sont historiques). Rien à configurer dans ce dépôt : l'app est installée sur lui.
- Revuo relit la PR à l'ouverture et à chaque poussée, et publie une revue signée `revuo-ia[bot]` : synthèse « Revue de Revuo » et commentaires sur les lignes. `@revuo-ia relance` dans un commentaire force une nouvelle revue ; `@revuo-ia` suivi d'une question y répond.

## Règles de travail
- **Preuve avant case cochée** : « Fait » exige fichier + symbole, et un test ou une commande de démo avec son résultat. Sinon « Partiel » ou « Absent ». Jamais de mémoire.
- **Ne pas casser l'existant** : avant un refactoring, un test fige le comportement.
- Aucune fonctionnalité supprimée sans accord. Aucun stub présenté comme fonctionnel : tout TODO est listé dans `docs/GAPS.md`.
- Ambiguïté, désaccord, décision d'architecture imprévue : l'écrire dans `docs/QUESTIONS.md` et demander.
- Respecter les couches de `docs/ARCHITECTURE.md` (« Layering rule ») : `core` en bas (n'importe aucune fonctionnalité), `launcher` en haut (assemble tout, n'est importé par personne), entre fonctionnalités suivre l'arbre. Vérifié par `CoreLayeringTest` et `LauncherLayeringTest`.
- Chaque ajout met à jour `docs/STATUS.md` (et `FEATURES.md`), sans réécrire le reste.
- **Bug** : branche `fix/`, d'abord un test qui échoue, puis la correction.
- **Retour de PR** : attendre la fin de tous les jobs CI et la revue de Revuo sur le dernier commit (synthèse « Revue de Revuo »), puis un seul tri : corriger maintenant / jalon ultérieur / désaccord argumenté.
- **Fin de jalon** : notes de version, description de la PR `dev` → `main`, vérification depuis un clone propre, commande exacte d'ouverture de la PR, puis s'arrêter.

## Définition de « terminé »
- `./gradlew :app:assembleDebug :app:test :app:lintDebug` passe, en local et en CI.
- Aucun **nouvel** avertissement Kotlin (les dépréciations existantes sont listées dans GAPS).
- Tests JVM ajoutés pour la logique pure touchée (parseurs, évaluateurs, calculs). Ce qui exige un appareil (UI, services, capteurs, TFLite) est noté dans GAPS avec la démo manuelle à faire.
- Migrations Room : objet `Migration` écrit à la main, schéma exporté dans `app/schemas/`, test `MigrationTestHelper`.
- `docs/STATUS.md` et `docs/FEATURES.md` à jour ; commande de démo donnée dans la PR.
