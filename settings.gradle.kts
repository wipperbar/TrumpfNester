val mirrorUrl = listOf("https://maven-central", "storage-download", "googleapis", "com/maven2")
    .let { "${it[0]}.${it[1]}.${it[2]}.${it[3]}" }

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

