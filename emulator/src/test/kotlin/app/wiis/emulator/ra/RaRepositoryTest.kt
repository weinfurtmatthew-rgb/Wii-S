package app.wiis.emulator.ra

import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.art.isSteamGridApiUrl
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RaRepositoryTest {
    private val registry = EmulatorRegistry.parse(File("src/main/assets/emulators.json").readText())
    private val creds = RaCredentials("me", "key")

    /** The resolver is only used to fingerprint ROMs, which these tests never do. */
    private fun repo(dir: File, fetch: (String) -> String): RaRepository {
        val resolver = object : android.content.ContentResolver(null) {}
        return RaRepository(resolver, registry, dir, { creds }, fetch)
    }

    private fun tmp() = Files.createTempDirectory("ra").toFile()

    @Test fun `a body that does not parse is not cached`() {
        val dir = tmp()
        var calls = 0
        val repo = repo(dir) { calls++; "<html>Service unavailable</html>" }
        try { repo.gameList(18, creds); fail() } catch (_: Exception) { }
        assertFalse(File(dir, "games-18.json").exists())
        try { repo.gameList(18, creds); fail() } catch (_: Exception) { }
        assertEquals("asked again, not served from a cached error", 2, calls)
    }

    @Test fun `a good list is cached and served without asking again`() {
        val dir = tmp()
        var calls = 0
        val repo = repo(dir) { calls++; """[{"ID":1,"Title":"A","ConsoleID":18,"NumAchievements":3,"Hashes":["abc"]}]""" }
        assertEquals(1, repo.gameList(18, creds).size)
        assertEquals(1, repo.gameList(18, creds).size)
        assertEquals(1, calls)
        assertTrue(File(dir, "games-18.json").exists())
        assertFalse(File(dir, "games-18.json.tmp").exists())
    }

    @Test fun `a cached file that no longer parses is fetched again`() {
        val dir = tmp()
        File(dir, "games-18.json").writeText("garbage")
        val repo = repo(dir) { """[{"ID":2,"Title":"B","ConsoleID":18}]""" }
        assertEquals(2, repo.gameList(18, creds).single().id)
    }

    private fun failure(e: Throwable): String = kotlinx.coroutines.runBlocking {
        repo(tmp()) { url -> throw e.also { check("key" in url) } }.recentUnlocks()!!.exceptionOrNull()!!.message!!
    }

    @Test fun `a network failure says there is no internet connection`() {
        for (e in listOf(
            java.net.UnknownHostException("Unable to resolve host \"retroachievements.org\""),
            java.net.NoRouteToHostException("No route to host"),
            java.net.ConnectException("Failed to connect to retroachievements.org/1.2.3.4:443"),
            java.net.SocketException("Connection reset"),
            java.net.SocketTimeoutException("timeout"),
        )) assertEquals(e.javaClass.simpleName, "No internet connection.", failure(e))
    }

    @Test fun `no other failure shows the exception's words, the address or the key`() {
        val url = RaRepository.url("API_GetUserRecentAchievements.php", creds, "u" to "me")
        assertEquals("Couldn't load achievements.", failure(java.io.IOException("unexpected end of stream on $url")))
        assertEquals("Couldn't load achievements.", failure(IllegalStateException(url)))
        assertEquals("RetroAchievements is busy. Try again in a minute.", failure(RaHttpException(429)))
        val untrusted = javax.net.ssl.SSLHandshakeException(url).apply { initCause(java.security.cert.CertificateException("expired")) }
        assertEquals("Couldn't load achievements.", failure(untrusted))
    }

    @Test fun `only https retroachievements dot org takes the key`() {
        assertTrue(isRetroAchievementsUrl(RaRepository.url("API_GetUserProfile.php", creds, "u" to "me")))
        assertFalse(isRetroAchievementsUrl("http://retroachievements.org/API/x?y=k"))
        assertFalse(isRetroAchievementsUrl("https://evil.example/API/x?y=k"))
        assertFalse(isRetroAchievementsUrl("https://retroachievements.org.evil.example/API/x"))
        assertFalse(isRetroAchievementsUrl("https://retroachievements.org@evil.example/API/x"))
        assertFalse(isRetroAchievementsUrl("https://evil.example@retroachievements.org/API/x"))
        assertFalse(isRetroAchievementsUrl("https://retroachievements.org:8443/API/x"))
        assertFalse(isRetroAchievementsUrl("not a url"))
        try { httpText("https://evil.example/API/x?y=k"); fail() } catch (_: IllegalArgumentException) { }
    }

    @Test fun `only the SteamGridDB api takes its key`() {
        assertTrue(isSteamGridApiUrl("https://www.steamgriddb.com/api/v2/search/autocomplete/Tetris"))
        assertFalse(isSteamGridApiUrl("https://www.steamgriddb.com/api/v1/x"))
        assertFalse(isSteamGridApiUrl("https://cdn2.steamgriddb.com/grid/x.png"))
        assertFalse(isSteamGridApiUrl("http://www.steamgriddb.com/api/v2/x"))
        assertFalse(isSteamGridApiUrl("https://www.steamgriddb.com.evil.example/api/v2/x"))
        assertFalse(isSteamGridApiUrl("https://www.steamgriddb.com@evil.example/api/v2/x"))
    }
}
