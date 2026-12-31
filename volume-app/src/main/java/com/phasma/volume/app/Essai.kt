package com.phasma.volume.app

/** Les essais de l'étape 0. [consigne] et [question] : « A » et « B » sont remplacés par les noms. */
enum class Essai(val groupe: Groupe, val titre: String, val consigne: String, val question: String) {
    VOLUME(
        Groupe.VOLUME, "Volume d'une seule appli",
        "Laisse A jouer en arrière-plan, puis touche Lancer. A se tait une seconde, puis passe à 20 % jusqu'à ta réponse.",
        "A est-elle devenue nettement plus faible, sans que le volume général bouge ?",
    ),
    FOCUS_ARBITRE(
        Groupe.ENSEMBLE, "Arbitre du focus PHASMA",
        "Touche Lancer, lance A puis B, écoute 10 secondes, reviens et touche Vérifier.",
        "As-tu entendu A et B en même temps ?",
    ),
    FOCUS_MULTI(
        Groupe.ENSEMBLE, "Multi-focus d'Android",
        "Même geste : Lancer, A puis B, 10 secondes, Vérifier. D'après le code d'Android 17, Android devrait refuser.",
        "As-tu entendu A et B en même temps ?",
    ),
    FOCUS_ISOLE(
        Groupe.ENSEMBLE, "Isolement de B (Android 17)",
        "Même geste. N'existe que sur Android 17, et peut y être désactivé.",
        "As-tu entendu A et B en même temps ?",
    ),
    FOCUS_APPOP(
        Groupe.ENSEMBLE, "Focus refusé à B (appops)",
        "Même geste. B peut refuser de jouer : c'est justement ce qu'on veut savoir.",
        "As-tu entendu A et B en même temps ?",
    ),
    MATERIEL(
        Groupe.SORTIES, "Le téléphone sait-il le faire ?",
        "Mets A et B en pause. Deux sons de test : le grave sur le haut-parleur, l'aigu sur l'enceinte ou les écouteurs, 5 secondes.",
        "As-tu entendu le grave sur le téléphone et l'aigu sur l'enceinte ou les écouteurs, ensemble ?",
    ),
    MATERIEL_VOIX(
        Groupe.SORTIES, "Et par le canal des appels ?",
        "Le même essai, 5 secondes, en passant par une autre voie du téléphone.",
        "As-tu entendu le grave sur le téléphone et l'aigu sur l'enceinte ou les écouteurs, ensemble ?",
    ),
    SORTIE_EXCEPTION(
        Groupe.SORTIES, "Règle pour B seulement",
        "Touche Lancer, fais jouer A et B 10 secondes, reviens et touche Vérifier.",
        "A sortait-elle sur l'enceinte ou les écouteurs et B sur le téléphone, en même temps ?",
    ),
    SORTIE_DEUX_REGLES(
        Groupe.SORTIES, "Une règle pour A, une pour B",
        "Même geste.",
        "A sortait-elle sur l'enceinte ou les écouteurs et B sur le téléphone, en même temps ?",
    ),
    SORTIE_AFFINITE(
        Groupe.SORTIES, "Affinité (setUidDeviceAffinity)",
        "Même geste.",
        "A sortait-elle sur l'enceinte ou les écouteurs et B sur le téléphone, en même temps ?",
    ),
    SORTIE_CAPTURE(
        Groupe.SORTIES, "Capture de B, rejouée sur le téléphone",
        "Même geste. Solution de rechange : le son de B arrive avec un peu de retard.",
        "A sortait-elle sur l'enceinte ou les écouteurs et B sur le téléphone, en même temps ?",
    ),
    ;

    /** L'essai reste actif pendant qu'on va jouer dans les applis, jusqu'à « Vérifier ». */
    val enDeuxTemps get() = this != VOLUME && !materiel

    /** Sons de l'appli elle-même : ni A ni B, ni Shizuku. */
    val materiel get() = this == MATERIEL || this == MATERIEL_VOIX
}

enum class Groupe(val titre: String, val aide: String) {
    VOLUME("1. Volume par appli", ""),
    ENSEMBLE(
        "2. Deux applis en même temps",
        "Quatre méthodes, dans l'ordre conseillé. Si la première marche, les autres sont facultatives. La dernière méthode lancée reste active pour la partie 3.",
    ),
    SORTIES(
        "3. Deux sorties en même temps",
        "Connecte l'enceinte ou les écouteurs d'abord, et lance l'arbitre du focus dans la partie 2. Choisis pour B une appli dont tu es sûr qu'elle joue un son en continu : le son de test convient.",
    ),
}
