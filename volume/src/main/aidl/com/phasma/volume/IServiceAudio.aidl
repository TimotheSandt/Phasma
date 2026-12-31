package com.phasma.volume;

/** Service exécuté par Shizuku avec les droits du compte shell. Commandes et réponses en JSON. */
interface IServiceAudio {
    /** Code imposé par Shizuku : appelé quand le service est arrêté. */
    void destroy() = 16777114;

    String executer(String commande) = 1;
}
