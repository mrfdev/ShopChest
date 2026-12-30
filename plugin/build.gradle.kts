import buildlogic.VerifyGeneratedReleaseMetadata
import buildlogic.VerifyShopChestDocumentation
import buildlogic.VerifyShopChestReleaseMetadata
import java.util.Properties

plugins {
    id("buildlogic.java-paper-conventions")
    id("com.gradleup.shadow") version "9.4.1"
}

val releaseVersion = providers.gradleProperty("shopchestVersion").get()
val targetJavaVersion = providers.gradleProperty("shopchestJavaVersion").get()
val targetPaperVersion = providers.gradleProperty("shopchestPaperVersion").get()
val freshPaper = providers.environmentVariable("SHOPCHEST_VERIFIED_PAPER")
val paperReceipt = providers.fileContents(rootProject.layout.projectDirectory.file(
    ".gradle/shopchest-paper/selected.properties")).asText
// Offline help and verification of existing files need no network. A new
// plugin compile requires the wrapper's freshly verified selection.
val paper = Properties().apply { load(freshPaper.orElse(paperReceipt).orElse("").get().reader()) }
val targetPaperBuild = paper.getProperty("build", "0")
val targetPaperChannel = paper.getProperty("channel", "UNRESOLVED")
val compiledPaperApiVersion = paper.getProperty("api", "unresolved")
val targetPaperSha256 = paper.getProperty("sha256", "")
// The selection is a required compiler input. Excluding a verification task
// must never let a cached receipt stand in for today's official server.
val verifiedPaperSelection = freshPaper.orElse("").map { selection ->
    check(selection.isNotBlank() && selection.lineSequence().any { it == "version=$targetPaperVersion" }) {
        "Run ./gradlew online to select and verify the latest Paper 26.4.1 before compiling."
    }
    selection
}
tasks.compileJava {
    inputs.property("verifiedPaperSelection", verifiedPaperSelection)
}
val releaseBuildNumber = providers.gradleProperty("shopchestBuild").get().padStart(3, '0')
val committedReleaseBuild = providers.exec {
    commandLine("git", "show", "HEAD:gradle.properties")
}.standardOutput.asText.get().lineSequence()
    .first { it.startsWith("shopchestBuild=") }.substringAfter('=').trim().toInt()

val mockitoAgent = configurations.create("mockitoAgent")

