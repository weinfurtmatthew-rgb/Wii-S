package app.wiis.launcher.launch

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks 39, 40 and 41: the launch code never takes focus, never logs a path or key, never names a model. */
class LaunchSourceScanTest {
    private fun roots(): List<File> {
        var d: File? = File("").absoluteFile
        while (d != null && !File(d, "settings.gradle.kts").exists()) d = d.parentFile
        val root = checkNotNull(d)
        return listOf(
            "app/src/main/kotlin/app/wiis/launcher/launch",
            "app/src/main/kotlin/app/wiis/launcher/home",
            "core/designsystem/src/main/kotlin/app/wiis/designsystem/launch",
            "emulator/src/main/kotlin",
        ).map { File(root, it) }
    }
    private fun sources() = roots().flatMap { it.walkTopDown().filter { f -> f.extension == "kt" }.toList() }

    @Test fun neverCanFocusTrue() {
        val bad = sources().filter { Regex("canFocus\\s*=\\s*true").containsMatchIn(it.readText()) }
        assertTrue("canFocus = true in $bad", bad.isEmpty())
    }

    @Test fun launchCodeDoesNotLogOrReachTheNetwork() {
        val dir = roots().first()
        val bad = dir.walkTopDown().filter { it.extension == "kt" }.filter {
            val t = it.readText()
            Regex("Log\\.[a-z]\\(").containsMatchIn(t) || "HttpURLConnection" in t || "OkHttp" in t || "URL(" in t
        }.toList()
        assertTrue("log or network in $bad", bad.isEmpty())
    }

    @Test fun noModelNames() {
        val bad = sources().filter { Regex("(?i)claude|sonnet|opus|haiku|gpt").containsMatchIn(it.readText()) }
        assertTrue("model name in $bad", bad.isEmpty())
    }
}
