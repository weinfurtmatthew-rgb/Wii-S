package app.wiis.launcher.screenshots

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Process
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.mix
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.Focus
import app.wiis.launcher.companion.ArtDockScreen
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeModel
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingChips
import app.wiis.launcher.settings.controls.SettingChoiceRow
import app.wiis.launcher.settings.controls.SettingFact
import app.wiis.launcher.settings.controls.SettingSlider
import app.wiis.launcher.settings.controls.SettingSwitch
import app.wiis.launcher.settings.keyboard.KeyboardPanel
import app.wiis.launcher.settings.keyboard.KeyboardState
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.Access
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * The shared Settings controls, the quick panel (top, hold Start), the bottom screen's Quick page,
 * its keyboard and the artDock layout's quick settings, at the Thor's sizes. Run with -Pscreenshots.
 * Every device value comes from a PreviewSystemControls (LocalSystemControls) and every Wii-S
 * preference from a PreviewSettingsHost (LocalSettingsHost), so nothing needs the app's graph.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = TOP, application = Application::class)
class QuickScreenshots {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    // ---- The controls ----------------------------------------------------------------------------

    @Test fun controlsTop() = gallery("quick-01-controls-top", dark = false)

    @Test fun controlsTopDark() = gallery("quick-02-controls-top-dark", dark = true)

    @Config(qualifiers = BOTTOM)
    @Test fun controlsTouch() = touchGallery("quick-03-controls-touch", dark = false)

    @Config(qualifiers = BOTTOM)
    @Test fun controlsTouchDark() = touchGallery("quick-04-controls-touch-dark", dark = true)

