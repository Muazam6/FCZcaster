pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "FCZCaster"

include(":app")
include(":core:common")
include(":core:model")
include(":core:data")
include(":core:domain")
include(":core:audio")
include(":core:streaming")
include(":feature:dashboard")
include(":feature:mixer")
include(":feature:music")
include(":feature:settings")
include(":feature:logs")
