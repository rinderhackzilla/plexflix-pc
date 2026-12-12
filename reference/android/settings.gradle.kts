pluginManagement {
    includeBuild("build-logic")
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

rootProject.name = "PlexCinema"

include(":app")
include(":core:common")
include(":core:designsystem")
include(":domain")
include(":data")
include(":integrations:plex")
include(":integrations:seerr")
include(":playback")
include(":features:browse")
include(":features:discover")
include(":features:player")
include(":features:settings")
// Debug-only rendering experiment. It is consumed exclusively by app's debug variant.
include(":experiments:blurcmp")
