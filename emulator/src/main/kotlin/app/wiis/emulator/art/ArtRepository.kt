package app.wiis.emulator.art

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.SystemDef
import app.wiis.emulator.SystemDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** What asking every provider about one game came to. */
sealed interface ArtLookup {
    data class Hit(val providerId: String, val bytes: ByteArray) : ArtLookup
    /** Every provider answered, and none has it: worth remembering as a miss. */
    data object None : ArtLookup
    /** At least one provider failed (offline, busy, too big) and none had it: not a miss. */
    data object Failed : ArtLookup
}

/** Asks [providers] in order; the first image wins. A provider that throws makes the result [ArtLookup.Failed] unless a later one hits. */
internal suspend fun lookupArt(
    providers: List<ArtProvider>,
    game: Game,
    system: SystemDef?,
    onError: (ArtProvider, Exception) -> Unit = { _, _ -> },
): ArtLookup {
    var failed = false
    for (provider in providers) {
        try {
            val bytes = provider.find(game, system)
            if (bytes != null && bytes.isNotEmpty()) return ArtLookup.Hit(provider.id, bytes)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            onError(provider, e)
        }
    }
    return if (failed) ArtLookup.Failed else ArtLookup.None
}

/** Writes [bytes] to a .tmp file beside [target], then renames it over, so a crash never leaves half a file. */
fun writeAtomically(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, target.name + ".tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(target)) {
        target.delete()
        if (!tmp.renameTo(target)) { tmp.delete(); throw java.io.IOException("Couldn't save ${target.name}") }
    }
}

/** Largest download any provider or font fetch will accept. */
const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024

/** Reads a response body, refusing anything over [limit] (by Content-Length first, then while reading). */
fun java.io.InputStream.readCapped(declaredLength: Long = -1, limit: Int = MAX_DOWNLOAD_BYTES): ByteArray {
    if (declaredLength > limit) throw java.io.IOException("Too big to download")
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > limit) throw java.io.IOException("Too big to download")
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** One place box art can come from. Returns image bytes, or null when it has nothing for this game. */
interface ArtProvider {
    val id: String
    val label: String
    suspend fun find(game: Game, system: SystemDef?): ByteArray?
}

@Serializable
data class ArtIndex(
    /** game uri -> provider id that supplied the cached image. */
    val found: Map<String, String> = emptyMap(),
    /** game uri -> epoch millis of the last miss (retried after [ArtRepository.RETRY_MISS_MS]). */
    val missed: Map<String, Long> = emptyMap(),
)

data class ArtStatus(
    val running: Boolean = false,
    val checked: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val byProvider: Map<String, Int> = emptyMap(),
    val missingBySystem: Map<String, Int> = emptyMap(),
    val lastError: String? = null,
)

/**
 * Box art: providers are tried in order, the first hit is cached on disk, and decoded bitmaps are
 * kept in a small memory cache at tile size. Misses are remembered so the network isn't asked
 * again for a week.
 */
