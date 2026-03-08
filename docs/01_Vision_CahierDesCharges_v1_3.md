**CustomLauncher**

Application Android --- Launcher & Lock Screen personnalisés

**Vision & Cahier des charges**

Version 1.3 · Mars 2025

**1. Vision générale**

CustomLauncher est une application Android qui remplace à la fois
l\'écran d\'accueil (launcher) et l\'écran de verrouillage du système.
Elle offre à l\'utilisateur un contrôle total sur l\'expérience visuelle
de son appareil, en combinant personnalisation avancée, rendu IA, et
affichage dynamique de données en temps réel via des widgets.

L\'application se distingue des launchers classiques par trois piliers
fondamentaux :

-   Un rendu visuel profond : fond d\'écran à plusieurs couches de
    profondeur animées par l\'accéléromètre, générées par IA

-   Un système de widgets ouvert : widgets système, JSON importables ou
    SDK maison, connectés à n\'importe quelle API

-   Une gestion intelligente des ressources : polling adaptatif selon le
    contexte (veille vs événement temps réel)

**1.1 Positionnement**

  ----------------------- -----------------------------------------------
  **Critère**             **Positionnement**

  Cible                   Utilisateurs avancés, passionnés de
                          personnalisation, développeurs

  Plateforme              Android 8.0+ (API 26), optimisé pour Android
                          12+

  Distribution            Usage personnel / sideload, évolutif vers Play
                          Store

  Modèle                  Application gratuite, open-source possible
  ----------------------- -----------------------------------------------

**1.2 Problèmes résolus**

-   Fond d\'écran avec effet de profondeur 3D calculé par IA depuis une
    photo quelconque

-   Remplacement du lock screen avec la même cohérence visuelle

-   Widgets capables de basculer dynamiquement entre mode veille et mode
    temps réel

-   Expérience unifiée entre home screen et lock screen

-   États contextuels (Screen States) avec navigation intuitive par
    glissement et États Par Défaut interchangeables

**2. Fonctionnalités principales**

**2.1 Écran de verrouillage --- Lock Screen**

**Mode Overlay (défaut)**

-   Avantage : compatible tous les appareils, aucun risque

-   Limite : double interaction (swipe CustomLauncher + déverrouillage
    système)

**Mode Remplacement complet (Device Admin)**

-   Avantage : expérience fluide, un seul swipe/code

-   Limite : nécessite activation manuelle dans les paramètres

**Éléments de l\'interface lock screen :**

-   Horloge analogique ou numérique (police, taille, position
    personnalisables)

-   Date complète (format court ou long, localisation française par
    défaut)

-   Widgets compacts (météo, prochain rendez-vous, dernier message\...)

-   Fond d\'écran partagé ou distinct de l\'écran d\'accueil

-   Geste de déverrouillage : swipe vers le haut avec retour haptique

**Relation avec les Screen States :**

Le lock screen suit le Screen State actif : fond d\'écran et widgets du
Screen State sont appliqués au lock screen dès l\'activation. Si un
Screen State est suspendu, le comportement du lock screen est
configurable par Screen State :

-   Option A : conserver le visuel du Screen State suspendu sur le lock
    screen

-   Option B : revenir au visuel du Default State actif

Ce paramètre est défini lors de la configuration du Screen State.

**2.2 Écran d\'accueil --- Home Screen / Launcher**

-   Grille configurable (4×5, 5×6, etc.), icônes redimensionnables

-   Dock fixe en bas d\'écran (4 à 6 applications)

-   Recherche d\'application intégrée

-   Tiroir d\'applications complet (app drawer) avec tri alphabétique ou
    par usage

-   Navigation entre plusieurs pages par swipe horizontal
    (gauche/droite)

-   Indicateur de page animé, transition configurable (fondu, slide,
    cube\...)

**2.3 Fond d\'écran avec profondeur IA**

-   Sélection de l\'image depuis la galerie ou l\'appareil photo

-   Analyse IA (MiDaS via TFLite) → génération d\'une depth map

-   Découpage automatique en N couches (2 à 5) selon des seuils de
    profondeur

-   Inpainting adaptatif des zones manquantes selon la puissance GPU

