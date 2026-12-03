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
        // piper-phonemize (text -> phonemes for Hindi and English) is published on JitPack
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "FlipbookStudio"
include(":app")
