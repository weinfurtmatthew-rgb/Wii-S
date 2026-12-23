package app.wiis.launcher.theme

import android.content.Context
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.wiis.designsystem.TypeTokens
import app.wiis.launcher.R
import app.wiis.designsystem.WiisFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import app.wiis.emulator.art.readCapped
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The fonts the theme asks for. Poppins, the design's font, is built into the app (weights 400,
 * 500, 600 and 700, SIL Open Font License, see assets/licenses), so the first frame already uses
 * it, offline too. Any other Google Fonts family is downloaded once (TrueType files, cached in
 * app storage); until it arrives, or if it can't be fetched (offline, unknown name), the device
 * font is used. A family already downloaded is used from the first frame.
 */
class FontRepository(context: Context, private val scope: CoroutineScope, initialType: TypeTokens) {
    private val dir = File(context.filesDir, "fonts")

    private val first = offline(initialType)
    private val _fonts = MutableStateFlow(first.fonts)
    val fonts: StateFlow<WiisFonts> = _fonts.asStateFlow()

    private val _status = MutableStateFlow(first.status)
    val status: StateFlow<String> = _status.asStateFlow()

    private var job: Job? = null
    private var requested: Pair<String, String>? = null

    /** Counts the asks; a download whose number is no longer the latest must not publish (its job may not look at cancellation while it reads). */
    private var generation = 0

    /** What can be said about a theme's fonts without the network: [status] is "" while some family is still to be downloaded. */
    private class Built(val fonts: WiisFonts, val status: String)

    private fun offline(type: TypeTokens): Built {
        val display = offlineFamily(type.displayFont)
        val sameFamily = type.displayFont.equals(type.bodyFont, ignoreCase = true)
        val body = if (sameFamily) display else offlineFamily(type.bodyFont)
        val known = display.first != null && body.first != null
        val status = if (!known && !(display.second != null && body.second != null)) "" else describe(type, display.second.orEmpty(), body.second.orEmpty())
        return Built(WiisFonts(display.first ?: FontFamily.Default, body.first ?: FontFamily.Default), status)
    }

    private fun describe(type: TypeTokens, display: String, body: String) =
        listOf(type.displayFont to display, type.bodyFont to body)
            .distinctBy { it.first.lowercase() }
            .joinToString("  ·  ") { "${it.first}: ${it.second}" }

    /** A family that needs no network: built in, the device font, or downloaded before. Null family and null text: still to download. */
    private fun offlineFamily(name: String): Pair<FontFamily?, String?> = when {
        name.isBlank() || name.equals("System", ignoreCase = true) -> null to "device font"
        isBuiltIn(name) -> BUNDLED_POPPINS to "4 weights (built in)"
        else -> downloaded(name)?.let { it to "${weightFiles(name).size} weights" } ?: (null to null)
    }

    fun ensure(type: TypeTokens) {
        val key = type.displayFont to type.bodyFont
        val displayWeights = setOf(type.wordmarkWeight, type.tabWeight, type.shelfTitleWeight)
        val bodyWeights = setOf(type.tileTitleWeight, type.labelWeight, type.clockWeight, 400, 500)
        if (key == requested && job?.isActive == true) return
        requested = key
        val mine = synchronized(this) { ++generation }
        job?.cancel()
        // Nothing to fetch (built in, the device font): settled now, with no file or network access.
        if (listOf(type.displayFont, type.bodyFont).all { it.isBlank() || it.equals("System", ignoreCase = true) || isBuiltIn(it) }) {
            offline(type).let { built -> synchronized(this) { _fonts.value = built.fonts; _status.value = built.status } }
            return
        }
        job = scope.launch(Dispatchers.IO) {
            val sameFamily = type.displayFont.equals(type.bodyFont, ignoreCase = true)
            val display = family(type.displayFont, if (sameFamily) displayWeights + bodyWeights else displayWeights)
            val body = if (sameFamily) display else family(type.bodyFont, bodyWeights)
            synchronized(this@FontRepository) {
                if (mine != generation) return@synchronized
                _fonts.value = WiisFonts(display.first ?: FontFamily.Default, body.first ?: FontFamily.Default)
                _status.value = describe(type, display.second, body.second)
            }
        }
    }

    private fun isBuiltIn(name: String) = name.trim().equals("Poppins", ignoreCase = true)

    private fun folderFor(name: String) = File(dir, name.replace(Regex("[^A-Za-z0-9]"), "_"))

    private fun weightFiles(name: String): List<Font> =
        folderFor(name).listFiles { f -> f.extension == "ttf" }.orEmpty()
            .mapNotNull { f -> f.nameWithoutExtension.toIntOrNull()?.let { w -> Font(f, FontWeight(w)) } }

