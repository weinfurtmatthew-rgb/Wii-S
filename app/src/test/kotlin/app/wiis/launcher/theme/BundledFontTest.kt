package app.wiis.launcher.theme

import android.content.Context
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.TypeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

/** Audit fix F5: Poppins is built in, so the first frame has it, offline too. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BundledFontTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun tearDown() { scope.cancel() }

    private fun fresh(): File = File(context.filesDir, "fonts").also { it.deleteRecursively() }
    private fun md5(f: File) = MessageDigest.getInstance("MD5").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test fun `a fresh install has Poppins in the first frame, with no download and no folder`() {
        val dir = fresh()
        val repo = FontRepository(context, scope, TypeTokens())
        assertSame(FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
        assertSame(FontRepository.BUNDLED_POPPINS, repo.fonts.value.body)
        assertEquals("Poppins: 4 weights (built in)", repo.status.value)
        repo.ensure(TypeTokens())
        assertSame("ensure() changes nothing for Poppins", FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
        assertEquals("Poppins: 4 weights (built in)", repo.status.value)
        assertFalse("no fonts folder, so nothing was fetched or cached", File(dir, "Poppins").exists())
    }

    @Test fun `the built-in family has exactly the weights 400, 500, 600 and 700`() {
        val family = FontRepository.BUNDLED_POPPINS as FontListFontFamily
        assertEquals(listOf(400, 500, 600, 700), family.fonts.map { it.weight.weight })
        assertEquals(setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold), family.fonts.map { it.weight }.toSet())
    }

    @Test fun `the bundled files are the Poppins files the screenshots use, byte for byte`() {
        val shipped = File("src/main/res/font")
        val reference = File("/opt/wiis-fonts")
        assumeTrue(reference.isDirectory)
        for (w in listOf(400, 500, 600, 700)) assertEquals("Poppins $w", md5(File(reference, "Poppins-$w.ttf")), md5(File(shipped, "poppins_$w.ttf")))
        assertEquals(listOf("poppins_400.ttf", "poppins_500.ttf", "poppins_600.ttf", "poppins_700.ttf"), shipped.list()!!.sorted())
    }

    @Test fun `the licence text ships with the fonts`() {
        val text = File("src/main/assets/licenses/Poppins-OFL.txt").readText()
        assertTrue(text.startsWith("Copyright 2020 The Poppins Project Authors (https://github.com/itfoundry/Poppins)"))
        assertTrue("SIL OPEN FONT LICENSE Version 1.1" in text)
    }

    @Test fun `another family that was downloaded before is used from the first frame, one that was not waits for its download`() {
        val dir = fresh()
        val lexend = File(dir, "Lexend").apply { mkdirs() }
        val ttf = File("src/main/res/font/poppins_400.ttf")
        listOf(400, 600).forEach { ttf.copyTo(File(lexend, "$it.ttf")) }
        val type = TypeTokens(displayFont = "Lexend", bodyFont = "Lexend")
        val cached = FontRepository(context, scope, type)
        assertNotEquals(FontFamily.Default, cached.fonts.value.display)
        assertEquals(setOf(400, 600), (cached.fonts.value.display as FontListFontFamily).fonts.map { it.weight.weight }.toSet())
        assertEquals("Lexend: 2 weights", cached.status.value)

        val missing = FontRepository(context, scope, TypeTokens(displayFont = "Nonesuch Sans", bodyFont = "Nonesuch Sans"))
        assertEquals(FontFamily.Default, missing.fonts.value.display)
        assertEquals("", missing.status.value)
    }

    @Test fun `a theme with Poppins and another family builds the first from the app and downloads only the other`() {
        fresh()
        val repo = FontRepository(context, scope, TypeTokens(displayFont = "Poppins", bodyFont = "Nonesuch Sans"))
        assertSame(FontRepository.BUNDLED_POPPINS, repo.fonts.value.display)
        assertEquals(FontFamily.Default, repo.fonts.value.body)
    }
}
