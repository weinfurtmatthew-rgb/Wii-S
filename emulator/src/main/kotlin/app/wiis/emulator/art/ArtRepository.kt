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
import app.wiis.emulator.GameKey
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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
import java.util.concurrent.atomic.AtomicInteger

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
    accept: (ByteArray) -> Boolean = { true },
    /** A provider that was asked and answered without error (a picture, or "none"). Providers after a hit are never asked, so never reported. */
    onAnswered: (ArtProvider) -> Unit = {},
    onError: (ArtProvider, Exception) -> Unit = { _, _ -> },
): ArtLookup {
    var failed = false
    for (provider in providers) {
        try {
            val bytes = provider.find(game, system)
            if (bytes != null && bytes.isNotEmpty()) {
                if (accept(bytes)) { onAnswered(provider); return ArtLookup.Hit(provider.id, bytes) }
                // A Wi-Fi sign-in page or a cut-off download: a failure of this source, so the next one is still asked.
                failed = true
                onError(provider, java.io.IOException(NOT_A_PICTURE))
            } else onAnswered(provider)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            onError(provider, e)
        }
    }
    return if (failed) ArtLookup.Failed else ArtLookup.None
}

internal const val NOT_A_PICTURE = "didn't send a picture (a Wi-Fi sign-in page?)"
internal const val ART_SAVE_FAILED = "Couldn't save art. The storage may be full."

/** Temp files a write in this process is using right now: [sweepTempFiles] leaves them alone. */
private val liveTemps: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/**
 * Writes [bytes] to a uniquely named .tmp file, then renames it over [target], so a crash never leaves half a file. The temp file sits
 * beside [target], or in [tmpDir] (on the same file system) when given. Its folder is made first unless [makeDirs] is false.
 * A write that is killed part way leaves its temp file behind. The next write of the same [target] removes such leftovers first (not those
 * of a write running now), so a file that is saved again and again never piles them up; [cleanStale] false skips that look into the folder
 * (art folders hold thousands of files), and [sweepTempFiles] removes the rest at start.
 */
fun writeAtomically(target: File, bytes: ByteArray, makeDirs: Boolean = true, tmpDir: File? = null, cleanStale: Boolean = true) {
    if (makeDirs) target.parentFile?.mkdirs()
    val dir = tmpDir ?: target.parentFile
    if (makeDirs && tmpDir != null) tmpDir.mkdirs()
    val tmp = File(dir, target.name + "." + java.util.UUID.randomUUID().toString().take(8) + ".tmp")
    if (cleanStale) {
        val own = Regex(Regex.escape(target.name) + "(\\.[0-9a-f]{8})?\\.tmp")
        dir?.listFiles { f -> own.matches(f.name) && f.path !in liveTemps }?.forEach { it.delete() }
    }
    liveTemps += tmp.path
    try {
        tmp.writeBytes(bytes)
        // A rename over an existing file replaces it. If it fails the old file stays; it is never deleted first.
        if (!tmp.renameTo(target)) throw java.io.IOException("Couldn't save ${target.name}")
    } catch (e: Throwable) {
        tmp.delete()
        throw e
    } finally {
        liveTemps -= tmp.path
    }
}

/**
 * Deletes the .tmp files that killed writes left in [root] and, when [recursive], below it: both the unique names (`<file>.<8 hex>.tmp`)
 * and the older fixed `<file>.tmp`. A temp file a write of this process is using is never touched. Meant for app start, off the main thread.
 */
fun sweepTempFiles(root: File, recursive: Boolean = false) {
    val stack = ArrayDeque<File>().apply { add(root) }
    while (stack.isNotEmpty()) {
        val dir = stack.removeLast()
        for (f in dir.listFiles().orEmpty()) {
            if (f.isDirectory) { if (recursive) stack.add(f); continue }
            if (f.name.endsWith(".tmp") && f.path !in liveTemps) f.delete()
        }
    }
}

/** Largest download any provider or font fetch will accept. */
const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024

/** Reads a response body, refusing anything over [limit] (by Content-Length first, then while reading). */
fun java.io.InputStream.readCapped(declaredLength: Long = -1, limit: Int = MAX_DOWNLOAD_BYTES): ByteArray {
    if (declaredLength > limit) throw TooBigException()
    val out = ByteArrayOutputStream()
    copyCapped(this, out, limit.toLong())
    return out.toByteArray()
}

/** More bytes than allowed came in. */
class TooBigException(message: String = "Too big to download") : java.io.IOException(message)

