val mirrorUrl = "https://" + "maven-central.storage-download" + "about:sanitized"

pluginManagement {
    repositories {
        google()
        maven { url = uri(mirrorUrl) }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri(mirrorUrl) }
        mavenCentral()
    }
}
rootProject.name = "TrumpfNester"
include(":app")

