package app.wiis.emulator

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Game(
    /** The document URI: what launches the game and keys the screen's own focus. It changes when you pick the ROM folder again; see [stableKey]. */
    val uri: String,
    val authority: String,
    val documentId: String,
    val title: String,
    val fileName: String,
    val systemId: String,
    val sizeBytes: Long,
) {
    /**
     * What everything saved about a game (pins, collections, play time, art, RetroAchievements) is
     * keyed by: the provider and the document id, which stay the same when the ROM folder is picked
     * again under a new tree. Not saved with the game and not part of equality.
     */
    @Transient val stableKey: String = GameKey.of(authority, documentId)
}

/** Keys for saved game data (see [Game.stableKey]). A key never starts with "content://"; one that does is from before keys existed. */
object GameKey {
    fun of(authority: String, documentId: String): String = "$authority|$documentId"

    /** True for a key saved before stable keys: a document URI. */
    fun isLegacy(key: String): Boolean = key.startsWith("content://")

    /**
     * The key for a document URI (`content://authority/tree/<tree>/document/<id>` or
     * `content://authority/document/<id>`), or null for anything else. Only `%XX` is decoded; a
     * literal `+` stays a plus.
     */
    fun ofUri(uri: String): String? {
        if (!isLegacy(uri)) return null
        val rest = uri.removePrefix("content://").substringBefore('#').substringBefore('?')
        val authority = rest.substringBefore('/', "").ifEmpty { return null }
        val segments = rest.substringAfter('/', "").split('/')
        val at = when {
            segments.size == 4 && segments[0] == "tree" && segments[2] == "document" -> 3
            segments.size == 2 && segments[0] == "document" -> 1
            else -> return null
        }
        val id = percentDecode(segments[at]) ?: return null
        return of(authority.substringAfterLast('@'), id)
    }

    /** [key] as it is saved now: a legacy URI key becomes its stable key, anything else is left alone. */
    fun migrate(key: String): String = ofUri(key) ?: key

    /**
     * [key] as it is written in a line or tab separated file: `%`, tab, CR and LF become `%25`, `%09`,
     * `%0D`, `%0A`, so a game id holding one can't split a line. A legacy URI key is left as it is
     * (it is already percent-encoded and is re-keyed when read).
     */
    fun escape(key: String): String =
        if (isLegacy(key) || key.none { it == '%' || it == '\t' || it == '\r' || it == '\n' }) key
        else buildString { for (c in key) when (c) { '%' -> append("%25"); '\t' -> append("%09"); '\r' -> append("%0D"); '\n' -> append("%0A"); else -> append(c) } }

    /** The key [escape] made [text] from. Only those four sequences are decoded, and a legacy URI key is left alone; saved keys without them are unchanged. */
    fun unescape(text: String): String {
        if (isLegacy(text) || '%' !in text) return text
        return text.replace(ESCAPED) { when (it.value.uppercase()) { "%25" -> "%"; "%09" -> "\t"; "%0D" -> "\r"; else -> "\n" } }
    }

    private val ESCAPED = Regex("%(25|09|0[dD]|0[aA])")

    /** Copies [file] to `<name>.pre-keys` unless that copy exists already: the original, before a re-keyed file replaces it. */
    fun backupOriginal(file: File) {
        val copy = File(file.parentFile, file.name + ".pre-keys")
        if (file.exists() && !copy.exists()) runCatching { file.copyTo(copy) }
    }

