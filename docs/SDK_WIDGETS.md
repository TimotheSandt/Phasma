# Widgets SDK — contrat hôte ↔ APK (protocole v1, proposé)

> Statut : **proposition à valider par Timothe** (`docs/QUESTIONS.md` Q-11). Les specs (01 §widgets SDK, 03 `WidgetSdkBridge`) disent seulement « bindService vers un APK SDK, vérification de signature » ; tout ce qui suit est un choix de T-39. Côté hôte : `app/src/main/java/com/phasma/launcher/widgets/WidgetSdkBridge.kt` et `widgets/sdk/`.

## 1. Confiance : liste d'autorisation de signatures
- Avant **chaque** bind (premier et chaque reconnexion), l'hôte lit les certificats du paquet et calcule leur SHA-256 (`SdkPackageInspector`) :
  - API 28+ : `GET_SIGNING_CERTIFICATES` / `SigningInfo` (`apkContentsSigners` = clé actuelle ; `signingCertificateHistory` = lignée de rotation v3 vérifiée par Android) ;
  - API 26–27 : `GET_SIGNATURES` (tous les signataires).
- Décision pure `SdkSignaturePolicy.decide` (comparaison stricte, empreintes normalisées en 64 caractères hexadécimaux majuscules ; `AB:CD:…` accepté en saisie) :
  - paquet absent → refus `NOT_INSTALLED` ; aucun certificat → `UNSIGNED` ;
  - plusieurs signataires simultanés : **tous** doivent être autorisés ;
  - un seul signataire : la clé actuelle est autorisée, **ou** une clé plus ancienne de la lignée de rotation l'est (accès marqué `viaRotation`, journalisé) ;
  - sinon `NOT_ALLOWLISTED`.
  - erreur de lecture (PackageManager, DataStore) → `CHECK_FAILED` : la vérification échoue fermée, sans planter le launcher (`SdkAccessCheck.run`).
- Liste persistée dans DataStore (`phasma_prefs`, clé `sdk_widget_allowed_sha256`) par `SdkAllowlistRepository` (`allow`, `revoke`). Pas encore d'interface pour la remplir (GAPS).
- Obtenir l'empreinte d'un APK : `apksigner verify --print-certs mon-widget.apk` (ligne « SHA-256 digest »).

## 2. Service à exposer par l'APK SDK
```xml
<service
    android:name=".MonWidgetService"
    android:exported="true">
    <intent-filter>
        <action android:name="com.phasma.launcher.sdk.action.BIND_WIDGET" />
    </intent-filter>
</service>
```
- L'hôte résout le premier service **exporté** du paquet qui déclare cette action, puis le lie par un `Intent` explicite (action + composant) avec `BIND_AUTO_CREATE`.
- `onBind` doit renvoyer `Messenger(handler).binder`. Un binder nul → refus `NULL_BINDING`.
- L'hôte déclare `<queries>` sur cette action (visibilité des paquets, API 30+).

## 3. Messages (`Message.what`, données dans `Message.data`)
Constantes : `widgets/sdk/SdkWidgetContract.kt`.

| what | Sens | Données |
|---|---|---|
| `1` MSG_RENDER | hôte → SDK, `replyTo` = Messenger de l'hôte | `protocolVersion` (Int, 1), `widgetId` (String), `depthLayerIndex` (Int), `screenStateId` (String ou absent), `darkTheme` (Boolean), `widthDp`, `heightDp` (Int, 0 = inconnu) |
| `2` MSG_RENDER_RESULT | SDK → `replyTo` | `widgetId` (String, recopié, obligatoire), `remoteViews` (`RemoteViews`, facultatif), `fields` (Bundle de String, facultatif) |
| `3` MSG_ERROR | SDK → `replyTo` | `widgetId`, `errorMessage` (String) |

Règles côté hôte :
- Une réponse n'est acceptée que si `Message.sendingUid` est l'uid du paquet vérifié **et** que la connexion est `Connected` (voir §4) ; sinon elle est ignorée.
- Réponse sans `widgetId`, `what` inconnu, ou parcel mal formé : ignorée (journalisée), jamais de plantage.
- `fields` : 32 champs au plus (premiers par ordre de clé), clés tronquées à 64 caractères, valeurs à 256 ; `errorMessage` tronqué à 256.
- Le dernier résultat par `widgetId` est exposé par `WidgetSdkBridge.renders(paquet)` (`StateFlow`).

