pluginManagement {
    repositories {
        google()
        // Googles Spiegel von Maven Central. Maven Central selbst drosselt gemeinsam genutzte Rechner wie die von GitHub.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "Gainsferatu"
include(":app", ":wear")
