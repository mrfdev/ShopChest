package buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.Properties
import java.util.zip.ZipFile

@CacheableTask
abstract class VerifyGeneratedReleaseMetadata : DefaultTask() {

    @get:Input
    abstract val pluginVersion: Property<String>

    @get:Input
    abstract val buildNumber: Property<String>

    @get:Input
    abstract val javaVersion: Property<String>

    @get:Input
    abstract val paperVersion: Property<String>

    @get:Input
    abstract val paperBuild: Property<String>

    @get:Input
    abstract val paperChannel: Property<String>

    @get:Input
    abstract val paperApiVersion: Property<String>

    @get:Input
    abstract val paperSha256: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedMetadataFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedDescriptorFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val releaseJar: RegularFileProperty

    @TaskAction
    fun verify() {
        val metadata = Properties()
        generatedMetadataFile.get().asFile.inputStream().use { metadata.load(it) }
        val expected = mapOf(
            "version" to pluginVersion.get(),
            "build" to buildNumber.get(),
            "java-target" to javaVersion.get(),
            "paper-target" to paperVersion.get(),
            "paper-build" to paperBuild.get(),
            "paper-channel" to paperChannel.get(),
            "paper-api-version" to paperApiVersion.get(),
            "paper-sha256" to paperSha256.get(),
        )
        expected.forEach { (key, value) ->
            if (metadata.getProperty(key) != value) {
                throw GradleException(
                    "Generated $key=${metadata.getProperty(key)}; expected $value")
            }
        }
        val descriptor = generatedDescriptorFile.get().asFile
        val required = listOf("name: ShopChest", "main: de.epiceric.shopchest.ShopChest",
            "version: ${pluginVersion.get()}", "api-version: '${paperVersion.get()}'")
        check(descriptor.readLines().containsAll(required)) { "Generated plugin.yml drift" }

        val file = releaseJar.get().asFile
        val expectedName = "1MB-ShopChest-v${pluginVersion.get()}-${buildNumber.get()}" +
            "-j${javaVersion.get()}-${paperVersion.get()}.jar"
        check(file.name == expectedName) { "Expected $expectedName, got $file" }
        ZipFile(file).use { jar ->
            val entries = jar.entries().asSequence().toList()
            listOf(descriptor, generatedMetadataFile.get().asFile).forEach { resource ->
                val entry = entries.single { it.name == resource.name }
                check(jar.getInputStream(entry).use { it.readBytes() }.contentEquals(resource.readBytes())) {
                    "Unexpected release bytes for $resource"
                }
            }
            val classes = entries.filter { it.name.startsWith("de/epiceric/shopchest/") &&
                !it.name.startsWith("de/epiceric/shopchest/dependencies/") && it.name.endsWith(".class") }
            check(classes.any { it.name == "de/epiceric/shopchest/ShopChest.class" })
            classes.forEach { entry ->
                java.io.DataInputStream(jar.getInputStream(entry).buffered()).use { input ->
                    check(input.readInt() == 0xCAFEBABE.toInt() && input.readUnsignedShort() == 0 &&
                        input.readUnsignedShort() == javaVersion.get().toInt() + 44) {
                        "Incorrect bytecode target in ${entry.name}"
                    }
                }
            }
            logger.lifecycle("Verified $expectedName and ${classes.size} ShopChest classes")
        }
    }
}