## 4. Cycle de vie de la connexion
`WidgetSdkBridge.connect(paquet)` → `StateFlow<SdkConnectionState>` : `Disconnected`, `Connecting(tentative)`, `Connected`, `Refused(raison)`. Transitions dans la machine pure `SdkBindingMachine` :
- Le canal (`Messenger` du service exposé, réponses acceptées) n'est ouvert qu'en `Connected`, c'est-à-dire avec un binder reçu d'Android **et** une vérification autorisée faite depuis la dernière perte du canal.
- `onServiceDisconnected` (processus SDK mort) : le canal est fermé aussitôt et `Connecting`. Android relie tout seul, mais le nouveau binder n'est utilisé qu'après une **nouvelle vérification de signature** ; un refus (empreinte retirée, paquet réinstallé avec une autre clé) délie (`unbindService`) et passe en `Refused`. Une vérification en cours au moment de la perte est annulée et ne peut pas ouvrir le binder suivant.
- Modification de la liste d'autorisation (ajout ou retrait) : chaque canal ouvert est fermé puis revérifié, et une vérification en cours (avant le premier bind ou avant une reconnexion) est relancée, son ancien résultat ne pouvant plus produire de bind ; un paquet retiré est délié. Une erreur de lecture de la liste déclenche aussi la revérification (qui échoue alors fermée, `CHECK_FAILED`) et la surveillance reprend ensuite (`recheckSignals`).
- Une réponse reçue hors de `Connected` (après `disconnect`, un refus ou l'abandon des tentatives) est ignorée, même si elle vient du bon uid.
- `onBindingDied` : `unbindService`, puis nouvelle tentative après 1 s, 2 s, 4 s (signature revérifiée à chaque fois) ; au-delà de 3 → `Refused(RECONNECT_EXHAUSTED)`. Une connexion restée ouverte 30 s remet le compteur à zéro.
- `bindService` qui renvoie `false` ou lève `SecurityException` → `Refused(BIND_FAILED)` (avec `unbindService`).
- `disconnect(paquet)` annule les tentatives et délie.

## 5. Hors de ce lot
APK SDK d'exemple, interface d'autorisation et d'ajout, affichage des widgets SDK sur l'accueil, persistance d'un widget SDK dans `WidgetEntity` : voir `docs/GAPS.md` (« Widgets SDK »).

## 6. Widget DSL (T-76, v1)

> Choix d'implémentation : `docs/QUESTIONS.md` Q-35. Code : `app/src/main/java/com/phasma/launcher/widgets/dsl/` (Kotlin pur, testé sur JVM) et `widgets/dsl/render/DslRenderer.kt` (Compose).

Un widget JSON (schéma v1 ci-dessus, `docs/exemples/`) peut porter un champ `"dsl"` : un texte, ou une liste de lignes (plus lisible en JSON, les lignes sont jointes par des retours à la ligne). Le launcher l'**interprète sur l'appareil**, sans compilation : le texte est analysé, évalué avec les valeurs des `fields` reçues par le polling, puis dessiné en Compose à la place du titre et des champs. Les widgets sans `"dsl"` ne changent pas. La syntaxe reprend celle de l'extension 05 (§3 et §5) pour qu'un compilateur (Rust, vers Swift ou une cible Linux) reste possible plus tard.

- **Données** : uniquement celles du polling existant. `data.<id>` (ou `state.<id>`, orthographe de la référence) lit la valeur du champ `<id>`, extraite par son `jsonPath` comme d'habitude. Une valeur qui est un tableau ou un objet JSON (`"jsonPath": "$.points"`) se parcourt (`for`) et s'indexe (`data.points[0].x`). Le DSL n'a **aucun accès réseau ni fichier**. Un champ inconnu est une erreur ; une valeur absente s'affiche « — ».
- **Erreur** : une erreur d'analyse ou d'évaluation affiche une carte d'erreur avec la ligne et la colonne (`ligne 3, colonne 7 : propriété inconnue « colour » pour Text…`), jamais un plantage.
- **Bloc `widget`** : `config { … }` est accepté (ignoré : l'id et le nom viennent du JSON). `state`, `api`, `animations` et `actions` de la référence sont **refusés** en v1 avec un message (les données viennent de `api` et `fields` du JSON).
- **Statut** : au-dessus du dessin, seulement en attente de données ou en cas d'erreur de polling. `compact` vaut `true` sur la page de gauche d'un Screen State suspendu.

### 6.1 Grammaire (EBNF)
```ebnf
source     = "widget" IDENT "{" { "config" body | "view" body } "}"
           | "view" body
           | { item } ;
body       = "{" { item [ "," ] } "}" ;
item       = prop | element | if | for ;
prop       = IDENT ":" expr ;
element    = IDENT [ args ] [ body ] { "." IDENT [ args ] } ;      (* Text("a") { color: red }.padding(4) *)
if         = "if" expr body [ "else" ( if | body ) ] ;
for        = "for" ( IDENT | "(" IDENT "," IDENT ")" ) "in" expr body ;   (* for (i, p) in data.points *)
args       = "(" [ arg { "," arg } [ "," ] ] ")" ;
arg        = [ IDENT ":" ] expr ;
expr       = or [ "?" expr ":" expr ] ;
or         = and { "||" and } ;          and = equality { "&&" equality } ;
equality   = compare { ( "==" | "!=" ) compare } ;
compare    = sum { ( "<" | "<=" | ">" | ">=" ) sum } ;
sum        = product { ( "+" | "-" ) product } ;
product    = unary { ( "*" | "/" | "%" ) unary } ;
unary      = ( "!" | "-" ) unary | postfix ;
postfix    = primary { "." IDENT | args | "[" expr "]" } ;
primary    = NUMBER | STRING | "true" | "false" | "null" | IDENT | "(" expr ")" | "[" [ expr { "," expr } ] "]" ;
STRING     = '"' { char | "\n" | "\t" | '\"' | "\\" | "\(" expr ")" } '"' ;   (* une ligne ; "\(…)" = interpolation *)
```
Commentaires `// …` et `/* … */`. Les arguments, les propriétés du corps et les modificateurs `.nom(…)` règlent les mêmes propriétés : `Text("a") { color: red }` = `Text("a").color(red)`. `.frame(width: 40, height: 20)` règle `width` et `height` ; `.bold()` vaut `bold: true`.

### 6.2 Composants et propriétés
| Composant | Propriétés (en plus de `padding`, `background`, `cornerRadius`, `width`, `height`, `opacity`) |
|---|---|
| `VStack`, `HStack` | `spacing` (4 par défaut), `alignment` (`leading`/`center`/`trailing`, ou `top`/`center`/`bottom` pour `HStack` ; centre par défaut) |
| `ZStack` | `alignment` (`topLeading`, `center`, `bottomTrailing`…) |
| `Text(texte)` | `color` (alias `foregroundColor`), `font: system(taille, weight: bold)`, `fontSize`, `bold`, `alignment`, `maxLines` |
| `Image(name)` | icônes intégrées seulement : `sun`, `cloud`, `rain`, `snow`, `moon`, `storm` (dessinées), et `add`, `check`, `close`, `delete`, `info`, `menu`, `settings`, `star`, `play`, `favorite`, `home`, `notifications`, `person`, `search`, `share`, `warning`, `email`, `phone`, `place`, `refresh`, `date`, `lock`, `build`, `face`, `cart`, `edit`, `thumb_up`, `account`, `call` (Material) ; `color` (alias `tint`), `size` (24 par défaut). Un nom inconnu affiche « ? ». |
| `Spacer` / `Spacer(taille)` | sans taille : prend la place libre de sa pile |
| `Circle`, `Rectangle` | `fill` (12 × 12 par défaut) |
| `Canvas` | `space: normalized` (défaut) ou `space: widget` ; sans `height`, prend la place libre de sa pile |

Tailles en dp, polices en sp, toutes bornées (police 6 à 96, marges 0 à 64…). `padding` : un nombre, ou `padding(horizontal: 12, top: 4)` (`top`, `bottom`, `start`/`leading`, `end`/`trailing`, `horizontal`, `vertical`, `all`).

**Valeurs** : nombres, textes, `true`/`false`/`null`, tableaux `[…]`. Un texte de donnée sert de nombre quand l'opération en demande un (`data.temp + 1`) ; `+` avec un texte non numérique concatène. Une opération sur une donnée absente ou du mauvais type donne `null` (affiché « — ») plutôt qu'une erreur. Couleurs : `Color.white`, `Color.blue.opacity(0.3)`, `Color("#RRGGBB")` ou `"#AARRGGBB"`, `rgb(255, 128, 0)`, ou un nom seul (`red`, `gray`, `orange`, `clear`…). Un mot inconnu vaut son nom (`bold`, `leading`, `normalized`).

**Fonctions** (aussi en appel « méthode » : `data.temp.format(1)` = `format(data.temp, 1)`) : `format(x, décimales)`, `round(x, décimales)`, `floor`, `ceil`, `abs`, `min(…)`, `max(…)` (nombres ou tableaux), `number`, `text`, `count`/`len`, `scale(v, bas, haut)` (→ 0 à 1), `clamp(v, bas, haut)`, `upper`, `lower`, `join(tableau, séparateur)`, `pluck(tableau, "clé")`, `range(n)`, `opacity(couleur, a)`, `system(taille, weight:)`, `Color(…)`, `rgb(…)`. Membres : `.count`, `.length`, `.first`, `.last`.

### 6.3 Dessin
Dans un `Canvas`, des commandes en minuscules, que `if` et `for` peuvent générer à partir des données :

| Commande | Arguments (dans l'ordre, ou nommés) | Options |
|---|---|---|
| `line` | `x1, y1, x2, y2` | `color`, `width` (trait en dp, 2 par défaut) |
| `rect` | `x, y, w, h` | `color`, `fill` (vrai par défaut), `width`, `cornerRadius` |
| `circle` | `x, y, r` (rayon en dp) | `color`, `fill`, `width` |
| `path` | `points:` tableau de `{x, y}` ou de `[x, y]`, **ou** `values:` tableau de nombres | `color`, `width`, `closed`, `fill` ; avec `values`, `min` et `max` (sinon ceux des données) |
| `text` | `texte, x, y` | `color`, `size` (sp), `anchor` (point du texte placé en x, y : `topLeading` par défaut, `center`, `bottom`…) |

Repère : `space: normalized` va de 0 à 1 sur la largeur et la hauteur du canvas (origine en haut à gauche, y vers le bas) ; `space: widget` est en dp depuis le coin haut gauche. Les rayons, épaisseurs et tailles de texte sont toujours en dp / sp. `path(values: …)` trace une courbe sur toute la largeur, la plus grande valeur en haut, quel que soit le repère. Une commande dont une coordonnée n'est pas un nombre (donnée manquante) est sautée.

### 6.4 Limites (un widget ne peut pas bloquer le launcher)
Source 32 000 caractères, 8 000 symboles, imbrication 64 (chaque bloc, chaque opérateur d'une chaîne `a + b + …` et chaque maillon `.a`, `[i]`, `(…)` compte un niveau). Par évaluation : 600 éléments de vue, 2 000 commandes de dessin (limite à part), 4 000 tours de boucle, 5 000 points de tracé en tout, 200 000 étapes de calcul (chaque expression, et chaque élément parcouru par `pluck`, `join`, `min`, `max`, `text`, une comparaison de tableaux ou une boucle), 500 ms, 100 000 caractères de texte produits en tout. Chaque texte est coupé à 500 caractères (fin « … ») **pendant** sa construction (interpolation, `+`, `join`, `upper`…), et une valeur de champ en texte simple est coupée de même ; une valeur JSON de champ est limitée à 64 Kio et 16 niveaux. Au-delà d'une limite, carte d'erreur. Une boucle ne parcourt que les 200 premiers éléments et un `path` les 1 000 premiers points (le reste est ignoré). Constantes : `DslLimits`. L'analyse et l'évaluation tournent hors du thread principal (`JsonWidgetsViewModel.display`) et s'arrêtent dès que la coroutine est annulée (nouvelle donnée, carte quittée). En dernier recours, `OutOfMemoryError` et `StackOverflowError` donnent aussi une carte d'erreur. L'AOD, l'écran de verrouillage et le moteur des Screen States n'évaluent pas le DSL (ils n'affichent que le titre et les champs).

### 6.5 Exemples
- `docs/exemples/widget-exemple-dsl-meteo.json` : météo de Paris (Open-Meteo), icône selon le code WMO et le jour, température, vent, courbe des températures du jour avec min et max.
- `docs/exemples/widget-exemple-dsl-trace.json` : points colorés `{x, y, color, label}` posés sur un tracé `[[x, y], …]`. Les données sont un échantillon fixe servi par `httpbin.org/base64/…` (le JSON est encodé dans l'URL) : remplacez l'URL par votre API qui renvoie la même forme.

```
widget PointsSurTrace {
  view {
    VStack(spacing: 6) {
      Text("Points sur un tracé") { font: system(14, weight: bold) }
      Canvas {
        for i in range(5) {
          line(0, i / 4, 1, i / 4) { color: Color.white.opacity(0.15) width: 1 }
        }
        path(points: data.trace) { color: Color.white.opacity(0.7) width: 2 }
        for p in data.points {
          circle(x: p.x, y: p.y, r: 6, color: p.color)
          text(p.label, x: p.x, y: p.y - 0.06, size: 11, anchor: bottom, color: p.color)
        }
      }
      .padding(8)
      Text("\(count(data.points)) points, \(count(data.trace)) sommets") { fontSize: 11 color: Color.white.opacity(0.6) }
    }
  }
}
```
Courbe de valeurs en direct (extrait de l'exemple météo, champ `heures` = `$.hourly.temperature_2m`) :
```
Canvas {
  path(values: data.heures) { color: Color.orange width: 2 }
  text("max \(max(data.heures))°", x: 1, y: 0, size: 10, anchor: topTrailing)
}
```
Dans le fichier JSON, écrire chaque ligne entre guillemets dans `"dsl": [ … ]`, en échappant `"` en `\"` et `\(` en `\\(`. L'éditeur de widgets (T-75) garde le `dsl` d'un fichier ouvert et l'affiche dans son aperçu, mais ne permet pas de l'éditer.
