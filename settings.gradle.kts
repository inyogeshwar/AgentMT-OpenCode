pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.termux.termux-app") } }
    }
}
rootProject.name = "AgentMT"
// -Pagentmt.desktopOnly=true builds only :core and :desktop (no Android SDK needed, used by the desktop CI).
if (providers.gradleProperty("agentmt.desktopOnly").orNull != "true") include(":app")
include(":core")
include(":desktop")
