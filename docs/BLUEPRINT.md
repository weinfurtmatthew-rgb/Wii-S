# Wii-S — Technical Blueprint & Development Roadmap

**Target device:** AYN Thor Max (dual-screen Android handheld)
**Phase:** 1 — Discovery & Architecture → Milestone 0 in progress
**Status:** Approved with the decisions below. Milestone 0 code is in the repo; the hardware spike (`docs/SPIKE.md`) is pending.

## Decision log

| # | Decision | Outcome |
|---|---|---|
| D1 | Stack | Delegated to me: "most efficient". Kotlin + Compose + UDF, as proposed, with two simplifications for Milestone 0 (see below) |
| D2 | Android support | **Thor's Android 13 only**: `minSdk 33` |
| D3 | Distribution | **GitHub downloads** (CI artifacts + tagged Releases); no Play Store constraints |
| D4 | Emulators | RetroArch, Dolphin, PPSSPP, DuckStation, **Cemu, Azahar, Eden, GameNative, melonDS, NetherSX2, XenDroid** ("Zen droid", confirmed) |
| D5 | Device | **Thor Max**; owner can run `adb` |
| D6 | Milestone 0 scope | Approved as written |
| D7 | Dual-screen mode | **Mode B** (launcher places the companion on the bottom display), forced by the spike results below |
| D8 | Iteration 1 scope | Approved: bottom-screen reliability, 120 Hz, controller polish, shelf home layout, performance numbers |
| D9 | Design control | **The owner decides every design detail.** Hybrid mood approved as a direction. All values are proposals until approved in the Design Workbench; see `docs/DESIGN.md` |
| D10 | Box art | Start now with no-account sources (your art folder, libretro thumbnails). Other services researched in `docs/SCRAPING.md`; which to add is the owner's call |
| D11 | Sounds | Interface sounds on, synthesised from the theme; the owner can replace any sound with their own file on the device |
| D12 | Look and layout (Draft 2) | From the owner's inspiration pictures: frosted light glass over the focused game's art; Jump back in + systems grid + recent row; art + app dock on the bottom screen; full-art tiles in a console-colour ring with a console line drawing; focus by grow and bounce. Values open until approved (`docs/DESIGN.md`) |
| D13 | Iteration 3 scope | Build Draft 3 into the launcher (0.3.0): hero home, navigation dock, art background and glass, system view, bottom screen following systems |
| D14 | Iteration 4 scope | Draft 4 (Look B with light and dark modes, your review answers) and bottom-screen pages: details, stats and RetroAchievements for games and systems (0.4.0) |

**Stack simplifications (efficiency):**
- **No Hilt yet.** The graph is about a dozen singletons, so a hand-written `AppGraph` replaces Hilt. That means no annotation processing, faster builds and a smaller APK. Revisit if the graph grows.
- **No Room yet.** The library is cached as one JSON file, which loads instantly for thousands of games. Room comes in when we need queries (search, collections, metadata).
- **No All Files Access.** ROM folders are read through SAF. For path-only emulators (RetroArch), the path is derived from the SAF document ID and the emulator opens it with its own storage access. The launcher never needs the broad permission.
- Detekt/ktlint deferred; CI runs Android Lint and unit tests.

**Text size (2026-12-24):** capped at 1.3x for everything Wii-S draws, in one place (`ui/TextCap.kt`): every activity is a `WiisActivity`, and the bottom window takes `textCapped()`.

## Milestone 0 spike results (Thor Max, firmware `Thor_V1.0.0.377`, 2026-11-13)

| Finding | Value | Consequence |
|---|---|---|
| Top screen | Display 0, 1080×1920 (portrait-native panel), reporting **60 Hz** | Iteration 1 requests the highest refresh mode explicitly |
| Bottom screen | **Display 4**, "Screen-2", 1080×1240, 60 Hz, flags `PRESENTATION`, **no** `SHOULD_SHOW_SYSTEM_DECORATIONS` | Android never starts any SECONDARY_HOME on it, so **mode A is impossible on this firmware**. Display ID is not 1, so it is never hard-coded |
| Mode B (self-placed companion) | **Works** | **Chosen mode (D7).** `CompanionPlacer` places it on Home resume and on display on/added events. The window is non-focusable, so the controller stays on the top screen |
| Other launchers present | `com.iisulauncher` was default HOME; stock Launcher3 owns `config_secondaryHomePackage` | Wii-S must be set as the default Home app; no conflict otherwise |
| Emulators | All 11 activities resolve. Dolphin, NetherSX2 and XenDroid confirmed by real launches | Registry entries for those three marked `verified` |
| Controller | Feels fine with stock Compose focus | Iteration 1 focus work narrowed to stick navigation and focus restore |

## Iteration 1 results (0.1.0-i1 on Thor Max)

| Metric | Measured | Budget |
|---|---|---|
| Cold start → first frame | 78 ms | ≤ 500 ms |
| Resume → frame | 56 ms median | ≤ 150 ms |
| Janky frames | 0 / 918 (0.00 %) | < 1 % |
| Refresh | Both panels offer 60 and 120 Hz; launcher requests 120 but runs at 60, so a system setting is likely capping it | — |
| Library | 58 games after folder-name normalisation and archive support (was 16). DS fixed; Switch games not found in `Download/ROMs` | — |
| Navigation | Shelves feel good; focus returns to the last played game | — |

---

## Iteration 2: design system (in progress)

| Piece | State in 0.2.0-i2 |
|---|---|
| Theme as data | Every visual and audio detail is a token in `theme.json` (359 details). The launcher draws only from it |
| Design Workbench | Published privately. Live mockup of both screens, every token editable with per-detail approval. Choices save where Claude reads them |
| Theme import on device | System → Theme → Import theme file. Google Fonts download once and are cached |
| Sounds | 10 events synthesised from the theme, same samples as the workbench. Per-event custom files: System → Sounds |
| Haptics | Per event, from the theme |
| Box art | Your art folder + libretro thumbnails, cached, with coverage shown in the System report |
| Stack note | The Compose UI renders from theme tokens; `WiisTile` implements focus scale, lift, spring, bob, ring, glow, soft/hard shadow and press-in |

Next: the owner reviews and approves in the workbench, then I bake approved values into `default.json`. Choosing scraping services (see `docs/SCRAPING.md`) adds the next art sources.

## Iteration 3: Draft 3 in the launcher (0.3.0-i3)