    /** The family built from files downloaded earlier, or null when there are none. */
    private fun downloaded(name: String): FontFamily? = weightFiles(name).takeIf { it.isNotEmpty() }?.let { FontFamily(it) }

    private fun family(name: String, weights: Set<Int>): Pair<FontFamily?, String> {
        if (name.isBlank() || name.equals("System", ignoreCase = true)) return null to "device font"
        if (isBuiltIn(name)) return BUNDLED_POPPINS to "4 weights (built in)"
        val folder = folderFor(name).apply { mkdirs() }
        val wanted = weights.map { it.coerceIn(100, 900) / 100 * 100 }.toSortedSet()
        if (wanted.any { !File(folder, "$it.ttf").exists() }) {
            runCatching { download(name, wanted, folder) }
                .onFailure { if (folder.listFiles().isNullOrEmpty()) return null to "couldn't download (${it.message})" }
        }
        val files = weightFiles(name)
        return if (files.isEmpty()) null to "not found on Google Fonts" else FontFamily(files) to "${files.size} weights"
    }

    private fun download(name: String, weights: Set<Int>, folder: File) {
        val family = name.trim().replace(' ', '+')
        val css = get("https://fonts.googleapis.com/css2?family=$family:wght@${weights.joinToString(";")}")
            ?: get("https://fonts.googleapis.com/css2?family=$family")
            ?: error("unknown family")
        for ((weight, url) in parseCss(css)) {
            val target = File(folder, "$weight.ttf")
            if (!target.exists()) getBytes(url)?.let { saveFont(target, it) }
        }
    }

    /** Writes to .tmp, checks it is a font that loads, then renames it into place; a bad file is dropped. */
    private fun saveFont(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            tmp.writeBytes(bytes)
            if (!looksLikeFont(bytes) || runCatching { android.graphics.Typeface.Builder(tmp).build() }.getOrNull() == null) return
            if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        } finally {
            tmp.delete()
        }
    }

    private fun get(url: String): String? = getBytes(url)?.let { String(it) }

    private fun getBytes(url: String): ByteArray? {
        // An unrecognised user agent makes Google Fonts serve plain TrueType, which Android loads directly.
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "Wii-S launcher")
        }
        try {
            return if (conn.responseCode == 200) conn.inputStream.use { it.readCapped(conn.contentLengthLong) } else null
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** The built-in Poppins: one shared family, so the same value every time and Compose sees no change. */
        val BUNDLED_POPPINS: FontFamily = FontFamily(
            Font(R.font.poppins_400, FontWeight.Normal),
            Font(R.font.poppins_500, FontWeight.Medium),
            Font(R.font.poppins_600, FontWeight.SemiBold),
            Font(R.font.poppins_700, FontWeight.Bold),
        )

        /** TrueType / OpenType files start with one of these four bytes. */
        fun looksLikeFont(b: ByteArray): Boolean = b.size > 12 && (
            (b[0].toInt() == 0 && b[1].toInt() == 1 && b[2].toInt() == 0 && b[3].toInt() == 0) ||
                String(b, 0, 4, Charsets.ISO_8859_1) in setOf("true", "OTTO", "ttcf")
            )

        /**
         * weight -> TrueType URL; the last face per weight wins (the Latin subset comes last).
         *
         * Plain text matching, no regular expressions: Android compiles patterns with ICU, which
         * rejects some that the JVM accepts. An unescaped "}" here made 0.2.0 to 0.4.1 crash on
         * start on the Thor while every test passed.
         */
        fun parseCss(css: String): Map<Int, String> {
            val out = LinkedHashMap<Int, String>()
            var from = 0
            while (true) {
                val at = css.indexOf("@font-face", from).takeIf { it >= 0 } ?: break
                val open = css.indexOf('{', at).takeIf { it >= 0 } ?: break
                val close = css.indexOf('}', open).takeIf { it >= 0 } ?: break
                from = close + 1
                val body = css.substring(open + 1, close)
                val weight = declaration(body, "font-weight")?.takeWhile(Char::isDigit)?.toIntOrNull() ?: continue
                val src = declaration(body, "src") ?: continue
                if ("format('truetype')" !in src && "format(\"truetype\")" !in src) continue
                val url = src.substringAfter("url(", "").substringBefore(")").trim().trim('\'', '"')
                if (url.isNotEmpty()) out[weight] = url
            }
            return out
        }

        /** The value of "name: value;" in a CSS block, trimmed; null when the block doesn't set it. */
        private fun declaration(body: String, name: String): String? {
            var i = body.indexOf("$name:")
            while (i >= 0) {
                if (i == 0 || body[i - 1].isWhitespace() || body[i - 1] == ';' || body[i - 1] == '{') {
                    return body.substring(i + name.length + 1).substringBefore(';').trim()
                }
                i = body.indexOf("$name:", i + 1)
            }
            return null
        }
    }
}
