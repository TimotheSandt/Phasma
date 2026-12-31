pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PHASMA"
include(":app")
// Contrôle du son par application : code commun (PHASMA et appli seule), puis l'appli seule.
include(":volume")
include(":volume-api-cachees")
include(":volume-app")
