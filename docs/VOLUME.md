# Contrôle du son par application

Demande de Timothe du 2026-12-31 (T-140 à T-144) : volume par appli, plusieurs applis ensemble, une sortie par appli, un panneau à la place de celui d'Android, des styles. À la fois dans PHASMA et dans une appli seule. Téléphone visé : Nothing Phone (3a), Android 17, Nothing OS 5, sans root.

## Structure
- `:volume` : code commun, sans dépendance vers PHASMA. `shell/` tourne avec les droits du compte shell, `lien/` y accède par Shizuku, `diagnostic/` est de la logique pure testée sur la JVM.
- `:volume-app` : l'appli seule (`com.phasma.volume`), sans permission INTERNET. À l'étape 0, son seul écran est le test.
- `:volume-api-cachees` : signatures vides de classes cachées d'Android, pour la compilation seulement.
- PHASMA (`:app`) ne dépend pas encore de `:volume` : ce sera l'étape 1.

Aucun code de yume-chan/VolumeManager (GPL-2.0) n'est repris : seul son README a été lu.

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

**Supposé, pas vérifié** : tout ce qui dépend du Nothing Phone (3a), donc le Bluetooth et le haut-parleur en même temps, Nothing OS 5, Deezer et Instagram, les appels pendant que l'arbitre est actif (testé en logique pure seulement).
