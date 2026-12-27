package app.wiis.launcher.home

import app.wiis.emulator.ACHIEVEMENTS_FAILED
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.wiis.designsystem.LayoutTokens
import androidx.compose.ui.graphics.toArgb
import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.Game
import app.wiis.emulator.LaunchResult
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.RomScanner
import app.wiis.emulator.ScanResult
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.SceneParams
import app.wiis.emulator.EmulatorLauncher
import app.wiis.launcher.AppGraph
import app.wiis.launcher.launch.LAUNCH_PICTURE_MAX_PX
import app.wiis.launcher.launch.LaunchDirector
import app.wiis.launcher.launch.LaunchOps
import app.wiis.launcher.launch.LaunchPictures
import app.wiis.launcher.launch.awaitBlocking
import app.wiis.launcher.launch.LaunchRendererStatus
import app.wiis.launcher.launch.LaunchRun
import app.wiis.launcher.launch.LaunchSide
import app.wiis.launcher.launch.LaunchTime
import app.wiis.launcher.launch.launchBitmap
import app.wiis.launcher.Focus
import app.wiis.launcher.Session
import app.wiis.launcher.failureText
import app.wiis.launcher.stats.Played
import app.wiis.system.AppEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreenSide
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Section { Games, Apps, Collections }

sealed interface LibraryStatus {
    data object NoFolder : LibraryStatus
    data class Scanning(val found: Int) : LibraryStatus
    data object Ready : LibraryStatus
}

/** One row (shelves layout) or one header group (grid layout) on the Games screen. */
data class Shelf(val id: String, val title: String, val games: List<Game>)

/**
 * Which tile should take focus. [token] changes every time focus must be (re)applied, so the UI
 * reacts even when the target is the same game as last time.
 */
data class FocusTarget(val shelfId: String, val gameUri: String, val token: Long)

data class EmulatorOption(val choice: EmulatorChoice, val name: String, val installed: Boolean)
data class EmulatorPicker(val game: Game, val options: List<EmulatorOption>)

/** Hero layout: a section's first page, one system's games (A on its tile) or one collection's (A on its card). */
sealed interface HomeView {
    data object Home : HomeView
    /** [back]: the key focus returns to on B (the empty Collections card), or null for the system's tile. */
    data class InSystem(val systemId: String, val back: String? = null) : HomeView
    /** [back]: the key focus returns to on B (the collection's card, or the tile below Home that opened it). */
    data class InCollection(val id: String, val back: String? = null) : HomeView
}

/**
 * Hero layout: the element that should take focus. Keys: "hero", "sys:<id>", "pin:<uri>",
 * "grid:<uri>", "col:<id>", "nav:<section>", "dock:<slot>", and below Home "board:<tile id>" and
 * "cell:<column>,<row>" (an empty cell while arranging). [token] changes on every request.
 */
data class HeroFocus(val key: String, val token: Long)

data class DockPicker(val slot: Int, val options: List<AppEntry>)

data class HomeUiState(
    val section: Section = Section.Games,
    val apps: List<AppEntry> = emptyList(),
    val library: LibraryStatus = LibraryStatus.NoFolder,
    val shelves: List<Shelf> = emptyList(),
    val focusTarget: FocusTarget? = null,
    val picker: EmulatorPicker? = null,
    val message: String? = null,
    // Hero layout
    val hero: Game? = null,
    val heroPlayedMillis: Long = 0,
    /** The bottom row: games pinned with X, newest first (only those in the library). */
    val pinned: List<Game> = emptyList(),
    val systems: List<SystemEntry> = emptyList(),
    val allPreview: List<String> = emptyList(),
    /** Per system id ("all" included): the game whose art fills its XMB icon. */
    val systemSamples: Map<String, Game> = emptyMap(),
    val view: HomeView = HomeView.Home,
    val viewGames: List<Game> = emptyList(),
    val heroFocus: HeroFocus? = null,
    val dock: List<AppEntry> = emptyList(),
    val dockPicker: DockPicker? = null,
    /** Collections: yours, then the series Wii-S offers. */
    val collections: List<CollectionEntry> = emptyList(),
    /** Where Settings is (shared with the bottom screen); null: closed. */
    val settings: SettingsRoute? = null,
    /** The whole library, A to Z (for choosing a game tile). */
    val games: List<Game> = emptyList(),
    /** Emulator apps' packages (an emulator's tile below Home opens it). */
    val emulators: Set<String> = emptySet(),
    /** The page below Home. */
    val board: BoardUi = BoardUi(),
    /** Your HTML widgets (in the widgets folder) and the installed Android widgets, for Add. */
    val htmlWidgets: List<HtmlWidgetEntry> = emptyList(),
    val widgetsFolderSet: Boolean = false,
    val androidWidgets: List<AndroidWidgetChoice> = emptyList(),
    /** The game being started: its card is dimmed with "Launching…" and a second A does nothing. */
    val launching: Game? = null,
    /** The 3D launch sequence is running for [launching] (so its card shows no veil). */
    val launchAnimated: Boolean = false,
    /** Every button but B is ignored, and touches too, from A until the overlay is gone. */
    val launchLocked: Boolean = false,
    /** The stable key of the game whose tile the 3D card has taken over (the tile is drawn clear), or null. */
    val launchHidden: String? = null,
    /** Games still open in an emulator, by stable key: A goes back into them. The value: "Start over" is offered. */
    val openGames: Map<String, Boolean> = emptyMap(),
)

/** Unidirectional: the screen calls intents (functions); state flows back as one immutable value. */
class HomeViewModel(private val graph: AppGraph) : ViewModel() {

    private val systemNames = graph.registry.systems.associate { it.id to it.name }
    private val systemOrder = graph.registry.systems.mapIndexed { i, s -> s.id to i }.toMap()

    private val local = MutableStateFlow(HomeUiState())
    /** Drives the 3D launch sequence (declared early: collectors started in init may launch). */
    private val director = LaunchDirector(viewModelScope, graph.shared.launch, Dispatchers.IO, LaunchTime::now)
    private var games: List<Game> = emptyList()
    /** The series found in the library's titles (worked out when the library changes). Before init: collected there. */
    private var series: List<SeriesFinder.Series> = emptyList()
    private var layout: LayoutTokens = graph.themes.spec.value.layout
    /** Below Home: where focus goes back to after a game started from a tile there. */
    private var returnKey: String? = null
    private var scanning = false
    /** A scan was asked for while another ran (a folder picked meanwhile): it starts as soon as that one is done, so the newest pick is always scanned. */
    private var rescanAgain = false
    /** What was in the library before you asked, kept until every scan you asked for is over: the queued one reports against it. */
    private var askedBefore: Set<String>? = null

