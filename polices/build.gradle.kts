plugins {
    alias(libs.plugins.android.library)
}

// Polices des styles (SIL Open Font License 1.1) et leurs licences, sans code : PHASMA et l'appli
// de volume seule dessinent les mêmes styles.
android {
    namespace = "com.phasma.polices"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }
}
