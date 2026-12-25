pluginManagement {
    repositories {
        google()
        maven {
            url = uri(
                listOf("https://maven-central", "storage-download", "googleapis", "com/maven2")
                    .joinToString(".")
            )
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven {
            url = uri(
                listOf("https://maven-central", "storage-download", "googleapis", "com/maven2")
                    .joinToString(".")
            )
        }
        mavenCentral()
    }
}
rootProject.name = "TrumpfNester"
include(":app")
