# Contrôle du son par application

Demande de Timothe du 2026-12-31 (T-140 à T-144) : volume par appli, plusieurs applis ensemble, une sortie par appli, un panneau à la place de celui d'Android, des styles. À la fois dans PHASMA et dans une appli seule. Téléphone visé : Nothing Phone (3a), Android 17, Nothing OS 5, sans root.

## Structure
- `:volume` : code commun, sans dépendance vers PHASMA. `shell/` tourne avec les droits du compte shell, `lien/` y accède par Shizuku, `moteur/` garde les réglages et la connexion, `panneau/` est le service d'accessibilité et le panneau, `reglages/` l'écran de réglages, `diagnostic/` la logique pure testée sur la JVM.
- `:volume-app` : l'appli seule (`com.phasma.volume`), sans permission INTERNET : l'écran commun `EcranVolume`, plus le diagnostic de l'étape 0.
- `:volume-api-cachees` : signatures vides de classes cachées d'Android, pour la compilation seulement.
- PHASMA (`:app`) montre le même `EcranVolume` dans Réglages > Son par application.

Aucun code de yume-chan/VolumeManager (GPL-2.0) n'est repris : seul son README a été lu.

## Étapes 1 et 2 : comment ça marche
- **Touches** : `ServicePanneau` prend volume + et − écran allumé, hors appel, sonnerie et alarme (`prendreTouche`). Sinon, ou si Android refuse le changement, la touche reste à Android.
- **Panneau** : fenêtre `TYPE_ACCESSIBILITY_OVERLAY`, fermée après 3 s ou au toucher dehors. Téléphone verrouillé par code : volume général seulement, sans nom d'appli.
- **Volumes** : `MoteurVolume` les mémorise par paquet ; le service shell les réapplique à chaque nouveau lecteur (`VolumesParAppli`).
- **Sons simultanés** : `ArbitreFocus`, coupé par défaut. Une appli peut rester « seule ». Les appels et le guidage mettent toujours les autres en pause.
- **Au repos** : aucune boucle ; tout part d'une touche ou d'un événement d'Android. Consommation non mesurée.
- **Sans Shizuku** : volume général seulement, avec une phrase qui dit quoi faire.
- **PHASMA et l'appli seule installées ensemble** : n'activer le service d'accessibilité que dans l'une des deux, sinon les deux se disputent les touches.

## Installer l'appli de test
1. Installer `phasma-volume-etape0.apk`, l'ouvrir, toucher « Installer Shizuku » et confirmer (la première fois, Android demande d'autoriser l'appli à installer des applis). L'APK officiel 13.6.0 est inclus, non modifié : téléchargé au build et vérifié par son empreinte SHA-256 (`telechargerShizuku`), jamais versionné. Sa licence Apache 2.0 est jointe.
2. Activer les options pour les développeurs : Paramètres > À propos du téléphone, toucher sept fois le numéro de version.
3. Dans les options pour les développeurs, activer « Débogage sans fil » (téléphone en Wi-Fi).
4. Dans Shizuku, « Démarrer via le débogage sans fil » : « Association », puis dans les réglages « Associer l'appareil avec un code » et taper le code dans la notification de Shizuku, puis « Démarrer ».
5. Revenir dans l'appli de test, toucher « Autoriser », puis « Toujours autoriser ».

Après chaque redémarrage du téléphone, refaire « Démarrer » dans Shizuku.

Si Shizuku plante ou ne démarre pas sur le téléphone (des plantages sont signalés avec Android 17), le démarrer depuis un ordinateur, téléphone branché en USB avec le débogage USB activé :
```bash
adb shell 'P=$(pm path moe.shizuku.privileged.api); $(dirname ${P#package:})/lib/*/libshizuku.so'
```

