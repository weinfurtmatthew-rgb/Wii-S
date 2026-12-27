package app.wiis.launcher

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import app.wiis.emulator.EmulatorDiagnostics
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.LibraryStore
import app.wiis.emulator.OpenGames
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.ArtRepository
import app.wiis.emulator.art.LibretroThumbnails
import app.wiis.emulator.art.LocalArtFolder
import app.wiis.emulator.art.SteamGridDb
import app.wiis.emulator.ra.RaCredentials
import app.wiis.emulator.ra.RaRepository
import app.wiis.emulator.template
import app.wiis.launcher.controller.HOME_MODE_HOLD
import app.wiis.launcher.home.AppRef
import app.wiis.launcher.home.BoardFile
import app.wiis.launcher.home.CollectionsFile
import app.wiis.launcher.home.DockApps
import app.wiis.launcher.home.Pins
import app.wiis.launcher.home.WidgetBinder
import app.wiis.launcher.launch.LaunchPictures
import app.wiis.launcher.launch.LaunchRendererStatus
import app.wiis.launcher.launch.LaunchSequence
import app.wiis.launcher.launch.LaunchSetting
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.sound.SoundEngine
import app.wiis.launcher.stats.SessionLog
import app.wiis.launcher.theme.FontRepository
import app.wiis.launcher.theme.ThemeRepository
import app.wiis.launcher.ui.RemoteImages
import app.wiis.system.AppEntry
import app.wiis.system.AppLaunch
import app.wiis.system.AppRepository
import app.wiis.system.DisplayProbe
import app.wiis.system.SystemStatus
import app.wiis.system.controls.AndroidSystemControls
import app.wiis.system.controls.SystemControls
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WiisApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // A report from the last crash is shown before anything else starts (see CrashScreen).
        if (CrashLog.pending(this) != null) return
        try {
            graph = AppGraph(this)
            graph.apps.start()
            graph.systemStatus.start()
            graph.companionPlacer.start()
            graph.startThemeServices()
        } catch (t: Throwable) {
            CrashLog.record(this, t)
            throw t
        }
    }

    /** False while a crash report is waiting to be seen: the launcher's graph hasn't started. */
    val isRunning: Boolean get() = this::graph.isInitialized
}

val Context.graph: AppGraph get() = (applicationContext as WiisApplication).graph

/**
 * Manual dependency graph. Both display activities run in this one process and read the same
 * instances, which is what keeps the two screens in sync without IPC. A DI framework would add
 * build time and APK size for a dozen singletons; revisit if the graph grows past that.
 */
