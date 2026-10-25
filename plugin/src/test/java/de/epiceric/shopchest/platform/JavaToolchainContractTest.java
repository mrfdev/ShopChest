package de.epiceric.shopchest.platform;

import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class JavaToolchainContractTest {
    @Test
    void testWorkerUsesSelectedOracle27() throws Exception {
        assertEquals(27, Runtime.version().feature());
        assertEquals("Oracle Corporation", System.getProperty("java.vendor"));
        Path expected = Path.of(System.getProperty("shopchest.expectedTestJavaHome")).toRealPath();
        assertEquals(expected, Path.of(System.getProperty("java.home")).toRealPath());
        assertEquals(expected, Path.of(System.getenv("JAVA_HOME")).toRealPath());
        System.out.printf("Test JVM: %s | %s | %s%n", expected, Runtime.version(), System.getProperty("java.vendor"));
    }

    @Test
    void nestedJavaProcessAlsoUsesOracle27() throws Exception {
        Process process = new ProcessBuilder("java", "-XshowSettings:properties", "-version")
                .redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Nested Java process timed out");
            String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(0, process.exitValue(), output);
            assertTrue(output.contains("java.specification.version = 27"), output);
            assertTrue(output.contains("java.vendor = Oracle Corporation"), output);
            assertTrue(output.contains("java.home = " + System.getProperty("java.home")), output);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    @Test
    void pluginAndTestBytecodeRemainJava25() throws Exception {
        for (String resource : new String[] {
                "/de/epiceric/shopchest/ShopChest.class",
                "/de/epiceric/shopchest/platform/JavaToolchainContractTest.class"}) {
            try (var stream = getClass().getResourceAsStream(resource)) {
                assertNotNull(stream, resource);
                var data = new DataInputStream(stream);
                assertEquals(0xCAFEBABE, data.readInt());
                assertEquals(0, data.readUnsignedShort(), "Preview bytecode is not allowed");
                assertEquals(69, data.readUnsignedShort(), resource + " must target Java 25");
            }
        }
    }
}
