# Questions ouvertes et désaccords

Format : `Q-xx`, date, question, options, décision (quand elle est prise).

## Q-01 — Quelle cible pour la version Linux ? (2026-11-30, ouverte)
Timothe : « Android en premier, puis une distro Linux ». Le code actuel est 100 % Android (Compose Android, Room, AppWidgetHost, DreamService), rien n'est réutilisable tel quel sur un bureau Linux. La bibliothèque du projet contient des docs « Desktop v1.0 » (vision, specs, architecture, roadmap) qui ne sont pas dans le dépôt.
À trancher avant le jalon Linux : quelle distribution et quel environnement (GNOME, KDE, Wayland), quelle techno (Compose Multiplatform pour partager du Kotlin, ou autre), et les docs Desktop font-elles foi ?

## Q-02 — `.orchestrator.yaml` (2026-11-30, ouverte)
Fichier non suivi à la racine : config d'un outil de routage d'agents IA (planner / coder / migrator / reviewer / quick), qui complète un `~/.orchestrator/default.yaml` absent de la machine. Les dossiers `.orchestrator/noxus` et `.orchestrator/sessions` sont vides. Rien dans le build ne s'en sert.
Options : l'ajouter au `.gitignore` (proposé), le versionner, le supprimer. En attendant, on n'y touche pas.

## Q-03 — Tags `v0.1` et `v0.2` non poussés (2026-11-30, ouverte)
Les tags existent en local mais pas sur GitHub. Timothe pose les tags : à pousser par lui s'il le souhaite (`git push origin v0.1 v0.2`).

## Q-04 — Quel modèle MiDaS télécharger, et quand ? (2026-11-30, tranchée)
La spec (02, §4.1) annonce « MiDaS v2.1 Small (~30 MB) ». Le seul export TFLite officiel trouvé est `model_opt.tflite` de la release `v2_1` de isl-org/MiDaS (licence MIT) : **66 338 288 octets**, sans empreinte SHA-256 publiée. L'URL du code d'origine (`storage.googleapis.com/phasma-models/…`) n'existe pas.
Choix provisoire (réversible) : télécharger depuis la release GitHub officielle, en vérifiant la taille. Options : (a) garder ce fichier et figer son SHA-256 après un premier téléchargement vérifié par Timothe ; (b) héberger soi-même un modèle plus léger (quantifié ~16–30 Mo) ; (c) autre source.
Second point : le téléchargement (66 Mo) n'est lancé que par une action explicite (menu de l'appui long, taille affichée), jamais automatiquement. L'onboarding complet reste en v0.7 (T-63). Pas encore d'avertissement spécifique hors Wi-Fi.
Décision (Timothe, 2026-11-30, dans le fil du projet) : « continue avec le model de 66Mo » — option (a). SHA-256 calculé le même jour sur l'asset de la release (taille 66 338 288 octets conforme) et vérifié à chaque téléchargement : `93d871071edff1218973ce25ee27ce95ccd20450c70a55e1b89efa3f5a772cdd`.

## Q-05 — Benchmark GPU et inpainting LaMa (2026-11-30, ouverte)
La spec prévoit un benchmark GPU « rendu 256×256 » (T-23) qui choisit entre LaMa pleine résolution, LaMa basse résolution et un flou de bords (T-26). Deux points ne sont pas définis :
1. **Que mesurer ?** Proposition : la durée réelle de la première inférence MiDaS 256×256 (même pile TFLite/GPU que LaMa), enregistrée comme score, au lieu d'un rendu synthétique.
2. **Quel modèle LaMa ?** Il n'existe pas d'export TFLite officiel ; les conversions communautaires font ~50–200 Mo, à télécharger en plus de MiDaS.
En attendant : remplissage rapide sans modèle (`EdgeFill`, plus proche couleur + flou) pour tous les niveaux. Le rendu est correct pour de petits décalages (±20 dp) ; LaMa ne vaudrait le coût que si la recette R-10 montre des artefacts gênants.

