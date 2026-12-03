# Audit UI/UX (2026-12-02, v0.10.0)

Audit fait à la demande de Timothe par un agent spécialisé UI/UX, en lecture seule du code Compose (aucun appareil disponible). Ce fichier garde ses recommandations et ce qui en a été fait dans le jalon Retours v0.10 (T-87, Q-38 point 8). Chaque changement visuel reste à valider sur appareil (recettes R-52 à R-55).

## Constat
La base est saine (`LauncherSurface` verre ou opaque, `LocalLauncherTheme`, rayon réglable), mais la moitié des écrans ne s'en servait pas :
- six voiles noirs différents (alpha 0.35 à 0.85) ;
- six rayons différents (8 à 28 dp) ;
- des couleurs d'erreur codées en dur ;
- aucune ombre, aucun retour haptique dans le launcher, presque aucune animation.

D'où l'impression « fonctionnel mais pas agréable ».

## Fait dans le jalon

| Réf. | Recommandation | Où |
|---|---|---|
| Jetons | Espacements, rayons, durées, voiles, couleurs sur fond d'écran, élévations, cible tactile minimale | `core/theme/PhasmaTokens.kt` |
| P1-1 | Formes Material assorties (menus, cartes, dialogues, feuilles) | `PhasmaTheme` (`PhasmaShapes`) |
| P1-2 | Surfaces sur le fond d'écran au rayon du thème et aux voiles communs | état vide d'une page, carte de téléchargement de la profondeur, cartes des widgets JSON |
| P1-3 | Un seul style de sélection : contour accent avec halo sombre, au rayon du thème, en fondu | `Modifier.selectionOutline` (apps, widgets, dock) |
| P1-4 | Noms des apps lisibles sur un fond clair : ombre portée, 12 sp, alpha des textes secondaires | `PinnedAppCell`, page d'un état, barre d'édition |
| P1-5 | Retour haptique quand on saisit une app, un widget, le nom ou les boutons d'un état | `AppDragOverlay`, `GridWidget`, `GridPlaced` |
| P1-6 | L'app saisie se soulève (rebond, ombre) | `AppDragOverlay` |
| P1-7 | Insets du tiroir : barre d'état, barre de navigation, clavier | `AppDrawer` |
| P1-8 | Recherche en pilule avec icône, bouton effacer, « Rechercher » qui lance la 1re app ; bascule liste / catégories en icône | `AppDrawer` |
| P1-9 | Barre d'actions commune aux apps et aux widgets ; « Désinstaller » à part, en rouge | `core/theme/ItemActionBar.kt` |
| P1-10 | Actions destructrices distinctes : « Déplacer les apps » en bouton plein, « Retirer » en rouge ; icône rouge sur « Supprimer la page » | `PageDeleteDialog`, `DeletePageButton` |
| P1-11 | Contraste des boutons et du bandeau d'un état (texte noir sur un accent clair), contour visible, boutons qui passent à la ligne | `ScreenStatePages.kt` |
| P1-12 | Nom lu une seule fois par TalkBack dans le tiroir ; tuile « + » en icône | `AppGridItem`, `AddCategoryTile` |
| P1-13 | Launcher forcé en thème sombre (menus et dialogues assortis au verre) ; les réglages suivent le système | `PhasmaLauncherTheme(darkTheme)`, `LauncherActivity` (Q-38 point 8) |
| P2-5 | Poignée du tiroir, seuil de fermeture en dp | `AppDrawer`, `AppDrawerOverlay` |
| P2-6 | État vide de la recherche | `AppDrawer` |
| P2-7 | Icônes de la barre d'édition qui ont du sens (couches, widgets, fond d'écran) | `core/theme/PhasmaIcons.kt`, `homeEditActions` |
| P2-8 | Poignée de redimensionnement : zone tactile de 48 dp, disque ombré | `ResizeHandle` |
| P2-9 | Feuilles « Changer d'état » et menu de l'état en lignes de liste | `StatePickerSheet`, `ScreenStateMenuSheet` |
| P2-13 | Seuil de fermeture du tiroir en dp | `AppDrawerOverlay` |
| P2-14 | Couleur d'erreur commune (grille, widgets JSON) | `OnWallpaper.error` |

