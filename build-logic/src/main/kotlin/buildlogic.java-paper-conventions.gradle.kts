plugins {
    id("buildlogic.java-library-conventions")
}

repositories {
    // Use Maven Central for resolving dependencies.
    mavenCentral()
    maven {
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
}

// The plugin selects the same resolved official API for compile and test scopes.