/** Wraps [out] so a failed write throws what [make] builds (a full disk, told apart from a read that failed). */
class SaveGuard(private val out: java.io.OutputStream, private val make: () -> java.io.IOException) : java.io.OutputStream() {
    override fun write(b: Int) = try { out.write(b) } catch (e: java.io.IOException) { throw make() }
    override fun write(b: ByteArray, off: Int, len: Int) = try { out.write(b, off, len) } catch (e: java.io.IOException) { throw make() }
    override fun flush() = try { out.flush() } catch (e: java.io.IOException) { throw make() }
}

/** Copies [input] to [out], reading at most [limit] + 1 bytes: more than [limit] throws [TooBigException]. Returns the bytes copied. */
fun copyCapped(input: java.io.InputStream, out: java.io.OutputStream, limit: Long): Long {
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), limit + 1 - total).toInt().coerceAtLeast(1))
        if (n < 0) break
        total += n
        if (total > limit) throw TooBigException()
        out.write(buf, 0, n)
    }
    return total
}

/** One place box art can come from. Returns image bytes, or null when it has nothing for this game. */
interface ArtProvider {
    val id: String
    val label: String
    suspend fun find(game: Game, system: SystemDef?): ByteArray?
}

@Serializable
data class ArtIndex(
    /** game stable key -> provider id that supplied the cached image. */
    val found: Map<String, String> = emptyMap(),
    /** game stable key -> epoch millis of the last miss (retried after [ArtRepository.RETRY_MISS_MS]). */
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

    /** What an index saved under old document URIs needs: the art files to rename, and the index itself to be saved re-keyed. */
    private class Migration(val renames: Map<String, String>)

    @Volatile private var migration: Migration? = null
    private val migrationLock = Mutex()

    @Volatile private var index: ArtIndex = loadIndex().let { loaded ->
        val (rekeyed, renames, changed) = rekey(loaded)
        if (changed) migration = Migration(renames)
        rekeyed
    }
    @Volatile var providers: List<ArtProvider> = emptyList()

    private val _status = MutableStateFlow(ArtStatus())
    val status: StateFlow<ArtStatus> = _status.asStateFlow()

    /** Emits a game's stable key whenever new art lands, so visible tiles can reload. */
    private val _updates = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val updates: SharedFlow<String> = _updates.asSharedFlow()

    private var prefetchJob: Job? = null

    // Guarded by this: who is running a prefetch, the newest list asked for meanwhile, and which
    // clearAll the running pass belongs to.
    private var runToken: Any? = null
    private var pending: Pending? = null
    @Volatile private var generation = 0

    /** What was asked for while a run was going: the games, and whether to ignore remembered misses. (A source added meanwhile is noticed by comparing `providers` when the pass ends.) */
    private class Pending(val games: List<Game>, val force: Boolean)

    fun hasArt(game: Game): Boolean = index.found.containsKey(game.stableKey)

    /** Decoded art at roughly [targetPx] on its longest side, or null if none is cached. */
    suspend fun load(game: Game, targetPx: Int): Bitmap? {
        val key = "${game.stableKey}@$targetPx"
        memory.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            migrateArtFiles()
            val file = fileFor(game)
            if (!file.exists()) return@withContext null
            val bitmap = decodeSampled(file, targetPx)
            if (bitmap == null) forget(game) else memory.put(key, bitmap)
            bitmap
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
            if (runToken != null) { pending = Pending(games, force || pending?.force == true); return }
            runToken = token
        }
        prefetchJob = scope.launch(Dispatchers.IO) {
            try {
                migrateArtFiles()
                var current = games
                var forced = force
                while (true) {
                    val active = providers
                    if (active.isEmpty()) break
                    prefetchPass(active, current, forced)
                    val next = synchronized(this@ArtRepository) {
                        val n = pending
                        pending = null
                        // Go again for a different list, a forced ask, or a source added while this pass ran.
                        val worthIt = n != null && (n.force || n.games.map { it.stableKey }.toSet() != current.map { it.stableKey }.toSet() || providers !== active)
                        if (!worthIt || runToken !== token) {
                            if (runToken === token) { runToken = null; _status.value = _status.value.copy(running = false) }
                            null
                        } else n
                    }
                    if (next == null) break
                    current = next.games
                    forced = next.force
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                // Only a failure to write or read a file says the storage may be full; anything else is a bug and goes on to the scope's handler.
                _status.value = _status.value.copy(lastError = ART_SAVE_FAILED)
            } finally {
                synchronized(this@ArtRepository) {
                    if (runToken === token) { runToken = null; _status.value = _status.value.copy(running = false) }
                }
            }
        }
    }

    private suspend fun prefetchPass(active: List<ArtProvider>, games: List<Game>, force: Boolean) = coroutineScope {
        val gen = generation
        val now = System.currentTimeMillis()
        val todo = games.filter { g ->
            !fileFor(g).exists() && (force || (index.missed[g.stableKey]?.let { now - it > RETRY_MISS_MS } ?: true))
        }
        _status.value = _status.value.copy(running = true, checked = 0, total = todo.size, lastError = null)
        val gate = Semaphore(PARALLEL)
        // Lookups that failed one after another; a dead network or a rate limit stops the pass (L2).
        val failedInARow = AtomicInteger()
        // Each source's own failures one after another: a source that keeps erroring is given up on even while another answers "none".
        // Changed and read under [counts], so parallel lookups cannot slip past the limit between a read and an update.
        val counts = Any()
        val sourceFailed = active.associate { it.id to 0 }.toMutableMap()
        val jobs = todo.map { game ->
            launch {
                gate.withPermit {
                    if (failedInARow.get() >= GIVE_UP_AFTER) return@withPermit
                    // Sources that failed this many lookups running are not asked again in this pass; the others carry on.
                    val asking = synchronized(counts) { active.filter { sourceFailed.getValue(it.id) < GIVE_UP_AFTER } }
                    if (asking.isEmpty()) return@withPermit
                    val skipped = asking.size < active.size
                    val system = registry.system(game.systemId)
                    val errors = AtomicInteger()
                    val erroredHere = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
                    val rawOutcome = lookupArt(asking, game, system, ::looksLikeImage, onError = { provider, e ->
                        errors.incrementAndGet()
                        erroredHere += provider.id
                        synchronized(counts) { sourceFailed[provider.id] = sourceFailed.getValue(provider.id) + 1 }
                        _status.value = _status.value.copy(lastError = "${provider.label}: ${e.message}")
                    }, onAnswered = { provider ->
                        // Only a source that was asked and answered cleanly starts its count again.
                        synchronized(counts) { sourceFailed[provider.id] = 0 }
                    })
                    // "None" from only some of the sources, because a failing one was left out, is not a miss.
                    val outcome = if (skipped && rawOutcome is ArtLookup.None) ArtLookup.Failed else rawOutcome
                    val hit = (outcome as? ArtLookup.Hit)?.let { it.providerId to it.bytes }
                    var landed = false
                    var saveFailed = false
                    synchronized(this@ArtRepository) {
                        // clearAll ran meanwhile: this answer belongs to a library that was just wiped.
                        if (gen != generation) return@synchronized
                        index = when {
                            hit != null -> try {
                                writeAtomically(fileFor(game), hit.second, cleanStale = false)
                                landed = true
                                index.copy(found = index.found + (game.stableKey to hit.first), missed = index.missed - game.stableKey)
                            } catch (e: java.io.IOException) {
                                saveFailed = true
                                _status.value = _status.value.copy(lastError = ART_SAVE_FAILED)
                                index
                            }
                            // A provider that failed (offline, 429, 5xx, too big) didn't say "none": try again next time.
                            outcome is ArtLookup.Failed -> index
                            else -> index.copy(missed = index.missed + (game.stableKey to System.currentTimeMillis()))
                        }
                        val checked = _status.value.checked + 1
                        _status.value = _status.value.copy(checked = checked)
                        // Often enough that being killed mid-run loses little: the files are on disk, the index says so.
                        if (checked % SAVE_EVERY == 0) saveIndex()
                    }
                    // Only a lookup in which every source failed counts: a working source answering "no art" keeps the pass going.
                    if ((outcome is ArtLookup.Failed && errors.get() >= asking.size && erroredHere.size >= asking.size) || saveFailed) failedInARow.incrementAndGet() else failedInARow.set(0)
                    if (landed) _updates.tryEmit(game.stableKey)
                }
            }
        }
        jobs.forEach { it.join() }
        saveIndex()
        _status.value = summarize(games).copy(running = false, lastError = _status.value.lastError)
    }

    /** Drops art that can't be decoded (an old sign-in page, a cut-off file) so the next fetch replaces it. */
    private fun forget(game: Game) {
        synchronized(this) {
            fileFor(game).delete()
            index = index.copy(found = index.found - game.stableKey)
            saveIndex()
        }
        memory.snapshot().keys.filter { it.startsWith("${game.stableKey}@") }.forEach { memory.remove(it) }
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
            migration = null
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
        // One look at the index: it is replaced while art is found, and two looks could disagree (a key there, then gone).
        val seen = index.found
        val found = games.filter { seen.containsKey(it.stableKey) && fileFor(it).exists() }
        return ArtStatus(
            running = false,
            checked = games.size,
            total = games.size,
            found = found.size,
            byProvider = found.groupingBy { seen[it.stableKey] ?: "" }.eachCount(),
            missingBySystem = games.filterNot { it in found }.groupingBy { it.systemId }.eachCount(),
        )
    }

    private fun fileFor(game: Game) = File(dir, "${game.systemId}/${sha1(game.stableKey)}.img")

    /**
     * [loaded] with its keys made stable: found and missed entries saved under a game's document URI
     * move to its stable key (when two meet, one found is kept and the later miss wins). Also returns
     * the art files to rename (old key to new key) and whether anything changed.
     */
    private fun rekey(loaded: ArtIndex): Triple<ArtIndex, Map<String, String>, Boolean> {
        val renames = LinkedHashMap<String, String>()
        val found = LinkedHashMap<String, String>()
        for ((k, v) in loaded.found) {
            val n = GameKey.migrate(k)
            if (n != k) renames[k] = n
            if (n == k || n !in found) found[n] = v
        }
        val missed = LinkedHashMap<String, Long>()
        var changed = renames.isNotEmpty()
        for ((k, v) in loaded.missed) {
            val n = GameKey.migrate(k)
            if (n != k) changed = true
            missed[n] = maxOf(missed[n] ?: 0L, v)
        }
        return Triple(ArtIndex(found, missed), renames, changed)
    }

    /**
     * Art saved under a game's old document URI is renamed to its stable key's file, once, and the
     * re-keyed index is saved afterwards. Safe to be killed part-way: a file is only renamed when
     * the new name is free, and an entry whose file is under neither name is dropped. Called from IO.
     */
    private suspend fun migrateArtFiles() {
        if (migration == null) return
        migrationLock.withLock {
            val m = migration ?: return@withLock
            val files = HashMap<String, File>()
            dir.listFiles { f -> f.isDirectory }?.forEach { sys -> sys.listFiles()?.forEach { files[sys.name + "/" + it.name] = it } }
            val systems = files.keys.map { it.substringBefore('/') }.toSet()
            val present = HashSet<String>()
            for ((old, new) in m.renames) {
                val oldName = "${sha1(old)}.img"
                val newName = "${sha1(new)}.img"
                for (sys in systems) {
                    val from = files["$sys/$oldName"]
                    val to = files["$sys/$newName"]
                    if (to != null) present += new
                    if (from == null) continue
                    if (to == null) {
                        if (from.renameTo(File(from.parentFile, newName))) present += new
                    } else {
                        from.delete()
                    }
                }
            }
            // Decided after every rename: two old keys can lead to one new key, and either one's file keeps the entry.
            val dropped = m.renames.values.filter { it !in present }.toSet()
            synchronized(this) {
                index = index.copy(found = index.found - dropped)
                GameKey.backupOriginal(indexFile)
                saveIndex()
            }
            migration = null
        }
    }

    private fun loadIndex(): ArtIndex = runCatching {
        if (indexFile.exists()) json.decodeFromString(ArtIndex.serializer(), indexFile.readText()) else ArtIndex()
    }.getOrDefault(ArtIndex())

    /** A failed save keeps the index in memory; the next save tries again. */
    private fun saveIndex() {
        synchronized(this) {
            try {
                writeAtomically(indexFile, json.encodeToString(ArtIndex.serializer(), index).toByteArray())
            } catch (e: java.io.IOException) {
                _status.value = _status.value.copy(lastError = ART_SAVE_FAILED)
            }
        }
    }

    companion object {
        const val RETRY_MISS_MS = 7L * 24 * 60 * 60 * 1000
        private const val PARALLEL = 3
        private const val SAVE_EVERY = 25
        private const val GIVE_UP_AFTER = 8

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
    private val building = kotlinx.coroutines.sync.Mutex()

    /** The folder is walked once, however many lookups ask at the same time. */
    private suspend fun folderIndex(): Map<String, List<Entry>> =
        index ?: building.withLock { index ?: buildIndex().also { index = it } }

    override suspend fun find(game: Game, system: SystemDef?): ByteArray? {
        val entries = folderIndex()[key(game.fileName.substringBeforeLast('.'))] ?: return null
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
