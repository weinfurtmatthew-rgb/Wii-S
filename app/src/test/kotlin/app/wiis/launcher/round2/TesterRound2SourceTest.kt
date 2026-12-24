package app.wiis.launcher.round2

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round 2 rules that are visible in the source: the crash screen's plain views, the keyboard's privacy, the removed grid token. */
class TesterRound2SourceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun source(path: String): String = File(root, path).also { assertTrue("missing $path", it.isFile) }.readText()

    /** The error screen works when everything else fails: no Compose, no theme, no app graph. */
    @Test fun crashScreenUsesPlainViewsOnly() {
        val s = source("app/src/main/kotlin/app/wiis/launcher/CrashScreen.kt")
        val imports = s.lines().filter { it.startsWith("import ") }
        assertTrue("Compose import: ${imports.filter { it.contains("compose") }}", imports.none { it.contains("androidx.compose") })
        assertTrue("design system import", imports.none { it.contains("app.wiis.designsystem") || it.contains("app.wiis.launcher.theme") })
        assertFalse("app graph or theme used", Regex("\\bAppGraph\\b|\\bWiisTheme\\b|\\bLocalWiis\\b|@Composable").containsMatchIn(s))
    }

    /** The keyboard never writes what is typed to a log. */
    @Test fun keyboardDoesNotLogTyping() {
        for (f in listOf(
            "app/src/main/kotlin/app/wiis/launcher/settings/keyboard/BottomKeyboard.kt",
            "app/src/main/kotlin/app/wiis/launcher/settings/keyboard/KeyboardState.kt",
            "app/src/main/kotlin/app/wiis/launcher/settings/SettingsPopups.kt",
        )) {
            val hits = source(f).lines().filter { Regex("\\b(Log|Timber)\\.[a-z]+\\(|println\\(|\\bprint\\(").containsMatchIn(it) }
            assertTrue("$f logs: $hits", hits.isEmpty())
        }
    }

    /** The grid token is gone from the theme (old theme files still load, which ThemeSpecTest checks). */
    @Test fun gridTileSizeIsGoneFromTheThemeCode() {
        val spec = source("core/designsystem/src/main/kotlin/app/wiis/designsystem/ThemeSpec.kt")
        assertFalse("ThemeSpec still has gridTileSize", spec.contains("gridTileSize"))
        assertFalse("default theme still has gridTileSize", source("core/designsystem/src/main/assets/theme/default.json").contains("gridTileSize"))
    }

    /** Nothing can take focus: no canFocus = true anywhere in the app, core or emulator sources. */
    @Test fun nothingSetsCanFocusToTrue() {
        val dirs = listOf("app/src/main", "core", "emulator").map { File(root, it) }
        val files = dirs.flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" && "/build/" !in it.path }.toList() }
        assertTrue("no sources found", files.size > 100)
        val bad = files.filter { Regex("canFocus\\s*=\\s*true").containsMatchIn(it.readText()) }
        assertTrue("canFocus = true in $bad", bad.isEmpty())
    }

    /** The bottom screen's keyboard and the top screen's popup share one masked value: the bottom one writes it through the shared entry. */
    @Test fun keyboardShowWritesThroughTheSharedEntry() {
        val s = source("app/src/main/kotlin/app/wiis/launcher/settings/keyboard/BottomKeyboard.kt")
        assertTrue("Show does not go through edit", Regex("masked = !e\\.masked").containsMatchIn(s))
    }
}
