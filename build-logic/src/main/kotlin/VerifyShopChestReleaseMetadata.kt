package buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

@CacheableTask
abstract class VerifyShopChestReleaseMetadata : DefaultTask() {

    @get:Input
    abstract val pluginVersion: Property<String>

    @get:Input
    abstract val buildNumber: Property<Int>

    @get:Input
    abstract val committedBuildNumber: Property<Int>

    @get:Input
    abstract val javaVersion: Property<String>

    @get:Input
    abstract val runtimeJavaVersion: Property<String>

    @get:Input
    abstract val gradleJdkVersion: Property<String>

    @get:Input
    abstract val compilerJdkVersion: Property<String>

    @get:Input
    abstract val testJdkVersion: Property<String>

    @get:Input
    abstract val paperVersion: Property<String>

    @get:Input
    abstract val paperBuild: Property<Int>

    @get:Input
    abstract val paperChannel: Property<String>

    @get:Input
    abstract val paperApiVersion: Property<String>

    @get:Input
    abstract val paperSha256: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val agentInstructionsFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val serverGuideFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val releaseReadinessFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val troubleshootingFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val readmeFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val todoFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val installationFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val docsManifestFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val pluginBuildFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val pluginDescriptorFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val embeddedMetadataFile: RegularFileProperty

    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val paperScriptConfigFile: RegularFileProperty

    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val paperScriptStateFile: RegularFileProperty

    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val serverLauncherFile: RegularFileProperty