## Ce que dit le code d'Android 17 (`android-17.0.0_r2`)
| Sujet | Constat | Source |
|---|---|---|
| Droits du compte shell | MODIFY_AUDIO_ROUTING, MODIFY_AUDIO_SETTINGS_PRIVILEGED, MEDIA_CONTENT_CONTROL, MANAGE_APP_OPS_MODES toujours là | `packages/Shell/AndroidManifest.xml` |
| Volume par appli | `PlayerProxy.setVolume` parle directement au lecteur de l'appli : c'est un multiplicateur | `PlayerProxy.java`, `PlayerBase.setVolumeMultiplier` |
| TAKE_AUDIO_FOCUS sur « ignore » | La demande de focus de l'appli **échoue** : beaucoup d'applis refusent alors de jouer | `HardeningEnforcer.blockFocusMethod`, `AudioService.requestAudioFocus` |
| Multi-focus d'Android | Inutilisable depuis le compte shell sur Android 17 : l'écriture d'un réglage échoue avant l'activation | `AudioService.setMultiAudioFocusEnabled` |
| Isolement du focus par uid | Nouveau, idéal sur le papier, mais derrière un drapeau de compilation | `AudioManager.enterFocusIsolation` |
| Arbitre du focus externe | Une politique audio peut décider de tout le focus ; Android reprend la main si elle meurt | `MediaFocusControl.setFocusPolicy`, `AudioPolicyProxy.binderDied` |
| Sortie par appli | Règle par uid ou affinité ; il faut une sortie matérielle ouverte pour chaque appareil : c'est là que tout dépend du fabricant | `AudioPolicyManager.registerPolicyMixes` |
| Appli en arrière-plan | Android 17 rend muette une appli qui joue sans service de premier plan (`opControlAudio`) | `AudioPlaybackConfiguration.MUTED_BY_OP_CONTROL_AUDIO` |

## Résultats sur le Nothing Phone (3a) (2026-12-31, rapport de Timothe)
Android 17, Nothing OS C5.0-261106-1007, Shizuku 13.6.0 (UserService), écouteurs Nothing Ear (a), A = Prime Video, B = OpenDesk.

| Essai | Résultat |
|---|---|
| Volume d'une seule appli | **Marche** (mesure et oreille) |
| Arbitre du focus PHASMA | **Marche** : 9 s ensemble (mesure et oreille) |
| Multi-focus d'Android, isolement par uid | Refusés, avec les mêmes erreurs que sur l'émulateur Android 17 |
| Règle pour B seulement | Android annonce deux sorties pendant 22,7 s, mais **tout s'entend dans les écouteurs** |
| Une règle pour chacune, affinité | Les deux finissent en Bluetooth |
| Sonde matérielle, capture | Essais faussés, voir ci-dessous |

Lecture des journaux du téléphone :
- Le haut-parleur et le Bluetooth sont servis par le même module audio (`primary`), par des canaux différents : `primary output` (rapide), `deep_buffer` (musique), `voip_rx` (appels). Deux sons sur le même canal ne peuvent pas se séparer.
- La première sonde mettait ses deux sons dans le même canal ; la capture échouait parce que le service gardait l'identité de l'appli appelante. Les deux sont corrigés en 0.0.3.
- Pendant « Règle pour B seulement », Android avait bien mis `primary output` sur le haut-parleur et `deep_buffer` en Bluetooth. Hypothèse, pas prouvée : la couche matérielle ramène tout sur une seule sortie. La sonde 0.0.3 doit trancher.

