package buildlogic

import java.security.MessageDigest
import java.util.HexFormat
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.w3c.dom.Element

/** Gradle can treat changing modules differently. Pin their actual classpath bytes as well. */
@DisableCachingByDefault(because = "Recheck mutable API inputs on every build")
abstract class VerifyDependencyInputs : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val metadata: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val inputsToVerify: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val document = factory.newDocumentBuilder().parse(metadata.get().asFile)
        val artifacts = document.getElementsByTagName("artifact")
        val expected = mutableMapOf<String, String>()
        for (index in 0 until artifacts.length) {
            val artifact = artifacts.item(index) as Element
            val name = artifact.getAttribute("name")
            if (!name.endsWith("-SNAPSHOT.jar")) continue
            val sha = artifact.getElementsByTagName("sha256")
            check(sha.length == 1 && name !in expected) { "Ambiguous snapshot checksum for $name" }
            expected[name] = (sha.item(0) as Element).getAttribute("value")
        }
        val jars = inputsToVerify.files.filter { it.name.endsWith("-SNAPSHOT.jar") }
        jars.forEach { jar ->
            val actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar.readBytes()))
            check(actual == expected[jar.name]) { "Missing or incorrect SHA-256 for ${jar.name}" }
            logger.lifecycle("Verified ${jar.name} $actual")
        }
    }
}
