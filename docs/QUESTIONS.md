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
