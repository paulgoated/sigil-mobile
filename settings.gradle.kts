pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2") // Google's copy of the next one, which often turns GitHub away (429)
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2") // Google's copy of the next one, which often turns GitHub away (429)
        mavenCentral()
        maven("https://jitpack.io") // NewPipe Extractor
    }
}
rootProject.name = "Sigil"
include(":app")
