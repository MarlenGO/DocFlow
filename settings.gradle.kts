pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories {
    google(); mavenCentral()
    // Только распознаватель текста: в Maven Central его нет.
    exclusiveContent { forRepository { maven("https://jitpack.io") }; filter { includeGroup("cz.adaptech.tesseract4android") } }
} }
rootProject.name = "DocFlow"
include(":app")
