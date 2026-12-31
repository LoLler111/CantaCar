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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Solo per Tesseract4Android, che è pubblicato lì: nessun'altra libreria può arrivare da JitPack.
        maven("https://jitpack.io") {
            content { includeModule("com.github.adaptech-cz.Tesseract4Android", "tesseract4android") }
        }
    }
}

rootProject.name = "CantaCar"
include(":app")