    /** One library change at a time: a scan's keep, save and show, and Drop them's save, never interleave. */
    private val libraryLock = Mutex()
    private var lastScanAt = 0L
    private var lastFocused: Pair<String, String>? = null

    // Declared before init: its coroutines may reach setGames as soon as the constructor lets them.
    /** Where the series are found; tests swap it to hold one library back. */
    internal var findSeries: (List<Game>) -> List<SeriesFinder.Series> = SeriesFinder::find

    /** How the library is written; tests swap it to hold a save or make it fail. */
    internal var saveLibrary: (LibrarySnapshot) -> Unit = { graph.libraryStore.save(it) }

    /** Counts calls of [setGames], so a library whose series were still being worked out when a newer one arrived is dropped. */
    private var libraryGeneration = 0

    /** Sounds the screen should play for outcomes only the ViewModel knows (launch worked or failed). */
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val state: StateFlow<HomeUiState> =
        combine(local, graph.apps.apps, graph.dock, graph.shared.settings) { s, apps, dock, settings -> s.copy(apps = apps, dock = dock, settings = settings) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { graph.libraryStore.load() }
            if (cached != null) {
                setGames(cached.games, focusFirst = true)
                local.update { it.copy(library = LibraryStatus.Ready) }
            }
            // Always refresh in the background: picks up games copied since the last scan.
            if (rootUri() != null) rescan(silent = cached != null)
        }
        viewModelScope.launch {
            graph.themes.spec.map { it.layout }.distinctUntilChanged().collect { tokens ->
                layout = tokens
                if (games.isNotEmpty()) { local.update { buildHome(it.copy(shelves = buildShelves())) }; publishHero() }
                local.update { it.withBoard(graph.board.value) }
            }
        }
        viewModelScope.launch { graph.shared.launches.collect { launchGame(it, fromPlay = true) } }
        viewModelScope.launch {
            graph.openGames.open.collect { open ->
                local.update { it.copy(openGames = open.mapValues { (_, r) -> graph.registry.emulator(r.emulator)?.canStartOver == true }) }
            }
        }
        viewModelScope.launch {
            graph.shared.launch.run.collect { r ->
                local.update { it.copy(launchAnimated = r != null, launchLocked = r != null, launchHidden = if (r?.hidesTile == true) r.gameKey else null) }
                // The overlay is gone: the kept pictures (the card's face and the art) are freed.
                if (r == null) graph.launchPictures.clear()
            }
        }
        // The renderer died mid-run: nothing draws the card, so the tile comes back and the launch goes the plain way.
        viewModelScope.launch { graph.shared.launchRenderer.collect { if (it is LaunchRendererStatus.Unavailable || it is LaunchRendererStatus.Rejected) director.rendererLost() } }
        viewModelScope.launch { graph.shared.messages.collect { (text, error) -> showMessage(text, error) } }
        viewModelScope.launch { graph.shared.pinToggles.collect { togglePin(it, fromRow = false) } }
        viewModelScope.launch { graph.shared.openApps.collect { selectSection(Section.Apps) } }
        viewModelScope.launch { graph.pins.collect { pins -> local.update { it.copy(pinned = Pins.resolve(pins, games)) } } }
        viewModelScope.launch { graph.shared.openSystemPage.collect { page -> openSettings(page) } }
        viewModelScope.launch { graph.shared.dropKept.collect { dropKeptGames() } }
        viewModelScope.launch { graph.shared.rescans.collect { if (rootUri() != null) rescan(silent = false) } }
        viewModelScope.launch { graph.collections.collect { file -> local.update { it.copy(collections = CollectionsModel.resolve(file, series, games)).withCollectionView() } } }
        local.update { it.copy(emulators = graph.emulatorPackageSet) }
        viewModelScope.launch { graph.board.collect { file -> local.update { it.withBoard(file) } } }
        viewModelScope.launch { graph.apps.apps.collect { if (it.isNotEmpty()) seedBoard() } }
        viewModelScope.launch { graph.boardLoaded.first { it }; seedBoard() }
        refreshWeek()
        refreshRecent()
        viewModelScope.launch { graph.widgetsFolderFlow.collect { refreshWidgetLists() } }
    }

    // ---- Navigation -------------------------------------------------------------------------

    fun selectSection(section: Section) = local.update { s ->
        if (s.section == section) return@update s
        val target = if (section == Section.Games) restoreTarget(s.shelves) else null
        // Hero layout, as in the workbench: a section always opens on its first item (Home: the card).
        val heroTarget = when (section) {
            Section.Games -> homeFocus(s)
            Section.Collections -> HeroFocus(s.collections.firstOrNull()?.let { colKey(it.id) } ?: KEY_NO_COLLECTIONS, token())
            Section.Apps -> null
        }
        s.copy(section = section, focusTarget = target ?: s.focusTarget, view = HomeView.Home, viewGames = emptyList(), heroFocus = heroTarget, board = s.board.copy(edit = null))
    }

    fun cycleSection(delta: Int) {
        val all = Section.entries
        selectSection(all[(all.indexOf(local.value.section) + delta).mod(all.size)])
    }

    /** Where Settings was when it last closed: Start opens it there again (this session only). */
    private var lastSettings: SettingsRoute? = null

    /** Start: Settings, from anywhere (again to close it). Select opens the highlighted item's menu (the screen does that). */
    fun onStart() = if (graph.shared.settings.value == null) openSettings(null) else closeSettings()

    /** Settings on an old page id ("theme", "ra"…, see SettingsRoute.forOldPage), or where it was last. */
    fun openSettings(page: String?) =
        openSettingsAt(if (page == null) lastSettings?.copy(popup = null, by = SettingsScreenSide.Top) ?: SettingsRoute() else SettingsRoute.forOldPage(page))

    fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)

    fun closeSettings() {
        graph.shared.settings.value?.let { lastSettings = it }
        graph.shared.closeSettings()
        refreshRecent()
    }

    fun focusGame(shelfId: String, game: Game) {
        lastFocused = shelfId to game.uri
        graph.shared.setFocus(Focus.OnGame(game))
    }

    fun focusApp(app: AppEntry) = graph.shared.setFocus(Focus.OnApp(app))
    fun focusCollection(entry: CollectionEntry) = graph.shared.setFocus(Focus.OnCollection(entry.id, entry.name, entry.games))
    fun focusSystem(entry: SystemEntry) = graph.shared.setFocus(Focus.OnSystem(entry.id, entry.name, entry.count))
    fun focusConsumed() = local.update { it.copy(focusTarget = null) }

    // ---- Hero layout --------------------------------------------------------------------------

    /** A on a system tile: its games, A to Z, with focus on the first. B comes back to the tile. */
    fun openSystem(id: String, back: String? = null) {
        val list = HomeModel.gamesFor(id, games)
        local.update { s ->
            s.copy(view = HomeView.InSystem(id, back), viewGames = list, heroFocus = list.firstOrNull()?.let { HeroFocus(gridKey(it), token()) })
        }
    }

    /** B inside a system or a collection: back to its tile or card. False if not inside one. */
    fun closeView(): Boolean {
        val s = local.value
        var section = s.section
        val back = when (val view = s.view) {
            // Back to the empty card; if a collection was made meanwhile, its grid, on the first card.
            is HomeView.InSystem -> when (val key = view.back ?: sysKey(view.systemId)) {
                KEY_NO_COLLECTIONS -> s.collections.firstOrNull()?.let { colKey(it.id) } ?: key
                else -> key
            }
            is HomeView.InCollection -> {
                // Opened from its card: back to the card, even after a game moved the section to Games.
                if (view.back == null) section = Section.Collections
                view.back ?: colKey(view.id)
            }
            HomeView.Home -> return false
        }
        local.update { it.copy(section = section, view = HomeView.Home, viewGames = emptyList(), heroFocus = HeroFocus(back, token())) }
        return true
    }

    // ---- Collections ----------------------------------------------------------------------------

    /** A on a collection's card (or its tile below Home, [back]): its games, A to Z, focus on the first. */
    fun openCollection(id: String, back: String? = null) {
        val list = local.value.collections.firstOrNull { it.id == id }?.games.orEmpty()
        local.update { s ->
            s.copy(view = HomeView.InCollection(id, back), viewGames = list, heroFocus = list.firstOrNull()?.let { HeroFocus(gridKey(it), token()) })
        }
    }

    /** Saves a change and shows it at once (the collector would only catch up on the next dispatch). */
    private fun editCollections(change: (CollectionsFile) -> CollectionsFile) {
        graph.editCollections(change)
        local.update { it.copy(collections = CollectionsModel.resolve(graph.collections.value, series, games)).withCollectionView() }
    }

    fun keepCollection(id: String) = editCollections { CollectionsModel.keep(it, id.removePrefix("s:")) }
    fun renameCollection(id: String, name: String) { if (name.isNotBlank()) editCollections { CollectionsModel.rename(it, id, name.trim()) } }

    /** Hide (a series) or delete (one of yours); focus moves to the next card. */
    fun hideCollection(id: String) {
        val i = local.value.collections.indexOfFirst { it.id == id }
        editCollections { CollectionsModel.hide(it, id) }
        val now = local.value.collections
        val next = now.getOrNull(i) ?: now.lastOrNull()
        local.update { it.copy(heroFocus = HeroFocus(next?.let { n -> colKey(n.id) } ?: KEY_NO_COLLECTIONS, token())) }
    }

    fun addToCollection(id: String, game: Game) = editCollections { CollectionsModel.add(it, id, game.stableKey) }

    /** Remove [game] from collection [id]; inside that collection, focus moves to the game that takes its place. */
    fun removeFromCollection(id: String, game: Game) {
        val before = local.value.viewGames
        // Taken first: emptying a series can end the view inside editCollections.
        val view = local.value.view
        editCollections { CollectionsModel.remove(it, id, game.stableKey) }
        if (view is HomeView.InCollection && view.id == id) {
            val i = before.indexOfFirst { it.uri == game.uri }
            val after = local.value.viewGames
            val next = after.getOrNull(i) ?: after.lastOrNull()
            local.update {
                if (next != null) it.copy(heroFocus = HeroFocus(gridKey(next), token()))
                // Emptied: back where it was opened from, as B does (a tile below Home, or its card).
                else it.copy(view = HomeView.Home, viewGames = emptyList(), section = if (view.back == null) Section.Collections else it.section, heroFocus = HeroFocus(view.back ?: colKey(id), token()))
            }
        }
    }

    fun createCollection(name: String, game: Game) {
        if (name.isBlank()) return
        editCollections { CollectionsModel.create(it, name.trim(), game.stableKey).first }
    }

    /** Inside a collection: its games follow the collection as it changes. */
    private fun HomeUiState.withCollectionView(): HomeUiState {
        val view = view as? HomeView.InCollection ?: return this
        val entry = collections.firstOrNull { it.id == view.id } ?: return copy(view = HomeView.Home, viewGames = emptyList())
        return copy(viewGames = entry.games)
    }

    fun heroFocusConsumed() = local.update { it.copy(heroFocus = null) }

    /**
     * X on a game: pins it to the bottom row, or unpins it. Unpinned from the row itself, focus
     * moves to the game that takes its place (or the one before it), or to the Jump back in card
     * once the row is empty.
     */
    fun togglePin(game: Game, fromRow: Boolean) {
        val before = local.value.pinned
        val pinned = graph.togglePin(game.stableKey)
        val after = Pins.resolve(graph.pins.value, games)
        val focus = if (fromRow && !pinned) {
            val i = before.indexOfFirst { it.uri == game.uri }.coerceAtLeast(0)
            val next = after.getOrNull(i) ?: after.lastOrNull()
            HeroFocus(if (next != null) pinKey(next) else KEY_HERO, token())
        } else {
            null
        }
        local.update { it.copy(pinned = after, heroFocus = focus ?: it.heroFocus) }
    }

    /** Y on a dock app: choose another app for that spot. */
    fun openDockPicker(slot: Int) = local.update { it.copy(dockPicker = DockPicker(slot, graph.apps.apps.value)) }

    fun chooseDockApp(app: AppEntry) {
        val picker = local.value.dockPicker ?: return
        graph.setDockApp(picker.slot, app)
        local.update { it.copy(dockPicker = null, heroFocus = HeroFocus(dockKey(picker.slot), token())) }
    }

    fun dismissDockPicker() {
        val picker = local.value.dockPicker ?: return
        local.update { it.copy(dockPicker = null, heroFocus = HeroFocus(dockKey(picker.slot), token())) }
    }

    private fun homeFocus(s: HomeUiState): HeroFocus? = when {
        s.hero != null -> HeroFocus(KEY_HERO, token())
        s.pinned.isNotEmpty() -> HeroFocus(pinKey(s.pinned.first()), token())
        s.systems.isNotEmpty() -> HeroFocus(sysKey(s.systems.first().id), token())
        else -> null
    }

    private fun buildHome(s: HomeUiState): HomeUiState {
        val (hero, recent) = HomeModel.heroAndRecent(games, { graph.playtime.lastPlayed(it.stableKey) }, layout.recentCount, layout.showRecent)
        val systems = HomeModel.systems(games, systemNames, systemOrder, layout.systemOrder)
        val view = s.view
        val stillThere = view !is HomeView.InSystem || systems.any { it.id == view.systemId }
        return s.copy(
            collections = CollectionsModel.resolve(graph.collections.value, series, games),
            hero = hero,
            heroPlayedMillis = hero?.let { graph.playtime.totalMillis(it.stableKey) } ?: 0L,
            pinned = Pins.resolve(graph.pins.value, games),
            systems = systems,
            allPreview = HomeModel.allTilePreview(hero, recent, systems),
            systemSamples = HomeModel.systemSamples(games, { graph.playtime.lastPlayed(it.stableKey) }, graph.art::hasArt, hero),
            view = if (stillThere) view else HomeView.Home,
            viewGames = if (stillThere && view is HomeView.InSystem) HomeModel.gamesFor(view.systemId, games) else s.viewGames,
        ).withCollectionView()
    }

    fun launchApp(app: AppEntry) {
        graph.openApp(app, graph.shared.topDisplayId).failureText(app)?.let { showMessage(it, error = true) }
    }

    private fun restoreTarget(shelves: List<Shelf>): FocusTarget? {
        val token = SystemClock.uptimeMillis()
        lastFocused?.let { (shelf, uri) ->
            if (shelves.any { it.id == shelf && it.games.any { g -> g.uri == uri } }) return FocusTarget(shelf, uri, token)
        }
        val first = shelves.firstOrNull() ?: return null
        val game = first.games.firstOrNull() ?: return null
        return FocusTarget(first.id, game.uri, token)
    }

    // ---- The page below Home --------------------------------------------------------------------

    private val boardCols get() = layout.boardColumns.coerceIn(2, 12)
    private val boardRows get() = layout.boardRows.coerceIn(1, 6)

    /** The saved tiles, laid out for the theme's grid, with the games they name. */
    private fun HomeUiState.withBoard(file: BoardFile): HomeUiState {
        val tiles = Board.normalize(file.tiles, boardCols, boardRows)
        val wanted = tiles.filter { it.kind == Board.GAME }.map { it.ref }.toSet()
        val byKey = if (wanted.isEmpty()) emptyMap() else games.filter { it.stableKey in wanted }.associateBy { it.stableKey }
        val edit = board.edit?.takeIf { e -> e.carrying == null || tiles.any { it.id == e.carrying } }
        val pm = graph.context.packageManager
        val labels = tiles.filter { it.kind == Board.ANDROID }.associate { t ->
            t.ref to (runCatching { graph.widgetManager.getAppWidgetInfo(t.ref.toInt())?.loadLabel(pm) }.getOrNull() ?: "Android widget")
        }
        return copy(board = board.copy(tiles = tiles, cols = boardCols, rows = boardRows, games = byKey, edit = edit, widgetLabels = labels))
    }

    /** Your HTML widgets and the installed Android widgets, read again (the folder changed, or Add opened). */
    fun refreshWidgetLists() {
        viewModelScope.launch {
            val tree = graph.widgetsFolder
            val (html, android) = withContext(Dispatchers.IO) {
                val html = tree?.let { runCatching { WidgetFolder(graph.context.contentResolver, it).widgets() }.getOrDefault(emptyList()) }.orEmpty()
                html to androidWidgetChoices(graph.context, graph.widgetManager)
            }
            local.update { it.copy(htmlWidgets = html, widgetsFolderSet = tree != null, androidWidgets = android) }
        }
    }

    /** A first start: the page gets a clock, the last game played, this week, a few shortcuts, collections and apps. */
    private fun seedBoard() {
        if (!graph.boardLoaded.value || graph.board.value.seeded || games.isEmpty()) return
        val apps = graph.apps.apps.value
        if (apps.isEmpty()) return
        val picked = BoardApps.pick(apps, graph.dock.value, graph.emulatorPackageSet, graph.context.packageName)
        val file = Board.defaults(picked.map { it.key }, local.value.collections.map { it.id })
        graph.editBoard { file.copy(tiles = Board.normalize(file.tiles, boardCols, boardRows)) }
    }

    private fun editBoard(change: (BoardFile) -> BoardFile?): Boolean {
        if (!graph.boardLoaded.value) return false
        val next = change(graph.board.value) ?: return false
        graph.editBoard { next }
        local.update { it.withBoard(graph.board.value) }
        return true
    }

    /** Hold A on a tile ([sticky]: the edit mode, "+" in the empty cells) or Select → Move: the D-pad moves it now. */
    fun boardPickUp(id: Int, sticky: Boolean) = local.update {
        it.copy(board = it.board.copy(edit = BoardEdit(sticky = sticky || it.board.edit?.sticky == true, carrying = id)))
    }

    /** The carried tile one cell that way; false at the edge (nothing moved). */
    fun boardStep(dx: Int, dy: Int): Boolean {
        val id = local.value.board.edit?.carrying ?: return false
        return editBoard { f -> Board.step(f.tiles, id, dx, dy, boardCols, boardRows)?.let { f.copy(tiles = it) } }
    }

    /** A or B while carrying: put it down. Moving one tile from the menu ends there; the edit mode stays. */
    fun boardDrop() = local.update { s ->
        val edit = s.board.edit ?: return@update s
        val id = edit.carrying
        s.copy(board = s.board.copy(edit = if (edit.sticky) edit.copy(carrying = null) else null), heroFocus = id?.let { HeroFocus(boardKey(it), token()) } ?: s.heroFocus)
    }

    /** B in the edit mode, or focus leaving the page: done arranging. */
    fun boardEndEdit() = local.update { s ->
        if (s.board.edit == null) s else s.copy(board = s.board.copy(edit = null))
    }

    /** Y while arranging, or Select → Size: the tile's next size that fits. */
    fun boardResize(id: Int): Boolean {
        val before = graph.board.value
        editBoard { f -> f.copy(tiles = Board.resize(f.tiles, id, boardCols, boardRows)) }
        return graph.board.value != before
    }

    /** Remove a tile: while arranging focus stays on its cell ("+"), otherwise it moves to the nearest tile. */
    fun boardRemove(id: Int) {
        val placed = Board.layout(local.value.board.tiles, boardCols, boardRows)
        val gone = placed.firstOrNull { it.tile.id == id } ?: return
        editBoard { f -> Board.remove(f, id, boardCols, boardRows) }
        // An Android widget's id goes back to Android with its tile.
        if (gone.tile.kind == Board.ANDROID) gone.tile.ref.toIntOrNull()?.let { wid -> runCatching { graph.widgetHost.deleteAppWidgetId(wid) } }
        val s = local.value
        val key = if (s.board.edit?.sticky == true) cellKey(gone.col, gone.row) else {
            val rest = Board.layout(s.board.tiles, boardCols, boardRows)
            rest.minByOrNull { kotlin.math.abs(it.col - gone.col) + 2 * kotlin.math.abs(it.row - gone.row) }?.let { boardKey(it.tile.id) }
        }
        // No tile left: the page shows its empty card.
        local.update { it.copy(heroFocus = HeroFocus(key ?: KEY_EMPTY_BOARD, token())) }
    }

    /** Add a tile in an empty cell [at] or before tile [before]; focus goes to it. False when the page is full. */
    fun boardAdd(kind: String, ref: String, before: Int?, at: Pair<Int, Int>?, size: String? = null): Boolean {
        val id = graph.board.value.nextId
        val added = editBoard { f -> Board.add(f, kind, ref, boardCols, boardRows, before = before, at = at, size = size) }
        if (!added) {
            // An Android widget that found no room gives its id back.
            if (kind == Board.ANDROID) ref.toIntOrNull()?.let { wid -> runCatching { graph.widgetHost.deleteAppWidgetId(wid) } }
            showMessage("There's no room on this page. Remove a tile or make one smaller first.", error = true)
            return false
        }
        local.update { it.copy(heroFocus = HeroFocus(boardKey(id), token())) }
        return true
    }

    /** A on an Android widget that has nothing to press: its app. */
    fun openWidgetApp(id: Int) {
        val pkg = runCatching { graph.widgetManager.getAppWidgetInfo(id)?.provider?.packageName }.getOrNull()
        val intent = pkg?.let {
            graph.openGames.openedAsApp(it)
            graph.context.packageManager.getLaunchIntentForPackage(it)
        }
        if (intent == null || runCatching { graph.context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
            showMessage("This widget has nothing to open.", error = true)
        }
    }

    /** Y on the random game: another one. */
    fun shuffleRandom() = local.update { s ->
        val now = s.board.random
        val next = if (games.size > 1) games.filter { it.uri != now?.uri }.randomOrNull() else games.firstOrNull()
        s.copy(board = s.board.copy(random = next))
    }

    /** A on a shortcut tile: that Android settings page, or the emulator. */
    fun openShortcut(ref: String) {
        val context = graph.context
        val intent = when (ref) {
            "wifi" -> Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
            "display" -> Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)
            "sound" -> Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
            "settings" -> Intent(android.provider.Settings.ACTION_SETTINGS)
            else -> ref.removePrefix("emu:").takeIf { ref.startsWith("emu:") }?.let {
                graph.openGames.openedAsApp(it)
                context.packageManager.getLaunchIntentForPackage(it)
            }
        }
        val ok = intent != null && runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!ok) showMessage("Couldn't open that. It may not be on this device.", error = true)
    }

    /** What the bottom screen shows for a tile below Home. */
    fun focusBoardTile(tile: BoardTile) {
        val s = local.value
        val f = when (tile.kind) {
            Board.GAME -> s.board.games[tile.ref]?.let { Focus.OnGame(it) }
            Board.RANDOM -> s.board.random?.let { Focus.OnGame(it) }
            Board.LAST_PLAYED -> s.hero?.let { Focus.OnGame(it) }
            Board.APP -> s.apps.firstOrNull { it.key == tile.ref }?.let { Focus.OnApp(it) }
            Board.SHORTCUT -> tile.ref.removePrefix("emu:").takeIf { tile.ref.startsWith("emu:") }?.let { p -> s.apps.firstOrNull { it.component.packageName == p } }?.let { Focus.OnApp(it) }
            Board.COLLECTION -> s.collections.firstOrNull { it.id == tile.ref }?.let { Focus.OnCollection(it.id, it.name, it.games) }
            Board.WEEK, Board.ACHIEVEMENTS -> Focus.OnSystem(HomeModel.ALL, HomeModel.ALL_NAME, games.size)
            else -> null
        }
        graph.shared.setFocus(f ?: Focus.None)
    }

    private fun refreshWeek() {
        viewModelScope.launch {
            val week = withContext(Dispatchers.IO) { runCatching { app.wiis.launcher.stats.Stats.week(graph.sessions.all(), System.currentTimeMillis()) }.getOrNull() }
                ?: return@launch
            local.update { it.copy(board = it.board.copy(week = week.days, today = week.todayIndex)) }
        }
    }

    /** Recent achievements for their tile; only when the page has one, so nothing is asked of RetroAchievements otherwise. */
    private fun refreshRecent() {
        viewModelScope.launch {
            if (graph.board.value.tiles.none { it.kind == Board.ACHIEVEMENTS } && graph.board.value.seeded) return@launch
            val result = runCatching { graph.ra.recentUnlocks() }.getOrElse { Result.failure(IllegalStateException(ACHIEVEMENTS_FAILED)) }
            val state = when {
                result == null -> RecentUnlocks.NotSetUp
                result.isSuccess -> RecentUnlocks.Ready(result.getOrThrow().take(3))
                else -> RecentUnlocks.Failed(result.exceptionOrNull()?.message ?: ACHIEVEMENTS_FAILED)
            }
            local.update { it.copy(board = it.board.copy(achievements = state)) }
        }
    }

    // ---- Library ----------------------------------------------------------------------------

    fun onFolderPicked(uri: Uri?) {
        uri ?: return
        val resolver = graph.context.contentResolver
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            showMessage("Android wouldn't keep access to that folder. Pick it again, or try another folder.", error = true)
            return
        } catch (e: RuntimeException) {
            showMessage("Couldn't use that folder. Try another one.", error = true)
            return
        }
        graph.prefs.edit { putString(KEY_ROOT, uri.toString()) }
        releaseUnusedGrants(resolver, keep = setOfNotNull(uri, graph.artFolder, graph.widgetsFolder))
        rescan(silent = false)
    }

    /** Android keeps only a limited number of folder grants per app: let go of the ones nothing uses any more. */
    private fun releaseUnusedGrants(resolver: android.content.ContentResolver, keep: Set<Uri>) {
        // An open game goes on being sent the URI it was started with.
        val open = graph.openGames.records.map { it.uri }
        runCatching {
            resolver.persistedUriPermissions
                .filter { p -> android.provider.DocumentsContract.isTreeUri(p.uri) && p.uri !in keep && open.none { it.startsWith("${p.uri}/") } }
                .forEach { resolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
    }

    fun rescan() = rescan(silent = false)

    private fun rescan(silent: Boolean) {
        val root = rootUri() ?: return
        if (!silent && askedBefore == null && games.isNotEmpty()) askedBefore = games.mapTo(HashSet()) { it.stableKey }
        if (scanning) {
            // A quiet scan (a timer) can wait for the next one; one you asked for, or a folder you just picked, is scanned when this one ends.
            if (!silent) rescanAgain = true
            return
        }
        scanning = true
        if (!silent) {
            local.update { it.copy(library = LibraryStatus.Scanning(0)) }
            graph.settingsSession.nothingNew.value = false
            graph.settingsSession.setBusy("games", true)
        }
        viewModelScope.launch {
            // Scanning stays on until the scan's keep, save and show are done, so a second ask can't start in the middle.
            try {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        RomScanner(graph.context.contentResolver, graph.detector).scan(root) { found ->
                            if (!silent) local.update { it.copy(library = LibraryStatus.Scanning(found)) }
                        }
                    }
                }
                lastScanAt = SystemClock.elapsedRealtime()
                // Being cancelled (the screen went away) is not a failed scan.
                result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                result.onSuccess { scanned ->
                    libraryLock.withLock {
                        // The folder was changed while this one was read: what was found belongs to the old folder, and the scan of the new one follows.
                        if (rootUri() != root) return@withLock
                        postProcess(root, scanned, silent)
                    }
                }.onFailure { e ->
                    local.update { it.copy(library = if (games.isEmpty()) LibraryStatus.NoFolder else LibraryStatus.Ready) }
                    showMessage("Scan failed: ${e.message}. Pick the ROM folder again in Settings › Wii-S › Games folder.", error = true)
                }
            } finally {
                scanning = false
                if (!rescanAgain) graph.settingsSession.setBusy("games", false)
                // "Looking for new games…" under the Games folder row is over.
                if (!rescanAgain && graph.settingsSession.messages.value["games"] == LOOKING_MESSAGE) graph.settingsSession.say("games", null)
                if (rescanAgain) { rescanAgain = false; rescan(silent = false) } else askedBefore = null
            }
        }
    }

    /** What a finished scan does under the library lock: keep what the folders it couldn't finish had, save, show. */
    private suspend fun postProcess(root: Uri, scanned: ScanResult, silent: Boolean) {
        val old = withContext(Dispatchers.IO) { graph.libraryStore.load() }
        // A folder that was unreadable or cut off keeps the games the library already had for it (a later clean scan drops the ones that are gone).
        // (Worked out off the main thread: it looks at every saved game.)
        val kept = withContext(Dispatchers.Default) { graph.libraryStore.keepFromIncompleteResult(old?.takeIf { it.rootUri == root.toString() }, scanned) }
        val r = scanned.copy(games = kept.games)
        // A scan that finds nothing never wipes a library that had games (a folder that is
        // briefly unreadable looks like that), nor does a quiet one that couldn't read a
        // folder, unless you asked for it just now.
        if (!graph.libraryStore.shouldReplace(old, r, asked = !silent)) {
            local.update { it.copy(library = LibraryStatus.Ready) }
            return
        }
        val saved = withContext(Dispatchers.IO) {
            try {
                saveLibrary(LibrarySnapshot(root.toString(), System.currentTimeMillis(), r.games, r.unrecognized, r.unrecognizedExamples, r.truncated, r.unreadable, kept.keptIds))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
        }
        val added = r.games.size - games.size
        // The games show for this session even when the list couldn't be saved.
        setGames(r.games, focusFirst = !silent)
        local.update { it.copy(library = LibraryStatus.Ready) }
        // Asked for, the same folder, everything read and no game that wasn't there: Games folder says so.
        if (!silent && saved && r.unreadable.isEmpty() && old != null && old.rootUri == root.toString()) {
            val before = askedBefore ?: old.games.mapTo(HashSet()) { it.stableKey }
            graph.settingsSession.nothingNew.value = r.games.all { it.stableKey in before }
        }
        when {
            !saved -> showMessage("Couldn't save the game list. The storage may be full.", error = true)
            !silent && r.unreadable.isNotEmpty() -> showMessage(unreadableMessage(r.unreadable))
            silent && added > 0 -> showMessage("Found $added new game${if (added == 1) "" else "s"}")
        }
    }

    /** Settings › Games folder › Drop them: the games kept from folders that couldn't be read leave the library. */
    private suspend fun dropKeptGames() = libraryLock.withLock {
        val snapshot = withContext(Dispatchers.IO) { graph.libraryStore.load() } ?: return@withLock
        if (snapshot.keptIds.isEmpty()) return@withLock
        val gone = snapshot.keptIds.toHashSet()
        val left = snapshot.games.filter { it.documentId !in gone }
        val saved = withContext(Dispatchers.IO) { runCatching { saveLibrary(snapshot.copy(games = left, keptIds = emptyList())) }.isSuccess }
        // The games leave this session either way; Settings says so only once the list is saved.
        setGames(left, focusFirst = false)
        if (saved) sayGames(DROPPED_MESSAGE)
        else showMessage("Couldn't save the game list. The storage may be full.", error = true)
    }

    /** Tells the bottom screen which game is the Jump back in game now. */
    private fun publishHero() = graph.shared.setHero(local.value.hero)

    /** Shows [list] as the library. The series and the A to Z copy are worked out off the main thread, once per library. */
    internal suspend fun setGames(list: List<Game>, focusFirst: Boolean) {
        val generation = ++libraryGeneration
        val (found, sorted) = withContext(Dispatchers.Default) { findSeries(list) to list.sortedBy { it.title.lowercase() } }
        if (generation != libraryGeneration) return
        games = list
        series = found
        val shelves = buildShelves()
        local.update { s ->
            val home = buildHome(s.copy(shelves = shelves, focusTarget = if (focusFirst) restoreTarget(shelves) else s.focusTarget))
            val withLibrary = home.copy(games = sorted).withBoard(graph.board.value).let { b ->
                if (b.board.random?.let { r -> list.any { it.uri == r.uri } } == true) b else b.copy(board = b.board.copy(random = list.randomOrNull()))
            }
            if (focusFirst && withLibrary.section == Section.Games && withLibrary.view == HomeView.Home) withLibrary.copy(heroFocus = homeFocus(withLibrary)) else withLibrary
        }
        publishHero()
        seedBoard()
        graph.art.refreshSummary(list)
        graph.art.prefetch(list)
    }

    private fun buildShelves(): List<Shelf> {
        val recent = if (!layout.showRecent) emptyList() else games
            .map { it to graph.playtime.lastPlayed(it.stableKey) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(layout.recentCount.coerceIn(1, 50))
            .map { it.first }
        val groups = games.groupBy { it.systemId }
        val ordered = when (layout.systemOrder) {
            "alphabetical" -> groups.entries.sortedBy { (systemNames[it.key] ?: it.key).lowercase() }
            "mostGames" -> groups.entries.sortedByDescending { it.value.size }
            else -> groups.entries.sortedBy { systemOrder[it.key] ?: Int.MAX_VALUE }
        }
        val bySystem = ordered.map { (id, list) -> Shelf(id, systemNames[id] ?: id, list) }
        return listOfNotNull(recent.takeIf { it.isNotEmpty() }?.let { Shelf(RECENT_ID, "Recently played", it) }) + bySystem
    }

    // ---- Launching --------------------------------------------------------------------------

    /** A game started from a tile below Home: focus comes back to that tile ([key]) afterwards. */
    fun launchFrom(game: Game, key: String) {
        returnKey = key
        launchGame(game)
    }

    private var launchClear: kotlinx.coroutines.Job? = null

    /** Select → Start over: the open game from the beginning. */
    fun startOver(game: Game) = launchGame(game, startOver = true)

    fun launchGame(game: Game, choice: EmulatorChoice? = null, fromPlay: Boolean = false, startOver: Boolean = false) {
        local.update { it.copy(picker = null) }
        // One launch at a time: a second A while one is starting (or its start is not yet reported) does nothing, and never launches the plain way.
        if (local.value.launching != null || director.busy) return
        local.update { it.copy(launching = game) }
        // Whatever happens, the card is not dimmed for ever.
        launchClear?.cancel()
        launchClear = viewModelScope.launch { delay(LAUNCH_FEEDBACK_MS); local.update { it.copy(launching = null) } }
        // Back into an open game is straight there, with no launch animation.
        val back = !startOver && graph.launcher.continues(game, choice)
        if (back || !startSequence(game, choice, fromPlay, startOver)) launchPlain(game, choice, startOver)
    }

    /** The launch with no animation (going back into a game, Launch animation Off, or no renderer). */
    private fun launchPlain(game: Game, choice: EmulatorChoice?, startOver: Boolean = false) {
        viewModelScope.launch {
            // Off the main thread: some emulators read the ROM file's first line while the launch is built.
            // In flight until reported, with the same 15 s watchdog as the animated path: a second A in the meantime does nothing.
            val flight = director.beginPlainStart()
            val r = try {
                withContext(Dispatchers.IO) { graph.launcher.launch(game, choice, displayId = graph.shared.topDisplayId, startOver = startOver) }
            } catch (e: Throwable) { director.endPlainStart(flight); throw e }
            // A start that timed out and was overtaken by a newer launch reports late: dropped.
            if (!director.endPlainStart(flight)) return@launch
            // A launch that failed frees the card at once; one that worked keeps it dimmed while the emulator opens.
            if (r !is LaunchResult.Launched) { launchClear?.cancel(); local.update { it.copy(launching = null) } }
            onLaunchResult(game, r)
        }
    }

    /**
     * Starts the 3D sequence for [game] when the Launch animation is On or Short and the renderer works. False: the caller
     * launches the plain way. The setting is read once, here.
     */
    private fun startSequence(game: Game, choice: EmulatorChoice?, fromPlay: Boolean, startOver: Boolean): Boolean {
        val mode = graph.effectiveLaunchSetting().mode ?: return false
        val shared = graph.shared
        if (shared.launchRenderer.value is LaunchRendererStatus.Unavailable || !shared.stageUp(LaunchSide.Top)) return false
        val tokens = graph.themes.spec.value.launch
        val pictures = graph.launchPictures
        val key = game.stableKey
        val from = if (fromPlay) null else pictures.start(key)
        val single = shared.companion.value == null || !shared.stageUp(LaunchSide.Bottom)
        val dark = from?.dark ?: pictures.dark
        val params = SceneParams(tokens, mode, LaunchFamily.forSystem(game.systemId, tokens), dark, single, from?.rect)
        val have = if (fromPlay) null else pictures.pictureFor(key)
        val run = LaunchRun(
            id = shared.launch.newId(), gameKey = key, title = game.title, params = params,
            systemColor = graph.themes.spec.value.systemColor(game.systemId).toArgb(),
            cardRadiusDp = from?.radiusWorldDp ?: DEFAULT_CARD_RADIUS_DP,
            card = have?.card, art = have?.art, picturesReady = have != null,
            startedAtMs = LaunchTime.now(), needsBottom = !single,
        )
        val ops = object : LaunchOps {
            // Interruptible, so a stalled read of the ROM ends when the sequence lets go of it.
            override suspend fun prepare() = kotlinx.coroutines.runInterruptible { graph.launcher.prepare(game, choice, startOver) }
            override suspend fun start(ready: EmulatorLauncher.Ready) = graph.launcher.start(ready, shared.topDisplayId, animated = true)
            override fun cue(event: UiEvent) { _events.tryEmit(event) }
            override fun started(result: LaunchResult.Launched) = onLaunchResult(game, result, animated = true)
            override fun refused(result: LaunchResult) { launchClear?.cancel(); onLaunchResult(game, result, animated = true) }
            override fun fallback() = launchPlain(game, choice, startOver)
            override fun finished() { launchClear?.cancel(); local.update { it.copy(launching = null) } }
            override suspend fun pictures(): LaunchPictures.Picture? {
                if (fromPlay) {
                    // A blocking read, awaited so that the director's limit ends the wait at once.
                    // Anything that goes wrong (even running out of memory in a decode) gives the stand-in card, never a crash.
                    val art = try {
                        awaitBlocking(viewModelScope, Dispatchers.IO) { if (graph.artEnabled) kotlinx.coroutines.runBlocking { graph.art.load(game, LAUNCH_PICTURE_MAX_PX) } else null }
                            ?.let { withContext(Dispatchers.Default) { launchBitmap(it) } }
                    } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }
                    return LaunchPictures.Picture(key, null, art)
                }
                // The tile's own picture, a moment: it is taken when the tile is focused.
                while (true) { pictures.pictureFor(key)?.let { return it }; delay(10) }
            }
        }
        return director.begin(run, ops, LaunchDirector::singleWorld)
    }

    /** B during the sequence: turns it back if the click has not happened. True when it did. */
    fun cancelLaunch(): Boolean = director.cancel { _events.tryEmit(it) }

    /** Home stopped (the emulator took the screen, or the screen went off): a sequence that has not clicked is dropped, and none launches a game. */
    fun onHomeStopped() { director.end() }

    /** A 3D view reported its state (see [LaunchSequence]). */
    fun onLaunchViewLost(side: LaunchSide, lost: Boolean) = director.viewLost(side, lost)

    /** [animated]: the 3D sequence is playing, so no launch chime (the hum replaces it) and no error sound (the bump does). */
    internal fun onLaunchResult(game: Game, r: LaunchResult, animated: Boolean = false) {
        when (r) {
            is LaunchResult.Launched -> {
                if (!animated) _events.tryEmit(UiEvent.Launch)
                // A game still open (even this one) ends here; the new one starts.
                graph.shared.endSession()?.let { closeSession(it, System.currentTimeMillis()) }
                graph.shared.startSession(Session(game, r.emulator.name, r.emulator.usesBothScreens, System.currentTimeMillis()))
            }
            is LaunchResult.NotInstalled -> showMessage("${r.emulator.name} isn't installed. Press Y to pick another emulator.", error = !animated)
            is LaunchResult.NoEmulatorForSystem -> showMessage("No emulator is set up for ${r.systemId}.", error = !animated)
            is LaunchResult.NeedsFilePath -> showMessage("${r.emulator.name} needs the ROM on internal storage or an SD card.", error = !animated)
            is LaunchResult.Failed -> showMessage("Couldn't start ${r.emulator?.name ?: "the emulator"}: ${r.reason}", error = !animated)
        }
    }

    fun openPicker(game: Game) {
        if (local.value.launching != null || director.busy) return
        val options = graph.launcher.choicesFor(game.systemId).mapNotNull { c ->
            val def = graph.registry.emulator(c.emulator) ?: return@mapNotNull null
            val label = c.vars["core"]?.let { "${def.name} · $it" } ?: def.name
            EmulatorOption(c, label, graph.launcher.installedTarget(def) != null)
        }
        local.update { it.copy(picker = EmulatorPicker(game, options)) }
    }

    fun dismissPicker() = local.update { it.copy(picker = null) }

    /**
     * Top screen is back in front. Closes a running session, records playtime, rebuilds the
     * "Recently played" shelf and puts focus back on the game that was just played. Also refreshes
     * the library in the background if the last scan is stale.
     */
    fun onReturnedHome() {
        director.end()
        launchClear?.cancel()
        local.update { it.copy(launching = null) }
        // An emulator updated or removed while Wii-S was away no longer has its game open.
        graph.openGames.refresh()
        val ended = graph.shared.endSession()
        if (ended != null) {
            closeSession(ended, System.currentTimeMillis())
            val shelves = buildShelves()
            val shelfId = if (shelves.any { it.id == RECENT_ID }) RECENT_ID else ended.game.systemId
            lastFocused = shelfId to ended.game.uri
            local.update {
                val home = buildHome(
                    it.copy(
                        section = Section.Games,
                        shelves = shelves,
                        focusTarget = FocusTarget(shelfId, ended.game.uri, SystemClock.uptimeMillis()),
                    ),
                )
                // Hero layout: the game just played is now the Jump back in card; inside a system, stay on
                // its tile; started from a tile below Home, back to that tile.
                // A grid opened from the Collections section stays open on that game too, and B from All games goes to its tile.
                val inSystem = (home.view is HomeView.InSystem || home.view is HomeView.InCollection) && home.viewGames.any { g -> g.uri == ended.game.uri }
                val back = returnKey?.takeIf { key -> home.board.tiles.any { boardKey(it.id) == key } }
                home.copy(
                    view = (home.view as? HomeView.InSystem)?.copy(back = null) ?: home.view,
                    heroFocus = HeroFocus(back ?: if (inSystem) gridKey(ended.game) else KEY_HERO, token()),
                    board = home.board.copy(random = games.randomOrNull() ?: home.board.random),
                )
            }
            returnKey = null
            publishHero()
            refreshWeek()
            refreshRecent()
        }
        if (lastScanAt != 0L && SystemClock.elapsedRealtime() - lastScanAt > STALE_SCAN_MS) rescan(silent = true)
    }

    /**
     * Records [s] as played: play time, last played and one line in the session log. A session found
     * in storage after the launcher was killed ([Session.recovered]) can't know when the game really
     * ended, so it counts at most [RECOVERED_SESSION_CAP_MS] (Proposed L3); a session never lost is never capped.
     */
    internal fun closeSession(s: Session, now: Long) {
        val end = if (s.recovered) minOf(now, s.startedAtMillis + RECOVERED_SESSION_CAP_MS) else now
        graph.playtime.record(s.game.stableKey, s.startedAtMillis, end)
        runCatching { graph.sessions.add(Played(s.game.stableKey, s.game.systemId, s.startedAtMillis, end)) }
    }

    /** A message under the Games folder row in Settings; like the message bar's, it goes away by itself. */
    private fun sayGames(text: String) {
        graph.settingsSession.say("games", text)
        viewModelScope.launch {
            delay(MESSAGE_MS)
            if (graph.settingsSession.messages.value["games"] == text) graph.settingsSession.say("games", null)
        }
    }

    private fun showMessage(text: String, error: Boolean = false) {
        if (error) _events.tryEmit(UiEvent.Error)
        local.update { it.copy(message = text) }
        viewModelScope.launch {
            delay(MESSAGE_MS)
            local.update { if (it.message == text) it.copy(message = null) else it }
        }
    }

    private fun rootUri(): Uri? = graph.prefs.getString(KEY_ROOT, null)?.let(Uri::parse)

    private fun token() = SystemClock.uptimeMillis()

    companion object {
        /** How long a message stays: the message bar's, and the one under a Settings row. */
        const val MESSAGE_MS = 5_000L
        /** Said under Games folder while a scan runs (by the row), cleared when it ends. */
        const val LOOKING_MESSAGE = "Looking for new games…"
        const val DROPPED_MESSAGE = "Dropped the games that were kept."
        /** How long a launched game's card stays dimmed if the emulator never takes the screen. */
        const val LAUNCH_FEEDBACK_MS = 4_000L
        /** The card's corner radius (world dp) when the tile's is not known (a launch from the bottom screen's Play button). */
        const val DEFAULT_CARD_RADIUS_DP = 18f
        const val RECOVERED_SESSION_CAP_MS = 4 * 60 * 60_000L
        const val KEY_ROOT = "rom_root"
        const val RECENT_ID = "recent"
        private const val STALE_SCAN_MS = 10 * 60_000L

        /** Home's message when a scan you asked for couldn't read some folders (Proposed M1). */
        fun unreadableMessage(folders: List<String>): String =
            if (folders.size == 1) "Couldn't read the \"${folders[0]}\" folder, so some games may be missing."
            else "Couldn't read ${folders.size} folders, so some games may be missing."

        const val KEY_HERO = "hero"
        const val KEY_EMPTY_BOARD = "board:empty"
        fun sysKey(id: String) = "sys:$id"
        fun pinKey(game: Game) = "pin:${game.uri}"
        fun gridKey(game: Game) = "grid:${game.uri}"
        fun navKey(section: Section) = "nav:${section.name}"
        fun dockKey(slot: Int) = "dock:$slot"
        fun colKey(id: String) = "col:$id"
        /** The "Make your first collection" card. */
        const val KEY_NO_COLLECTIONS = "collections:empty"
        fun boardKey(id: Int) = "board:$id"
        fun cellKey(col: Int, row: Int) = "cell:$col,$row"
    }
}
