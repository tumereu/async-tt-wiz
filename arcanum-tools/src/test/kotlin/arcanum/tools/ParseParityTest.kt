package arcanum.tools

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParseParityTest {
    private val dir: File = createTempDirectory("parse-parity").toFile()

    @AfterTest fun clean() {
        dir.deleteRecursively()
    }

    private fun results(name: String, vararg lines: String): ParityResults =
        File(dir, name).apply { writeText(lines.joinToString("") { "$it\n" }) }.let(::readParityResults)

    @Test fun equalResultsPassWithEachPlatformsTime() {
        val result = compareParity(listOf("Test Bear", "Test Sword"),
            results("jvm.tsv", "Test Bear\t{\"a\":1}", "Test Sword\terror X: y", "#took\t1500"),
            results("wasm.tsv", "Test Sword\terror X: y", "Test Bear\t{\"a\":1}", "#took\t3000"))
        assertEquals(emptyList(), result.differing)
        assertTrue("parsing took 1.5 s on the JVM, 3.0 s on Kotlin/Wasm" in result.report(), result.report())
    }

    @Test fun aDifferentOrMissingResultIsListed() {
        val result = compareParity(listOf("Test Bear", "Test Sword", "Test Ghoul"),
            results("jvm.tsv", "Test Bear\t{\"filter\":[1]}", "Test Sword\t{}", "Test Ghoul\t{}"),
            results("wasm.tsv", "Test Bear\t{\"filter\":[1,2]}", "Test Sword\t{}"))
        assertEquals(listOf("Test Bear", "Test Ghoul"), result.differing.map { it.id })
        assertTrue("at 12" in result.differing[0].firstDifference(), result.differing[0].firstDifference())
        assertTrue("wasm: no result" in result.differing[1].firstDifference())
    }
}
