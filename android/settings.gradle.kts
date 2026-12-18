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
    }
}

rootProject.name = "MySuperApp"
include(":app")
include(":feature-qrcode")
include(":app-qrcode")
include(":feature-nfc")
include(":feature-financial")
include(":feature-workout")
include(":feature-recipes")
include(":feature-vault")
