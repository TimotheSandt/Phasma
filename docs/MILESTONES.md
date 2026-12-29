# Plan par jalons

Source : `docs/CustomLauncher_Roadmap_Kanban.md` (v0.1 à v0.7), recalé sur l'état réel du dépôt au 2026-11-30. Le détail des tâches est dans `FEATURES.md`.

## Déroulement d'un jalon
1. `milestone/vX.Y` est créée depuis `dev`.
2. Lots `feat/` / `fix/` / `chore/` / `docs/` depuis le jalon, une PR par lot vers `milestone/vX.Y`. L'IA fusionne quand la CI et la revue sont vertes.
3. PR `milestone/vX.Y` → `dev`. L'IA fusionne, sauf si le jalon précédent n'est pas encore sur `main`.
4. Timothe teste `dev` : pendant ce temps `dev` ne reçoit que des corrections, la suite avance sur le jalon suivant.
5. Fin de jalon : notes de version, description de la PR `dev` → `main`, vérification depuis un clone propre, commande d'ouverture. Timothe ouvre, fusionne (merge commit) et pose le tag `vX.Y`.

## Jalons

| Jalon | Contenu | État au 2026-12-02 |
|---|---|---|
| v0.1 | Squelette, launcher HOME, grille, dock, lock screen overlay (T-01 à T-10) | Tag local `v0.1` (non poussé). Non audité. |
| v0.2 | Fond d'écran statique, multi-pages, AppDrawer, Room + DataStore (T-11 à T-20) | `main` = « chore: prepare v0.2 », tag local `v0.2`. Non audité. |
| **Méthode** | Wrapper Gradle, CI, CodeRabbit (remplacé par la revue Claude le 2026-12-02), CLAUDE.md, docs de suivi, lint sans erreur | En cours (`chore/methode`, `fix/lint-erreurs`). |
| **Audit** | Statut prouvé de T-01 à T-20 (et repérage de T-21+ déjà commencées) ; premiers tests JVM | Prochain travail. |
| v0.3 | Profondeur IA et parallax (T-21 à T-30) | Publié : v0.3.0 sur `main` (PR #25, 2026-11-30). |
| v0.4 | Widgets (T-31 à T-40) | Publié : v0.4.0 sur `main` (PR #80, 2026-12-02). |
| v0.5 | Screen States et navigation avancée (T-41 à T-52) | Terminé (PR #53, preuves dans STATUS) ; publié avec la v0.10.0. |
| Éditeur de widgets | Éditeur simple de widgets dans le launcher (T-75) : choisir une API, cliquer les champs de la réponse, les placer sur une carte, sans écrire de JSON | Décidé par Timothe le 2026-12-01 : juste après v0.5. Branche `milestone/editeur-widgets` (depuis `milestone/v0.5`) ; **publié avec la v0.6**, sans numéro de version à lui (Q-25). |
| v0.6 | Énergie et polling temps réel (T-53 à T-58) | Terminé (PR #59, preuves dans STATUS) ; publié avec la v0.10.0. |
| F1 live | Premier widget officiel PHASMA : F1 en direct (T-74), vitrine des Screen States (v0.5) et du temps réel (v0.6) | Décidé par Timothe le 2026-12-01 : juste après v0.6. |
| v0.7 | AOD, réglages, onboarding, finitions (T-59 à T-68), thème du launcher (T-71) | Terminé (PR #65, preuves dans STATUS) ; publié avec la v0.10.0. |
| Widgets+ | Widgets officiels PHASMA, widgets supplémentaires, groupes favoris avec leur page (T-72, T-73), Widget DSL de l'extension 05 avec primitives de dessin | Terminé (PR #69, preuves dans STATUS) ; publié avec la v0.10.0. |
| Apps+ | Tri intelligent des apps par catégorie, corrigeable, qui apprend (T-70) | Terminé (PR #72, preuves dans STATUS) ; publié avec la v0.10.0. |
| Retours accueil | Retours de Timothe du 2026-12-02 : tiroir par catégories avec aperçus (T-77), glisser-déposer des apps (T-78), dossiers (T-79), mode édition simplifié (T-80), Screen States en pages (T-81), widgets d'état à leur cadence et éditeur d'états revu (T-82) | Terminé le 2026-12-02 (PR #74, #76 à #79, #81, #83, #84 ; lectures choisies en Q-37). Publié avec v0.5 à Apps+ en **une seule release v0.10.0** (choix de Timothe, 2026-12-02). |
| Widgets de base | Widgets officiels natifs (T-90 à T-98 : horloges, outils, météo, santé via Health Connect, agenda, F1 sans compte, F1 TV en direct, GitHub, Claude, sélecteur par catégorie), conditions de Screen State sur ces widgets (T-99), conditions typées, ET / OU et agendas (T-101 à T-103), page de gauche d'un état en grille (T-104), passe UI/UX (T-105) ; demandes de Timothe du 2026-12-02 | Terminé le 2026-12-02 (PR #96, #90, #97, #98, #99, puis fin de jalon) ; fusionné dans `dev` le 2026-12-03 (#101, #107), à publier en **v0.12.0** avec les deux autres jalons (accord de Timothe du 2026-12-03). |
| Retours v0.10 | Retours de Timothe sur la v0.10.0 (Q-38) : corrections (T-83), édition de l'accueil (T-84), tiroir (T-85), pages des Screen States (T-86), polish UI d'après un audit (T-87, `docs/AUDIT_UI.md`) | Terminé (PR #95 vers `dev`) ; fusionné dans `dev` le 2026-12-03 (#101, #107), à publier en **v0.12.0** avec les deux autres jalons (accord de Timothe du 2026-12-03). |
| Style Matrice | Apparence et fonctions inspirées de Nothing OS, réalisées à notre façon (Q-51) : style « Matrice » monochrome à points (T-106), icônes monochromes (T-107), grands dossiers (T-108) ; demande de Timothe du 2026-12-02 | Terminé le 2026-12-02 (PR #103, #104, #105, puis fin de jalon) ; fusionné dans `dev` le 2026-12-03 (#101, #107), à publier en **v0.12.0** avec les deux autres jalons (accord de Timothe du 2026-12-03). |
| Refonte DA | Refonte de la direction artistique et de l'UI/UX (Q-52) : styles D1 à D5 au choix et par Screen State (T-109, T-110), polices (T-111), icônes et styles de widgets (T-112), variantes d'écrans (T-113 à T-115), animations et transitions (T-116), parallax zoomé et directionnel (T-117), modèle de profondeur plus précis (T-118), logo M4 et icône M2 (T-119) ; demande de Timothe du 2026-12-03 | Terminé le 2026-12-04 (PR #110 à #128 et #134 vers le jalon, PR du jalon vers `dev`) ; rapport d'options : `docs/design/2026-12-03-refonte-da.html`. Rien n'a tourné sur un appareil : recette R-77 à R-91. |
| Widgets courants | Les widgets courants d'Android, iOS, One UI, Pixel et Nothing OS, et d'autres en plus, chacun avec ses champs pour les conditions de Screen State (T-130 à T-136), reprise Linux si simple (T-137) ; dans les styles de widgets de la refonte (T-112) ; demande de Timothe du 2026-12-04. Identifiants réservés à ce jalon : T-130 à T-139, R-100 à R-119, Q-60 à Q-64 | Terminé le 2026-12-04 : sept lots T-130 à T-136 (31 widgets, PR #125, #126, #129 à #133 vers le jalon), chacun après CI verte et revue Claude ; T-137 (Linux) reporté. Fusionné dans `dev` le 2026-12-10 (#138, après #152 qui y a ramené `dev`) ; rien n'a tourné sur un appareil (recette R-100 à R-106). |
| Retours refonte | Retours du premier test de Timothe sur l'APK de la refonte (2026-12-05) : plus de « Cette page est vide » (T-120), parallax des pages léger et centré sur l'accueil (T-121), remplissage de l'arrière-plan derrière les couches (T-122), boutons cachés par les barres du système (T-123), conditions sur un widget posé sur aucun écran (T-124), sélecteurs à la place des formats à taper (T-125) ; T-126 réservé aux sélecteurs des widgets courants. Identifiants réservés : T-120 à T-129, R-92 à R-99, Q-53 à Q-59 | Lots fusionnés dans `milestone/retours-refonte` (#140 à #144) ; PR vers `dev` ouverte, fusion après la Refonte DA sur `main`. |
| Retours refonte 2 | Suite des retours du 2026-12-05, après la fin du jalon Retours refonte (sa PR vers `dev`, #146, reste telle quelle) : écran de verrouillage modifiable avec son propre fond (T-128), bords et zones sûres de tous les écrans (T-129), LaMa en option (T-127), sélecteurs des widgets courants (T-126). Recette : R-97 à R-99, puis R-120 (R-92 à R-99 étant pleins). Branche `milestone/retours-refonte-2`, créée depuis `milestone/retours-refonte` | Terminé le 2026-12-29 : lots #148 (T-128), #149 (T-129), #150 et #151 (T-127), #156 et #157 (T-126 et recette sur émulateur), `dev` ramenée par #153 ; version de l'app 0.14.0 (restée à 0.12.0 jusque dans la v0.13.0). Recette sur téléphone R-97 à R-99 et R-120 à faire. |
| Prod | Durcissement : exigence relevée (avertissements à zéro, tests instrumentés en CI, release signée) | À définir après v0.7. |
| Linux | Portage sur une distribution Linux (LNX-01) | Cible à préciser (`QUESTIONS.md` Q-01). |

iOS : hors périmètre tant qu'il n'y a pas de quoi tester.