class ArtRepository(
    context: Context,
    private val registry: EmulatorRegistry,
    private val scope: CoroutineScope,
) {
    private val dir = File(context.filesDir, "art").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val memory = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    @Volatile private var index: ArtIndex = loadIndex()
    @Volatile var providers: List<ArtProvider> = emptyList()

    private val _status = MutableStateFlow(ArtStatus())
    val status: StateFlow<ArtStatus> = _status.asStateFlow()

    /** Emits a game uri whenever new art lands, so visible tiles can reload. */
    private val _updates = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val updates: SharedFlow<String> = _updates.asSharedFlow()

    private var prefetchJob: Job? = null

    // Guarded by this: who is running a prefetch, the newest list asked for meanwhile, and which
    // clearAll the running pass belongs to.
    private var runToken: Any? = null
    private var pending: List<Game>? = null
    @Volatile private var generation = 0

    fun hasArt(game: Game): Boolean = index.found.containsKey(game.uri)

    /** Decoded art at roughly [targetPx] on its longest side, or null if none is cached. */
    suspend fun load(game: Game, targetPx: Int): Bitmap? {
        val key = "${game.uri}@$targetPx"
        memory.get(key)?.let { return it }
        val file = fileFor(game)
        if (!file.exists()) return null
        return withContext(Dispatchers.IO) {
            decodeSampled(file, targetPx)?.also { memory.put(key, it) }
        }
    }

    /**
     * Fetches art for every game that has none yet. Safe to call repeatedly: while a run is going, a
     * call only leaves its game list behind, and when the run ends it goes again if that list differs.
     */
    fun prefetch(games: List<Game>, force: Boolean = false) {
        if (providers.isEmpty()) return
        val token = Any()
        synchronized(this) {
            if (runToken != null) { pending = games; return }
            runToken = token
        }
        prefetchJob = scope.launch(Dispatchers.IO) {
            try {
                var current = games
                var forced = force
                while (true) {
                    val active = providers
                    if (active.isEmpty()) break
                    prefetchPass(active, current, forced)
                    val next = synchronized(this@ArtRepository) {
                        val n = pending
                        pending = null
                        if (n == null || n.map { it.uri }.toSet() == current.map { it.uri }.toSet() || runToken !== token) {
                            if (runToken === token) runToken = null
                            null
                        } else n
                    }
                    current = next ?: break
                    forced = false
                }
            } finally {
                synchronized(this@ArtRepository) { if (runToken === token) runToken = null }
            }
        }
    }

    private suspend fun prefetchPass(active: List<ArtProvider>, games: List<Game>, force: Boolean) = coroutineScope {
        val gen = generation
        val now = System.currentTimeMillis()
        val todo = games.filter { g ->
            !fileFor(g).exists() && (force || (index.missed[g.uri]?.let { now - it > RETRY_MISS_MS } ?: true))
        }
        _status.value = _status.value.copy(running = true, checked = 0, total = todo.size, lastError = null)
        val gate = Semaphore(PARALLEL)
        val jobs = todo.map { game ->
            launch {
                gate.withPermit {
                    val system = registry.system(game.systemId)
                    val outcome = lookupArt(active, game, system) { provider, e ->
                        _status.value = _status.value.copy(lastError = "${provider.label}: ${e.message}")
                    }
                    val hit = (outcome as? ArtLookup.Hit)?.let { it.providerId to it.bytes }
                    var landed = false
                    synchronized(this@ArtRepository) {
                        // clearAll ran meanwhile: this answer belongs to a library that was just wiped.
                        if (gen != generation) return@synchronized
                        index = when {
                            hit != null -> {
                                writeAtomically(fileFor(game), hit.second)
                                landed = true
                                index.copy(found = index.found + (game.uri to hit.first), missed = index.missed - game.uri)
                            }
                            // A provider that failed (offline, 429, 5xx, too big) didn't say "none": try again next time.
                            outcome is ArtLookup.Failed -> index
                            else -> index.copy(missed = index.missed + (game.uri to System.currentTimeMillis()))
                        }
                        val checked = _status.value.checked + 1
                        _status.value = _status.value.copy(checked = checked)
                        // Often enough that being killed mid-run loses little: the files are on disk, the index says so.
                        if (checked % SAVE_EVERY == 0) saveIndex()
                    }
                    if (landed) _updates.tryEmit(game.uri)
                }
            }
        }
        jobs.forEach { it.join() }
        saveIndex()
        _status.value = summarize(games).copy(running = false, lastError = _status.value.lastError)
    }

    fun refreshSummary(games: List<Game>) {
        if (prefetchJob?.isActive != true) _status.value = summarize(games).copy(lastError = _status.value.lastError)
    }

    /** Forget every miss so the next prefetch asks all providers again (e.g. after adding an art folder). */
    fun clearMisses() {
        synchronized(this) { index = index.copy(missed = emptyMap()) }
        saveIndex()
    }

    fun clearAll() {
        prefetchJob?.cancel()
        synchronized(this) {
            generation++
            runToken = null
            pending = null
            dir.listFiles()?.forEach { it.deleteRecursively() }
            dir.mkdirs()
            index = ArtIndex()
            saveIndex()
        }
        memory.evictAll()
    }

    private fun summarize(games: List<Game>): ArtStatus {
        val found = games.filter { index.found.containsKey(it.uri) && fileFor(it).exists() }
        return ArtStatus(
            running = false,
            checked = games.size,
            total = games.size,
            found = found.size,
            byProvider = found.groupingBy { index.found.getValue(it.uri) }.eachCount(),
            missingBySystem = games.filterNot { it in found }.groupingBy { it.systemId }.eachCount(),
        )
    }

    private fun fileFor(game: Game) = File(dir, "${game.systemId}/${sha1(game.uri)}.img")

    private fun loadIndex(): ArtIndex = runCatching {
        if (indexFile.exists()) json.decodeFromString(ArtIndex.serializer(), indexFile.readText()) else ArtIndex()
    }.getOrDefault(ArtIndex())

    private fun saveIndex() {
        synchronized(this) { writeAtomically(indexFile, json.encodeToString(ArtIndex.serializer(), index).toByteArray()) }
    }

    companion object {
        const val RETRY_MISS_MS = 7L * 24 * 60 * 60 * 1000
        private const val PARALLEL = 3
        private const val SAVE_EVERY = 25

        fun sha1(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        fun decodeSampled(file: File, targetPx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) sample *= 2
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}

/**
 * libretro's thumbnail server: free, no account. Matches on the exact No-Intro / Redump name,
 * which is how most ROM sets (including yours) are named.
 * https://thumbnails.libretro.com/<collection>/Named_Boxarts/<name>.png
 */
class LibretroThumbnails(private val kind: String = "Named_Boxarts") : ArtProvider {
    override val id = "libretro"
    override val label = "libretro thumbnails"

    override suspend fun find(game: Game, system: SystemDef?): ByteArray? {
        val playlist = system?.libretroPlaylist ?: return null
        for (name in candidateNames(game.fileName)) {
            val url = "$BASE/${encode(playlist)}/$kind/${encode(name)}.png"
            httpGet(url)?.let { return it }
        }
        return null
    }

    companion object {
        const val BASE = "https://thumbnails.libretro.com"

        /** libretro replaces these characters with "_" in thumbnail file names. */
        private val RESERVED = Regex("""[&*/:`<>?\\|"]""")

        fun thumbnailName(raw: String): String = RESERVED.replace(raw, "_")

        /** Exact name first, then without [tags], (Rev x), (vX.Y) and (Disc n). */
        fun candidateNames(fileName: String): List<String> {
            val base = fileName.substringBeforeLast('.')
            val cleaned = base
                .replace(Regex("""\s*\[[^\]]*]"""), "")
                .replace(Regex("""\s*\((Rev|v)\s?[\w.]+\)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\(Disc \d+\)""", RegexOption.IGNORE_CASE), "")
                .trim()
            return listOf(base, cleaned).map(::thumbnailName).distinct()
        }

        fun encode(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}

/**
 * Your own images: any folder you pick (for example ES-DE's downloaded_media). An image whose
 * file name matches a ROM's name (without extension) is used for that ROM. If several systems use
 * the same name, an image inside a folder named after the system wins.
 */
class LocalArtFolder(private val resolver: ContentResolver, private val treeUri: Uri) : ArtProvider {
    override val id = "folder"
    override val label = "your art folder"

    private data class Entry(val uri: Uri, val folders: List<String>)

    @Volatile private var index: Map<String, List<Entry>>? = null

    override suspend fun find(game: Game, system: SystemDef?): ByteArray? {
        val entries = (index ?: buildIndex().also { index = it })[key(game.fileName.substringBeforeLast('.'))] ?: return null
        val preferred = entries.firstOrNull { e ->
            system != null && e.folders.any { f ->
                val n = SystemDetector.normalize(f)
                n == SystemDetector.normalize(system.id) || system.folders.any { SystemDetector.normalize(it) == n }
            }
        } ?: entries.first()
        return resolver.openInputStream(preferred.uri)?.use { it.readCapped() }
    }

    private fun buildIndex(): Map<String, List<Entry>> {
        val out = HashMap<String, MutableList<Entry>>()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        fun walk(docId: String, folders: List<String>, depth: Int) {
            if (depth > 6) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            resolver.query(children, PROJECTION, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(id, folders + name, depth + 1)
                    } else if (name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS) {
                        out.getOrPut(key(name.substringBeforeLast('.'))) { mutableListOf() } +=
                            Entry(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), folders)
                    }
                }
            }
        }
        walk(rootId, emptyList(), 0)
        return out
    }

    private fun key(name: String) = name.lowercase()

    companion object {
        private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
    }
}

/** GET returning the body for 200, null for 404/410; throws on other failures so they're reported. */
internal fun httpGet(url: String, userAgent: String = "Wii-S launcher"): ByteArray? {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", userAgent)
    }
    try {
        return when (conn.responseCode) {
            200 -> conn.inputStream.use { it.readCapped(conn.contentLengthLong) }
            404, 410 -> null
            else -> throw java.io.IOException("HTTP ${conn.responseCode}")
        }
    } finally {
        conn.disconnect()
    }
}
