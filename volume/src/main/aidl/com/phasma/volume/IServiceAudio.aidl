package com.phasma.volume;

/** Service exécuté par Shizuku avec les droits du compte shell. Commandes et réponses en JSON. */
interface IServiceAudio {
    /** Code imposé par Shizuku : appelé quand le service est arrêté. */
    void destroy() = 16777114;

    String executer(String commande) = 1;

    /** Lie la vie du service à celle de l'appli : quand [client] meurt, tout est rendu et il s'arrête. */
    void attacher(IBinder client) = 2;
}
