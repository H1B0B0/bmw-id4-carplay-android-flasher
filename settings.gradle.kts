pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "ID4Studio"
include(":app")
include(":modules:api", ":modules:nbt-classic", ":modules:evo-id4", ":modules:evo-id5", ":modules:evo-id6")
