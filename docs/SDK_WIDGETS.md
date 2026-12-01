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
