pluginManagement {
    // Include 'plugins build' to define convention plugins.
    includeBuild("build-logic")
}

apply(from = "gradle/installed-jdks.settings.gradle.kts")

rootProject.name = "ShopChest"
include("plugin")
