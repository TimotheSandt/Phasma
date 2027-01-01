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
// Polices des styles, communes à PHASMA et à l'appli de volume seule.
include(":polices")
// Contrôle du son par application : code commun (PHASMA et appli seule), puis l'appli seule.
include(":volume")
include(":volume-api-cachees")
include(":volume-app")