class AppGraph(val context: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + BackgroundErrors.handler)

    // First thing at start, off the main thread: the temp files a killed write left (they are as big as the file it was writing).
    init {
        scope.launch(Dispatchers.IO) {
            BackgroundErrors.guarded {
                app.wiis.emulator.art.sweepTempFiles(context.filesDir)
                app.wiis.emulator.art.sweepTempFiles(File(context.filesDir, LibraryStore.TEMP_DIR))
                app.wiis.emulator.art.sweepTempFiles(File(context.filesDir, "art"), recursive = true)
            }
        }
    }

    val registry: EmulatorRegistry by lazy {
        EmulatorRegistry.parse(context.assets.open("emulators.json").bufferedReader().use { it.readText() })
    }
    val detector by lazy { SystemDetector(registry) }
    val openGames by lazy { OpenGames(context).also { it.dropOutdated { id -> registry.emulator(id)?.launch?.template() } } }
    val launcher by lazy { EmulatorLauncher(context, registry, openGames) }
    val diagnostics by lazy { EmulatorDiagnostics(context, registry, openGames) }
    val libraryStore by lazy { LibraryStore(File(context.filesDir, "library.json")) }
    val apps = AppRepository(context, scope)

    /** Opens an app from either screen. An emulator opened this way is noted, for the next Continue. */
    fun openApp(app: AppEntry, displayId: Int? = null): AppLaunch {
        openGames.openedAsApp(app.component.packageName)
        return apps.launch(app, displayId)
    }
    val systemStatus = SystemStatus(context)
    val displayProbe by lazy { DisplayProbe(context) }
    /** Wi-Fi, Bluetooth, screen, sound, battery, storage and controllers for Settings (both screens). */
    val systemControls: SystemControls by lazy { AndroidSystemControls(context, scope) }
    val prefs by lazy { context.getSharedPreferences("wiis", Context.MODE_PRIVATE) }

    val shared = SharedState(SessionStore(context.getSharedPreferences("wiis_session", Context.MODE_PRIVATE)))
    val playtime by lazy { PlaytimeStore(prefs) }
    val perf = PerfMonitor()
    val companionPlacer by lazy { app.wiis.launcher.companion.CompanionPlacer(context, shared) { bottomMethod.value == "window" } }

    val themes = ThemeRepository(context)
    val fonts = FontRepository(context, scope, themes.spec.value.type)
    /** Built on first use (it reads prefs and the sounds folder), which is the theme service, off the main thread. */
    val sounds by lazy { SoundEngine(context, scope) }
    val art by lazy { ArtRepository(context, registry, scope).also { configureArt(it) } }

    /** Every theme change fetches its fonts and rebuilds its sounds. */
    fun startThemeServices() {
        scope.launch {
            themes.spec.collect { spec ->
                // One failure (a full disk, a bad sound) must not end the collection for good.
                BackgroundErrors.guarded { fonts.ensure(spec.type) }
                BackgroundErrors.guarded { sounds.apply(spec.sounds) }
            }
        }
    }

    // ---- Play sessions, RetroAchievements, web images ----

    val sessions by lazy { SessionLog(File(context.filesDir, "sessions.tsv")) }
    val remoteImages by lazy { RemoteImages(File(context.cacheDir, "remote")) }
    val ra by lazy { RaRepository(context.contentResolver, registry, File(context.filesDir, "ra"), { raCredentials }) }

    /** Kept apart from other settings so it never leaves the device (see res/xml/data_extraction_rules.xml). */
    private val secrets by lazy { context.getSharedPreferences("wiis_secrets", Context.MODE_PRIVATE) }

    var raCredentials: RaCredentials?
        get() {
            val user = secrets.getString("ra_user", null)
            val key = secrets.getString("ra_key", null)
            return if (user.isNullOrBlank() || key.isNullOrBlank()) null else RaCredentials(user.trim(), key.trim())
        }
        set(value) {
            secrets.edit {
                if (value == null) { remove("ra_user"); remove("ra_key") } else { putString("ra_user", value.user.trim()); putString("ra_key", value.key.trim()) }
            }
            ra.clearProgress()
        }

    // ---- Appearance (device-level): "theme" (as the theme says), "system", "light" or "dark" ----

    // ---- Bottom screen method: "window" (a presentation owned by Home) or "app" (an activity) ----

    private val _bottomMethod = MutableStateFlow(prefs.getString("bottom_method", "window") ?: "window")
    val bottomMethod: StateFlow<String> = _bottomMethod.asStateFlow()

    fun setBottomMethod(value: String) {
        prefs.edit { putString("bottom_method", value) }
        _bottomMethod.value = value
    }

    // ---- Controller Home button: "hold" or "press" goes Home (see HomeButtonService) ----

    private val _homeButtonMode = MutableStateFlow(prefs.getString("home_button_mode", HOME_MODE_HOLD) ?: HOME_MODE_HOLD)
    val homeButtonMode: StateFlow<String> = _homeButtonMode.asStateFlow()

    fun setHomeButtonMode(value: String) {
        prefs.edit { putString("home_button_mode", value) }
        _homeButtonMode.value = value
    }

    // ---- Launch animation: "on", "short", "off"; null until chosen (then Android's "remove animations" counts as Off) ----

    private val _launchAnimation = MutableStateFlow<String?>(prefs.getString("launch_anim", null)?.takeIf { LaunchSetting.of(it) != null })
    val launchAnimation: StateFlow<String?> = _launchAnimation.asStateFlow()

    fun setLaunchAnimation(value: String) {
        if (LaunchSetting.of(value) == null) return
        prefs.edit { putString("launch_anim", value) }
        _launchAnimation.value = value
        // Nothing is kept while Off.
        if (LaunchSetting.of(value) == LaunchSetting.Off) {
            launchPictures.clear()
            // Turning it Off and On again asks the device again: one failed EGL probe is not final for the process.
            shared.resetLaunchRenderer()
        }
    }

    /** What a launch does now. Read once when A is pressed. */
    fun effectiveLaunchSetting(): LaunchSetting = LaunchSetting.effective(_launchAnimation.value, themes.systemAnimationsOff)

    /**
     * Asks the device, on the main thread, whether a 3D view could get an EGL config and context; throws when not. A test swaps it
     * (Robolectric has no EGL).
     */
    @Volatile var launchEglProbe: () -> Unit = { app.wiis.launcher.launch.LaunchEglProbe.check() }

    /** A window's renderer says how it started (or why it could not): Settings › Report shows it. */
    fun reportLaunchRenderer(status: LaunchRendererStatus) = shared.setLaunchRenderer(status)

    /** The pictures kept for the focused tile (see [LaunchPictures]). */
    val launchPictures = LaunchPictures().also { pictures ->
        pictures.wanted = { effectiveLaunchSetting() != LaunchSetting.Off && shared.launchRenderer.value !is LaunchRendererStatus.Unavailable }
    }

    private val _bottomShown by lazy { MutableStateFlow(!CrashLog.bottomScreenPaused(context)) }

    /** Settings › Bottom screen › Show the bottom screen (false also while the crash report's "Start with the top screen only" lasts). */
    val bottomShown: StateFlow<Boolean> get() = _bottomShown

    /** Shows or hides the bottom screen; showing it also undoes the crash report's "Start with the top screen only". */
    fun setBottomShown(shown: Boolean, from: Context? = null) {
        CrashLog.setBottomScreenShown(context, shown)
        _bottomShown.value = shown
        if (shown) runCatching { companionPlacer.ensurePlaced(force = true, from = from) }
    }

    /** Settings' memory for this session: each card's last row, messages, the report. */
    val settingsSession by lazy { app.wiis.launcher.settings.SettingsSession() }

    private val _appearance = MutableStateFlow(prefs.getString("appearance", "theme") ?: "theme")
    val appearance: StateFlow<String> = _appearance.asStateFlow()

    fun setAppearance(value: String) {
        prefs.edit { putString("appearance", value) }
        _appearance.value = value
    }

    // ---- Box art settings (device-level, not part of the theme) ----

    private val _artEnabled by lazy { MutableStateFlow(prefs.getBoolean("art_enabled", true)) }

    /** Box art on or off; off also hides the art already fetched (see GraphImageSource). */
    val artEnabledFlow: StateFlow<Boolean> get() = _artEnabled

    var artEnabled: Boolean
        get() = _artEnabled.value
        set(value) { prefs.edit { putBoolean("art_enabled", value) }; _artEnabled.value = value; configureArt(art) }

    var artLibretro: Boolean
        get() = prefs.getBoolean("art_libretro", true)
        set(value) { prefs.edit { putBoolean("art_libretro", value) }; configureArt(art) }

    /**
     * SteamGridDB's API key: kept with the other secrets (never backed up) and only ever sent to
     * steamgriddb.com. Null when not set.
     */
    var steamGridKey: String?
        get() = secrets.getString("sgdb_key", null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            secrets.edit { if (value.isNullOrBlank()) remove("sgdb_key") else putString("sgdb_key", value.trim()) }
            configureArt(art)
            art.clearMisses()
        }

    /** The SteamGridDB source itself (the key is read when it is asked, so a new key works at once). */
    val steamGrid by lazy { SteamGridDb(key = { steamGridKey }) }

    var artFolder: Uri?
        get() = prefs.getString("art_folder", null)?.let(Uri::parse)
        set(value) {
            prefs.edit { if (value == null) remove("art_folder") else putString("art_folder", value.toString()) }
            configureArt(art)
            art.clearMisses()
        }

    private fun configureArt(repo: ArtRepository) {
        repo.providers = if (!artEnabled) emptyList() else buildList {
            artFolder?.let { add(LocalArtFolder(context.contentResolver, it)) }
            if (artLibretro) add(LibretroThumbnails())
            // Third: SteamGridDB fills the gaps (Switch, Steam, names libretro doesn't know) once you add your key.
            if (steamGridKey != null) add(steamGrid)
        }
    }

    fun currentGames(): List<Game> = libraryStore.load()?.games.orEmpty()

    // ---- Dock apps (device-level: which apps you put there is yours, not the theme's) ----

    private val dockSaved = MutableStateFlow(DockApps.decode(prefs.getString(KEY_DOCK, null)))
    private val dockCount = themes.spec.map { maxOf(it.nav.apps, it.companion.dockApps).coerceIn(0, 12) }.distinctUntilChanged()
    private val emulatorPackages by lazy { registry.emulators.flatMap { e -> e.targets.map { it.`package` } }.toSet() }

    /** The apps in both docks (top-screen navigation and bottom screen), in slot order. */
    val dock: StateFlow<List<AppEntry>> = combine(apps.apps, dockSaved, dockCount) { installed, saved, count ->
        val chosen = DockApps.select(installed.map { it.ref() }, saved, count, defaultBrowser = defaultBrowser(), exclude = emulatorPackages)
        val byKey = installed.associateBy { it.key }
        chosen.mapNotNull { byKey[it.key] }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun setDockApp(slot: Int, app: AppEntry) {
        val count = maxOf(themes.spec.value.nav.apps, themes.spec.value.companion.dockApps).coerceIn(0, 12)
        val keys = DockApps.choose(dock.value.map { it.ref() }, slot, app.ref(), count)
        prefs.edit { putString(KEY_DOCK, DockApps.encode(keys)) }
        dockSaved.value = keys
    }

    // ---- Pinned games (device-level: the Home screen's bottom row, X to pin or unpin) ----

    // Play time and pins saved under a game's old document URI move to its stable key before anything reads them.
    init { KeyMigration.migratePrefs(prefs) }

    private val _pins = MutableStateFlow(Pins.decode(prefs.getString(KEY_PINS, null)))

    /** Pinned games' stable keys, newest first. */
    val pins: StateFlow<List<String>> = _pins.asStateFlow()

    /** Pins the game with stable key [key], or unpins it if it was pinned. True if it is pinned now. */
    fun togglePin(key: String): Boolean {
        val next = Pins.toggle(_pins.value, key)
        prefs.edit { putString(KEY_PINS, Pins.encode(next)) }
        _pins.value = next
        return key in next
    }

    /** Reads [file]; one that exists but won't parse is kept as `<name>.bad` (not silently lost) and null comes back. */
    private fun <T> loadJsonFile(file: File, serializer: kotlinx.serialization.KSerializer<T>): T? {
        if (!file.exists()) return null
        return try {
            collectionsJson.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            runCatching { file.copyTo(File(file.parentFile, file.name + ".bad"), overwrite = true) }
            null
        }
    }

    /** Reads and writes in order on one IO thread: to .tmp, then renamed into place, never on the main thread. */
    private val writer = Dispatchers.IO.limitedParallelism(1)

    /**
     * A JSON file behind a StateFlow. It starts as [default] and the file is read on the IO thread
     * (not in Application.onCreate); [loaded] turns true once it is in. An edit made before that
     * waits its turn on the same thread, so it applies to what the file held and the file is never
     * written from the defaults. Every write saves the newest value, so the last edit always wins.
     */
    private inner class JsonState<T : Any>(
        private val file: File,
        private val serializer: kotlinx.serialization.KSerializer<T>,
        default: T,
        /** Brings what an older version saved up to date, right after it is read. Written back, with the original kept, only when it changed anything. */
        private val migrate: ((T) -> T)? = null,
    ) {
        private val _state = MutableStateFlow(default)
        val state: StateFlow<T> = _state.asStateFlow()
        private val _loaded = MutableStateFlow(false)
        val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

        init {
            scope.launch(writer) {
                try {
                    loadJsonFile(file, serializer)?.let { read ->
                        val current = migrate?.invoke(read) ?: read
                        if (current != read) {
                            KeyMigration.backupOriginal(file)
                            // A save that fails (a full disk) is tried again at the next start; the data in memory is right.
                            runCatching { app.wiis.emulator.art.writeAtomically(file, collectionsJson.encodeToString(serializer, current).toByteArray()) }
                        }
                        _state.value = current
                    }
                } finally {
                    _loaded.value = true
                }
            }
        }

        fun edit(change: (T) -> T) {
            if (_loaded.value) apply(change) else scope.launch(writer) { apply(change) }
        }

        private fun apply(change: (T) -> T) {
            val changed = synchronized(this) {
                val next = change(_state.value)
                (next != _state.value).also { if (it) _state.value = next }
            }
            if (!changed) return
            scope.launch(writer) {
                val text = collectionsJson.encodeToString(serializer, _state.value)
                runCatching { app.wiis.emulator.art.writeAtomically(file, text.toByteArray()) }
            }
        }
    }

    // ---- Collections (device-level: the series you kept, renamed or hid, and your own) ----

    private val collectionsJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val collectionsState = JsonState(File(context.filesDir, "collections.json"), CollectionsFile.serializer(), CollectionsFile(), KeyMigration::rekeyCollections)

    /** What you did with collections; the series themselves are found in the library's titles. */
    val collections: StateFlow<CollectionsFile> = collectionsState.state

    fun editCollections(change: (CollectionsFile) -> CollectionsFile) = collectionsState.edit(change)

    // ---- The page below Home (device-level: your tiles and where they are) ----

    private val boardState = JsonState(File(context.filesDir, "board.json"), BoardFile.serializer(), BoardFile(), KeyMigration::rekeyBoard)

    /** The tiles below Home, in their saved order (see Board). Empty and not yet seeded on a first start. */
    val board: StateFlow<BoardFile> = boardState.state

    /** False until board.json has been read: the page must not be seeded or rewritten from the empty start. */
    val boardLoaded: StateFlow<Boolean> = boardState.loaded

    fun editBoard(change: (BoardFile) -> BoardFile) = boardState.edit(change)

    // ---- Widgets (device-level: your HTML widgets folder, and the Android widgets on the page) ----

    private val _widgetsFolder = MutableStateFlow(prefs.getString("widgets_folder", null)?.let(Uri::parse))

    /** The folder your HTML widgets are in (read-only access, chosen in Wii-S settings → Widgets). */
    val widgetsFolderFlow: StateFlow<Uri?> = _widgetsFolder.asStateFlow()
    var widgetsFolder: Uri?
        get() = _widgetsFolder.value
        set(value) {
            prefs.edit { if (value == null) remove("widgets_folder") else putString("widgets_folder", value.toString()) }
            _widgetsFolder.value = value
        }

    val widgetManager: android.appwidget.AppWidgetManager by lazy { android.appwidget.AppWidgetManager.getInstance(context) }

    /** Wii-S's host for Android widgets; it listens while Home is on screen. */
    val widgetHost: android.appwidget.AppWidgetHost by lazy { android.appwidget.AppWidgetHost(context, WidgetBinder.HOST_ID) }
    val widgetBinder by lazy { WidgetBinder(this) }

    /** Emulator apps (their packages), which Apps and the dock leave to the emulator picker. */
    val emulatorPackageSet: Set<String> get() = emulatorPackages

    private fun defaultBrowser(): String? = runCatching {
        context.packageManager
            .resolveActivity(Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeIf { it != "android" }
    }.getOrNull()

    private fun AppEntry.ref() = AppRef(key, component.packageName, label)

    private companion object {
        const val KEY_DOCK = "dock_apps"
        const val KEY_PINS = "pinned_games"
    }
}

/** What the top screen is pointing at, as seen by the bottom screen. */
sealed interface Focus {
    data object None : Focus
    data class OnGame(val game: Game) : Focus
    data class OnApp(val app: AppEntry) : Focus
    data class OnSystem(val id: String, val name: String, val count: Int) : Focus
    data class OnCollection(val id: String, val name: String, val games: List<Game>) : Focus
}

/** A game being played. [recovered]: found in storage after the launcher was killed, so its end time isn't known. */
data class Session(val game: Game, val emulatorName: String, val usesBothScreens: Boolean, val startedAtMillis: Long, val recovered: Boolean = false)

data class CompanionStatus(val displayId: Int, val mode: String, val sinceMillis: Long)

class SharedState(private val sessionStore: SessionStore? = null) {
    /** The display Home (the top screen) is on: games and apps launch there, whichever screen asked. */
    @Volatile var topDisplayId: Int = android.view.Display.DEFAULT_DISPLAY

    /** Home is resumed on the top screen (the controller Home button then does nothing of its own). */
    @Volatile var homeInFront: Boolean = false

    private val _focus = MutableStateFlow<Focus>(Focus.None)
    val focus: StateFlow<Focus> = _focus.asStateFlow()

    private val _session = MutableStateFlow<Session?>(sessionStore?.load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _companion = MutableStateFlow<CompanionStatus?>(null)
    val companion: StateFlow<CompanionStatus?> = _companion.asStateFlow()

    /** The Jump back in game, for the bottom screen's artDock layout when nothing else is highlighted. */
    private val _hero = MutableStateFlow<Game?>(null)
    val hero: StateFlow<Game?> = _hero.asStateFlow()
    fun setHero(game: Game?) { _hero.value = game }

    /** The bottom screen asks the top screen to open a System page ("ra": RetroAchievements). */
    private val _openSystemPage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openSystemPage: SharedFlow<String> = _openSystemPage.asSharedFlow()
    fun requestSystemPage(page: String) { _openSystemPage.tryEmit(page) }

    /** Settings › Games folder › Look for new games: the view model rescans the ROM folder. */
    private val _rescans = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val rescans: SharedFlow<Unit> = _rescans.asSharedFlow()
    fun requestRescan() { _rescans.tryEmit(Unit) }

    /** Settings › Games folder › Drop them: the view model removes the games kept from folders that couldn't be read. */
    private val _dropKept = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val dropKept: SharedFlow<Unit> = _dropKept.asSharedFlow()
    fun requestDropKept() { _dropKept.tryEmit(Unit) }

    /** The bottom screen's Play button: the top screen's view model launches the game the same way its own tiles do. */
    private val _launches = MutableSharedFlow<Game>(extraBufferCapacity = 1)
    val launches: SharedFlow<Game> = _launches.asSharedFlow()
    fun requestLaunch(game: Game) { _launches.tryEmit(game) }

    /** The bottom screen's Pin button: the view model toggles the pin and refreshes the top screen's row. */
    private val _pinToggles = MutableSharedFlow<Game>(extraBufferCapacity = 1)
    val pinToggles: SharedFlow<Game> = _pinToggles.asSharedFlow()
    fun requestTogglePin(game: Game) { _pinToggles.tryEmit(game) }

    /** A message for the top screen's message bar, from somewhere that has none of its own (the bottom screen's dock). */
    private val _messages = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 4)
    val messages: SharedFlow<Pair<String, Boolean>> = _messages.asSharedFlow()
    fun say(text: String, error: Boolean = false) { _messages.tryEmit(text to error) }

    /** The bottom screen's app-drawer button asks the top screen to show Apps. */
    private val _openApps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openApps: SharedFlow<Unit> = _openApps.asSharedFlow()
    fun requestApps() { _openApps.tryEmit(Unit) }

    /** Where Settings is on both screens; null: closed (see SettingsRoute). */
    private val _settings = MutableStateFlow<SettingsRoute?>(null)
    val settings: StateFlow<SettingsRoute?> = _settings.asStateFlow()
    fun openSettings(route: SettingsRoute = SettingsRoute()) {
        // A field left over from earlier must not follow Settings into its next opening.
        if (route.popup !is app.wiis.launcher.settings.SettingsPopup.Text) _text.value = null
        _settings.value = route
    }
    fun moveSettings(change: (SettingsRoute) -> SettingsRoute) {
        _settings.update { it?.let(change) }
        // Leaving the Text popup (a bottom-screen tap, B, a new page) closes the keyboard with it.
        if (_settings.value?.popup !is app.wiis.launcher.settings.SettingsPopup.Text) _text.value = null
    }
    fun closeSettings() { _settings.value = null; _text.value = null; _pendingCommands.value = emptyList() }

    /** The text field being typed into on either screen (the bottom screen's keyboard types here). */
    private val _text = MutableStateFlow<TextEntry?>(null)
    val text: StateFlow<TextEntry?> = _text.asStateFlow()
    fun setText(entry: TextEntry?) {
        _text.value = entry
        // Cancel on the bottom keyboard: no field means no Text popup either.
        if (entry == null) _settings.update { r -> if (r?.popup is app.wiis.launcher.settings.SettingsPopup.Text) r.copy(popup = null) else r }
    }
    fun editText(change: (TextEntry) -> TextEntry) = _text.update { it?.let(change) }

    /** What the bottom screen asks the top screen to do for Settings (Android screens, permissions, pickers). */
    private val _pendingCommands = MutableStateFlow<List<SettingsCommand>>(emptyList())

    /**
     * Commands waiting for the top screen's Settings. They stay here until it takes them, so one
     * sent while Settings is still opening (or between two of its compositions) is not lost. In
     * memory only: a Wi-Fi password inside one is never saved.
     */
    val pendingSettingsCommands: StateFlow<List<SettingsCommand>> = _pendingCommands.asStateFlow()
    fun sendSettingsCommand(command: SettingsCommand) { _pendingCommands.update { it + command } }

    /** Takes (and clears) every waiting command, oldest first. */
    fun takeSettingsCommands(): List<SettingsCommand> {
        while (true) {
            val current = _pendingCommands.value
            if (current.isEmpty()) return current
            if (_pendingCommands.compareAndSet(current, emptyList())) return current
        }
    }

    /** The one launch sequence both windows draw (see [LaunchSequence]); idle most of the time. */
    val launch = LaunchSequence()

    private val stages = MutableStateFlow(emptyMap<app.wiis.launcher.launch.LaunchSide, Int>())

    /** A 3D stage (one per window) is composed and has a view; a sequence needs the top one. */
    fun stageUp(side: app.wiis.launcher.launch.LaunchSide): Boolean = (stages.value[side] ?: 0) > 0
    /** A window can hold two stages at once (the secondary Home and the presentation shown over it): they are counted, so one leaving keeps the side up. */
    fun setStage(side: app.wiis.launcher.launch.LaunchSide, up: Boolean) {
        stages.update { m -> val n = maxOf(0, (m[side] ?: 0) + if (up) 1 else -1); if (n == 0) m - side else m + (side to n) }
    }

    /** Whether the 3D renderer works in this process, as the windows found out; Settings › Report says. */
    private val _launchRenderer = MutableStateFlow<LaunchRendererStatus>(LaunchRendererStatus.Unknown)
    val launchRenderer: StateFlow<LaunchRendererStatus> = _launchRenderer.asStateFlow()
    fun setLaunchRenderer(status: LaunchRendererStatus) {
        // A failure sticks until the animation is turned Off (see resetLaunchRenderer); a success never undoes it.
        _launchRenderer.update { if (it is LaunchRendererStatus.Unavailable) it else status }
    }

    /** The animation was turned Off: a failure found earlier is forgotten, so the next On looks again. */
    fun resetLaunchRenderer() { _launchRenderer.value = LaunchRendererStatus.Unknown; launch.resetVerdicts() }

    fun setFocus(f: Focus) { _focus.value = f }
    fun startSession(s: Session) { sessionStore?.save(s); _session.value = s }
    fun endSession(): Session? = _session.value.also { _session.value = null; sessionStore?.clear() }
    fun companionAttached(s: CompanionStatus?) { _companion.value = s }
}

/** Play time and last played per game, by [app.wiis.emulator.Game.stableKey]. */
class PlaytimeStore(private val prefs: android.content.SharedPreferences) {
    fun totalMillis(gameKey: String): Long = prefs.getLong("pt:$gameKey", 0L)
    fun lastPlayed(gameKey: String): Long = prefs.getLong("lp:$gameKey", 0L)

    fun record(gameKey: String, startedAt: Long, endedAt: Long) {
        val duration = (endedAt - startedAt).coerceAtLeast(0)
        prefs.edit {
            putLong("pt:$gameKey", totalMillis(gameKey) + duration)
            putLong("lp:$gameKey", endedAt)
        }
    }
}

/** What to tell the user when an app didn't start (Proposed M4); null when it started. */
fun AppLaunch.failureText(app: AppEntry): String? = when (this) {
    AppLaunch.Started -> null
    AppLaunch.NotFound -> "${app.label} isn't installed any more."
    AppLaunch.Refused -> "Android wouldn't open ${app.label}."
}

fun formatPlaytime(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "under a minute"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