## Reporté (listé dans `GAPS.md`)
- **P2-1** : fondu entre le dock et la barre d'édition. Risque sur le dépôt dans le dock pendant le fondu.
- **P2-2** : animation d'ouverture des dossiers.
- **P2-3** : aperçu de dépôt pendant le glisser d'un widget. Seul le redimensionnement en a un.
- **P2-4** : petit enfoncement des icônes au toucher. Il touche des gestes faits à la main et testés.
- **P2-10** et **P2-11** : dialogue plein écran commun, liste des Screen States. Ce sont des fichiers que modifie le fil « bibliothèque de widgets » ; reportés pour éviter les conflits.
- **P2-12** : réglages en sections arrondies avec icônes.
- **P3-1** à **P3-7** :
  - halo de l'indicateur de pages ;
  - dégradés du voile ;
  - squelettes de chargement ;
  - typographie commune ;
  - poignée de la zone basse ;
  - bulles à la place des Toasts ;
  - tuiles du tiroir plus claires.

## Deuxième passe (2026-12-02, jalon Widgets de base, T-105)

Faite à la demande de Timothe (« améliore vraiment plus l'UI/UX partout »), en lecture du code (aucun appareil disponible). Elle reprend ce qui était reporté et les nouveaux écrans (widgets officiels, conditions).

### Constat
- L'éditeur de Screen States était une longue colonne de textes et de boutons à plat : boutons « Enregistrer » tout en bas, cartes d'état sans hiérarchie, valeurs de condition à deviner.
- Les widgets officiels avaient leur propre voile et des « chargement… » en texte ; la roue dentée était petite (32 dp).
- Le sélecteur ne permettait pas de chercher un widget parmi la trentaine proposée.
- Les dossiers s'ouvraient d'un coup (P2-2 reporté) ; les réglages étaient découpés par des traits.

### Fait
| Réf. | Changement | Où |
|---|---|---|
| P2-10 | Éditeur en plein écran avec barre du haut (fermer, titre) et barre du bas toujours visible (Annuler, Enregistrer) | `ScreenStateEditorScreen.kt` (`EditorTopBar`, `StateForm`) |
| P2-11 | Liste des états en cartes : couleur de l'état en bande à gauche, résumé lisible, puces « Actif », « Automatique » / « Manuel », « Priorité » ; toute la carte ouvre l'état ; menu ⋮ (Modifier, Supprimer en rouge) ; bouton ▶ pour un état manuel ; bouton flottant « Nouvel état » ; état vide expliqué | `StateCard`, `StatusChip`, `StateList` |
| A-1 | Conditions sans valeur à deviner (case à cocher, nombre avec unité, liste) et cartes de conditions supplémentaires ET / OU | T-101, T-102 |
| A-2 | Jours d'un créneau en puces au lieu de cases à cocher sur deux lignes | `ScheduleEditor` |
| A-3 | Widgets officiels : voile commun (`Scrim.CARD`), filet clair au bord (effet verre), couleurs secondaires `OnWallpaper`, roue dentée à 40 dp de zone tactile | `OfficialCard`, `OfficialWidgetsUi.kt` |
| P3-3 | Squelettes de chargement qui pulsent au lieu de « chargement… » (météo, santé, F1, GitHub, batterie) | `WidgetSkeleton` |
| P2-2 | Ouverture des dossiers animée : le voile apparaît en fondu, la carte grandit de 88 % à 100 % | `FolderOverlay` |
| A-4 | Recherche dans l'onglet « PHASMA » du sélecteur (nom, description, catégorie ; sans accents) | `PhasmaWidgetsTab`, `PhasmaPickerSections.search` |
| P2-12 (partiel) | Réglages : sections aérées sans trait ; nouvelle section « Comptes des widgets » (F1 TV, Health Connect) | `SectionHeader`, `AccountsSection` |
| A-5 | Plus de texte « Touchez l'écran pour valider » sous la barre d'édition | T-100 |

### Toujours reporté
- **P2-1** (fondu dock / barre d'édition), **P2-3** (aperçu de dépôt d'un widget), **P2-4** (enfoncement des icônes) : ils touchent les gestes de l'accueil, testés à la main seulement ; à faire avec un appareil pour vérifier.
- **P3-1**, **P3-2**, **P3-4** à **P3-7** : halo de l'indicateur, dégradés, typographie commune, poignée de la zone basse, bulles à la place des Toasts, tuiles du tiroir.
- Réglages en cartes arrondies avec icônes (reste de P2-12).