### Deuxième rapport (0.0.3, le même jour)
A = Deezer, B = son de test, enceinte JBL Flip 5.
- **Le téléphone sait jouer sur le haut-parleur et en Bluetooth à la fois** (mesure et oreille), par le canal rapide comme par celui des appels, la musique restant sur `deep_buffer`.
- TAKE_AUDIO_FOCUS ignoré : B ne joue aucun son.
- Règles, affinité et capture : sans effet, mais l'essai était faussé. `dumpsys media.audio_policy` montre 13 captures laissées par OpenDesk (`LOOP_BACK` sur MEDIA, GAME et UNKNOWN). Android retient la première règle qui convient, dans l'ordre d'arrivée (`AudioPolicyMixCollection::getOutputForAttr`) : les nôtres n'étaient jamais atteintes. L'arbitre du focus était aussi coupé.
- Deux règles de rendu ou l'affinité ne peuvent pas marcher sur ce téléphone : `registerPolicyMixes` attache les deux au premier canal ouvert, le même pour les deux. Il faut une seule règle, pour l'appli qui quitte la sortie par défaut.
- Un service de la 0.0.1 tournait encore deux heures après : depuis la 0.1.1, il s'arrête avec l'appli (`IServiceAudio.attacher`).

### Troisième rapport (0.1.0, téléphone redémarré, sans OpenDesk)
- **« Règle pour B seulement » : marche** (14,3 s séparées, mesure et oreille). Deezer sur la JBL (`deep_buffer`), son de test sur le haut-parleur (`primary output`).
- **« Capture de B » : marche** aussi (5,4 s, mesure et oreille).
- Deux règles : tout sur l'enceinte. Affinité : tout sur le téléphone. Conforme à l'analyse ci-dessus.

## Étape 3 : la sortie par appli
- `planifierSorties` (logique pure) ne garde que les applis dont le choix diffère de la sortie habituelle, et une seule sortie en plus de celle-ci ; `Routage.exception` pose une règle unique pour toutes.
- Le genre de sortie est mémorisé (téléphone, Bluetooth, filaire, USB), pas l'appareil. La règle est recalculée à chaque branchement ou débranchement.
- Effet de bord attendu : le canal rapide suit la règle, donc les sons courts d'autres applis aussi (vu avec OpenDesk au premier rapport).
- Émulateur Android 15, avec la sortie « téléphonie » comptée comme Bluetooth pour l'essai : l'appli change de sortie en cours de lecture, revient avec « Auto », et retrouve sa sortie après l'arrêt brutal de PHASMA Volume.