## Q-06 — Identifiant de page pour les widgets (2026-11-30, ouverte)
`WidgetEntity.pageId` est une chaîne, mais les pages de l'accueil n'ont pas encore d'identité (seulement un index de `HorizontalPager`, 3 pages fixes). Choix provisoire (réversible, sans changer le schéma) : `pageId = "home:<index>"` (`SystemWidgetPlacement.pageIdFor`). Quand les pages des Default States auront un id (v0.5, `NavigationEngine`), il faudra migrer ces valeurs. Par ailleurs l'entité n'a pas de champ « ordre » : l'empilement utilise `y` (en lignes de grille).

## Q-07 — Identifiant de page des widgets importés (2026-11-30, fusionnée dans Q-06)
L'import JSON utilise la même convention que les widgets Android (`SystemWidgetPlacement.pageIdFor`, `home:<index>`).

## Q-08 — Où vivent les fichiers `.json` des widgets ? (2026-11-30, ouverte)
`WidgetEntity.jsonConfigPath` n'a pas de convention : l'import (T-37) n'existe pas encore. Choix provisoire (réversible) du polling (T-38) : chemin absolu lu tel quel, chemin relatif résolu depuis `context.filesDir` (`widgets/WidgetConfigReader.kt` `FileWidgetConfigReader`). Proposé pour T-37 : copier le fichier importé dans `filesDir/widgets/<id>.json` et stocker le chemin relatif `widgets/<id>.json`.

## Q-09 — `launcher` peut-il dépendre de `widgets` ? (2026-11-30, tranchée par défaut)
CodeRabbit signalait que `HomeScreen` importe `widgets`, contraire au graphe historique (`launcher` ne dépendant que de `core`). Ce graphe interdisait déjà l'usage de `wallpaper` par `HomeScreen`. Option A proposée à Timothe le 2026-11-30, appliquée faute d'avis contraire : `launcher` devient la couche du dessus (racine de composition), aucune fonctionnalité ne l'importe ; option B (couche « app » supplémentaire) écartée. Règle dans `docs/ARCHITECTURE.md` (« Layering rule »), vérifiée par `CoreLayeringTest` et `LauncherLayeringTest`.

