// Both the main and included builds must use the wrapper's validated installations.
val buildHome = providers.environmentVariable("ONE_MB_BUILD_JAVA_HOME").orNull
val testHome = providers.environmentVariable("ONE_MB_TEST_JAVA_HOME").orNull
check(!buildHome.isNullOrBlank() && !testHome.isNullOrBlank()) {
    "Run ./gradlew so installed Oracle JDK 25/27 are discovered and validated first."
}
check(System.getProperty("java.specification.version") == "25" &&
    System.getProperty("java.vendor") == "Oracle Corporation" &&
    file(System.getProperty("java.home")).canonicalFile == file(buildHome!!).canonicalFile) {
    "Gradle must run on the validated Oracle JDK 25 ($buildHome); check stale daemon JVM criteria or org.gradle.java.home settings."
}
mapOf(
    "org.gradle.java.installations.auto-download" to "false",
    "org.gradle.java.installations.auto-detect" to "false",
    "org.gradle.java.installations.paths" to "",
    "org.gradle.java.installations.fromEnv" to "ONE_MB_BUILD_JAVA_HOME,ONE_MB_TEST_JAVA_HOME",
).forEach { (key, expected) ->
    check(providers.gradleProperty(key).orNull == expected) {
        "$key must be '$expected'; run ./gradlew and remove competing Gradle toolchain settings."
    }
    check(providers.systemProperty(key).orNull.let { it == null || it == expected }) {
        "Conflicting system property $key; remove stale Gradle/JVM overrides."
    }
}
check(!providers.gradleProperty("shopchestTestJavaVersion").isPresent) {
    "Remove shopchestTestJavaVersion; every automated test now uses Oracle JDK 27."
}
