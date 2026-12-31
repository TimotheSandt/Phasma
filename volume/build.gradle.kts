plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// Code commun du contrôle du son par application : utilisé par l'appli seule (:volume-app) et,
// à partir de l'étape 1, par PHASMA (:app). Il ne dépend d'aucun des deux.
android {
    namespace = "com.phasma.volume.commun"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("regles-r8.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        aidl = true
    }
}

dependencies {
    compileOnly(project(":volume-api-cachees"))
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    testImplementation(libs.json.jvm)
}