## Q-10 — Comment widgets et icônes cohabitent sur une page ? (2026-11-30, choix provisoire)
La grille de widgets (T-33) et la grille d'apps partagent la page. Choix le plus simple et réversible : les widgets vivent dans une zone en haut de la page (4 colonnes comme les icônes, lignes de 80 dp, au plus la moitié de la hauteur de l'écran, `WidgetGrid.sizeFor`) et les icônes occupent le reste, dessous, sans changement de leur grille. Hors mode édition la zone n'est haute que jusqu'au widget le plus bas ; en mode édition elle montre toutes ses lignes (les icônes descendent le temps de l'édition). Écartés pour l'instant : une grille unique où widgets et icônes se poussent (positions d'icônes non stockées aujourd'hui) et des widgets superposés aux icônes. Le nombre de lignes est déduit de la hauteur de l'écran, pas de la page mesurée, pour que l'ajout d'un widget (sans mise en page sous la main) et l'affichage utilisent la même grille.

## Q-11 — Contrat des widgets SDK et confiance des signatures (2026-11-30, ouverte)
Les specs ne disent que « bindService vers un APK SDK, vérification de signature » (03, `WidgetSdkBridge`). T-39 a fait des choix provisoires (réversibles, rien n'est encore utilisé par un écran) :
1. **Contrat** : `Messenger` plutôt qu'AIDL (pas de fichier d'interface partagé, versionnable par clés de Bundle). Action `com.phasma.launcher.sdk.action.BIND_WIDGET`, messages `MSG_RENDER` → `MSG_RENDER_RESULT` (`RemoteViews` ou Bundle de champs) / `MSG_ERROR`. Détail : `docs/SDK_WIDGETS.md`. Options : garder ; passer en AIDL ; ajouter d'autres messages (abonnement, mises à jour poussées).
2. **Rotation de clé** : un APK dont la clé actuelle n'est pas autorisée est accepté si une clé plus ancienne de sa lignée de rotation (vérifiée par Android) l'est. Options : garder (proposé) ; exiger la clé actuelle ; accepter puis ajouter automatiquement la nouvelle clé.
3. **Autoriser une signature** : pas d'interface. Proposé : dans le menu de l'appui long, « Ajouter un widget SDK… » liste les paquets qui déclarent l'action, affiche l'empreinte SHA-256 et demande « Faire confiance » avant tout bind.

## Q-12 — Quand retirer `security-crypto` ? (2026-11-30, ouverte)
T-34 remplace EncryptedSharedPreferences par `SecretStore` (Keystore AES-GCM). La dépendance reste pour `LegacyTokenMigration`, qui relit l'ancien fichier `phasma_secure_tokens` au premier démarrage après mise à jour. Choix provisoire : la garder tant qu'un téléphone peut encore avoir l'ancien fichier. Proposé : la retirer (avec `LegacyTokenMigration`) une version après la v0.4, une fois la recette R-17 validée sur le téléphone de Timothe ; un téléphone qui saute cette version devra ressaisir ses tokens.

## Q-13 — Pages d'accueil personnalisables : choix de T-69 (2026-12-01, choix provisoires)
Décision de Timothe (2026-12-01) : pages d'accueil personnalisables plus une page « Toutes les apps ». Choix faits pendant la réalisation, tous réversibles :
1. **Premier lancement** : rien n'est épinglé d'office. Chaque page d'accueil sans app affiche « Cette page est vide. Appui long sur une app du tiroir > « Ajouter à l'accueil ». Toutes vos apps sont sur la dernière page. » Option écartée : épingler les 20 premières apps sur la page 1.
2. **Grille des apps** : 4 × 5 cellules fixes par page (`HomeAppGrid.GRID`, la « grille 4×5 » de T-04), sous la zone des widgets (Q-10). Widgets et apps ont deux grilles séparées : ils ne peuvent pas prendre la même cellule, et la base refuse deux apps dans une cellule (index unique). Si l'écran est trop court (zone des widgets haute), la grille d'apps défile. Écarté : une grille unique où widgets et icônes se repoussent.
3. **Page des apps épinglées** : stockée comme un index entier (`home_apps.page`), alors que les widgets utilisent `"home:<index>"` (Q-06). Les deux devront migrer ensemble vers les ids de pages de v0.5.
4. **Ajout** : première cellule libre de la page courante, puis des pages suivantes, puis retour aux premières ; depuis la page « Toutes les apps », on commence à la page 1. Toast si tout est plein.
5. **Changer de page** : pas de glisser au bord de l'écran (le geste appartient à la page qui défile) ; à la place, « Déplacer vers la page N » dans le menu de l'app et en action TalkBack. Une même app peut être épinglée plusieurs fois.
6. **Réduire le nombre de pages** : les apps des pages retirées vont dans les cellules libres des pages restantes, en partant de la dernière ; refus avec explication si elles ne tiennent pas, ou si une page retirée contient encore des widgets (les widgets ne sont pas déplacés).
7. **Nettoyage** : une app épinglée dont l'activité de lancement n'existe plus est supprimée à chaque nouvelle liste d'apps (démarrage, puis `PACKAGE_ADDED` / `PACKAGE_REMOVED` hors mise à jour / `PACKAGE_CHANGED`). Une liste vide est ignorée (requête ratée). Depuis la revue de #36 : une app seulement désactivée (activité encore connue de PackageManager, `AppRepository.componentExists`) garde sa place, cachée, et revient quand elle est réactivée.
8. **Dock** : inchangé (5 premières apps alphabétiques), indépendant des pages.

## Q-14 — Tri intelligent des apps (T-70) (2026-12-01, ouverte)
Idée de Timothe : regrouper les apps en catégories pour les retrouver, « un truc d'IA », corrigeable, qui apprend des corrections.
Proposition par étapes, tout sur l'appareil (aucune donnée envoyée) :
1. Base : `ApplicationInfo.category` (Android 8+, renseignée par le développeur : jeux, audio, vidéo, image, social, actualités, cartes, productivité…) + règles sur le nom de paquet.
2. Correction : l'utilisateur change la catégorie d'une app ; la correction est mémorisée et prioritaire.
3. Apprentissage : un petit classifieur local (ex. naïf bayésien sur les mots du nom, du paquet et de la catégorie Android) réentraîné avec les corrections, pour classer les nouvelles apps.
À trancher : liste des catégories (fixe ou personnalisable), où les afficher (dossiers dans le tiroir, onglets, page dédiée), et à quel jalon.

## Q-15 — À quelles origines un token peut-il être envoyé ? (2026-12-01, choix provisoire)
Remarque CodeRabbit sur la PR #36 (CWE-441) : un fichier importé pouvait envoyer un token déjà enregistré vers l'URL de son choix (`Authorization: Bearer {{API_KEY}}` vers `https://attacker.example`). Choix fait (réversible) :
1. **Liaison** : chaque token est lié à des origines `schéma://hôte:port` (`widgets/TokenOrigins.kt`), stockées chiffrées à côté du token dans `SecretStore` (entrée `<CLÉ>@origins`, nom impossible pour un token `\w+`). `TokenRepository.isAllowed` / `resolveTokensFor`.
2. **Origine d'un widget** : lue dans `api.url` telle qu'écrite. Un `{{KEY}}` dans le schéma, l'hôte ou le port est refusé à l'import et au rafraîchissement (sinon l'origine dépendrait d'une valeur secrète). Les tokens restent permis dans le chemin, la requête et les en-têtes. Toute URL avec userinfo (`@` avant l'hôte, brut ou `%40`, même vide) est refusée (CWE-346, revue de #37), et le fetcher recalcule l'origine sur l'URL réellement résolue juste avant l'envoi (`TokenOrigins.ofResolved`) : elle doit être celle à laquelle les tokens sont liés.
3. **Import** : un token saisi est lié à l'origine du widget. Un token déjà enregistré mais lié à d'autres origines demande une confirmation explicite (« Le widget X veut utiliser le token CLÉ vers hôte Y », bouton « Autoriser et importer ») ; sans accord, rien n'est créé ni lié. Un token enregistré sans aucune origine est redemandé.
4. **Rafraîchissement** : `WidgetDataFetcher` refuse avant tout appel si un token n'est pas lié à l'origine (requête initiale comprise) ; les redirections restaient déjà limitées à la même origine.
5. **Migration douce** (`TokenOriginMigration`, une fois par processus, avant un import et avant un tour de polling) : un token sans origine est lié à l'origine du premier widget enregistré (ordre de la table) qui l'utilise ; sinon il reste non lié, n'est jamais envoyé et sera redemandé.
Limites : `webSocketUrl` n'est pas encore utilisé ; ses tokens sont liés à l'origine de `api.url`, et le futur client WebSocket devra appliquer la même règle. Pas encore d'écran pour voir ou retirer les origines d'un token.
Options : garder (proposé) ; autoriser une liste d'origines déclarée dans le fichier (toujours confirmée) ; lier par hôte seulement (sans port).

## Q-16 — Règles du moteur de Screen States (T-41 / T-45) (2026-11-30, choix provisoires)
Choix faits pendant la réalisation, tous réversibles (constantes dans `ScreenStateTriggerEvaluator`, règles dans `TriggerConditions` et `TriggerDecider`) :
1. **Valeurs non numériques** : en `gt` / `lt`, si l'une des deux valeurs n'est pas un nombre fini (`Double`, point décimal, espaces ignorés), la condition est **fausse** (avant : la valeur valait 0.0, donc « abc » > -1 était vrai). « 12,5 » n'est pas un nombre. `eq` reste une égalité de texte exacte (« 1.0 » ≠ « 1 »), `contains` ignore la casse. Une valeur absente (pas encore de données, champ inconnu, `null`) rend toute condition fausse. Écartés : ignorer la condition (garder l'état précédent), accepter la virgule.
2. **Anti-rebond** : une valeur doit tenir 30 s avant de compter, à l'activation comme à la désactivation. Au démarrage, rien ne se passe avant 30 s.
3. **Priorité** : parmi les déclencheurs remplis, le plus haut `priority` gagne (égalité : plus petit id). Un état activé par déclencheur est remplacé (pas suspendu) par un état de priorité strictement supérieure ; il revient quand celui-ci s'arrête, si sa condition tient encore.
4. **Activation par l'utilisateur** : jamais remplacée ni arrêtée par le moteur. Exception : « Réactiver » depuis une page gauche d'un état à déclencheur automatique, qui s'arrête ensuite avec son événement.
5. **Désactiver définitivement** (état actif ou page gauche) : le moteur ne le relance pas tant que la condition reste remplie ; il redevient candidat dès qu'elle est fausse (mémoire seulement, voir GAPS).
6. **États suspendus** : jamais réactivés par le moteur. Condition fausse → `eventStillActive = false` ; de nouveau vraie → `true` (le badge T-48 s'en servira). **Fin d'événement** (page retirée sans bruit) : pour un déclencheur avec planning (planning seul ou combiné), à la fermeture du créneau ; pour une condition API seule, quand elle reste fausse 30 min. Un état manuel suspendu ne part jamais seul.
7. **Réactiver** pendant qu'un autre état est actif : l'actif part dans la pile (rien n'est perdu). Activer un autre état depuis le menu remplace l'actif sans le suspendre.
8. **Planning** : créneaux hebdomadaires en heure locale de l'appareil, début inclus, fin exclue ; fin ≤ début = passage de minuit (le jour est celui du début), début = fin = 24 h.

## Q-17 — Parallax d'un widget placé derrière une couche (T-30) (2026-12-01, choix provisoire)
Un widget avec `depthLayerIndex = k` (k ≥ 1) est dessiné juste devant la couche k et se déplace avec le facteur de cette couche (`ParallaxController.layerFactor(k, n)`), pour rester « posé » sur elle pendant que les couches plus proches glissent devant lui. À `k = 0` (devant tout, le défaut) il ne bouge pas, comme avant T-30 et comme les icônes et le dock. Conséquence : passer de « Devant tout » à « Derrière le premier plan » fait passer le widget d'immobile à presque autant de mouvement que le premier plan (facteur 1 − 0,5/n, soit 0,83 avec 3 couches). Choix d'implémentation (réversibles) : la profondeur stockée est bornée à `n − 1` au dessin (derrière la couche la plus profonde, opaque, le widget serait invisible) et à 0 sans couches ; les couches plus proches sont redessinées par-dessus le widget, coupées à ses bords, plutôt que de déplacer la grille de widgets hors du pager. La zone tactile ne suit pas la parallax (au plus 20 dp d'écart, GAPS).
Options : garder (proposé) ; faire suivre aussi la tilt à un widget « Devant tout » (facteur 1, comme le premier plan) ; ou un facteur intermédiaire entre la couche k et la couche k − 1.

## Q-18 — Zones de geste 80 % / 20 % : cohabitation avec le dock et la grille (2026-12-01, choix provisoire)
T-15 branche `GestureZoneHandler` sur le `pointerInput` du `HorizontalPager` de `HomeScreen`. Comment les gestes se partagent :
1. **Zones** : mesurées sur la hauteur du pager (plein écran). Départ au-dessus de 80 % → tiroir (comme avant) ; départ à 80 % ou plus bas → `onBottomZoneSwipeUp`. Une seule action par glissement, après 150 px vers le haut.
2. **Dock** : il est dessiné au-dessus du pager (frère dans la même `Box`) et a son propre `detectVerticalDragGestures` ; un glissement parti du dock ne descend pas au pager et ouvre toujours le tiroir (seuil 80 px). Le dock étant dans les 20 % du bas, la zone basse effective est la bande hors dock : de part et d'autre du dock, l'indicateur de pages et le bas de la grille d'apps.
3. **Grille d'apps et widgets** : enfants des pages ; leurs gestes (appui long puis glisser d'une app, édition des widgets) consomment le mouvement et passent avant ceux du pager. Avant l'appui long, `appGestures` (`HomeAppsPage.kt`) ne consomme que l'appui initial : un glissement vertical parti d'une icône devrait donc remonter au pager et suivre la règle des zones selon son point de départ (non vérifié sur appareil, R-19 étape 9 et R-23).
4. **Page « Toutes les apps »** : aucune des deux actions (sa liste défile).
Options : garder (proposé) ; mesurer les 20 % au-dessus du dock seulement ; faire ouvrir le menu Screen State aussi depuis le dock quand un état est actif. À trancher avec T-47.

## Q-19 — Navigation et pages des Screen States (T-43 / T-44 / T-47 / T-48) (2026-12-01, choix provisoires)
Choix faits pendant la réalisation, tous réversibles :
1. **Position dans le pager** : les pages ont une clé stable (`NavigationAxis.keyAt`) ; quand la pile gauche ou le nombre de pages change, le pager garde la même page à l'écran (même état suspendu, même page d'accueil, « Toutes les apps »). Une page gauche qui disparaît sous l'utilisateur (« Réactiver », « Fermer », fin d'événement) le laisse sur la page voisine ; « Suspendre », « Quitter » et « Réactiver » ramènent en plus à l'accueil (animé).
2. ~~**Badge « vu »** : en mémoire seulement (pas de changement de schéma Room dans ce lot). Un champ manque pour le persister : une colonne `suspended_states.badgePending` (booléen, défaut faux) ou équivalent, à ajouter par le lot qui a le droit de migrer. Pas de badge si la page de l'état est à l'écran au moment de la reprise.~~ Tranché à la fusion de #43 : colonne `suspended_states.badgePending` (migration v5), relue et écrite par `NavigationEngine`.
3. **Widgets compacts** : champs de `layouts.compact` dans l'ordre ; si absent ou sans champ connu, les deux premiers champs de la disposition complète. Seuls les widgets JSON liés (`ScreenState.widgetIds`) sont affichés.
4. **`OVERLAY_LEFT`** : même page que `FULL_REPLACE` tant que l'overlay n'existe pas (cohérent avec GAPS du moteur).
5. **« Aller à l'accueil »** (menu de zone basse) : défile vers l'index 0 de l'axe, qui montre la page de l'état actif ; il ne désactive rien. Autre lecture possible : revenir au Default State (= « Suspendre »).
6. **Injection de test** : récepteur `ScreenStateDebugReceiver` présent dans le build debug seulement, protégé par la permission `DUMP` (tenue par `adb shell`, jamais accordée aux apps tierces).
Options : garder (proposé) ; persister le badge dès qu'une migration est possible ; afficher aussi les widgets Android liés.

## Q-20 — Apps d'accueil par Default State, et lock screen d'un état suspendu (2026-12-01, choix provisoires)
1. **Modèle** : les apps épinglées (T-69) étaient par page, pas par Default State. Migration minimale v4 → v5 (`Migrations.MIGRATION_4_5`) : `home_apps.defaultStateId` (table reconstruite, index unique `defaultStateId, page, cellX, cellY`). S'il n'existe aucun Default State, « Principal » est créé (id `principal`, actif) ; s'il en existe sans actif, le premier devient actif. Toutes les apps existantes vont au Default State actif, même page, même cellule : aucune perte (`MigrationsTest`, 3 cas). Sur une installation neuve, « Principal » est créé au démarrage (`DefaultStateManager.initialize`).
2. **Ce qui reste commun** : widgets, dock, fond d'écran, nombre de pages, pages globales. Le nombre de pages s'applique à tous : une réduction déplace les apps de chaque Default State, et un refus pour l'un annule tout.
3. **Création** : « copier les apps de la page courante » les copie sur la **même page** et les mêmes cellules du nouveau Default State (pas sur sa page 1) ; le nouveau devient actif.
4. **Lock screen** : sans état actif, l'état suspendu le plus récent (index -1) reste affiché s'il est en `KEEP_SCREEN_STATE` ; un état plus ancien en KEEP est ignoré.
Options : garder (proposé) ; rattacher aussi widgets et dock au Default State (migration de `widgets.pageId`) ; nombre de pages par Default State (dans `pageLayoutJson`).