    private fun percentDecode(text: String): String? {
        if ('%' !in text) return text
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%') {
                if (i + 2 >= text.length) return null
                val hi = Character.digit(text[i + 1], 16)
                val lo = Character.digit(text[i + 2], 16)
                if (hi < 0 || lo < 0) return null
                out.write(hi * 16 + lo)
                i += 3
            } else {
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}

@Serializable
data class LibrarySnapshot(
    val rootUri: String,
    val scannedAtMillis: Long,
    val games: List<Game>,
    /** Files the scanner saw but could not place, by extension. Shown in the spike report. */
    val unrecognized: Map<String, Int> = emptyMap(),
    /** A few example paths of unrecognised files, to diagnose folder naming. */
    val unrecognizedExamples: List<String> = emptyList(),
    /** The last scan hit the file or depth limit, so some games may be missing. */
    val truncated: Boolean = false,
    /** Folders the last scan couldn't read (paths, at most [RomScanner.MAX_UNREADABLE]). Old files without this load as empty. */
    val unreadable: List<String> = emptyList(),
    /** Document ids of games kept from folders the last scans couldn't read in full (not seen by the latest scan). Old files load as empty. */
    val keptIds: List<String> = emptyList(),
)

data class ScanResult(
    val games: List<Game>,
    val unrecognized: Map<String, Int>,
    val unrecognizedExamples: List<String>,
    /** True when the walk stopped at the file or folder-depth limit, so some games may be missing. */
    val truncated: Boolean = false,
    /** Folders below the root that couldn't be read (paths, at most [RomScanner.MAX_UNREADABLE]); the scan may have missed games in them. */
    val unreadable: List<String> = emptyList(),
    /** Document ids of folders that were not read in full (unreadable, cut off by an error or the file limit). */
    val incompleteFolderIds: List<String> = emptyList(),
    /** Document ids of folders read in full that sit inside an incomplete one: what the scan saw there is the whole truth. */
    val completeInsideIncomplete: List<String> = emptyList(),
)

/** Persists the last scan as JSON so the library is instant on cold start. Room comes later if queries need it. */
class LibraryStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): LibrarySnapshot? = runCatching {
        if (file.exists()) json.decodeFromString(LibrarySnapshot.serializer(), file.readText()) else null
    }.getOrNull()

    /**
     * Whether [next] should replace [old]: an empty scan never wipes a library that had games, unless
     * [asked] and the folder was readable; a quiet scan that couldn't read some folder keeps the old library.
     */
    fun shouldReplace(old: LibrarySnapshot?, next: ScanResult, asked: Boolean): Boolean {
        if (!asked && next.unreadable.isNotEmpty() && old != null && old.games.isNotEmpty()) return false
        return next.games.isNotEmpty() || old == null || old.games.isEmpty() || asked
    }

    /** What [keepFromIncomplete] decided: the library to save, and which of its games are only kept (not seen by this scan). */
    class Kept(val games: List<Game>, val keptIds: List<String>)

    /** [keepFromIncompleteResult]'s games only. */
    fun keepFromIncomplete(old: LibrarySnapshot?, next: ScanResult): List<Game> = keepFromIncompleteResult(old, next).games

    /**
     * [next]'s games plus the saved games under a folder the scan could not finish reading (unreadable, or cut off by an error or
     * the file limit) that this scan did not see: they stay in the library, so a hiccup never removes them, and they are listed in
     * [Kept.keptIds] so Settings can say so. Each saved game is decided by the nearest folder around it that the scan visited: kept when
     * that folder is incomplete, replaced when it was read in full (and so is everything by a later clean scan). The folder around a game is
     * found from its document id: the part before the last "/", or for a root such as "primary:" the id up to its colon. A provider whose
     * ids don't name their folders keeps nothing, as before. Kept games are merged into the scan's order (system, then title).
     * Cheap: one set lookup per ancestor of a game, so a big library and many incomplete folders stay fast.
     */
    fun keepFromIncompleteResult(old: LibrarySnapshot?, next: ScanResult): Kept {
        if (old == null || next.incompleteFolderIds.isEmpty() || old.games.isEmpty()) return Kept(next.games, emptyList())
        val incomplete = next.incompleteFolderIds.toHashSet()
        val complete = next.completeInsideIncomplete.toHashSet()
        val seen = next.games.mapTo(HashSet()) { it.documentId }
        val kept = old.games.filter { g ->
            if (g.documentId in seen) return@filter false
            var folder = parentOf(g.documentId)
            while (folder != null) {
                if (folder in incomplete) return@filter true
                if (folder in complete) return@filter false
                folder = parentOf(folder)
            }
            false
        }
        if (kept.isEmpty()) return Kept(next.games, emptyList())
        val order = compareBy<Game>({ it.systemId }, { it.title.lowercase() })
        return Kept((next.games + kept).sortedWith(order), kept.map { it.documentId })
    }

    /** Writes the library; one save at a time, each through its own temp file, so the saved file is always whole. */
    fun save(snapshot: LibrarySnapshot) {
        synchronized(saveLock) {
            app.wiis.emulator.art.writeAtomically(file, json.encodeToString(LibrarySnapshot.serializer(), snapshot).toByteArray(), tmpDir = File(file.parentFile, TEMP_DIR))
        }
        _saves.update { it + 1 }
    }

    private val _saves = MutableStateFlow(0)

    /** Counts the saves this store has made, so a page showing the library can reload when it changes. */
    val saves: StateFlow<Int> = _saves

    companion object {
        /** The folder (beside the library file) its temp files go in; the backup rules leave it out, so a save under way is never backed up. */
        const val TEMP_DIR = "tmp"

        /** One lock for every store: two stores on the same file (a restart in a test) must not interleave either. */
        private val saveLock = Any()
    }
}

