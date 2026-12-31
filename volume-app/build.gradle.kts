import java.net.URI
import java.security.MessageDigest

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
        versionCode = 3
        versionName = "0.0.3-etape0"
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

/**
 * Télécharge au build l'APK officiel de Shizuku, sans le modifier, et vérifie son empreinte. Il est
 * embarqué dans l'appli (qui n'a pas accès à Internet) mais jamais versionné dans le dépôt.
 */
abstract class TelechargerShizuku : DefaultTask() {
    @get:Input abstract val adresse: Property<String>
    @get:Input abstract val empreinte: Property<String>
    @get:OutputDirectory abstract val dossier: DirectoryProperty

    @TaskAction
    fun telecharger() {
        val octets = URI(adresse.get()).toURL().openStream().use { it.readBytes() }
        val lue = MessageDigest.getInstance("SHA-256").digest(octets).joinToString("") { "%02x".format(it) }
        check(lue == empreinte.get()) { "APK de Shizuku inattendu : SHA-256 $lue" }
        dossier.get().file("shizuku.apk").asFile.writeBytes(octets)
    }
}

val telechargerShizuku = tasks.register<TelechargerShizuku>("telechargerShizuku") {
    adresse = "https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk"
    empreinte = "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f"
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(telechargerShizuku, TelechargerShizuku::dossier) }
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