repositories {
    exclusiveContent {
        forRepository {
            maven {
                url = uri("https://api.modrinth.com/maven")
                metadataSources { artifact() }
            }
        }
        filter { includeModule("maven.modrinth", "bolt") }
    }
    mavenLocal {
        content {
            includeGroup("de.epiceric")
        }
    }
    // Jitpack (Vault, uSkyBlock, GriefPrevention, PlotSquared v4, Towny)
    maven {
        url = uri("https://jitpack.io")
    }
    // CodeMc repo (AuthMe, ASkyBlock, BentoBox, WorldGuardWrapper)
    maven {
        url = uri("https://repo.codemc.org/repository/maven-public/")
    }
    // EngineHub repo (WorldEdit, WorldGuard from WorldGuardWrapper)
    maven {
        url = uri("https://maven.enginehub.org/repo/")
    }
    // Paper Repo (Adventure-MiniMessage from PlotSquared v6)
    maven {
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
}

configurations.configureEach {
    exclude(group = "org.bukkit", module = "bukkit")
    exclude(group = "org.spigotmc", module = "spigot-api")
}

tasks.shadowJar {
    archiveFileName.set("1MB-ShopChest-v${releaseVersion}-${releaseBuildNumber}-j${targetJavaVersion}-${targetPaperVersion}.jar")
    dependencies {
        include(dependency("org.codemc.worldguardwrapper:worldguardwrapper"))
        include(dependency("com.zaxxer:HikariCP"))
    }
    relocate("org.codemc.worldguardwrapper", "de.epiceric.shopchest.dependencies.worldguardwrapper")
    relocate("com.zaxxer.hikari", "de.epiceric.shopchest.dependencies.hikari")
}

tasks.jar {
    enabled = false
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

dependencies {
    // Shaded api
    implementation("org.codemc.worldguardwrapper:worldguardwrapper:1.2.0-SNAPSHOT")
    implementation(libs.hikari)
    // Server plugins provide these APIs. Their legacy transitives include a floating
    // Vault version and obsolete snapshots of MiniMessage and Jenkins4J.
    implementation("com.github.MilkBowl:VaultAPI:1.7") { isTransitive = false }
    // Optional on the server. Keep Bolt out of the shaded release.
    compileOnly("maven.modrinth:bolt:1.2.37") { isTransitive = false }
    testImplementation("maven.modrinth:bolt:1.2.37") { isTransitive = false }
    compileOnly("com.github.Zrips:CMI-API:9.8.6.4") { isTransitive = false }
    implementation("fr.xephi:authme:5.4.0") { isTransitive = false }
    // PlotSquared exposes TypeLiteral in the signature of MetaDataKey.
    compileOnly("com.google.inject:guice:5.1.0") { isTransitive = false }
    implementation("com.plotsquared:PlotSquared-Core:6.5.0") { isTransitive = false }
    implementation("com.sk89q.worldedit:worldedit-core:7.4.7-SNAPSHOT") { isTransitive = false }
    implementation("com.github.rlf.uSkyBlock:uSkyBlock-API:v2.8.9") { isTransitive = false }
    implementation("com.wasteofplastic:askyblock:3.0.9.4") { isTransitive = false }
    implementation("com.github.TechFortress:GriefPrevention:16.18") { isTransitive = false }
    implementation("world.bentobox:bentobox:1.17.2-SNAPSHOT") { isTransitive = false }
    implementation("com.github.IntellectualSites.PlotSquared:Core:4.453") { isTransitive = false }
    implementation("com.github.TownyAdvanced:Towny:0.97.5.0") { isTransitive = false }
    // Local optional APIs have separate SHA-256 checks in the shared settings.
    compileOnly(files("../lib/AreaShop-2.6.0.jar", "../lib/IslandWorld-8.5.jar"))
    compileOnly("io.papermc.paper:paper-api:$compiledPaperApiVersion") {
        version { strictly(compiledPaperApiVersion) }
    }
    testImplementation("io.papermc.paper:paper-api:$compiledPaperApiVersion") {
        version { strictly(compiledPaperApiVersion) }
    }
    testImplementation(libs.sqlite)
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testImplementation("org.mockito:mockito-core:5.23.0")
    mockitoAgent("org.mockito:mockito-core:5.23.0") { isTransitive = false }
    testRuntimeOnly(files("../lib/AreaShop-2.6.0.jar", "../lib/IslandWorld-8.5.jar"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.13.4")
}

val verifyDependencyInputs by tasks.registering(buildlogic.VerifyDependencyInputs::class) {
    group = "verification"
    description = "Resolves verified classpaths and checks changing plugin API bytes before compilation."
    metadata.set(rootProject.layout.projectDirectory.file("gradle/verification-metadata.xml"))
    inputsToVerify.from(configurations.compileClasspath, configurations.runtimeClasspath,
        configurations.testCompileClasspath, configurations.testRuntimeClasspath, mockitoAgent)
}

tasks.withType<JavaCompile>().configureEach { dependsOn(verifyDependencyInputs) }

tasks.test {
    useJUnitPlatform()
    jvmArgs("-javaagent:${mockitoAgent.singleFile}")
}

// Disposable-server fixtures are separate artifacts and never enter the release JAR.
val paperSmoke = sourceSets.create("paperSmoke") {
    java.srcDir(rootProject.file("scripts/verification"))
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
}
val paperSmokeJars by tasks.registering {
    group = "verification"
    description = "Builds the isolated Paper runtime verification plugins."
}
listOf("PaperStableSmoke", "ShopTransferSmoke", "CmiCompatibilitySmoke", "CopperLifecycleSmoke", "AutoSellPurchaseSmoke", "ShopMenuSmoke", "AdvertisingFairnessSmoke", "ShopMenuChatPrivacySmoke").forEach { fixture ->
    val fixtureJar = tasks.register<Jar>("${fixture.replaceFirstChar { it.lowercase() }}Jar") {
        archiveFileName.set("$fixture.jar")
        destinationDirectory.set(layout.buildDirectory.dir("paper-smoke"))
        from(paperSmoke.output) { include("$fixture*.class") }
        from(rootProject.file("scripts/verification/descriptors/$fixture.yml")) {
            rename { "plugin.yml" }
            expand("paperVersion" to targetPaperVersion)
        }
    }
    paperSmokeJars { dependsOn(fixtureJar) }
}

project.base.archivesName.set(rootProject.name)
group = "de.epiceric"
version = releaseVersion

tasks.processResources {
    val releaseProperties = mapOf(
        "version" to releaseVersion,
        "buildNumber" to releaseBuildNumber,
        "javaVersion" to targetJavaVersion,
        "paperVersion" to targetPaperVersion,
        "paperBuild" to targetPaperBuild,
        "paperChannel" to targetPaperChannel,
        "paperApiVersion" to compiledPaperApiVersion,
        "paperSha256" to targetPaperSha256,
    )
    inputs.properties(releaseProperties)
    expand(releaseProperties)
}

val verifyReleaseMetadata by tasks.registering(VerifyShopChestReleaseMetadata::class) {
    group = "verification"
    description = "Checks release, API, documentation, and maintained-server metadata for drift."

    this.pluginVersion.set(releaseVersion)
    this.buildNumber.set(releaseBuildNumber.toInt())
    this.committedBuildNumber.set(committedReleaseBuild)
    this.javaVersion.set(targetJavaVersion)
    this.runtimeJavaVersion.set(providers.gradleProperty("shopchestRuntimeJavaVersion"))
    this.gradleJdkVersion.set(providers.systemProperty("java.version"))
    this.compilerJdkVersion.set(tasks.compileJava.get().javaCompiler.map { it.metadata.javaRuntimeVersion })
    this.testJdkVersion.set(tasks.test.get().javaLauncher.map { it.metadata.javaRuntimeVersion })
    this.paperVersion.set(targetPaperVersion)
    this.paperBuild.set(targetPaperBuild.toInt())
    this.paperChannel.set(targetPaperChannel)
    this.paperApiVersion.set(compiledPaperApiVersion)
    this.paperSha256.set(targetPaperSha256)
    readmeFile.set(rootProject.layout.projectDirectory.file("README.md"))
    todoFile.set(rootProject.layout.projectDirectory.file("TODO.md"))
    installationFile.set(
        rootProject.layout.projectDirectory.file("docs/installation.md"))
    docsManifestFile.set(
        rootProject.layout.projectDirectory.file("docs/plugin-docs.yml"))
    agentInstructionsFile.set(rootProject.layout.projectDirectory.file("AGENTS.md"))
    serverGuideFile.set(rootProject.layout.projectDirectory.file("docs/agents/test-server.md"))
    releaseReadinessFile.set(rootProject.layout.projectDirectory.file("docs/release-readiness.md"))
    troubleshootingFile.set(rootProject.layout.projectDirectory.file("docs/troubleshooting.md"))
    pluginBuildFile.set(layout.projectDirectory.file("build.gradle.kts"))
    pluginDescriptorFile.set(
        layout.projectDirectory.file("src/main/resources/plugin.yml"))
    embeddedMetadataFile.set(
        layout.projectDirectory.file("src/main/resources/shopchest-build.properties"))

    val maintainedServer = rootProject.layout.projectDirectory.dir("servers/Paper-$targetPaperVersion")
    if (maintainedServer.asFile.isDirectory) {
        paperScriptConfigFile.set(maintainedServer.file("paperscript/config.json"))
        paperScriptStateFile.set(maintainedServer.file("paperscript/state.json"))
        serverLauncherFile.set(maintainedServer.file("1MB-minecraft.sh"))
    }
}

val verifyGeneratedReleaseMetadata by tasks.registering(VerifyGeneratedReleaseMetadata::class) {
    group = "verification"
    description = "Checks processed plugin metadata against the shared release properties."
    dependsOn(tasks.processResources)

    this.pluginVersion.set(releaseVersion)
    this.buildNumber.set(releaseBuildNumber)
    this.javaVersion.set(targetJavaVersion)
    this.paperVersion.set(targetPaperVersion)
    this.paperBuild.set(targetPaperBuild)
    this.paperChannel.set(targetPaperChannel)
    this.paperApiVersion.set(compiledPaperApiVersion)
    this.paperSha256.set(targetPaperSha256)
    releaseJar.set(tasks.shadowJar.flatMap { it.archiveFile })
    generatedMetadataFile.set(
        layout.buildDirectory.file("resources/main/shopchest-build.properties"))
    generatedDescriptorFile.set(layout.buildDirectory.file("resources/main/plugin.yml"))
}

val verifyDocumentation by tasks.registering(VerifyShopChestDocumentation::class) {
    group = "verification"
    description = "Checks public documentation against shipped config, permissions, and routes."

    readmeFile.set(rootProject.layout.projectDirectory.file("README.md"))
    additionalMarkdownFiles.from(rootProject.files("AGENTS.md", "TODO.md", "CONTEXT.md"))
    configurationFile.set(layout.projectDirectory.file("src/main/resources/config.yml"))
    pluginDescriptorFile.set(layout.projectDirectory.file("src/main/resources/plugin.yml"))
    englishMessagesFile.set(layout.projectDirectory.file("src/main/resources/lang/messages-en_US.lang"))
    privateDocumentationExcludes.set(rootProject.layout.projectDirectory.file(".public-docs-excludes"))
    documentationDirectory.set(rootProject.layout.projectDirectory.dir("docs"))
    commandSourceDirectory.set(
        layout.projectDirectory.dir("src/main/java/de/epiceric/shopchest/command"))
}

tasks.named("check") {
    dependsOn(verifyReleaseMetadata, verifyGeneratedReleaseMetadata, verifyDocumentation)
}
