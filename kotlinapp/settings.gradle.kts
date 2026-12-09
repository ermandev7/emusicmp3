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
        // NewPipeExtractor (resolver el audio de YouTube en el propio móvil).
        maven("https://jitpack.io")
    }
}

rootProject.name = "eMusicAndroid"
include(":app")
include(":shared")
