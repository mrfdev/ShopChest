
plugins {
    // Support convention plugins written in Kotlin. Convention plugins are build scripts in 'src/main' that automatically become available as plugins in the main build.
    `kotlin-dsl`
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    toolchain.vendor.set(JvmVendorSpec.ORACLE)
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.release.disallowChanges()
}

tasks.withType<Test>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(27))
        vendor.set(JvmVendorSpec.ORACLE)
    })
    javaLauncher.finalizeValueOnRead()
    val testHome = providers.environmentVariable("ONE_MB_TEST_JAVA_HOME").get()
    environment("JAVA_HOME", testHome)
    environment("PATH", "$testHome/bin:${System.getenv("PATH")}")
}

repositories {
    // Use the plugin portal to apply community plugins in convention plugins.
    gradlePluginPortal()
}

dependencies {
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}