/** The folder around a document id: the part before the last "/", or for a root such as "primary:" the id up to its colon; null when unknown. */
internal fun parentOf(id: String): String? = when {
    '/' in id -> id.substringBeforeLast('/')
    ':' in id && !id.endsWith(':') -> id.substringBefore(':') + ":"
    else -> null
}

/**
 * Walks a SAF tree with raw DocumentsContract queries (one query per directory; much faster
 * than DocumentFile, which issues a query per property).
 */
class RomScanner(
    private val resolver: ContentResolver,
    private val detector: SystemDetector,
    private val maxDepth: Int = 5,
    private val maxFiles: Int = 50_000,
) {
    fun scan(treeUri: Uri, onProgress: (Int) -> Unit = {}): ScanResult {
        val authority = treeUri.authority ?: throw java.io.IOException("The games folder can't be read")
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val games = ArrayList<Game>()
        val unrecognized = HashMap<String, Int>()
        val examples = ArrayList<String>()
        val exampleExts = HashSet<String>()
        var visited = 0
        var truncated = false
        val unreadable = ArrayList<String>()
        val incomplete = ArrayList<String>()
        val complete = ArrayList<String>()

        fun walk(docId: String, folders: List<String>, depth: Int) {
            if (visited >= maxFiles) { truncated = true; incomplete += docId; return }
            if (depth > maxDepth) { truncated = true; incomplete += docId; return }
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val here = ArrayList<Game>()
            val cursor = try {
                resolver.query(children, PROJECTION, null, null, null)
            } catch (e: RuntimeException) {
                // The root failing fails the scan; a folder below it is noted, so the scan doesn't look complete.
                if (depth == 0) throw e
                null
            }
            if (cursor == null) {
                if (depth == 0) throw java.io.IOException("The games folder can't be read")
                if (unreadable.size < MAX_UNREADABLE) unreadable += folders.joinToString("/")
                incomplete += docId
                return
            }
            var partial = false
            try {
                cursor.use { c ->
                    while (c.moveToNext()) {
                        if (visited >= maxFiles) { truncated = true; partial = true; break }
                        visited++
                        val id = c.getString(0)
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2)
                        if (name.startsWith('.')) continue
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (!isSupportFolder(name)) walk(id, folders + name, depth + 1)
                            continue
                        }
                        val system = detector.detect(folders, name)
                        if (system == null) {
                            val ext = SystemDetector.extensionOf(name).ifEmpty { "(none)" }
                            if (ext in IGNORED_EXTENSIONS) continue
                            unrecognized[ext] = (unrecognized[ext] ?: 0) + 1
                            if (ext !in exampleExts && examples.size < MAX_EXAMPLES) {
                                exampleExts += ext
                                val path = (folders + name).joinToString("/")
                                val folderSystem = detector.folderSystem(folders)
                                examples += if (folderSystem != null) {
                                    "$path  <- .$ext is not a ${folderSystem.name} format its emulator opens"
                                } else {
                                    "$path  <- not inside a recognised system folder"
                                }
                            }
                            continue
                        }
                        here += Game(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString(),
                            authority = authority,
                            documentId = id,
                            title = cleanTitle(name),
                            fileName = name,
                            systemId = system.id,
                            sizeBytes = c.getLong(3),
                        )
                    }
                }
            } catch (e: RuntimeException) {
                // A cursor that fails while it is read: at the root the scan fails; below it the folder is noted and what was read stays.
                if (depth == 0) throw e
                if (unreadable.size < MAX_UNREADABLE) unreadable += folders.joinToString("/")
                partial = true
            }
            if (partial) incomplete += docId else complete += docId
            // A folder read only in part may not have reached its .cue/.gdi/.m3u yet: its track files are not games of their own.
            games += collapseTrackFiles(here).let { kept -> if (partial) kept.filterNot { looksLikeTrackFile(it) } else kept }
            onProgress(games.size)
        }

        walk(rootId, emptyList(), 0)
        return ScanResult(
            games = games.sortedWith(compareBy({ it.systemId }, { it.title.lowercase() })),
            unrecognized = unrecognized,
            unrecognizedExamples = examples,
            truncated = truncated || unreadable.isNotEmpty(),
            unreadable = unreadable,
            incompleteFolderIds = incomplete,
            completeInsideIncomplete = insideIncomplete(complete, incomplete),
        )
    }

    /** The [complete] folders with an incomplete one somewhere above them (found by walking up each id, not by comparing every pair). */
    private fun insideIncomplete(complete: Collection<String>, incomplete: Collection<String>): List<String> {
        if (incomplete.isEmpty()) return emptyList()
        val bad = incomplete.toHashSet()
        return complete.filter { c ->
            var up = parentOf(c)
            while (up != null) {
                if (up in bad) return@filter true
                up = parentOf(up)
            }
            false
        }
    }

    companion object {
        private const val MAX_EXAMPLES = 15
        const val MAX_UNREADABLE = 15

        /** Companion files that are never games on their own (incl. BIOS dump parts, Switch keys). */
        private val IGNORED_EXTENSIONS = setOf(
            "txt", "nfo", "jpg", "jpeg", "png", "webp", "xml", "dat", "sav", "srm", "state",
            "cfg", "ini", "json", "md", "pdf", "sha1", "md5", "sfv", "db", "nomedia",
            "mec", "nvm", "rom0", "rom1", "rom2", "erom", "diff", "inf", "keys",
        )

        private val NON_ALNUM = (0..127).map { it.toChar() }.filterNot { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.toCharArray()

        /** BIOS/firmware folders hold system files, not games: skip them entirely. */
        fun isSupportFolder(name: String): Boolean {
            val n = SystemDetector.normalize(name)
            if (n == "firmware" || n == "keys" || n.endsWith("bios")) return true
            // "bios" as a whole word: "psx_bios", "System BIOS", but not "BioShock" or "Biosphere".
            return name.split(*NON_ALNUM).any { it.equals("bios", ignoreCase = true) }
        }

        /**
         * A disc listed by a .cue/.m3u also has .bin/.img track files next to it. Show the
         * disc once: drop track files when a sheet for the same system sits in the same folder.
         */
        fun collapseTrackFiles(folderGames: List<Game>): List<Game> {
            val sheetSystems = folderGames
                .filter { SystemDetector.extensionOf(it.fileName) in SHEET_EXTENSIONS }
                .map { it.systemId }
                .toSet()
            if (sheetSystems.isEmpty()) return folderGames
            return folderGames.filterNot {
                it.systemId in sheetSystems && SystemDetector.extensionOf(it.fileName) in TRACK_EXTENSIONS
            }
        }

        /** A .bin/.img named like a disc's track ("Disc (Track 1).bin", "Track02.bin"): in a folder read only in part its sheet may not have been reached. */
        private fun looksLikeTrackFile(g: Game): Boolean =
            SystemDetector.extensionOf(g.fileName) in TRACK_EXTENSIONS &&
                // Full-width digits and brackets and the ideographic space are written as plain ones first.
                TRACK_NAME.containsMatchIn(java.text.Normalizer.normalize(g.fileName, java.text.Normalizer.Form.NFKC))

        // "track" and its common translations, standing alone: at the start of the name, or after "(", "[", "_" or "-" (the "(Track 1)" of cue rips,
        // "Disc - Track 01"); not inside a longer word or title ("Racetrack 2", "Dirt Track 3", "Spurious 2").
        private val TRACK_NAME = Regex(
            "(?:^|[(\\[_-])\\s*(?:track|pista|spur|piste|faixa|traccia|\u0442\u0440\u0435\u043a|\u30c8\u30e9\u30c3\u30af)[\\s_-]*\\d+",
            setOf(RegexOption.IGNORE_CASE),
        )
        private val SHEET_EXTENSIONS = setOf("cue", "m3u")
        private val TRACK_EXTENSIONS = setOf("bin", "img")

        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        /** "Super Game (USA) [!].sfc" -> "Super Game" */
        fun cleanTitle(fileName: String): String =
            fileName.substringBeforeLast('.')
                .replace(Regex("""\s*[\(\[][^)\]]*[\)\]]"""), "")
                .replace('_', ' ')
                .trim()
                .ifEmpty { fileName }
    }
}