| Piece | State in 0.3.0-i3 |
|---|---|
| Hero home (`layout.games: "hero"`) | Jump back in card, systems grid (A opens a system's games, B returns), recent row, caption in the header, status pill with live battery, Wi-Fi and clock. Shelves and grid layouts remain selectable |
| Navigation dock | Along the bottom of the top screen: L1, Home / Apps / System, R1, then app shortcuts. Y on an app changes it; the choice is a device setting |
| Art background | The focused game's art, blurred once per game at low resolution (`ui/Backdrop.kt`, Gaussian via three box blurs) and drawn scaled up, so it costs a plain image per frame. Systems show a pool of their colour |
| Frosted glass | Translucent fill plus edge over the already blurred background; no per-panel backdrop blur |
| Fidelity to the workbench | Colour mixing in sRGB like the workbench, CSS-style gradients, shadows and single-line boxes. Screenshot tests put the device rendering within about 1 dp of the workbench |
| Bottom screen | Follows highlighted systems; the "artDock" layout (art + app dock) is implemented for themes that choose it |
| Screenshot tests | Robolectric + Roborazzi render the real screens at 833 × 468 dp. Opt-in: `./gradlew :app:testDebugUnitTest -Pscreenshots` (CI skips them) |

Open design questions from this iteration are in `docs/DESIGN.md` (marked "Proposed, not in the workbench").

## Iteration 4: Draft 4, dark mode, bottom-screen pages (0.4.0-i4)

| Piece | State in 0.4.0-i4 |
|---|---|
| Draft 4 | Light dot-grid background with a colour glow, white surfaces, Poppins, XMB system icons, corner tabs, title pill with hints beside the dock, grow-and-bounce focus with a refined mint ring |
| Light and dark | Theme schema 4: a dark palette beside the light one. Follows Android's dark theme unless the theme or System → Theme → Appearance says otherwise. Both screens switch together |
| Bottom-screen pages | Details, Stats, Achievements in a touch pager (tabs or dots), for the highlighted game, the game being played, or a system |
| Stats | Sessions are logged from 0.4.0 on (`sessions.tsv`); totals also include older play time |
| RetroAchievements | Username and Web API key in System → RetroAchievements (kept out of backups). ROMs are matched by RetroAchievements' own fingerprint for NES, SNES, N64, Game Boy family, Genesis and DS, by title for disc systems. Game lists cached a week, progress five minutes |
| Tests | 73 unit tests (fingerprints, parsing, title matching, stats, theme upgrade, parity). Screenshot tests render the top screen in light and dark and the bottom-screen pages |

### 0.4.1-i4: crash report

0.4.0-i4 crashed on every start on the owner's Thor. It doesn't crash in any test here (Robolectric runs of the real app with a full library, every saved theme, light and dark, 320 to 448 dpi), so the cause is something only the device has. 0.4.1 records it instead of guessing:

| Piece | State in 0.4.1-i4 |
|---|---|
| Crash report | Any uncaught error is written to `files/last-crash.txt`. The next start shows it on the top screen (plain Android views, nothing from the theme) with Start Wii-s, "Start with the top screen only", and the report card (Share, Copy, Save); the bottom screen points to it |
| Start with the top screen only | Starts without the bottom screen until a newer version is installed, in case the bottom screen is what fails |
| Readable reports | Release builds keep class names and line numbers (`-dontobfuscate`), about 0.3 MB larger |
| Start-up tests | `LaunchSmokeTest` opens the real top and bottom screens (opt-in with the screenshot tests): empty and full libraries, a controller walk through every section, every bottom page by swipe, every saved theme in both modes, four screen densities, and the crash report |

### 0.4.2-i4: the start-up crash, fixed

The Thor's report: `PatternSyntaxException` in the font loader. Its pattern for reading Google Fonts' stylesheet ended in an unescaped `}`. The JVM, where every test runs, accepts that; Android compiles patterns with ICU, which rejects it. The font loader is created at start-up, so every build since 0.2.0 crashed on the Thor before drawing anything.

| Piece | State in 0.4.2-i4 |
|---|---|
| Fonts | The stylesheet is read with plain text matching, no pattern (`FontCssTest` covers subsets, quotes and weight ranges). Poppins (400, 500, 600, 700; SIL Open Font License, `assets/licenses/Poppins-OFL.txt`) is built into the app, so it shows from the first frame, offline too. Any other theme font downloads on the first start with internet and is cached; until then the device font shows |
| Pattern check | `RegexPortabilityTest` reads every `Regex(...)` in the app's source and rejects braces ICU would refuse |
| Crash report | A report from an older version is dropped after an update, so a fix doesn't open on the old crash. "Start with the top screen only" also ends with the update |

### 0.4.3-i4: bottom screen placement

On 0.4.2 the Thor's bottom screen showed something other than Wii-S. Placement hasn't changed since the spike, which worked, so 0.4.3 makes it sturdier and says what happened:

| Piece | State in 0.4.3-i4 |
|---|---|
| Starting it | From the top-screen home itself rather than the app in the background; once more 2.5 s after Home opens if another app's bottom screen came up over it |
| Choosing the display | A public presentation display that is on, then any other public display that is on |
| Report | System → Report shows the last placement attempt (started, display off, none found, or Android's refusal with its reason) and the display picked |

## Iteration 5: bottom-screen Stats and Achievements from the owner's mocks (0.5.0-i5)

| Piece | State in 0.5.0-i5 |
|---|---|
| Page tabs | Three equal tabs with icons (Details, Stats, Achievements) beside the clock; swipe still works |
| Stats | Four numbers with 12-week lines (a game: total, sessions, average session, average per week; a console: total, games played, average per week, plays per week); a play-time chart with this week, 12 weeks or 12 months from a menu; recent sessions for a game, top games for a console |
| Play history | `Stats.history`: logged play per week and month, sessions and games per week; weekly averages count from the first logged week |
| Achievements for a game | Cover, title, trophy counts by rarity (gold under 1 in 10 players, silver under 1 in 3), All / Locked / Unlocked, rows with unlock date and time or how many players have it, play time and a progress ring beside the list |
| Achievements for a console | Console tile, mastered and beaten counts, All / In progress / Finished, each game's progress and award, play time and a ring over every game |
| Since "Production polish, round 1" | Stats leads with one big total (played in total, with its trend line) and three plain facts in the console's colour, then the chart and up to 6 recent sessions or the top games. Achievement lists show whole rows only, with "N more" under them. Dates follow the device's region |
| RetroAchievements data | Each achievement's unlock count and the set's player count (rarity); each game's highest award (mastered, completed, beaten) |
| Style | Option 1 (calm) as chosen; settings for the numbers' colours, trophy colours, chart range, ring and play time |
| Tests | 82 unit tests (history, rarity, awards, regex portability among them); screenshot tests for every new page in light and dark, and the chart on this week |

### 0.5.1-i5: the bottom screen as a window

On 0.4.3 and 0.5.0 the Thor's bottom screen still showed something else. Likely cause: another launcher (iiSU was the default Home in the spike) keeps a presentation window on the bottom screen, and Android draws presentation windows above every app's activities there, so the companion activity ran unseen.

| Piece | State in 0.5.1-i5 |
|---|---|
| Window method (default) | Home shows the bottom screen as its own presentation window (`CompanionPresentation`), never focusable, drawn on top of other presentations because it is shown last. Hidden when Home stops, except during a game that leaves the bottom screen free |
| App method | The companion activity, as before; System → Report switches between the two |
| Report | Shows the method and what the last attempt did (window shown, or why not) |
| Test | `LaunchSmokeTest` adds a second display: Home puts the window on it, it follows the top screen's highlight, and switching method takes it down |

### 0.5.2-i5: no Android status bar

The owner confirmed the bottom screen shows with 0.5.1. Android's status bar (Wi-Fi, battery, time) was still drawn over the top screen; Wii-S has its own status pill, so Home hides the bar and keeps it hidden after other apps or dialogs. A swipe down from the top edge shows it for a moment. The layout's safe-area padding drops to zero, so the header sits where the design puts it.

### 0.5.3-i5: bottom cover, dock motion

| Piece | State in 0.5.3-i5 |
|---|---|
| Bottom cover | The top screen's card parts (`ui/CardParts.kt`) draw it: cover, console-colour outline, corner tab; no panel |
| Dock | A `Glider` draws the dark pill and the light highlight under the items and retargets without losing speed; labels fold and unfold; L1/R1 badges dip; the dock rises in on start and slides when the hints change width. Dock items don't grow (`WiisTile(grow = false)`) |
| Settings | `nav.pillMotion`, `nav.focusGlide`, `nav.badgePress`, `nav.riseIn`, `nav.motionMs`, also in the workbench |
| Test | `HeroScreenshots.dockGlide` captures R1 frame by frame (0 to 500 ms) |

### 0.5.4-i5: whole rows, a fixed dock, pinned games

From the owner's photos: rows cut off at the edges of the systems grid, the Apps grid and the System pages; the dock moving when the hints beside it changed; and a wish for a bottom row of games they choose.

| Piece | State in 0.5.4-i5 |
|---|---|
| Whole rows | Systems grid, Apps, a system's games and the pinned row draw only the rows (tiles) inside their window and scroll a whole row (tile) at a time. Rows outside aren't drawn at all, shadows included; from outside a grid only its shown rows take focus (`ui/WholeRows.kt`: `WindowSpec`, `rowShown`, `itemShown`) |
| System pages | `WholeCardsColumn`: whole cards only, focus scrolls a card to the top; a card taller than the page stays cut |
| Dock | `DockRow` puts the dock at the content's left edge and the hints after it; a hint that doesn't fit is left out whole. The 0.5.3 slide is gone |
| Pins | `Pins` (newest first, one URI per line in prefs `pinned_games`), `AppGraph.pins` / `togglePin`, `HomeViewModel.togglePin`; X on Jump back in, a system's games or the row. Pins of missing games are kept and come back with the game |
| Bottom row | Pinned games only, or a hint card when there are none; `layout.showRecent` still turns the row off |
| Workbench | Same behaviour: dock on the left, pins with X (pad button and the X key), the hint card, whole rows in the systems grid, the pinned row and a system's games |
| Tests | `PinsTest`; `HeroScreenshots`: third systems row, last pin, no pins, many apps, X to pin and unpin; `SystemScreenshots`: Theme and Sounds walked with the controller; `LaunchSmokeTest`: pins through the real view model and prefs |

### 0.5.5-i5: two rows inside a system, a navigation audit

The owner found one row of covers inside a console and All games, and holding Down on Home bouncing left and right in the pinned row.

| Piece | State in 0.5.5-i5 |
|---|---|
| Covers in a game grid | `gridCover`: six across, lined up with the title and the status pill (about 114 dp on the Thor), smaller so two whole rows and their focus room fit, never under 72 dp |
| Held buttons | `WiisTile` puts its key handling and focus target outside the layer that grows, lifts and bobs the focused tile. Focus search used the lifted rectangle, which put the row's other tiles "below" it |
| Up and Down | `VerticalNav` on the top screen: the next row inside a grid (same column, or the row's last tile), else the nearest element above or below that overlaps sideways. Left and Right keep Compose's search |
| Lazy grids | The rows just outside the window reach 1 px into the grid, so they are laid out (not drawn) and Up and Down find the same column there |
| System pages | Cards that don't show take no focus from outside (`Modifier.wholeCard`); the page tabs restore the tab Up came from (`focusRestorer`) |
| Workbench | Two rows inside a system; Up and Down inside a grid go to the next row |
| Tests | `HeroScreenshots`: hold Down from the card, Up from the end of the pinned row, hold Up from the dock, Up and Down in All games keep the column, a printed audit of Home and Apps; `SystemScreenshots.navigation`: down and up through a page and Up from the dock |

## Iteration 6: collections, the Select menu, a page below Home (0.6.x)

The owner asked for a page under Home for apps, HTML widgets and collections, a Collections section instead of System, and the settings in a popup like iiSU's. Their answers are in DESIGN.md. Built in three steps, each a testable APK:

| Step | Scope |
|---|---|
| 0.6.0 | Collections section (series found in titles, your own, a game's menu), the Select menu, the settings popup |
| 0.6.1 | The page below Home: a grid of 1×1, 2×1 and 2×2 tiles (apps, collections, single games, shortcuts, built-in widgets), both edit modes to try |
| 0.6.2 | HTML widgets (your own files, sandboxed, offline) and Android widgets |

### 0.6.0-i6: Collections, the Select menu, the settings popup

| Piece | State in 0.6.0-i6 |
|---|---|
| Collections | `SeriesFinder` (known series by name, titles that start alike), `CollectionsModel` (kept, renamed, edited, hidden, your own), saved as `collections.json`; `Section.Collections` with mosaic cards (`CoverMosaic`) and a collection's two-row grid |
| Select menu | `QuickMenu` in a `PopupLayer` (dimmed, focus kept inside, B closes); Add to collection (`CollectionPicker`) and naming (`NameEntry`) popups; focus restored with `saveFocusedChild` / `restoreFocusedChild` |
| Settings | `SettingsPanel`: the old System pages beside a list of categories, opened by Start or the menu; the bottom screen's "set up RetroAchievements" opens it on that page |
| Bottom screen | `CompanionSubject.OfCollection`: covers and counts, Stats for the collection's games |
| Theme | `header.tabSystem` became `header.tabCollections`; the app module applies the serialization plugin |
| Fixes found by the tests | The view model read its series list before it was set (a start-up crash); a collection's view didn't show because the body ignored views outside Home |
| Tests | `CollectionsTest`; `HeroScreenshots`: collections, suggested, empty, a collection, Select menus, Add to collection; `SystemScreenshots`: the settings popup walked with the controller (focus stays inside, Left returns to the category) |

### 0.6.1-i6: the page below Home

| Piece | State in 0.6.1-i6 |
|---|---|
| Board model | `Board.kt`: tiles saved in reading order of their top-left cells with a "gap" in each empty cell, so first-fit layout gives every tile back its cell. Moving tries straight into empty cells, then the tiles in the way to the nearest empty cells, the others filling in around it, and changing its place in the order, and keeps the one that moves the fewest tiles. Also step, resize, add (a cell, before a tile, or the first place), remove (cells stay empty), normalize for another grid size. Saved as `board.json` (`AppGraph.board`) |
| Pages | `TwoPages` in `HeroHome.kt`: Home and the page below, a slide (`motion.pageSlideMs`), the hidden page not drawn, a clip while sliding, page dots |
| The page | `BoardPage.kt`: the grid, each kind's face, "+" cells, the empty page card, the Add picker (`AddTilePicker`) |
| Navigation | `VerticalNav` knows pages: an element on the hidden page takes no focus (unless the view model names it); at a page's edge `across()` crosses to the other page, back where focus was when that is above or below; the page below moves by its cells (`boardNeighbour`); B there goes back to Home |
| Arranging | `WiisTile(onLongClick)` fires after `motion.holdMs`; `BoardEdit(sticky, carrying)` in the view model; the page's key handler moves, resizes and drops the carried tile; L1, R1, Start or leaving the page end it |
| Widgets' data | `Stats.week` for This week; `RaRepository.recentUnlocks()` (API_GetUserRecentAchievements, 30 days, cached for five minutes, only with that tile on the page); a random game, new after each game and on Y |
| Launching from it | `launchFrom(game, key)`: focus returns to the tile; a collection opened from it closes back to it (`HomeView.InCollection.back`) |
| Theme | `layout.boardColumns`, `layout.boardRows`, `layout.pageDots`, `motion.pageSlideMs`, `motion.holdMs` |
| Workbench | The same page, tiles and both edit modes (hold Enter, or the Hold A button), page-aware navigation; its search now ignores the focused tile's lift when deciding what is below |
| Tests | `BoardTest`; the recent-unlocks parser; `HeroScreenshots`: the page (light, dark, empty), the slide in frames, moving around it, holding Down through it to the dock, hold A to arrange, its menus and the Add picker, "+" after a removal |

### 0.6.2-i6: SteamGridDB, HTML widgets, Android widgets

| Piece | State in 0.6.2-i6 |
|---|---|
| SteamGridDB | `SteamGridDb` art provider (emulator module): `/search/autocomplete/{title}` then `/grids/game/{id}` (portrait, static, no NSFW, humor or epilepsy), bearer key only to `https://www.steamgriddb.com/api/v2/`, images fetched without it, covers over 400 KB re-encoded as JPEG. `AppGraph.steamGridKey` in `wiis_secrets`; third in `configureArt`; Settings → Box art section with Save and test, Get a key, Remove key; the report lists it |
| HTML widgets | `Widgets.kt`: `WidgetFolder` (SAF, read-only: .html files and folders with index.html), `WidgetPaths` (per-widget origin on `*.wiis-widget.invalid`, path checks, MIME types, CSP), a WebView with JavaScript and DOM storage but no file, content, geolocation, permissions, windows or navigation, files served through `shouldInterceptRequest`; paused with the activity; live only while the page below Home shows; `HtmlWidgetScreen` full screen |
| Android widgets | `AppWidgetHost` (listening between onStart and onStop), `WidgetBinder` (allocate, `bindAppWidgetIdIfAllowed` or Android's bind screen, the widget's configure activity through `startAppWidgetConfigureActivityForResult`, cancel gives the id back), `AppWidgetHostView` sized to its tile, `AndroidWidgetViews.press` for A; the tile's removal deletes the widget id |
| Drawing them | `LocalWidgetRenderers`: the live web view and host view on the device, stand-ins in screenshots and previews |
| Board | Kinds `html` (ref: path in the folder) and `android` (ref: widget id); `Board.add(size = …)` for a widget's starting size |
| Settings | A Widgets page (folder, what was found, how they work) |
| Focus | A popup closing restores focus where it was unless what closed it moves focus (adding or removing a tile, hiding a collection); 0.6.1 skipped the restore whenever Compose had already put focus on the first item, which it always does |
| Workbench | Widget tiles in sandboxed frames, the full-screen viewer, Add's two new kinds, the Widgets and Box art settings, and the "Make an HTML widget" panel |
| Tests | `SteamGridDbTest` (title cleaning, matching, the request flow and where the key goes, errors), `WidgetsTest` (origins, which requests are served, MIME types, starting sizes); `HeroScreenshots`: widget tiles, full screen and back, Add's widget kinds; `SystemScreenshots`: Box art with SteamGridDB, the Widgets page |

## 0. Device assumptions (to verify on hardware)

The architecture depends on how the Thor exposes its second screen, so it needs to be checked on a real unit before any production code depends on it.

| Assumption | Expected | Why it matters | How we verify (48h spike) |
|---|---|---|---|
| Top screen | ~6" AMOLED, 1920×1080, up to 120 Hz | Primary "TV-style" UI, frame budget 8.3 ms | `adb shell dumpsys display` |
| Bottom screen | ~3.9" AMOLED, ~1240×1080, touch | Companion UI, touch-first | Same |
| Bottom screen exposed as a standard Android secondary `Display` | Yes, with system decorations | Decides whether we can use `SECONDARY_HOME` (clean) or must fall back to launching our own activity on display 1 | `DisplayManager.getDisplays()`, `dumpsys window displays`; install a stub launcher and check what appears on display 1 |
| OS | Android 13 (API 33) | Sets `minSdk`/`targetSdk` and permission model | `getprop ro.build.version.sdk` |
| SoC | Snapdragon 8 Gen 2 (Pro/Max), 865 (Lite) | Performance budgets must hold on the Lite | Test on the slowest variant you have |
| OEM handling of the bottom screen | AYN ships its own dual-screen controls | The OEM may "own" display 1 and override us | Spike: see whether our secondary activity survives a screen toggle / sleep |

**Biggest technical risk in the project:** if AYN's firmware reserves the bottom display, the dual-screen features fall back to a weaker mode (§4.4). Everything else in this plan is standard Android.

---

## 1. Technology stack recommendation

| Layer | Choice | Justification | Rejected alternative |
|---|---|---|---|
| Language | **Kotlin 2.x** (K2 compiler) | Coroutines/Flow are the backbone of the async model; null safety; first-class Compose | Java: more code, no Compose |
| UI | **Jetpack Compose** (BOM-pinned) + **custom design system** on top of Material 3 foundations | Animation APIs (spring physics, shared elements) are what the "modern polish" side of the aesthetic needs; one toolkit for both screens | Views/RecyclerView: faster cold paths, but the bespoke motion work would cost several times more. Game engine (Unity/Godot): heavy, poor system integration, bad for battery |
| Architecture | **MVI-flavoured UDF**: `ViewModel` → immutable `UiState` via `StateFlow`, intents in, one-shot effects out | A launcher has a lot of concurrent inputs (app installs, scans, controller, two screens). One immutable state per screen makes those deterministic and testable, and it suits Compose's skipping | Plain MVVM with many mutable LiveData/StateFlows: works, but state across two displays drifts out of sync |
| DI | **Hilt** | Both display activities live in one process and share `@Singleton` repositories, which gives one source of truth for both screens | Koin: runtime resolution, errors surface late |
| Persistence | **Room** (game library, playtime, collections) + **Proto DataStore** (settings/theme) | Room gives indexed queries over 10k+ ROMs and reactive `Flow` queries | Raw SQLite / JSON files |
| Images | **Coil 3** with a size-bucketed disk cache | Box art grids are the main memory risk; Coil handles downsampling and works naturally with Compose | Glide: heavier, View-oriented |
| Background work | **WorkManager** (library scans, artwork fetch) + coroutines | Survives process death; scans resume | Foreground service: unnecessary |
| Serialization | **kotlinx.serialization** | Emulator registry and theme packs are JSON | Gson/Moshi |
| Networking (Phase 2) | **Ktor client** or OkHttp | Artwork/metadata scrapers | — |
| Performance tooling | **Baseline Profiles**, **Macrobenchmark**, **JankStats**, Perfetto | Launchers are judged on latency, so we measure from day one | — |
| Quality | Detekt + ktlint, JUnit5 + Turbine, Compose UI tests, Paparazzi screenshots | Screenshot tests stop the visual design from regressing between iterations | — |
| Build | Gradle version catalog, **convention plugins**, multi-module | Faster incremental builds; enforced boundaries | Single module |

### Module layout

```
:app                      // HOME + SECONDARY_HOME activities, DI wiring
:core:designsystem        // tokens, typography, sounds, haptics, motion specs, components
:core:model               // pure Kotlin domain models
:core:data                // repositories (apps, games, settings)
:core:database            // Room
:core:system              // LauncherApps, AppWidgetHost, notifications, displays, battery
:core:input               // controller/D-pad focus engine, button mapping
:feature:home             // top-screen shelf / channel grid
:feature:companion        // bottom-screen UI
:feature:library          // game library, systems, collections
:feature:settings
:emulator:registry        // data-driven emulator definitions (JSON)
:emulator:launch          // intent builder, URI permissions, session tracking
:emulator:control         // runtime control (e.g. RetroArch network commands)
:benchmark                // Macrobenchmark + baseline profile generator
```

---

## 2. High-level architecture

```mermaid
flowchart TB
  subgraph Process["Wii-S launcher process"]
    direction TB
    subgraph Top["Display 0 (top) — HomeActivity (CATEGORY_HOME)"]
      HomeUI["Compose: Home shelf · Library · Settings"]
      HomeVM["HomeViewModel (UDF)"]
    end
    subgraph Bottom["Display 1 (bottom) — CompanionActivity (CATEGORY_SECONDARY_HOME)"]
      CompUI["Compose: Dock · Widgets · Now Playing · Quick controls"]
      CompVM["CompanionViewModel (UDF)"]
    end

    Bus["SessionStateHolder (@Singleton StateFlow)<br/>focused game · running session · theme"]
    Repo["Repositories: Apps · Games · Settings · Playtime"]
    DB[("Room + DataStore")]
    Scan["WorkManager: ROM scanner / artwork"]
    Reg["Emulator Registry (JSON)"]
    Launch["EmulatorLauncher<br/>intent builder + URI grants"]
    Ctrl["EmulatorController<br/>(RetroArch UDP cmd, …)"]
    Sys["System adapters:<br/>LauncherApps · AppWidgetHost ·<br/>NotificationListener · UsageStats · DisplayManager"]
  end

  HomeUI <--> HomeVM
  CompUI <--> CompVM
  HomeVM <--> Bus
  CompVM <--> Bus
  HomeVM --> Repo
  CompVM --> Repo
  Repo <--> DB
  Scan --> DB
  Repo --> Reg
  HomeVM --> Launch
  CompVM --> Ctrl
  Launch --> Reg
  Repo --> Sys

  subgraph Android["Android framework"]
    PM["PackageManager / LauncherApps"]
    AM["ActivityManager / ActivityOptions<br/>(launch display)"]
    SAF["Storage Access Framework<br/>(content:// trees)"]
    USM["UsageStatsManager"]
  end

  subgraph Emus["Emulator apps (separate processes)"]
    RA["RetroArch"]
    Dol["Dolphin"]
    Other["PPSSPP · DuckStation · others"]
  end

  Sys --> PM
  Sys --> USM
  Launch -- "explicit Intent + extras / data URI<br/>+ FLAG_GRANT_READ_URI_PERMISSION" --> AM
  AM --> RA & Dol & Other
  Scan --> SAF
  Ctrl -- "UDP 127.0.0.1:55355" --> RA
```

### Key data flows

1. **Pick a game:** controller input on top screen → `HomeViewModel` → `SessionStateHolder.focusedGame` → bottom screen shows details/artwork/playtime right away (shared in-process state, no IPC).
2. **Launch:** `EmulatorLauncher` resolves *system → emulator profile → Intent*, grants URI read permission, starts the emulator on display 0 via `ActivityOptions.setLaunchDisplayId(0)`, and records a session start.
   - **Continue playing:** Wii-S keeps the game it last started in each emulator package (`wiis_open` prefs, never backed up). It counts as open until the device reboots, the emulator is updated or removed, a Wii-S update changes what that emulator is sent, or another game is started there. A on an open game sends the same intent with no task clearing (Eden: its launcher intent, since it reloads any game it is handed), with no launch animation; Select → Start over closes the emulator's background process and clears its task. After the ROM folder is picked again, Continue still sends the URI the game was started with. Start over closes only where Wii-S has a game open there; where an emulator must be closed to switch games, a new start closes it unless Wii-S has that same game open there, and only when Android would accept the start. A GameNative game is not re-read to label it, so editing its file while it is open leaves "Continue" showing, and A then starts it anew. Wii-S can't know whether Android has closed an emulator meanwhile: then the game boots again. Settings → Report a problem lists each emulator's launch mode, resume method, whether a game is remembered, and "Don't keep activities".
3. **During play:** the bottom screen stays on our `CompanionActivity`, which becomes a "Now Playing" panel with quick controls (save/load state, pause, screenshot, exit) where the emulator supports it.
4. **Return:** the user presses Home or quits the emulator → `HomeActivity.onResume` → session closed, playtime reconciled against `UsageStatsManager`, "recently played" updated. The running session is kept in its own prefs (`wiis_session`, never backed up), so a launcher killed mid-game still records it at the next Home resume (at most 4 hours, since the real end is unknown). Launching a game while another is open closes the first.
5. **Saved data and game identity:** everything saved about a game (pins, collections, board tiles, play time, sessions, box art, RetroAchievements matches) is keyed by `Game.stableKey` (`authority|documentId`), not by the document URI, which changes when the ROM folder is picked again. Data saved under URIs is re-keyed once at the first start (originals kept as `*.pre-keys`). The URI stays for launching and for the screen's own focus keys.

---

## 3. Feature prioritization matrix

Effort: S ≤ 2 days, M ≤ 1 week, L > 1 week. Value: how much it serves the core pitch (dual-screen Nintendo-era game launcher).

### MVP (v0.1 → v0.5)

| # | Feature | Value | Effort | Notes |
|---|---|---|---|---|
| M1 | Default HOME on top screen; app grid via `LauncherApps` with live install/uninstall updates | Critical | S | Foundation |
| M2 | Bottom-screen companion (`SECONDARY_HOME`) | Critical | M | Depends on spike (§0) |
| M3 | Controller-first focus engine (D-pad/stick, A/B, shoulder paging, haptics + UI sounds) | Critical | M | Compose focus alone is not enough; custom spatial focus layer |
| M4 | Design system v1: tokens, chunky focus states, spring motion, light/dark, original sound set | Critical | M | See §6 |
| M5 | ROM folder import via SAF; scanner with extension-to-system mapping | Critical | M | Background, incremental, resumable |
| M6 | Emulator registry + one-tap launch for RetroArch, Dolphin, PPSSPP, DuckStation | Critical | M | Data-driven, per-system default + per-game override |
| M7 | Library views: by system, recently played, favorites | High | S | |
| M8 | Playtime tracking + last-played | High | S | `UsageStatsManager` |
| M9 | Bottom-screen "Now Playing" panel during gameplay | High | M | Signature dual-screen feature |
| M10 | Performance baseline: baseline profile, Macrobenchmark in CI | High | S | Non-negotiable |

### Phase 2 (v0.6 → v1.0)

| # | Feature | Value | Effort |
|---|---|---|---|
| P1 | Artwork/metadata scraping (user-supplied ScreenScraper / IGDB credentials), local media folder support | High | L |
| P2 | Widget host on the bottom screen (`AppWidgetHost`, bind flow, resize) | High | M |
| P3 | RetroArch runtime control (save/load state, pause, screenshot) from the bottom screen | High | M |
| P4 | Collections, search with on-screen controller keyboard | Medium | M |
| P5 | Notification badges/peek on bottom screen (`NotificationListenerService`) | Medium | S |
| P6 | App shortcuts (`LauncherApps.getShortcuts`), pinned shortcuts | Medium | S |
| P7 | Theme engine: user theme packs (JSON + assets), dynamic color from box art | Medium | M |
| P8 | Backup/restore of library + settings | Medium | S |
| P9 | Screen-swap / single-screen mode | Medium | M |

### Future enhancements

| Feature | Notes |
|---|---|
| Per-game controller profiles and emulator settings overrides | Requires per-emulator config-file writers |
| Game-specific bottom-screen layouts (e.g., second-screen for DS/3DS titles is handled by the emulator; we only coordinate) | |
| Achievements display (RetroAchievements API) | User-supplied key |
| Cloud sync of playtime/collections | Needs a backend; out of scope until asked |
| Plugin API for third-party emulator definitions | Registry format becomes public contract |
| Ambient "attract mode" / screensaver with video snaps | Battery cost to measure |

---

## 4. Emulator integration — detailed design

### 4.1 Integration model

Android emulators do not share an API. The only reliable, universal channel is **launching an explicit Intent** with emulator-specific extras or a data URI. Runtime control is possible only where an emulator exposes a channel (RetroArch's network command interface is the main one). The design therefore has three tiers:

| Tier | Capability | Mechanism | Coverage |
|---|---|---|---|
| T1 Launch | Start a ROM in a specific emulator/core | Explicit `Intent` (component + extras/data) | All supported emulators |
| T2 Observe | Know a session started/ended; playtime | Our activity lifecycle + `UsageStatsManager` events for the emulator package | All |
| T3 Control | Save/load state, pause, screenshot, quit | RetroArch: UDP network commands on localhost. Others: none (bottom screen shows info only) | RetroArch at launch; others if they add an API |

### 4.2 Emulator registry (data-driven)

Emulator definitions live in versioned JSON, not code, so we can add or fix an emulator without an app release (bundled file in MVP; optional remote update later).

```json
{
  "id": "retroarch",
  "package": "com.retroarch",
  "activity": "com.retroarch.browser.retroactivity.RetroActivityFuture",
  "romPassing": "PATH_EXTRA",
  "extras": {
    "ROM": "{rom.path}",
    "LIBRETRO": "/data/data/com.retroarch/cores/{core}_libretro_android.so",
    "CONFIGFILE": "/storage/emulated/0/Android/data/com.retroarch/files/retroarch.cfg"
  },
  "flags": ["NEW_TASK", "CLEAR_TASK"],
  "control": { "type": "retroarch_udp", "port": 55355 },
  "systems": {
    "snes": { "core": "snes9x" },
    "gba":  { "core": "mgba" },
    "n64":  { "core": "mupen64plus_next" }
  }
}
```

`romPassing` strategies:

| Strategy | Used by (examples) | Requirement |
|---|---|---|
| `CONTENT_URI_DATA` — `setData(content://…)` + `FLAG_GRANT_READ_URI_PERMISSION` | PPSSPP and other SAF-aware emulators | SAF tree grant only |
| `CONTENT_URI_EXTRA` — URI string in an extra + `ClipData` grant | Some newer forks | SAF tree grant only |
| `PATH_EXTRA` — absolute file path in an extra | RetroArch, Dolphin (`AutoStartFile`), DuckStation (`bootPath`) | We must resolve a real path, which needs All Files Access (§4.5) |

The live registry is `emulator/src/main/assets/emulators.json`. Its launch definitions were cross-checked against ES-DE's Android find rules. Each entry stays `verified: false` until the spike confirms it on the Thor Max. The spike report lists, for every emulator, the installed package and version and whether its activity resolves. When an activity doesn't resolve, it also lists that package's exported activities, so one report is enough to fix a broken entry.

| Emulator | Systems | Packages tried, in order | ROM handed over as |
|---|---|---|---|
| RetroArch | NES, SNES, N64, GB/GBC/GBA, Genesis, (PSX, PSP, NDS alt.) | `com.retroarch.aarch64`, `.ra32`, `com.retroarch` | File path + core `.so` |
| Dolphin | GameCube, Wii | `org.dolphinemu.dolphinemu` | SAF URI in `AutoStartFile` |
| PPSSPP | PSP | `org.ppsspp.ppssppgold`, `org.ppsspp.ppsspp` | SAF URI as data |
| DuckStation | PS1 | `com.github.stenzek.duckstation` | SAF URI in `bootPath` |
| Cemu | Wii U | `info.cemu.cemu`, `info.cemu.Cemu` | SAF URI as data |
| Azahar | 3DS | `org.azahar_emu.azahar`, AzaharPlus, Lime3DS | SAF URI as data |
| Eden | Switch | `dev.eden.eden_emulator`, legacy, nightly | SAF URI as data |
| melonDS | DS | `me.magnum.melonds`, MelonDualDS, nightly | SAF URI in `uri` |
| NetherSX2 | PS2 | `xyz.aethersx2.android`, Turnip variants | SAF URI in `bootPath` |
| XenDroid | Xbox 360 | `xendroid.compose` | SAF URI as data |
| GameNative | Steam | `app.gamenative` | Steam app id read from a `.steam` file |

### 4.3 Launch sequence

```mermaid
sequenceDiagram
  participant U as User (controller)
  participant H as HomeActivity (top)
  participant L as EmulatorLauncher
  participant R as Registry
  participant A as Android (AM)
  participant E as Emulator
  participant C as CompanionActivity (bottom)

  U->>H: Press A on game
  par Prepare, in the background
    H->>L: prepare(gameId)
    L->>R: resolve(system, overrides)
    R-->>L: EmulatorProfile
    L->>L: Pre-flight: installed? version ok? ROM readable?
    L-->>H: ready, or refused
  and Launch animation On or Short, and the renderer works
    H->>H: LaunchSequence plays the unboxing (350 ms pre-roll, cartridge flies to the slot), keys locked, B cancels before the click
  end
  alt pre-flight refuses
    H->>H: The animation reverses, start is never called
    H-->>U: Show fix-it dialog (install / pick emulator / re-grant folder)
  else ready
    H->>L: start(ready, animated) at the click (or when prepare finishes, if later, with no animation, at once)
    L->>A: startActivity(intent, ActivityOptions.setLaunchDisplayId(0)), animated launches use makeCustomAnimation(0, 0) so the emulator appears under the black hold
    A->>E: Start on top display
    L->>C: Session(gameId, emulatorId, startedAt)
    C->>C: Show "Now Playing" + controls (T3 if available)
    E-->>A: User exits
    A->>H: onResume
    H->>L: closeSession() — reconcile with UsageStats
  end
```

### 4.4 Dual-screen behaviour and fallback

| Mode | When | Bottom screen during gameplay |
|---|---|---|
| **A. Secondary home (preferred)** | Thor exposes display 1 with system decorations; Android resolves `SECONDARY_HOME` from the default launcher's package | Our `CompanionActivity` stays resident |
| **B. Self-placed activity** | `SECONDARY_HOME` is overridden by the OEM, but we may start activities on display 1 | We start `CompanionActivity` on display 1 with `setLaunchDisplayId(1)` at boot and on resume |
| **C. Single-screen** | OEM blocks third-party activities on display 1 | Companion UI collapses into a top-screen side panel; MVP still ships |

DS/3DS emulators that use both screens themselves will take display 1 while running. The companion steps aside and comes back when the session ends.

### 4.5 Permissions

| Permission | Purpose | Type | Trade-off |
|---|---|---|---|
| `QUERY_ALL_PACKAGES` *or* `<queries>` with `MAIN/LAUNCHER` intent | Enumerate apps and detect emulators | Normal (manifest) | Launchers legitimately need it; Play policy allows launchers |
| SAF persistable tree URIs | Read ROM folders | User grant per folder | Most private option; slower directory walks (mitigated by indexing once) |
| `MANAGE_EXTERNAL_STORAGE` (All Files Access) | Needed **only** for path-based emulators (RetroArch, Dolphin, DuckStation) | Special app access, user toggles in Settings | Broad access. Only requested when the user adds a path-based emulator, with an explanation screen first |
| `PACKAGE_USAGE_STATS` | Accurate playtime, "is emulator in foreground" | Special app access | Optional; if refused, playtime falls back to launch→resume timing |
| `BIND_APPWIDGET` (via `ACTION_APPWIDGET_BIND` consent) | Widgets (Phase 2) | Per-widget user consent | Standard |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Badges (Phase 2) | Special app access | Opt-in only |
| `INTERNET` | RetroArch UDP on localhost, scraping (Phase 2) | Normal | Localhost UDP still needs it |
| `VIBRATE` | Haptics | Normal | — |
| `BIND_ACCESSIBILITY_SERVICE` (on the service, not requested) | A controller's Home/Guide button goes to Wii-S | Special access, user switches it on in Accessibility settings | Android passes every button press to the service and warns of "full control"; a sideloaded APK may need "Allow restricted settings". Opt-in only, off by default |

There is no root requirement. There is one accessibility service, added because the user chose it (2026-12-22): a controller's Home or Guide button goes to Wii-S from a game or app (docs/SETTINGS.md, "Controller Home button"). It is off until switched on in Android, filters key events only (no window content, no accessibility events, no feedback type), acts on that one button and keeps, logs and sends nothing. Nothing else uses it: there is no other accessibility hack.

### 4.6 Runtime control (T3) — RetroArch

- Requires `network_cmd_enable = "true"` in RetroArch's config. We detect it and offer a guided fix; we never edit the user's config silently.
- Commands sent as UDP datagrams to `127.0.0.1:55355`: `SAVE_STATE`, `LOAD_STATE`, `STATE_SLOT_PLUS/MINUS`, `PAUSE_TOGGLE`, `SCREENSHOT`, `MENU_TOGGLE`, `QUIT`; `GET_STATUS` for state readback.
- Security: localhost only, no listener on our side. Any local app could send the same commands to RetroArch, so we add no new exposure, but the guided-setup screen says so plainly.

---

## 5. Performance budgets (enforced in CI via Macrobenchmark)

| Metric | Budget | Measured on |
|---|---|---|
| Home press → top screen interactive (warm) | ≤ 150 ms | Thor Lite (slowest SoC) |
| Cold start → first frame | ≤ 500 ms | Same |
| Emulator return → home interactive | ≤ 200 ms | Same |
| Library grid scroll, 2,000 items | < 1% janky frames @ 120 Hz | Same |
| Idle CPU (both screens static) | ~0%, no running animations, no polling | `top`, Perfetto |
| Memory (PSS, library loaded) | ≤ 180 MB | `dumpsys meminfo` |
| Initial scan of 5,000 ROMs | ≤ 20 s, UI stays responsive | Background WorkManager |

Techniques: baseline profiles; stable/immutable UI models for Compose skipping; `LazyGrid` keys and content types; downsampled artwork cached at grid size; no blur on the hot path (pre-rendered textures instead); animations paused when the screen is off or the companion is hidden; lifecycle-aware Flows (`collectAsStateWithLifecycle`).

---

## 6. Visual direction: "Retro warmth × modern polish"

The look takes cues from Nintendo console UIs from the 2000s to the 2020s. **All assets, sounds, fonts, and names are original.** No Nintendo logos, fonts, system sounds, icons, or trade dress are copied. The *feel* is the target, not the look of any particular console menu.

| Retro warmth | Modern polish |
|---|---|
| Rounded, chunky tiles with a soft bevel and visible "press-in" | Spring-physics motion with overshoot; shared-element transitions (tile → detail) |
| Saturated, friendly palette with per-system accent colours | Dynamic colour derived from focused box art, crossfaded |
| Tactile feedback: short UI sounds and haptic ticks on focus and select | 120 Hz-tuned animation curves; parallax on the top-screen shelf |
| Bold, legible type at couch distance | Generous whitespace, clean information hierarchy |
| Playful idle details (subtle tile bob on focus) | Restraint: decorative motion stops when idle to protect battery |

The design-system deliverable comes in iteration 2: a token sheet (colour, radius, elevation, motion specs, sound map) plus a clickable mockup for both screens, which you approve before any feature UI is built.

**Naming note:** "Wii-S" is close to a Nintendo trademark. That is fine for a private project, but if you ever plan to distribute this, rename it before release.

---

## 7. Roadmap & first milestone

### Iteration cadence

Each iteration runs **Plan → Construct → Review → Fix → Ship** and ends with a stop for your approval.

| Iter. | Duration | Goal | Approval gate |
|---|---|---|---|
| 0 | 48 h | Scaffold + hardware spike (below) | Spike report: chosen dual-screen mode A/B/C |
| 1 | 1 wk | Top-screen home: apps, controller focus engine, perf harness | Benchmarks meet budget |
| 2 | 1 wk | Design system v1 + mockups for both screens | Visual sign-off |
| 3 | 1–2 wk | ROM import, scanner, library UI | Scan + scroll budgets |
| 4 | 1–2 wk | Emulator registry + launch (4 emulators) + playtime | End-to-end play on device |
| 5 | 1 wk | Bottom-screen companion + Now Playing | MVP release candidate (v0.5) |
| 6+ | — | Phase 2 items in matrix order | Per feature |

### Milestone 0 — the first 48 hours

**Goal:** turn the device unknowns into facts and have a skeleton that builds, installs, and renders on both screens.

| # | Deliverable | Done when |
|---|---|---|
| 1 | Gradle multi-module skeleton, version catalog, convention plugins, Detekt/ktlint, GitHub Actions CI building a debug APK | CI green; APK downloadable as a build artifact |
| 2 | `HomeActivity` (HOME/DEFAULT) and `CompanionActivity` (SECONDARY_HOME) rendering placeholder Compose screens | Installed on Thor, set as default launcher, **each screen shows the right activity**, or the spike documents why not |
| 3 | Display spike app screen: dumps `DisplayManager` info, tries modes A/B, logs results | Written spike report choosing mode A, B, or C |
| 4 | App list on top screen via `LauncherApps`, launch on A, D-pad focus works | Can launch any installed app with the controller alone |
| 5 | Emulator launch proof: SAF-pick one folder and launch one ROM in RetroArch **and** one in a URI-based emulator (e.g., PPSSPP) | Both games boot from the launcher |
| 6 | Macrobenchmark module with startup benchmark and first measured numbers | Baseline numbers recorded in the spike report |

**Explicitly out of scope for 48h:** visual design, library DB, artwork, widgets.

**What I need from you for Milestone 0:** this cloud environment has no Android SDK or device, so I can write the code and set up CI, but **you have to sideload the APK on the Thor and send back the spike output** (I will make it one screen you can screenshot, plus an `adb` command list).

---

## 8. Trade-off critique & open decisions

### Trade-offs of this plan

| Decision | Upside | Cost / risk |
|---|---|---|
| Compose over Views | Motion quality, development speed, one toolkit | Slightly worse cold start; mitigated by baseline profiles and being HOME (rarely cold) |
| MVI/UDF | Predictable state across two screens, testable | More boilerplate than plain MVVM |
| Data-driven emulator registry | Fix emulator breakage without releases | JSON schema needs validation and versioning; bad entries fail at runtime, so pre-flight checks are required |
| Optional All Files Access | Supports RetroArch/Dolphin/DuckStation | Broad permission; Play Store would scrutinise it, so sideload/GitHub Releases is the likely distribution |
| Single process for both screens | Instant cross-screen sync, simple | A crash takes down both screens; mitigated by strict error boundaries and crash-loop safe mode |
| No root; one opt-in accessibility service for the controller Home button only | Secure, portable | Cannot control non-RetroArch emulators at runtime. The service sees every button press (it looks for one), and some apps refuse to run while any accessibility service is on |

### Decisions I need from you (STOP)

1. **Architecture:** approve Kotlin + Compose + MVI/UDF + Hilt + Room as the stack?
2. **minSdk:** target Thor only (API 33), or also support other Android handhelds (e.g., minSdk 29)? Thor-only is simpler and faster to build.
3. **Distribution:** sideload/GitHub Releases only (allows All Files Access freely) or keep Play Store compliance as a constraint?
4. **MVP emulator set:** RetroArch, Dolphin, PPSSPP, DuckStation, or a different four?
5. **Device access:** which Thor variant do you have, and can you run `adb` commands for the spike?
6. **Milestone 0:** approve the 48-hour scope as written?

I will not start Milestone 0 until you answer these.

### 0.7.0 Settings overhaul (2026-12-15)

| Piece | State |
|---|---|
| Full-screen Settings: three cards, list and detail, popups | Built; shots in app/build/screenshots (settings-*) |
| Wi-Fi, Bluetooth, controllers, screen, sound, battery, storage, time | Built; needs a check on the Thor |
| Quick panel (hold Start) and bottom Quick page | Built |
| Bottom screen while Settings is open: the card, large (drawing, colour, title, button hints, Back and Done), and the bottom keyboard | Built; replaces the touch twin |
| Settings animations: popups balloon out of the status pill, the pill grows into the quick panel and stretches into Settings (0.9.1, Motion Normal), pages slide; Motion setting Off, Calm, Normal (workbench mirrors it) | Built; values are proposals (DESIGN.md, Settings motion) |
| Library and art safety, safer launching | Built |
| Launch animation (3D cartridge on both screens, OpenGL ES, sounds, Settings › Clock, hints & motion; round 2) | Built; needs a check on the Thor (GL on the Presentation window, frame times) |
| Play and Pin on the bottom screen | Built |
| Left for later | One focus ring everywhere, release signing key, baseline profile |

### 0.9.2 fixes

| Piece | State |
|---|---|
| Settings keeps the controller: a leaving page, Home under Settings, closing popups and the quick panel cannot be entered; the controller test page holds focus | Built |
| Bottom screen window has its own lifecycle (shown and display on), so it stays live during a game | Built; needs a check on the Thor (sleep and wake) |
| Home message drawn over the page; whole 96 dp pin row at normal text | Built; values Proposed (DESIGN.md) |
| Up and Down in grids move one row a press, however fast | Built; judge the glide on a device |