-   Traitement effectué une seule fois, résultat mis en cache

**Distribution du modèle MiDaS (\~30 MB) :**

Le modèle est téléchargé au premier lancement (non inclus dans l\'APK).
L\'onboarding intègre une barre de progression pour le téléchargement.
Si aucun réseau n\'est disponible, la fonctionnalité de profondeur est
désactivée et peut être relancée depuis les paramètres. Le modèle est
mis en cache localement après le premier téléchargement.

**2.4 Système de widgets**

  ---------------------- ---------------------------- ----------------------------
  **Source**             **Description**              **Notes**

  Widgets système /      Tout widget Android standard 
  tiers                  via AppWidgetHost            

  Widgets JSON           Fichier .json : URL API,     Tokens stockés séparément
  importables            JSONPath, style, polling,    dans
                         Screen State triggers        EncryptedSharedPreferences

  Widgets SDK maison     APK dédié : profondeur,      
                         Screen States, thème,        
                         layouts multiples par état   
  ---------------------- ---------------------------- ----------------------------

**Schéma JSON des widgets importables :**

Le fichier .json définit la source de données, les champs affichés, le
style, et optionnellement un déclencheur de Screen State. Les tokens
d\'authentification sont référencés par nom (ex. {{TOKEN_F1}}) et jamais
stockés dans le fichier JSON --- ils sont gérés séparément dans
EncryptedSharedPreferences (Android Keystore).

Opérateurs de condition supportés : eq, gt, lt, contains. Un widget peut
déclencher un seul Screen State. Layouts disponibles : compact (page
gauche synthétique) et full (page complète du Screen State).

**2.5 Screen States --- Système d\'états contextuels**

Un Screen State est une configuration complète de l\'interface (fond
d\'écran, pages, widgets, lock screen, AOD) déclenchée automatiquement
ou manuellement selon le contexte.

**Déclencheurs**

  ----------------------- -----------------------------------------------
  **Déclencheur**         **Description**

  Condition API           Une valeur JSON atteint un seuil ou un état
                          précis (ex : session_active == true)

  Planning calendaire     Plage horaire définie --- activation et
                          désactivation automatiques

  Combinaison Planning +  Le planning ouvre une fenêtre, l\'API confirme
  API                     l\'activation

  Manuel                  L\'utilisateur active/désactive depuis
                          l\'interface
  ----------------------- -----------------------------------------------

**2.5.1 Désactivation temporaire --- Page gauche par Screen State**

Lorsqu\'un Screen State est actif et que l\'utilisateur souhaite le
désactiver temporairement (l\'événement reste en cours), l\'interface
revient sur l\'État Par Défaut actif. Le Screen State suspendu est
matérialisé par une page dédiée, accessible en swipant vers la gauche.

**Principe de navigation**

Le Default State possède ses propres pages, navigables par swipe vers la
droite (Home → Page 2 → Page 3\...). Chaque Screen State suspendu ajoute
une page à gauche de la page d\'accueil par défaut. Cette page est une
vue synthétique de l\'état suspendu : ses données en direct, son fond
d\'écran réduit, et un bouton de réactivation.

*\> Structure de navigation avec un Screen State suspendu :*

*\> \[Page SS_F1\] ← \[Home défaut\] → \[Page 2\] → \[Page 3\]*

*\> Structure avec deux Screen States suspendus simultanément :*

*\> \[Page SS_Bourse\] ← \[Page SS_F1\] ← \[Home défaut\] → \[Page 2\] →
\[Page 3\]*

**Règles de comportement :**

-   Chaque Screen State suspendu correspond à exactement une page à
    gauche --- pas ses pages internes, mais une page synthétique dédiée

-   L\'ordre dans la pile gauche suit l\'ordre de suspension : le plus
    récemment suspendu est le plus proche de la page Home (à sa gauche
    immédiate)

-   Un badge ou une teinte de couleur identifie chaque page gauche par
    son Screen State d\'origine

-   L\'indicateur de pages (barre de points) reflète la position
    courante, y compris les pages gauches

-   Les pages globales (tiroir d\'apps, contacts) restent accessibles
    depuis n\'importe quelle position par swipe vers le haut (zone haute
    80% de l\'écran)

**Page d\'un Screen State suspendu --- contenu :**

-   Fond d\'écran du Screen State en arrière-plan (sans parallax pour
    économiser les ressources)

-   Widgets en mode compact : les données continuent d\'être mises à
    jour en temps réel (polling maintenu)

-   Bouton \'Réactiver\' : repasse en mode Screen State complet avec la
    transition configurée

-   Bouton \'Désactiver définitivement\' : arrête la surveillance de
    l\'événement et supprime la page gauche

-   Badge animé (pulsation scale 1.0→1.2, 1s, repeat) si l\'événement
    reprend pendant la suspension --- vibration courte unique à
    l\'apparition, disparaît à la consultation de la page gauche

**Réactivation et désactivation automatique :**

-   Si l\'utilisateur appuie sur \'Réactiver\' depuis la page gauche →
    transition vers le Screen State complet, la page gauche disparaît

-   Si le TriggerEvaluator détecte que la condition n\'est plus remplie
    (événement terminé) → la page gauche disparaît silencieusement

-   Si l\'événement reprend alors que l\'état est suspendu → badge animé
    sur la page gauche, l\'utilisateur décide de réactiver manuellement

**2.5.2 États Par Défaut multiples --- Default States**

L\'utilisateur peut définir plusieurs configurations appelées États Par
Défaut. Chaque Default State est une configuration complète et
indépendante de l\'interface, servant de base permanente en dehors de
tout Screen State actif.

**Qu\'est-ce qu\'un Default State ?**

-   Pages d\'accueil dédiées (layout, disposition des widgets, ordre des
    pages, swipe vers la droite)

-   Fond d\'écran propre avec ses couches de profondeur et son effet
    parallax

-   Configuration du dock, du lock screen et de l\'AOD

-   Pages globales propres au Default State (tiroir d\'apps,
    contacts\...)

-   Aucun déclencheur automatique --- le changement est toujours initié
    par l\'utilisateur

**Changement de Default State :**

-   Long-press sur l\'indicateur de pages → sélecteur de Default States

-   Swipe vers le bas depuis la barre de statut → panneau rapide avec
    raccourci de changement

-   Raccourci configurable dans un widget ou via un bouton dédié dans
    une page

-   Les Screen States actifs restent actifs --- ils s\'appliquent
    par-dessus le nouveau Default State

-   La pile gauche (Screen States suspendus) est préservée lors du
    changement de Default State

**Relation entre Default States et Screen States :**

  ----------------------- -----------------------------------------------
  **Situation**           **Comportement**

  Default State actif     Le Screen State remplace les pages visibles ---
  pendant un Screen State le Default State est mis en arrière-plan

  Désactivation           Retour aux pages du Default State actif + une
  temporaire d\'un Screen page gauche ajoutée pour le Screen State
  State                   suspendu

  Changement de Default   Le Screen State continue de s\'afficher ; à sa
  State pendant un Screen désactivation, le nouveau Default State
  State actif             apparaît

  Changement de Default   La pile gauche est préservée ; les pages
  State avec des états    gauches des états suspendus s\'affichent
  suspendus               par-dessus le nouveau Default State
  ----------------------- -----------------------------------------------

**2.6 Système de gestes**

Tous les gestes sont définis pour éviter les conflits. CustomLauncher
étant déclaré comme launcher par défaut, Android désactive
automatiquement le back gesture système sur l\'écran d\'accueil.

  ----------------------- -----------------------------------------------
  **Geste**               **Action**

  Swipe gauche / droite   Navigation entre pages (pages gauches ← Home →
                          pages droites)

  Swipe haut --- zone     Tiroir d\'applications / pages globales
  haute (80% supérieur de 
  l\'écran)               

  Swipe haut --- zone     Menu Screen State actif : Désactiver
  basse (20% inférieur de temporairement / Désactiver définitivement
  l\'écran)               

  Long press sur          Sélecteur de Default States
  l\'indicateur de pages  

  Swipe bas depuis la     Panneau de notifications système (non
  barre de statut         intercepté)
  ----------------------- -----------------------------------------------

La zone basse (20% inférieur) dispose d\'un indicateur visuel discret
lorsqu\'un Screen State est actif, pour guider l\'utilisateur vers ce
geste. Cet indicateur est configurable (visible, minimal ou masqué).

**2.7 Gestion intelligente de l\'énergie**

-   Mode veille : WorkManager, intervalle minimum 15 min, compatible
    Doze

-   Mode événement : coroutines Kotlin + WakeLock partiel, 1 à 60
    secondes

-   WebSocket supporté pour du push serveur sans polling

-   Arrêt automatique à la sortie du Screen State

**2.8 Always On Display --- DreamService**

  ----------------------- -----------------------------------------------
  **Mode**                **Description**

  Mode Partagé            Réutilise l\'UI du lock screen. Cohérence
                          visuelle maximale.

  Mode Minimal            Heure en grand, date, 2 widgets max. Fond noir,
                          optimisé OLED.
  ----------------------- -----------------------------------------------

**3. User Stories**

**3.1 Mise en place initiale**

  ----------------------- -----------------------------------------------
  **ID**                  **En tant que\... je veux\... afin de\...**

  US-01                   En tant qu\'utilisateur, je veux choisir
                          CustomLauncher comme launcher par défaut afin
                          de remplacer l\'écran d\'accueil système.

  US-02                   En tant qu\'utilisateur, je veux activer le
                          mode overlay du lock screen afin de
                          personnaliser mon écran de verrouillage sans
                          droits admin.

  US-03                   En tant qu\'utilisateur, je veux activer le
                          mode Device Admin afin d\'obtenir un
                          remplacement complet du lock screen sans double
                          interaction.
  ----------------------- -----------------------------------------------

**3.2 Personnalisation visuelle & profondeur**

  ----------------------- -----------------------------------------------
  **ID**                  **User Story**

  US-04                   En tant qu\'utilisateur, je veux sélectionner
                          une photo depuis ma galerie afin de l\'utiliser
                          comme fond d\'écran avec effet de profondeur.

  US-05                   En tant qu\'utilisateur, je veux que l\'IA
                          génère automatiquement les couches de
                          profondeur afin d\'obtenir un effet parallax
                          fluide.

  US-06                   En tant qu\'utilisateur, je veux définir la
                          profondeur d\'un widget (depthLayerIndex) afin
                          qu\'une couche du fond d\'écran le recouvre
                          partiellement.
  ----------------------- -----------------------------------------------

**3.3 Screen States & Navigation**

  ----------------------- -----------------------------------------------
  **ID**                  **User Story**

  US-07                   En tant qu\'utilisateur, je veux créer un
                          Screen State \'Course F1\' déclenché par
                          condition API afin que mon interface bascule
                          automatiquement pendant les courses.

  US-08                   En tant qu\'utilisateur, je veux désactiver
                          temporairement un Screen State actif via un
                          swipe haut depuis la zone basse de l\'écran
                          afin de consulter mon layout normal sans
                          arrêter la surveillance de l\'événement.

  US-09                   En tant qu\'utilisateur, je veux retrouver une
                          page dédiée au Screen State suspendu en swipant
                          à gauche afin d\'accéder rapidement à ses
                          données live.

  US-10                   En tant qu\'utilisateur, ayant suspendu deux
                          Screen States, je veux que chacun occupe une
                          page à gauche distincte afin de consulter
                          chaque contexte indépendamment.

  US-11                   En tant qu\'utilisateur, je veux que la page
                          gauche d\'un Screen State suspendu disparaisse
                          automatiquement quand son événement se termine.

  US-12                   En tant qu\'utilisateur, je veux réactiver un
                          Screen State depuis sa page gauche afin de
                          repasser en mode complet d\'un appui.

  US-13                   En tant qu\'utilisateur, je veux accéder aux
                          pages globales (apps, contacts) depuis
                          n\'importe quelle position par un swipe haut
                          dans la zone haute de l\'écran.

  US-14b                  En tant qu\'utilisateur, je veux configurer le
                          comportement du lock screen quand un Screen
                          State est suspendu (garder son visuel ou
                          revenir au Default State).
  ----------------------- -----------------------------------------------

**3.4 États Par Défaut multiples**

  ----------------------- -----------------------------------------------
  **ID**                  **User Story**

  US-14                   En tant qu\'utilisateur, je veux créer
                          plusieurs Default States (Semaine,
                          Week-end\...) afin d\'adapter mon interface à
                          mes contextes de vie.

  US-15                   En tant qu\'utilisateur, je veux changer de
                          Default State par long-press sur l\'indicateur
                          de pages afin de passer d\'une configuration à
                          une autre rapidement.

  US-16                   En tant qu\'utilisateur, je veux que les Screen
                          States actifs continuent de fonctionner quand
                          je change de Default State.

  US-17                   En tant qu\'utilisateur, je veux que la pile
                          gauche (états suspendus) soit préservée lors
                          d\'un changement de Default State.
  ----------------------- -----------------------------------------------

**4. Contraintes et limites**

**4.1 Contraintes Android**

-   Le remplacement du lock screen utilise des contournements légitimes
    (overlay et Device Admin) avec des limitations inhérentes

-   WorkManager impose un minimum de 15 minutes entre deux exécutions

-   Les receivers SCREEN_ON/OFF doivent être enregistrés dynamiquement
    depuis Android 8+

-   Le DreamService est déclenché uniquement en charge ou en dock

-   SYSTEM_ALERT_WINDOW doit être accordée manuellement

-   Sur Android 12+, le back gesture système est automatiquement
    désactivé par Android sur le launcher --- pas de conflit avec la
    navigation par swipe

**4.2 Permissions --- Ordre d\'onboarding**

Les permissions sensibles sont demandées dans l\'ordre suivant, avec
fallback documenté en cas de refus :

  ----------------------- -----------------------------------------------
  **Étape**               **Permission / Activation**

  1                       SYSTEM_ALERT_WINDOW --- obligatoire pour le
                          mode overlay lock screen

  2                       BIND_APPWIDGET --- pour les widgets système et
                          tiers

  3                       Device Admin (optionnel) --- proposé séparément
                          avec explication claire, refus → mode overlay

  4                       Téléchargement modèle MiDaS --- déclenché au
                          premier usage de la fonctionnalité profondeur
  ----------------------- -----------------------------------------------

Chaque refus entraîne un mode dégradé documenté, sans blocage de
l\'application.

**4.3 Hors périmètre (v1)**

-   Synchronisation cloud des configurations

-   Thèmes et packs d\'icônes communautaires

-   Authentification OAuth pour les widgets (uniquement Bearer token en
    v1)

-   Support tablette et ChromeOS

-   Déclenchement automatique de changement de Default State

**5. Roadmap de développement**

  ----------------------- -----------------------------------------------
  **Phase**               **Contenu**

  Phase 1 --- Base        LauncherActivity (HOME), Lock Screen (overlay +
                          Device Admin), ScreenEventReceiver,
                          DreamService (AOD)

  Phase 2 --- Visuel IA   WallpaperRenderer, TFLite MiDaS (téléchargement
                          au 1er lancement + onboarding progress),
                          LayerSplitter, inpainting adaptatif (seuils GPU
                          définis), ParallaxController

  Phase 3 --- Profondeur  Z-order widgets × couches depth
  widgets                 (depthLayerIndex dans WidgetPlacement), slider
                          de profondeur, prévisualisation occlusion

  Phase 4 --- Widgets &   AppWidgetHost, import JSON (schéma v1 défini),
  Import                  SDK maison, drag & drop, Room (migrations
                          manuelles versionnées dès cette phase),
                          stockage tokens EncryptedSharedPreferences

  Phase 5 --- Screen      ScreenStateManager, DefaultStateManager,
  States & Navigation     NavigationEngine (pages gauches synthétiques +
                          pages droites), TriggerEvaluator, transitions,
                          système de gestes (zones swipe haut), badge
                          animé, lock screen × Screen States

  Phase 6 --- API &       ApiPollingManager, WorkManager, mode événement
  Énergie                 (WakeLock + coroutines), WebSocket

  Phase 7 --- Settings &  Settings complet, sélecteur de Default States,
  Polish                  onboarding (permissions dans l\'ordre défini +
                          téléchargement MiDaS), tests instrumentés
  ----------------------- -----------------------------------------------
