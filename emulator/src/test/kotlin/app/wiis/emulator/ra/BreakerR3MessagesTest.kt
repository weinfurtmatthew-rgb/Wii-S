package app.wiis.emulator.ra

import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.art.SteamGridDb
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Breaker, polish round 3: what a failure puts on screen. */
class BreakerR3MessagesTest {
    private fun failure(e: Throwable): String = kotlinx.coroutines.runBlocking {
        val resolver = object : android.content.ContentResolver(null) {}
        val repo = RaRepository(resolver, EmulatorRegistry.parse(File("src/main/assets/emulators.json").readText()), Files.createTempDirectory("ra").toFile(), { RaCredentials("me", "key") }) { throw e }
        repo.recentUnlocks()!!.exceptionOrNull()!!.message!!
    }

    /** A connection reset while TLS is reading reaches Android as an SSLException. */
    @Test fun `a reset over TLS says there is no internet connection`() {
        assertEquals("No internet connection.", failure(javax.net.ssl.SSLException("Read error: ssl=0x7b: I/O error during system call, Connection reset by peer")))
    }

    /** A key with a character a header cannot carry: the real request, which fails before it connects. */
    @Test fun `a malformed SteamGridDB key is never repeated in the message`() {
        val message = SteamGridDb(key = { null }).test("SECRETSECRET\nKEY").exceptionOrNull()!!.message.orEmpty()
        assertFalse("the message is: $message", "SECRETSECRET" in message)
    }
}
