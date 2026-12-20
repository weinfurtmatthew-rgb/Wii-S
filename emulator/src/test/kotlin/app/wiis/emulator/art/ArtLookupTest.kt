package app.wiis.emulator.art

import app.wiis.emulator.Game
import app.wiis.emulator.SystemDef
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class ArtLookupTest {
    private val game = Game("content://x/a.nes", "x", "a.nes", "A", "a.nes", "nes", 1)

    private fun provider(id: String, answer: () -> ByteArray?) = object : ArtProvider {
        override val id = id
        override val label = id
        override suspend fun find(game: Game, system: SystemDef?) = answer()
    }

    private fun look(vararg p: ArtProvider) = runBlocking { lookupArt(p.toList(), game, null) }

    @Test fun `every provider saying none is a miss`() {
        assertEquals(ArtLookup.None, look(provider("a") { null }, provider("b") { ByteArray(0) }))
    }

    @Test fun `a provider that fails is not a miss`() {
        val r = look(provider("a") { null }, provider("b") { throw IOException("HTTP 429") })
        assertEquals(ArtLookup.Failed, r)
    }

    @Test fun `a later hit wins over an earlier failure`() {
        val r = look(provider("a") { throw IOException("offline") }, provider("b") { byteArrayOf(1, 2) })
        assertTrue(r is ArtLookup.Hit && r.providerId == "b")
    }

    @Test fun `errors are reported`() {
        var seen = ""
        runBlocking { lookupArt(listOf(provider("a") { throw IOException("boom") }), game, null) { p, e -> seen = "${p.id}:${e.message}" } }
        assertEquals("a:boom", seen)
    }

    @Test fun `downloads over the cap fail`() {
        val big = ByteArray(MAX_DOWNLOAD_BYTES + 1)
        try { ByteArrayInputStream(big).readCapped(); fail() } catch (_: IOException) {}
        try { ByteArrayInputStream(ByteArray(1)).readCapped(declaredLength = MAX_DOWNLOAD_BYTES + 1L); fail() } catch (_: IOException) {}
        assertEquals(10, ByteArrayInputStream(ByteArray(10)).readCapped().size)
    }

    private fun answered(accept: (ByteArray) -> Boolean = { true }, vararg p: ArtProvider): List<String> {
        val seen = ArrayList<String>()
        runBlocking { lookupArt(p.toList(), game, null, accept, onAnswered = { seen += it.id }) }
        return seen
    }

    @Test fun `onAnswered names a source that returned a picture or none, in the order asked`() {
        assertEquals(listOf("a", "b"), answered({ true }, provider("a") { null }, provider("b") { byteArrayOf(1) }))
        assertEquals(listOf("a", "b"), answered({ true }, provider("a") { null }, provider("b") { ByteArray(0) }))
    }

    @Test fun `onAnswered never names a source that failed`() {
        assertEquals(listOf("b"), answered({ true }, provider("a") { throw IOException("x") }, provider("b") { null }))
    }

    @Test fun `onAnswered never names a source after a hit, because it was not asked`() {
        var asked = false
        assertEquals(listOf("a"), answered({ true }, provider("a") { byteArrayOf(1) }, provider("b") { asked = true; null }))
        assertEquals(false, asked)
    }

    @Test fun `onAnswered does not name a source whose picture was refused`() {
        assertEquals(listOf("b"), answered({ it.size > 1 }, provider("a") { byteArrayOf(1) }, provider("b") { byteArrayOf(1, 2) }))
    }
}