    /** Two columns on a glass card: the focused slider at the top of the right one (Left/Right change it). */
    private fun gallery(name: String, dark: Boolean) {
        val focus = FocusRequester()
        render(dark, keyboard = true) {
            LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
            val style = LocalWiis.current
            Box(Modifier.fillMaxSize().wiisBackground(style).padding(24.dp)) {
                Row(Modifier.glassBox(style, RoundedCornerShape(24.dp)).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.width(370.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingSwitch("Auto-brightness", on = true, onChange = {})
                        SettingSwitch("Menu sounds", on = false, onChange = {}, icon = "music")
                        SettingChoiceRow("Screen off after", "2 min", {})
                        SettingChoiceRow("Date, time & time zone", "Android", {}, handsOff = true)
                        SettingButton("Choose a network", {}, primary = true)
                        SettingButton("Wi-Fi on/off…", {}, handsOff = true)
                    }
                    Column(Modifier.width(330.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingSlider("Brightness", 0.62f, {}, "62%", Modifier.focusRequester(focus), icon = "display")
                        SettingSlider("Volume", 0.6f, {}, "60%", icon = "sound")
                        SettingSlider("Disabled", 0.3f, {}, "30%", enabled = false)
                        SettingChips(listOf("12" to "12-hour", "24" to "24-hour", "android" to "Android"), "24", {})
                        SettingFact("Signal", "Excellent · 5 GHz")
                        SettingFact("IP address", "192.168.1.23")
                        SettingSwitch("Can't change", on = true, onChange = {}, enabled = false)
                    }
                }
            }
        }
        shot(name)
    }

    private fun touchGallery(name: String, dark: Boolean) {
        render(dark) {
            val style = LocalWiis.current
            CompositionLocalProvider(LocalTouchScreen provides true) {
                Box(Modifier.fillMaxSize().wiisBackground(style).padding(16.dp)) {
                    Column(Modifier.glassBox(style, RoundedCornerShape(24.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSlider("Brightness", 0.62f, {}, "62%", icon = "display")
                        SettingSwitch("Auto-brightness", on = true, onChange = {})
                        SettingChoiceRow("Screen off after", "2 min", {})
                        SettingChips(listOf("12" to "12-hour", "24" to "24-hour", "android" to "Android"), "24", {})
                        SettingFact("Signal", "Excellent · 5 GHz")
                        SettingButton("Choose a network", {}, primary = true)
                        SettingButton("More volume…", {}, handsOff = true)
                    }
                }
            }
        }
        shot(name)
    }

    // ---- The quick panel (top) ------------------------------------------------------------------

    @Test fun panel() {
        homeWithPanel(dark = false)
        shot("quick-05-panel")
    }

    @Test fun panelDark() {
        homeWithPanel(dark = true, host = PreviewSettingsHost(appearance = "dark", muted = true))
        shot("quick-06-panel-dark")
    }

    /** Without "Modify system settings": Brightness asks to allow it (Android's page). */
    @Test fun panelNoAccess() {
        homeWithPanel(dark = false, controls = PreviewSystemControls(access = Access(nearby = false, writeSettings = false, home = true)))
        shot("quick-07-panel-no-access")
    }

    /**
     * Hold Start: the panel opens with Brightness focused; Right and Left change it 5% a press
     * (focus stays on it); Down, Right turns the volume up; Up past the top stays inside; A on
     * Light/Dark cycles it; B closes the panel.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test fun panelWithTheController() {
        val controls = PreviewSystemControls()
        val host = PreviewSettingsHost()
        val opened = mutableListOf<SettingsRoute>()
        homeWithPanel(dark = false, controls = controls, host = host, opened = opened)
        compose.onNodeWithText("All settings").assertExists()
        fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle(5) }
        fun near(a: Float, b: Float) = abs(a - b) < 0.001f
        check(near(controls.screen.value.brightness, 0.62f))
        press(Key.DirectionRight)
        check(near(controls.screen.value.brightness, 0.65f)) { "right: ${controls.screen.value.brightness}" }
        press(Key.DirectionRight)
        check(near(controls.screen.value.brightness, 0.70f)) { "right twice: ${controls.screen.value.brightness}" }
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        check(near(controls.screen.value.brightness, 0.55f)) { "left: ${controls.screen.value.brightness}" }
        shot("quick-08-panel-brightness")
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        check(near(controls.screen.value.brightness, 0.60f)) { "up stays on brightness: ${controls.screen.value.brightness}" }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        check(controls.sound.value.volume == 10) { "volume: ${controls.sound.value.volume}" }
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.ButtonA)
        check(host.appearance.value == "light") { "light/dark: ${host.appearance.value}" }
        press(Key.DirectionDown)
        press(Key.ButtonA)
        check(host.soundsMuted.value) { "menu sounds" }
        shot("quick-09-panel-moved")
        press(Key.ButtonB)
        settle()
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(opened.isEmpty()) { "opened $opened" }
    }

    /** Tapping the status pill at the top right opens the quick panel (it balloons out of the pill), like holding Start. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun tapPillOpensPanel() {
        var state by mutableStateOf(home())
        val actions = object : HeroActions by NoActions {
            override fun focusApplied() { state = state.copy(heroFocus = null) }
        }
        render(dark = false, keyboard = true) {
            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
        }
        compose.onNodeWithText("All settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Quick settings").assertHasClickAction().performClick()
        settle()
        compose.onNodeWithText("All settings").assertExists()
        shot("quick-20-opened-from-pill")
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        compose.onNodeWithText("All settings").assertDoesNotExist()
    }

    /** A on Wi-Fi: the panel closes and Settings opens at Wi-Fi's networks. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun panelOpensSettings() {
        val opened = mutableListOf<SettingsRoute>()
        homeWithPanel(dark = false, opened = opened)
        repeat(2) { compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }; settle(5) }
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        check(opened == listOf(SettingsRoute("thor", "wifi", page = "networks"))) { "opened $opened" }
        compose.onNodeWithText("All settings").assertDoesNotExist()
    }

    /** Home with the quick panel open, opened the way a player does: Start held for motion.holdMs. */
    @OptIn(ExperimentalTestApi::class)
    private fun homeWithPanel(
        dark: Boolean,
        controls: PreviewSystemControls = PreviewSystemControls(),
        host: PreviewSettingsHost = PreviewSettingsHost(),
        opened: MutableList<SettingsRoute> = mutableListOf(),
    ) {
        var state by mutableStateOf(home())
        val actions = object : HeroActions by NoActions {
            override fun focusApplied() { state = state.copy(heroFocus = null) }
            override fun openSettingsAt(route: SettingsRoute) { opened += route }
        }
        render(dark, keyboard = true, controls = controls, host = host) {
            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
        }
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
        compose.mainClock.advanceTimeBy(spec.motion.holdMs + 100L)
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonStart) }
        settle()
    }

    // ---- The bottom screen ------------------------------------------------------------------------

    @Config(qualifiers = BOTTOM)
    @Test fun quickPage() = bottomPage("quick-10-page", dark = false)

    @Config(qualifiers = BOTTOM)
    @Test fun quickPageDark() = bottomPage("quick-11-page-dark", dark = true, host = PreviewSettingsHost(muted = true))

    /** No permissions yet, in airplane mode, charging. */
    @Config(qualifiers = BOTTOM)
    @Test fun quickPageNoAccess() = bottomPage(
        "quick-12-page-no-access", dark = false,
        controls = PreviewSystemControls(
            wifi = app.wiis.system.controls.WifiState(enabled = false, airplane = true),
            power = app.wiis.system.controls.PowerState(percent = 41, charging = true, temperatureC = 35.2f, fullInMinutes = 55),
            access = Access(nearby = false, writeSettings = false),
        ),
    )

    /** Taps: Menu sounds toggles; Wi-Fi opens Settings at its networks; Airplane opens Settings at Wi-Fi then Android's Internet panel. */
    @Config(qualifiers = BOTTOM)
    @Test fun quickPageTaps() {
        val host = PreviewSettingsHost()
        bottomPage(null, dark = false, host = host)
        compose.onNodeWithText("Menu sounds").performClick()
        settle(5)
        check(host.soundsMuted.value)
        compose.onNodeWithText("Wi-Fi").performClick()
        compose.onNodeWithText("Airplane mode").performClick()
        compose.onNodeWithText("All settings").performClick()
        settle(5)
        check(host.opened == listOf(SettingsRoute("thor", "wifi", page = "networks"), SettingsRoute("thor", "wifi"), SettingsRoute())) { "opened ${host.opened}" }
        check(host.commands == listOf(SettingsCommand.OpenAndroid(AndroidScreen.InternetPanel))) { "commands ${host.commands}" }
    }

    private fun bottomPage(name: String?, dark: Boolean, controls: PreviewSystemControls = PreviewSystemControls(), host: PreviewSettingsHost = PreviewSettingsHost()) {
        val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick)
        render(dark, controls = controls, host = host) {
            Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                val state = rememberPagerState(initialPage = 3) { pages.size }
                CompanionPager(pages, state, showClock = true) { p -> if (p == CompanionPage.Quick) app.wiis.launcher.settings.quick.QuickPage() }
            }
        }
        name?.let(::shot)
    }

    /** The new look, acceptance check 6: the Quick page's card shadows spill past the page's sides, not cut at its edge. */
    @Config(qualifiers = BOTTOM)
    @Test fun `quick page card shadows are not cut at the sides`() {
        bottomPage(null, dark = false)
        val file = File.createTempFile("quick", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val shot = android.graphics.BitmapFactory.decodeFile(file.path)
        val y = compose.onNodeWithText("Wi-Fi").fetchSemanticsNode().boundsInRoot.center.y.toInt()
        // The cards start 16 dp (32 px) in; just outside, the background is darkened by their shadow.
        val beside = android.graphics.Color.red(shot.getPixel(29, y))
        val away = android.graphics.Color.red(shot.getPixel(6, y))
        assertTrue("no shadow beside the Wi-Fi card: $beside against $away further out", away - beside >= 4)
    }

    // ---- The keyboard -------------------------------------------------------------------------

    @Config(qualifiers = BOTTOM)
    @Test fun keyboard() = keyboardShot("quick-13-keyboard", TextEntry("name", "Collection name", "Favourites", action = "Save"))

    @Config(qualifiers = BOTTOM)
    @Test fun keyboardShifted() = keyboardShot("quick-14-keyboard-shifted", TextEntry("name", "Collection name", "", action = "Save"), KeyboardState().tapShift(0))

    @Config(qualifiers = BOTTOM)
    @Test fun keyboardLocked() = keyboardShot("quick-15-keyboard-locked", TextEntry("key", "SteamGridDB key", "ABC", action = "Save and test"), KeyboardState().tapShift(0).tapShift(10))

    @Config(qualifiers = BOTTOM)
    @Test fun keyboardSymbols() = keyboardShot("quick-16-keyboard-symbols", TextEntry("pw", "Password for Home-5G", "hunter2", masked = true, action = "Join"), KeyboardState().togglePage())

    @Config(qualifiers = BOTTOM)
    @Test fun keyboardMasked() = keyboardShot("quick-17-keyboard-masked", TextEntry("pw", "Password for Home-5G", "correct horse", masked = true, action = "Join"))

    @Config(qualifiers = BOTTOM)
    @Test fun keyboardMaskedDark() = keyboardShot("quick-18-keyboard-masked-dark", TextEntry("pw", "Password for Home-5G", "correct horse", masked = true, action = "Join"), dark = true)

    /** Typing: shift, h, i, space, ?123, !, ABC; then the action key sets done; Cancel clears. */
    @Config(qualifiers = BOTTOM)
    @Test fun keyboardTyping() {
        val host = PreviewSettingsHost(text = TextEntry("name", "Collection name", action = "Save"))
        render(dark = false, host = host) {
            val entry by host.text.collectAsState()
            entry?.let { e -> KeyboardPanel(e, onEdit = host::editText, onCancel = { host.setText(null) }) }
        }
        fun tap(text: String) { compose.onNodeWithText(text).performClick(); settle(2) }
        tap("h"); tap("i"); tap("space"); tap("?123"); tap("!"); tap("ABC"); tap("q")
        check(host.text.value?.text == "hi !q") { "typed: ${host.text.value?.text}" }
        tap("Save")
        check(host.text.value?.done == true) { "done" }
        tap("Cancel")
        check(host.text.value == null) { "cancel" }
    }

    private fun keyboardShot(name: String, entry: TextEntry, state: KeyboardState = KeyboardState(), dark: Boolean = false) {
        render(dark) {
            Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                KeyboardPanel(entry, onEdit = {}, onCancel = {}, initial = state)
            }
        }
        shot(name)
    }

    // ---- artDock ----------------------------------------------------------------------------------

    @Config(qualifiers = BOTTOM)
    @Test fun artDock() = artDockShot("quick-19-artdock", quick = false)

    @Config(qualifiers = BOTTOM)
    @Test fun artDockQuick() = artDockShot("quick-20-artdock-quick", quick = true)

    @Config(qualifiers = BOTTOM)
    @Test fun artDockQuickDark() = artDockShot("quick-21-artdock-quick-dark", quick = true, dark = true)

    /** The dock's button opens the Quick page; its close button goes back to the art. */
    @Config(qualifiers = BOTTOM)
    @Test fun artDockOpensAndCloses() {
        artDockShot(null, quick = false)
        compose.onNodeWithText("Quick settings").assertDoesNotExist()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Quick settings")).performClick()
        settle(5)
        compose.onNodeWithText("Quick settings").assertExists()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Close")).performClick()
        settle(5)
        compose.onNodeWithText("Quick settings").assertDoesNotExist()
    }

    private fun artDockShot(name: String?, quick: Boolean, dark: Boolean = false) {
        val game = Game("sample:nds/Star Courier", "sample", "Star Courier", "Star Courier", "Star Courier.rom", "nds", 1)
        render(dark) {
            ArtDockScreen(
                focus = Focus.OnGame(game),
                session = null,
                hero = game,
                dock = listOf("Browser", "Video", "Store", "Music").map(::app),
                onApp = {},
                onDrawer = {},
                systemName = { it },
                quickOpen = quick,
            )
        }
        name?.let(::shot)
    }

    // ---- Harness ------------------------------------------------------------------------------

    private fun render(
        dark: Boolean,
        keyboard: Boolean = false,
        controls: PreviewSystemControls = PreviewSystemControls(),
        host: PreviewSettingsHost = PreviewSettingsHost(),
        content: @Composable () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // Controller mode first on the top screen, as on the Thor once a button is pressed.
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(!keyboard) }
            if (keyboard) LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec.resolve(dark), fonts = fonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images, LocalSystemControls provides controls, LocalSettingsHost provides host) {
                        content()
                    }
                }
            }
        }
        settle()
    }

    private fun settle(times: Int = 30) = repeat(times) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun fonts(): WiisFonts {
        val dir = System.getProperty("wiis.fonts")?.let(::File)?.takeIf { it.isDirectory } ?: return WiisFonts()
        val fonts = dir.listFiles().orEmpty().mapNotNull { f -> Regex("Poppins-(\\d+)\\.ttf").matchEntire(f.name)?.let { Font(f, FontWeight(it.groupValues[1].toInt())) } }
        return if (fonts.isEmpty()) WiisFonts() else WiisFonts(FontFamily(fonts), FontFamily(fonts))
    }

    // ---- Sample data ----------------------------------------------------------------------------

    private val lib = listOf(
        "nds" to listOf("Star Courier", "Puzzle Parade", "Garden Days", "Sky Mail"),
        "n64" to listOf("Tiny Kingdom", "Rally Rush 64", "Moon Base"),
        "gba" to listOf("Pixel Quest", "Sky Garden"),
        "gc" to listOf("Coral Drift", "Lantern Keep"),
        "ps2" to listOf("Night Market", "Kite Festival"),
        "n3ds" to listOf("Lumen Island"),
    )
    private val names = mapOf("n64" to "Nintendo 64", "gba" to "Game Boy Advance", "nds" to "Nintendo DS", "n3ds" to "Nintendo 3DS", "gc" to "GameCube", "ps2" to "PlayStation 2")
    private val library = lib.flatMap { (sys, titles) -> titles.map { Game("sample:$sys/$it", "sample", it, it, "$it.rom", sys, 1) } }

    private fun home(): HomeUiState {
        val order = library.withIndex().associate { (i, g) -> g.title to (1_000L - i * 7) }
        val (hero, recent) = HomeModel.heroAndRecent(library, { order[it.title] ?: 0L }, spec.layout.recentCount, spec.layout.showRecent)
        val systems = HomeModel.systems(library, names, emptyMap(), spec.layout.systemOrder)
        return HomeUiState(
            section = Section.Games,
            library = LibraryStatus.Ready,
            hero = hero,
            heroPlayedMillis = (3 * 60 + 12) * 60_000L,
            pinned = recent.take(6),
            systems = systems,
            allPreview = HomeModel.allTilePreview(hero, recent, systems),
            heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L),
            dock = listOf("Browser", "Video", "Store", "Music", "Files").map(::app),
        )
    }

    private fun app(label: String) = AppEntry(label, ComponentName("sample.${label.lowercase()}", "sample.Main"), Process.myUserHandle())

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap = cover(game, sizePx)
        override suspend fun icon(app: AppEntry): Bitmap = appIcon(app)
    }

    /** A plain stand-in cover: the console's colour, a lighter disc and the title. */
    private fun cover(game: Game, longest: Int): Bitmap {
        val w = (longest * 0.75f).toInt().coerceAtLeast(8)
        val h = longest.coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val color = spec.systemColor(game.systemId)
        c.drawColor(mix(color, androidx.compose.ui.graphics.Color.Black, 0.15f).toArgb())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = mix(color, androidx.compose.ui.graphics.Color.White, 0.35f).toArgb()
        c.drawCircle(w * 0.62f, h * 0.38f, w * 0.3f, paint)
        paint.color = android.graphics.Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = w / 9f
        c.drawText(game.title, w * 0.07f, h * 0.9f, paint)
        return bmp
    }

    private fun appIcon(app: AppEntry): Bitmap {
        val size = 144
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = listOf(0xFF3FB4E8, 0xFFE5484D, 0xFF3DBA74, 0xFF9A6BFF, 0xFFF2A33A)[abs(app.label.hashCode()) % 5].toInt()
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), size * 0.3f, size * 0.3f, paint)
        paint.color = android.graphics.Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = size * 0.45f
        paint.textAlign = Paint.Align.CENTER
        c.drawText(app.label.take(1), size / 2f, size * 0.66f, paint)
        return bmp
    }

    private object NoActions : HeroActions {
        override fun selectSection(section: Section) = Unit
        override fun cycleSection(delta: Int) = Unit
        override fun onStart() = Unit
        override fun openSystem(id: String) = Unit
        override fun closeView() = false
        override fun openCollection(id: String) = Unit
        override fun focusCollection(entry: CollectionEntry) = Unit
        override fun keepCollection(id: String) = Unit
        override fun renameCollection(id: String, name: String) = Unit
        override fun hideCollection(id: String) = Unit
        override fun addToCollection(id: String, game: Game) = Unit
        override fun removeFromCollection(id: String, game: Game) = Unit
        override fun createCollection(name: String, game: Game) = Unit
        override fun openSettings(page: String?) = Unit
        override fun closeSettings() = Unit
        override fun focusGame(game: Game) = Unit
        override fun focusSystem(entry: SystemEntry) = Unit
        override fun focusApp(app: AppEntry) = Unit
        override fun launchGame(game: Game) = Unit
        override fun openPicker(game: Game) = Unit
        override fun togglePin(game: Game, fromRow: Boolean) = Unit
        override fun launchApp(app: AppEntry) = Unit
        override fun openDockPicker(slot: Int) = Unit
        override fun focusApplied() = Unit
        override fun quietMoves() = Unit
        override fun pickFolder() = Unit
        override fun rescan() = Unit
    }
}

private const val TOP = "w833dp-h468dp-land-xhdpi"
private const val BOTTOM = "w538dp-h468dp-land-xhdpi"
