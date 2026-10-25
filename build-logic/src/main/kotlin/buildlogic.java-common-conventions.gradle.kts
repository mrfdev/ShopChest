import java.io.File

plugins {
    // Apply the java Plugin to add support for Java.
    java
}

repositories {
    // Use Maven Central for resolving dependencies.
    mavenCentral()
}

// The wrapper exposes only the two validated, installed Oracle JDKs.
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
        vendor.set(JvmVendorSpec.ORACLE)
    }
}

val buildHome = providers.environmentVariable("ONE_MB_BUILD_JAVA_HOME").get()
val testHome = providers.environmentVariable("ONE_MB_TEST_JAVA_HOME").get()
val oracleCompiler = javaToolchains.compilerFor {
    languageVersion.set(JavaLanguageVersion.of(25))
    vendor.set(JvmVendorSpec.ORACLE)
}.map { compiler ->
    check(compiler.metadata.installationPath.asFile.canonicalPath == File(buildHome).canonicalPath) {
        "Compiler must come from the validated Oracle JDK 25: $buildHome"
    }
    compiler
}
val oracleTestLauncher = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(27))
    vendor.set(JvmVendorSpec.ORACLE)
}.map { launcher ->
    check(launcher.metadata.installationPath.asFile.canonicalPath == File(testHome).canonicalPath) {
        "Test launcher must come from the validated Oracle JDK 27: $testHome"
    }
    launcher
}

tasks.withType<JavaCompile>().configureEach {
    javaCompiler.set(oracleCompiler)
    javaCompiler.finalizeValueOnRead()
    options.release.set(25)
    options.release.disallowChanges()
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}

// Applies to unit and integration Test tasks, including each forked test worker.
tasks.withType<Test>().configureEach {
    javaLauncher.set(oracleTestLauncher)
    javaLauncher.finalizeValueOnRead()
    environment("JAVA_HOME", testHome)
    environment("PATH", "$testHome/bin:${System.getenv("PATH")}")
    systemProperty("shopchest.expectedTestJavaHome", testHome)
}
