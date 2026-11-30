# Recette sur appareil

Ce que Timothe vérifie à la main, faute de tests automatiques sur appareil. Chaque ligne validée (date, appareil, version Android) fait passer la fonctionnalité de « À prouver » à « Fait » dans `FEATURES.md`. Une anomalie devient une branche `fix/`.

Installation de la version à tester (depuis `dev` ou une branche de jalon) :
```bash
./gradlew :app:assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk
```
L'APK debug s'installe à côté d'une éventuelle version release (`com.phasma.launcher.debug`).

**Avant de commencer :** donner à la main l'autorisation « Afficher par-dessus les autres applis » à PHASMA (Paramètres > Applis > PHASMA). Sans elle, le lock screen overlay peut faire planter l'app au premier allumage d'écran (anomalie connue, T-08).

| ID | Fonction | Étapes | Attendu | Résultat |
|---|---|---|---|---|
| R-01 | T-03 launcher par défaut | Appui sur Home, choisir PHASMA « Toujours » | PHASMA s'ouvre à chaque appui sur Home ; le retour ne ferme pas le launcher | |
| R-02 | T-04 / T-06 grille d'apps | Regarder la page d'accueil | Icônes et noms des apps installées, 4 colonnes ; un tap lance l'app | |
| R-03 | T-05 dock | Regarder le bas de l'écran | 5 apps fixes, un tap lance l'app | |
| R-04 | T-12 / T-13 pages | Glisser à gauche / droite | 3 pages avec arrêt net sur chaque page ; l'indicateur suit la page | |
| R-05 | T-14 / T-15 tiroir | Glisser vers le haut depuis le haut ou le milieu de l'écran, taper une recherche | Tiroir trié par ordre alphabétique, filtré par la recherche | |
| R-06 | T-08 / T-09 lock screen | Éteindre puis rallumer l'écran | Overlay avec heure et date ; glisser vers le haut déverrouille avec une vibration | |
| R-07 | T-10 redémarrage | Redémarrer le téléphone, puis éteindre / rallumer l'écran | L'overlay réapparaît | |
| R-08 | T-07 app tuée | Forcer l'arrêt de PHASMA, éteindre / rallumer l'écran | Noter si l'overlay apparaît (comportement actuel non garanti) | |
| R-09 | T-11 / T-19 fond d'écran | Appui long sur une zone vide de la page (entre les icônes ou juste au-dessus du dock), « Choisir un fond d'écran », choisir une photo | Le fond s'affiche derrière la grille ; il reste en place après redémarrage du launcher | |
| R-10 | T-21 / T-22 / T-24 / T-28 profondeur 3D | Après R-09, appui long > « Activer la profondeur 3D (~66 Mo) », de préférence en Wi-Fi ; attendre la fin du téléchargement puis incliner le téléphone | Bandeau de progression jusqu'à 100 % ; ensuite le fond est découpé en couches (quelques secondes) et bouge en parallax, sans bord découvert. Noter le temps de traitement et le modèle du téléphone | |
| R-11 | T-22 erreur réseau | Couper le réseau, lancer « Activer la profondeur 3D » | Bandeau d'erreur ; l'entrée du menu devient « Réessayer… » et fonctionne une fois le réseau revenu | |
| R-12a | T-38 job planifié | Installer l'APK debug, ouvrir PHASMA une fois, puis `adb shell dumpsys jobscheduler > jobs.txt` et chercher dans `jobs.txt` le bloc du job de `com.phasma.launcher.debug` (sans filtrer : la contrainte réseau est sur des lignes à part) | Un job de `com.phasma.launcher.debug` (WorkManager `SystemJobService`) existe, avec une contrainte réseau. La période n'est pas visible ici (WorkManager la gère lui-même) : elle s'observe avec R-12b. Ne prouve pas que le worker a tourné | |
| R-12b | T-38 worker exécuté | Après R-12a, laisser le téléphone allumé et en réseau, puis `adb logcat -s WidgetPolling`. L'exécution peut venir bien après 15 min (WorkManager regroupe les jobs, Doze les retarde) : pour ne pas attendre, `adb shell cmd jobscheduler run -f com.phasma.launcher.debug <id du job lu dans R-12a>` | La ligne « Widget polling: N ok, M failed » apparaît, sans plantage (0 ok, 0 failed tant qu'aucun widget JSON n'existe, T-37) | |
| R-13 | T-35 / T-36 / T-37 import widget JSON | Copier `docs/exemples/widget-exemple.json` sur le téléphone (`adb push docs/exemples/widget-exemple.json /sdcard/Download/`). Appui long sur une zone vide > « Importer un widget JSON », choisir le fichier. Recommencer avec un fichier texte quelconque. Puis avec une copie de l'exemple où `"headers": {}` devient `"headers": { "Authorization": "Bearer {{API_KEY}}" }` | Exemple : Toast « Widget « Météo Paris » importé », aucun dialogue. Fichier invalide : Toast « Fichier de widget invalide : … ». Copie modifiée : dialogue demandant `API_KEY` (saisie masquée, « Importer » grisé tant que vide) puis Toast de succès ; « Annuler » n'importe rien ; au second import le dialogue ne revient pas (token mémorisé). Vérifier `adb shell run-as com.phasma.launcher.debug ls files/widgets`. Le widget n'apparaît pas encore sur l'accueil (hors périmètre) | |
| R-14 | T-31 / T-32 / T-33 widgets Android | Appui long sur une zone vide de la page > « Ajouter un widget », choisir un widget (ex. Horloge) ; accepter l'autorisation si elle est demandée, finir la configuration si le widget en a une. Puis appui long sur le widget > « Retirer le widget ». Refaire l'ajout en annulant à chaque étape | Le widget s'affiche en haut de la page courante, se met à jour (ex. heure) et reste après redémarrage du launcher ; retiré, il disparaît ; une annulation n'ajoute rien. Noter si le sélecteur système existe sur l'appareil et si glisser entre les pages en partant d'un widget fonctionne | |
