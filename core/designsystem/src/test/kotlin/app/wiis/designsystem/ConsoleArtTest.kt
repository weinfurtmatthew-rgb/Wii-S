package app.wiis.designsystem

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The console drawings are the workbench's, character for character. */
class ConsoleArtTest {
    private val html = File("../../design/workbench.html").readText()

    private fun workbench(name: String): Map<String, String> {
        val block = html.substringAfter("\nconst $name = {\n").substringBefore("\n};\n")
        return Regex("""^  "([a-z0-9]+)": `([^`]*)`,$""", RegexOption.MULTILINE).findAll(block).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test fun `simple drawings match the workbench`() = assertEquals(workbench("CONSOLE_ART"), CONSOLE_ART)

    @Test fun `detailed drawings match the workbench`() = assertEquals(workbench("CONSOLE_DETAIL"), CONSOLE_DETAIL)

    @Test fun `every console has its own drawing at both sizes`() {
        val consoles = DEFAULT_SYSTEM_COLORS.keys - "recent"
        assertEquals(18, consoles.size)
        assertTrue(CONSOLE_ART.keys.containsAll(consoles + "all" + "pad"))
        assertTrue(CONSOLE_DETAIL.keys.containsAll(consoles))
        assertEquals(18, consoles.map { CONSOLE_ART.getValue(it) }.toSet().size)
        assertEquals(18, consoles.map { CONSOLE_DETAIL.getValue(it) }.toSet().size)
    }
}
