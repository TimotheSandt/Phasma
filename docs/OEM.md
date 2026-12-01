# Compatibilité OEM (T-65) : ce qu'il faudra vérifier

Rien de cette page n'a été vérifié : aucun téléphone Samsung, Xiaomi ou Huawei n'a été branché. Ce sont les pièges connus d'un launcher sur ces surcouches, et la liste des contrôles à faire. Les constats vont dans `RECETTE.md` (une ligne par appareil, avec version de la surcouche et d'Android) ; une anomalie devient une branche `fix/`.

## Ce que PHASMA attend du système

| Fonction | Dépend de | Fichier |
|---|---|---|
| Accueil | rôle `ROLE_HOME` (app d'accueil par défaut) | `launcher/LauncherActivity.kt`, `launcher/onboarding/OnboardingPermissions.kt` |
| Écran de verrouillage, mode activité | lancement d'activité depuis l'arrière-plan (exemption « app d'accueil » ou overlay accordé), `showWhenLocked`, `USER_PRESENT` | `lockscreen/LockScreenActivity.kt`, `launcher/ScreenEventReceiver.kt` |
| Écran de verrouillage, mode superposition | `SYSTEM_ALERT_WINDOW` | `lockscreen/LockScreenOverlayService.kt` |
| Widgets API (polling, WebSocket) | WorkManager, processus vivant, réseau en arrière-plan | `widgets/WidgetPollingWorker.kt`, `widgets/WidgetWebSocketClient.kt` |
| AOD / économiseur d'écran | `DreamService` choisi dans « Économiseur d'écran » | `aod/CustomDreamService.kt` |

## Pièges connus

### Démarrage automatique et optimisation de la batterie (les trois)
- **Xiaomi (MIUI / HyperOS)** : interrupteur « Démarrage automatique » par app (désactivé par défaut pour les apps installées hors store), et « Économiseur de batterie » par app (« Aucune restriction » à choisir). Sans eux, les tâches WorkManager et les récepteurs peuvent ne pas tourner après un redémarrage ou un nettoyage.
- **Huawei (EMUI / HarmonyOS)** : « Lancement d'applis » (gestion automatique activée par défaut) ; il faut passer PHASMA en gestion manuelle avec « Lancement automatique », « Lancement secondaire » et « Exécution en arrière-plan ». Le nettoyage à l'écran éteint ferme aussi les apps non protégées.
- **Samsung (One UI)** : listes « Applis en veille » et « Applis en veille prolongée » (Batterie > Limites d'utilisation en arrière-plan) ; une app peu ouverte y entre seule. PHASMA, app d'accueil, devrait y échapper, mais ses tâches en arrière-plan sont à observer.
- PHASMA ne demande pas `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (voir GAPS). Les écrans de ces réglages n'ont pas d'intent public stable : l'onboarding ne peut que décrire le chemin.

### Lancement en arrière-plan et superposition (MIUI surtout)
- MIUI ajoute ses propres autorisations, distinctes de celles d'Android : « Afficher des fenêtres pop-up en arrière-plan » et « Afficher sur l'écran de verrouillage ». Refusées (souvent par défaut), `LockScreenActivity` ne s'affiche pas, sans erreur visible pour l'app ; `Settings.canDrawOverlays()` ne les voit pas.
- La superposition (« Afficher par-dessus les autres applis ») est un réglage séparé sur MIUI et EMUI ; à contrôler en mode superposition.
- Historiquement, MIUI désactivait la navigation par gestes plein écran avec un launcher tiers ; sur Android 10+ l'animation des apps récentes reste celle du launcher du système (vrai sur toutes les marques).

### Écran de verrouillage One UI
- One UI a son propre écran de verrouillage et son AOD (« Always On Display ») : vérifier que `LockScreenActivity` (`showWhenLocked`) passe bien devant, que le déverrouillage par visage ou empreinte de Samsung ferme bien l'écran PHASMA (`USER_PRESENT`), et que rien ne se superpose aux notifications de l'écran de verrouillage.
- Samsung peut afficher son AOD à l'écran éteint : l'AOD de PHASMA (un économiseur d'écran) ne le remplace pas.

### DreamService (économiseur d'écran)
- Android ne lance un `DreamService` que pendant la charge (ou sur une station), selon le réglage « Économiseur d'écran ». Ce n'est pas un vrai AOD sur batterie (pas d'API publique pour cela).
- **Xiaomi** et **Huawei** masquent souvent ce réglage. Le menu peut parfois s'ouvrir par `adb shell am start -a android.settings.DREAM_SETTINGS` ; s'il n'existe pas, l'AOD de PHASMA est inutilisable sur l'appareil.
- **Samsung** : Affichage > Économiseur d'écran existe ; il ne s'active qu'en charge.

### Rôle d'accueil
- Après une mise à jour du système, certaines surcouches remettent leur launcher par défaut : vérifier que PHASMA reste l'accueil.
- Huawei a limité les launchers tiers sur certaines versions d'EMUI : vérifier que PHASMA peut être choisi comme accueil.

## Contrôles à faire sur chaque appareil

1. Onboarding complet (R-38), puis importer un widget API et vérifier ses données (R-13, R-15). Redémarrer le téléphone : PHASMA reste l'accueil et le widget se met à jour (heure de mise à jour qui avance).
2. Écran de verrouillage en mode activité (R-39) puis en mode superposition, écran éteint depuis une autre app.
3. Laisser le téléphone écran éteint 1 h sur batterie : le job existe toujours (`adb shell dumpsys jobscheduler | grep com.phasma.launcher`, R-12a) et il a bien tourné : log `WidgetPolling` ou heure de mise à jour du widget qui avance après l'allumage (R-12b).
4. Économiseur d'écran PHASMA en charge (R-34), s'il est proposé.
5. Noter pour chaque marque les réglages qu'il a fallu changer : ils serviront à un écran d'aide de l'onboarding.
