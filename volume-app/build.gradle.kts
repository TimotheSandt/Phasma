plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.phasma.volume.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.phasma.volume"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.1-etape0"
        manifestPlaceholders["nomAppli"] = "@string/nom_appli"
    }

    // Même clé que PHASMA quand la CI la fournit (voir app/build.gradle.kts).
    val releaseKeystore = System.getenv("PHASMA_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }?.let(::file)?.takeIf { it.isFile }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("PHASMA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PHASMA_KEY_ALIAS")
                keyPassword = System.getenv("PHASMA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            // Deuxième exemplaire sous un autre nom, pour jouer « deux applis » sur un émulateur :
            // ./gradlew :volume-app:assembleDebug -PvolumeSuffixe=.temoin
            (project.findProperty("volumeSuffixe") as String?)?.let {
                applicationIdSuffix = it
                manifestPlaceholders["nomAppli"] = "Témoin"
            }
        }
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            // Pas de R8 : le service lancé par Shizuku est retrouvé par son nom de classe.
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":volume"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.kotlinx.coroutines.android)
}
