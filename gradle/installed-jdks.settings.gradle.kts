check(gradle.startParameter.dependencyVerificationMode.name == "STRICT") {
    "ShopChest requires strict Gradle dependency verification."
}

// Fail early if the local-only APIs (outside Gradle dependency verification)
// or the wrapper have changed. The included build shares the project root.
val ownerRoot = if (settingsDir.name == "build-logic") settingsDir.parentFile else settingsDir
mapOf(
    "lib/AreaShop-2.6.0.jar" to "fe914cd47f447b6c89e5a8b10576d8b80f4109f0ed7b265f3bf13ca4422bd620",
    "lib/IslandWorld-8.5.jar" to "de9dbbdc7445c6ff57f7cc42918c139b1f9d6acf901096b39e078ee6930719d6",
    "gradle/wrapper/gradle-wrapper.jar" to "55243ef57851f12b070ad14f7f5bb8302daceeebc5bce5ece5fa6edb23e1145c"
).forEach { (path, hash) ->
    val bytes = ownerRoot.resolve(path).readBytes()
    check(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) == hash) {
        "Unexpected SHA-256 for $path. Verify the input before updating its pin."
    }
}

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
    check(providers.gradleProperty(key).orNull.let { it == null || it == expected }) {
        "$key must be '$expected'; run ./gradlew and remove competing Gradle toolchain settings."
    }
    check(providers.systemProperty(key).orNull == expected) {
        "Conflicting system property $key; remove stale Gradle/JVM overrides."
    }
}
check(!providers.gradleProperty("shopchestTestJavaVersion").isPresent) {
    "Remove shopchestTestJavaVersion; every automated test now uses Oracle JDK 27."
}