## Étape 4 : panneau façon Android et styles (0.4.0)
Wireframe validé par Timothe le 2026-12-31 : https://claude.ai/artifact/VAgKbcFrLwbmSmbczjRcFj (colonnes, lignes en option, icône à la place du nom, panneau du côté des boutons).
- **Petit panneau** (`PanneauVolume`) : mode sonnerie, volume multimédia, sortie, sous-titres, réglages ; une colonne par appli. Écran verrouillé : sonnerie et volume seulement.
- **Feuilles** (`Feuilles.kt`) : « Son et vibreur » (tous les volumes d'Android, applis, sous-titres), une appli (toucher son icône ou sa sortie), sortie générale. Ce qui n'existe que chez Android (contrôle du bruit, son spatial) renvoie à son panneau.
- **Réglages du téléphone** (`ReglagesSysteme`, compte shell) : `setRingerModeInternal`, `cmd notification set_dnd`, `odi_captions_enabled`, `setPreferredDeviceForStrategy`. La sortie générale imposée est rendue dès qu'un appareil est branché ou débranché, et à l'arrêt du service.
- **Côté automatique** (`CoteFabricant`) : Android ne dit pas où sont les boutons, mais `com.android.systemui` déclare où le fabricant place son panneau (`volume_dialog_gravity`). Lu sur le Nothing Phone (3a) : 19, à gauche. AOSP : à droite.
- **Styles** (`StylePhasma`) : ceux de PHASMA, polices comprises (module `:polices`). Dans PHASMA, le panneau suit le style du launcher (`settings/VolumePanelStyle.kt`) ; `VolumePanelStyleTest` empêche les deux listes de diverger.
- **Captures d'autres applis** : changer les applis d'une même sortie met la règle à jour sur place (`updateMixingRules`, Android 14 et plus) au lieu de la retirer, ce qui la faisait passer derrière une capture arrivée entre-temps. « Libérer le son » arrête le service Shizuku de l'appli dont la capture passe devant, seulement quand on le touche.

Constat du 2026-12-31, 18:59, sur le téléphone : trois captures d'OpenDesk ouvertes à 18:56 (six laissées en tout), puis notre règle reposée à 18:59 en septième position, donc ignorée.

Essayé sur émulateur Android 15 : chaque mode sonnerie, Ne pas déranger, volumes appel, notification et alarme, sous-titres, muet, retour, toucher à côté, écran éteint, écran verrouillé, paysage, gauche et droite, colonnes et lignes, styles Matrice, Strates, Spectre, Instrument et Index, panneau d'Android, style de PHASMA suivi après un changement. Par commandes : fausse capture détectée puis arrêtée, règle changée trois fois avec une seule inscription, sortie générale acceptée puis rendue. Non essayé : tout ceci sur Android 17, la sortie générale à l'oreille, « Libérer le son » contre le vrai OpenDesk.

## 0.5.0 : sortie « PC (OpenDesk) » par appli (T-146, 2027-01-01)
Demande de Timothe : « PC » comme sortie par appli. PHASMA ne capte rien ; il se lie au service exporté par OpenDesk (`org.opendesk.client`, action `org.opendesk.client.ROUTING`) et lui dit quelles applis envoyer au PC ; OpenDesk pose la règle LOOP_BACK par uid.
- `aidl/org/opendesk/client/bridge/IOpenDeskRouting.aidl` : copie **identique** de l'interface d'OpenDesk (même paquet, mêmes numéros de transaction). `pcAvailable()`, `currentPcApps()`, `setPcApps()`.
- `pc/LiaisonOpenDesk` : liaison à la demande (panneau ou réglages ouverts), lecture de la disponibilité, envoi de l'ensemble des applis. `RemoteException`/`SecurityException`/service absent ⇒ « PC indisponible », sans plantage.
- `moteur/SortieAppli` (pur, testé) : « comme le reste », un appareil, ou « PC » ; `choixSortie`, `suivante` (boucle), `sortieAppli`/`avecSortie`. `ReglageAppli.versPc`.
- `MoteurVolume` : `surEtatPc` adopte à la connexion les applis déjà sur le PC et les renvoie ; `poussePc` envoie l'ensemble ; **une appli sur « PC » est exclue du routage Shizuku de PHASMA** (`envoyerSorties`) pour éviter deux AudioPolicy en conflit. `<queries><package org.opendesk.client></queries>` pour la visibilité (Android 11+).
- UI : « PC (OpenDesk) » apparaît dans la feuille d'une appli et dans la boucle du bouton de sortie quand `pcAvailable()` est vrai ; présenté comme une sortie exclusive (muette localement).
- **Réservé à `com.phasma.volume`** : OpenDesk n'autorise que ce paquet. Dans le launcher (`com.phasma.launcher`), chaque appel lève SecurityException ⇒ « PC » n'apparaît pas. Pour l'avoir dans le launcher, OpenDesk devrait élargir sa liste blanche.
- Essayé sur émulateur Android 17 : l'APK OpenDesk disponible ici est **antérieur** à son `RoutingService` (service « not found »), donc PHASMA masque « PC » et ne plante pas — le repli marche. Le chemin complet (PC relié, appli routée) reste à voir avec le vrai OpenDesk (R-128).

## 0.5.1 : retours de Timothe sur « PC » (2027-01-01)
Essayé sur son Nothing Phone (3a) avec OpenDesk relié.
- **« PC » n'apparaissait pas dans l'écran de réglages**, seulement dans le panneau : oubli côté PHASMA, `reglages/LigneAppli` n'avait pas le choix « PC ». Corrigé (puce « PC » quand `pcDisponible`).
- **Une appli remise sur Bluetooth repartait sur le PC** : bug PHASMA. `surEtatPc` réadoptait à chaque reconnexion les applis qu'OpenDesk signalait encore sur le PC, écrasant le choix de l'utilisateur. Corrigé : **PHASMA fait autorité** sur l'ensemble « PC » et l'impose à chaque connexion (une appli sortie de « PC » est retirée de l'ensemble envoyé à OpenDesk). Si l'appli va encore au PC après ça, c'est qu'OpenDesk n'applique pas `setPcApps` (à voir côté OpenDesk).
- **« PC » apparaît même sans son activé vers le PC** : côté OpenDesk. PHASMA affiche « PC » exactement quand `pcAvailable()` est vrai ; `pcAvailable()` = `PcLink.connected && acceptsPhoneSound` répond vrai dès qu'un PC est relié. OpenDesk devrait n'y répondre vrai que lorsque l'envoi du son du téléphone est réellement activé. PHASMA relit maintenant `pcAvailable()` à chaque ouverture du panneau ou des réglages, pour suivre un PC relié/coupé.
- Launcher `com.phasma.launcher` toujours refusé par la liste blanche d'OpenDesk (réservée à `com.phasma.volume`) : pour l'y voir, OpenDesk doit l'ajouter.

## 0.4.1 : retours du 2026-12-31 (émulateur Android 15 et 17)
- **Bouton de sortie qui boucle** : un appui passe à la sortie suivante (par appli : « comme le reste » puis chaque sortie ; générale : d'une sortie à l'autre, dès qu'il y en a deux) au lieu d'ouvrir une feuille. L'icône de l'appli ouvre toujours le détail.
- **Instagram ne met plus la musique en pause** : relevé sur le téléphone, Instagram demande un focus passager exclusif (`req=4`, usage multimédia) pour ses vidéos ; l'arbitre le prenait pour une interruption comme un appel. `TableFocus.gainEffectif` traite désormais une demande passagère d'un son de **contenu** (usage inconnu, multimédia ou jeu) comme durable : elle ne coupe plus la musique. Les voix (appel, sonnerie, guidage, assistant, alarme) gardent la priorité. YouTube (focus durable) n'était pas concerné.
- **Après un redémarrage** : quand Shizuku est arrêté, le panneau montre un bouton « Ouvrir Shizuku » (au lieu de renvoyer aux réglages), pour démarrer en un geste depuis les touches de volume.
- Vérifié sur émulateur Android 17 : le panneau s'affiche, le bouton « Ouvrir Shizuku » apparaît Shizuku arrêté. Le bouclage de sortie demande deux sorties (émulateur : une seule), à voir sur le téléphone (R-127).

## Shizuku sans PC ni Wi-Fi particulier (Q-66, essais du 2026-12-31)
Essais réels sur émulateur Android 17 (adb root, pour lire le système) :
- Débogage sans fil activé **avec un point d'accès local monté** : `AdbDebuggingManager: Not connected to any wireless network. Not enabling adbwifi.`, port TLS = 0. Le point d'accès du téléphone ne compte pas comme un Wi-Fi client : la porte d'Android 17 est bien là. Mêmes échecs rapportés ailleurs sur Android 17 (Shizuku-Next #430 Pixel 9a, #354 Xiaomi 18 Pro).
- `persist.adb.tcp.port` sur le Nothing Phone (3a) est `default_prop` : le compte shell ne peut pas l'écrire, donc le port ne survit pas au redémarrage sans root.
- Conclusion : sur Android 17 sans root, pas de démarrage automatique fiable sans se connecter une fois à un Wi-Fi accepté (le sien au redémarrage, ou le partage de connexion d'un autre téléphone). Voir Q-66.

## Essais sur émulateur (2026-12-31)
Deux exemplaires de l'appli, chacun jouant un son et respectant le focus comme une appli de musique. Émulateurs Google Android 15 (AE3A.240806.043) et Android 17 (CE2A.260420.051). Sans Bluetooth : la deuxième sortie est la sortie « téléphonie » de l'émulateur. Personne n'a écouté : ce sont les états rapportés par Android.

| Essai | Android 15 | Android 17 |
|---|---|---|
| Sans rien activer | La deuxième appli coupe la première | Pareil |
| Volume d'une appli à 0, 20, 100 % ; réappliqué à un nouveau lecteur | Oui | Oui |
| Arbitre du focus PHASMA | Les deux jouent | Les deux jouent |
| Multi-focus d'Android | Les deux jouent | Refusé (`SecurityException: Package android does not belong to 2000`) |
| Isolement par uid | N'existe pas | Désactivé (`Flag is disabled`) |
| TAKE_AUDIO_FOCUS ignoré | L'appli ne joue pas | Réglage posé puis rendu ; effet sur le son non essayé |
| Règles par uid, affinité | Deux sorties à la fois | Deux sorties à la fois |
| Capture et relecture | Oui | Oui |
| Shizuku 13.6.0, UserService | Oui | Oui |
| Secours sans UserService (`app_process`) | Oui, par Shizuku | Oui, par adb |
| « Tout remettre » rend l'appop ; arrêt forcé de l'appli arrête le service | Arrêt forcé vérifié | Appop vérifié |
| APK signé par la CI, Shizuku arrêté | Non essayé | S'ouvre et explique comment relancer Shizuku |

Sur Android 17, les essais de sorties ont été faits en autorisant à la main `CONTROL_AUDIO` à l'exemplaire en arrière-plan, qui n'a pas de service de premier plan.

### Étapes 1 et 2, émulateur Android 15 (2026-12-31)
Touches envoyées par `sendevent` (vrai clavier), Shizuku 13.6.0.

| Essai | Résultat |
|---|---|
| Volume + : panneau PHASMA à la place de celui d'Android ; appui long : répétition jusqu'à 0 | Oui |
| Icône d'une appli : muet (`clientVolume`) ; curseur : 46 %, gardé après arrêt et retrouvé | Oui |
| Fermeture après 3 s et au toucher dehors | Oui |
| Écran éteint, téléphone qui sonne : la touche reste à Android | Oui |
| Verrouillé par code : volume général seulement | Oui |
| Deux applis ensemble ; un appel entrant arrête l'autre son | Oui ; la reprise après l'appel n'est testée qu'en logique pure |
| Arrêt forcé : Android reprend le focus ; au retour du service, l'arbitre revient sans ouvrir l'appli | Oui |
| Alarme qui sonne : la touche reste à Android | Oui |
| Dans PHASMA : Réglages > Son par application, connexion à Shizuku, panneau par-dessus l'accueil | Oui |

Émulateur Android 17 (CE2A.260420.051), PHASMA :

| Essai | Résultat |
|---|---|
| Sans Shizuku : panneau, volume général, appui long dans les deux sens, phrase d'aide | Oui |
| Avec Shizuku : l'appli qui joue apparaît, l'arbitre du focus s'active | Oui |
| Shizuku arrêté : Android reprend le focus | Oui |
| Shizuku relancé pendant que PHASMA tourne (comme après un redémarrage du téléphone) | Retrouvé au premier appui sur une touche de volume |

Shizuku ne se signale qu'aux applis qui démarrent ; sur Android 17, une appli déjà ouverte n'en savait rien. `ConnexionShizuku.reclamer` le lui demande (mécanisme de `rish`) à l'ouverture du panneau, des réglages, ou quand un son démarre.

Non essayés : plein écran, l'appli seule 0.1.0 sur Android 17, le téléphone.

**Supposé, pas vérifié** : tout ce qui dépend du Nothing Phone (3a), donc le Bluetooth et le haut-parleur en même temps, Nothing OS 5, Deezer et Instagram, les appels pendant que l'arbitre est actif (testé en logique pure seulement).