    @TaskAction
    fun verify() {
        val releaseBuild = buildNumber.get()
        val committedBuild = committedBuildNumber.get()
        requireThat(releaseBuild > 0 && releaseBuild >= committedBuild) {
            "Release build $releaseBuild must not regress below committed build $committedBuild."
        }

        val version = pluginVersion.get()
        val javaTarget = javaVersion.get()
        val paperTarget = paperVersion.get()
        val targetBuild = paperBuild.get()
        val channel = paperChannel.get()
        val apiVersion = paperApiVersion.get()
        val runtimeTarget = runtimeJavaVersion.get()
        val readme = readmeFile.get().asFile
        val todo = todoFile.get().asFile
        val installation = installationFile.get().asFile
        val docsManifest = docsManifestFile.get().asFile
        val agentInstructions = agentInstructionsFile.get().asFile
        val serverGuide = serverGuideFile.get().asFile
        val readiness = releaseReadinessFile.get().asFile
        val troubleshooting = troubleshootingFile.get().asFile

        requireThat(paperTarget == "26.4.1" && targetBuild > 0 && channel in setOf("ALPHA", "BETA", "STABLE", "RECOMMENDED")) {
            "Resolve the newest official Paper 26.4.1 build first."
        }
        requireThat(apiVersion == "$paperTarget.build.$targetBuild-${channel.lowercase()}") {
            "Paper API $apiVersion does not match $paperTarget build $targetBuild $channel."
        }
        requireThat(javaTarget == "25" && runtimeTarget == "27") {
            "Retain Java 25 bytecode and Java 27 test/server runtimes."
        }
        requireJdk(gradleJdkVersion.get(), javaTarget, "Gradle")
        requireJdk(compilerJdkVersion.get(), javaTarget, "Java compiler")
        requireJdk(testJdkVersion.get(), runtimeTarget, "Test JVM")
        requireThat(paperSha256.get().matches(Regex("[0-9a-f]{64}"))) {
            "Expected the SHA-256 from official Fill metadata."
        }

        requireText(readme, "latest Paper $paperTarget")
        requireText(readme, "| Plugin version | $version |")
        requireText(
            readme,
            "1MB-ShopChest-v$version-<build>-j$javaTarget-$paperTarget.jar")
        requireText(installation, "latest Paper $paperTarget")
        requireText(
            installation,
            "1MB-ShopChest-v$version-<build>-j$javaTarget-$paperTarget.jar")
        requireText(
            docsManifest,
            "paper_target: \"$paperTarget\"")
        requireText(todo, "latest Paper $paperTarget")
        requireText(readme, "shopchestPaperVersion=$paperTarget")
        requireText(installation, "io.papermc.paper:paper-api:")
        requireText(agentInstructions, "latest Paper $paperTarget")
        requireText(agentInstructions, "Increment shopchestBuild before every new plugin compile.")
        requireText(serverGuide, "latest Paper $paperTarget")
        requireText(readiness, "disposable Paper $paperTarget test server")
        requireText(readme, "| Server runtime | Oracle JDK $runtimeTarget")
        requireText(readme, "| Build toolchain | Gradle wrapper with Oracle JDK $javaTarget |")
        requireText(readme, "| Automated tests | Oracle JDK $runtimeTarget |")
        requireText(readme, "| Plugin bytecode | Java $javaTarget |")
        requireText(installation, "Oracle JDK $runtimeTarget for automated tests and disposable Paper $paperTarget verification")
        requireText(agentInstructions, "Compile plugin and test sources with Oracle JDK $javaTarget")
        requireText(agentInstructions, "Run all automated tests with Oracle JDK $runtimeTarget")
        requireText(serverGuide, "Oracle JDK $runtimeTarget")
        requireText(todo, "disposable Paper $paperTarget server on Java $runtimeTarget")
        requireText(readiness, "Gradle and compilation use Oracle JDK $javaTarget")
        requireText(readiness, "candidate jar on Oracle JDK $runtimeTarget")
        requireText(troubleshooting, "test runtime is Oracle JDK $runtimeTarget.")
        listOf(readme, installation).forEach { file ->
            requireText(file, "./gradlew clean build :plugin:paperSmokeJars --no-build-cache")
        }
        requireText(
            pluginBuildFile.get().asFile,
            "compileOnly(\"io.papermc.paper:paper-api:\$compiledPaperApiVersion\")")
        requireText(
            pluginBuildFile.get().asFile,
            "testImplementation(\"io.papermc.paper:paper-api:\$compiledPaperApiVersion\")")
        requireText(
            pluginDescriptorFile.get().asFile,
            "api-version: '\${paperVersion}'")
        requireText(
            embeddedMetadataFile.get().asFile,
            "paper-api-version=\${paperApiVersion}")

        if (version.endsWith("-SNAPSHOT")) {
            requireText(readme, "| Release status | Pre-live beta snapshot |")
            requireText(installation, "`$version` is a pre-live beta checkpoint")
        }

        val releaseSurface = listOf(readme, todo, installation, docsManifest,
            agentInstructions, serverGuide, readiness, troubleshooting)
            .joinToString("\n") { it.readText() }
        listOf(
            "1MB-ShopChest-v1.15.2",
            "Paper 26.2 build 71 beta",
            "26.2.build.71-beta",
            "jdk-25.0.2",
            "jdk-26.0.1",
            "jdk-25.0.4.jdk",
            "jdk-26.0.2.jdk",
            "jdk-25.0.4.1.jdk",
            "jdk-27.jdk",
            "26.3.build.41-alpha",
            "26.3 build 41",
            "26.4.build.50-alpha",
            "26.4 build 50",
            "26.3.build.253-stable",
            "26.3.build.263-stable",
        ).forEach { stale ->
            requireThat(!releaseSurface.contains(stale)) {
                "Release metadata still contains stale value: $stale"
            }
        }

        if (paperScriptConfigFile.isPresent) {
            val config = paperScriptConfigFile.get().asFile
            val state = paperScriptStateFile.get().asFile
            val launcher = serverLauncherFile.get().asFile
            // A stopped playtest server can have an earlier build of the same family.
            // Verify its own staging policy independently of the disposable release.
            val stagedChannel = Regex("\\\"staged_channel\\\": \\\"([A-Z]+)\\\"")
                .find(state.readText())?.groupValues?.get(1)
            requireThat(stagedChannel in setOf("ALPHA", "BETA", "STABLE", "RECOMMENDED")) { "Unknown staged Paper channel" }
            requireText(config, "\"default_channel\": \"$stagedChannel\"")
            requireText(config, "\"check_latest_channel_only\": \"$stagedChannel\"")
            requireText(config, "\"allow_same_version_build_upgrade\": true")
            requireText(config, "\"keep_server_jars\": 2")
            requireText(config, "\"reconcile_server_jars_after_stage\": true")
            requireThat(!config.readText().contains("\"download_filename_pattern\"")) {
                "Maintained PaperScript config still contains deprecated download_filename_pattern."
            }
            // Staging a verified update must not claim the maintained server was started.
            requireText(state, "\"staged_version\": \"$paperTarget\"")
            requireThat(Regex("\\\"staged_build\\\": [1-9][0-9]*").containsMatchIn(state.readText()) &&
                Regex("\\\"staged_sha256\\\": \\\"[a-f0-9]{64}\\\"").containsMatchIn(state.readText())) {
                "Missing the maintained server's own staging record"
            }
            listOf("jdk-25.0.4.jdk", "jdk-26.0.2.jdk", "jdk-25.0.4.1.jdk", "jdk-27.jdk").forEach { stale ->
                requireThat(!launcher.readText().contains(stale)) {
                    "Maintained server launcher still contains removed JDK path: $stale"
                }
            }
            requireText(launcher, "_javaBin")
            requireText(launcher, "_minJavaVersion=$runtimeTarget")
            requireText(launcher, "_minecraftVersion=\"$paperTarget\"")
            requireThat(!launcher.readText().contains("jdk-25." + "0.2")) {
                "Maintained server launcher still contains the stale JDK 25.0.2 path."
            }
            requireThat(!launcher.readText().contains("jdk-26." + "0.1")) {
                "Maintained server launcher still contains the stale JDK 26.0.1 path."
            }
        }

    }

    private fun requireJdk(actual: String, expected: String, label: String) {
        requireThat(actual.substringBefore('.').substringBefore('+').substringBefore('-') == expected) {
            "$label must use JDK major $expected; found $actual."
        }
    }

    private fun requireText(file: File, expected: String) {
        requireThat(file.readText().replace(Regex("\\s+"), " ").contains(expected)) {
            "${file.name} is missing release value: $expected"
        }
    }

    private fun requireThat(condition: Boolean, message: () -> String) {
        if (!condition) {
            throw GradleException(message())
        }
    }
}
