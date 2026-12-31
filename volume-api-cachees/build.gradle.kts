// Déclarations vides de classes cachées d'Android, pour compiler seulement (compileOnly).
// Au lancement, ce sont les vraies classes du téléphone qui servent.
plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
