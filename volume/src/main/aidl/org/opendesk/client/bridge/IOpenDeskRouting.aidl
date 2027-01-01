package org.opendesk.client.bridge;

// Pont OpenDesk <-> PHASMA Volume : PHASMA choisit « PC » comme sortie pour une appli ; OpenDesk capte cette appli (par uid,
// son détourné) et l'envoie au PC par le réseau. PHASMA se lie à ce service exporté par OpenDesk (réservé à PHASMA).
// L'interface DOIT être identique des deux côtés (même paquet, mêmes numéros de transaction).
interface IOpenDeskRouting {
    // Vrai si un PC est relié ET accepte le son du téléphone : PHASMA n'affiche/active « PC » comme sortie que dans ce cas.
    boolean pcAvailable() = 1;
    // Les noms de paquets dont le son est actuellement envoyé au PC (peut être vide).
    List<String> currentPcApps() = 2;
    // Remplace l'ensemble des applis envoyées au PC (liste vide = aucune). OpenDesk (re)démarre la capture par uid en conséquence.
    void setPcApps(in List<String> packages) = 3;
}
