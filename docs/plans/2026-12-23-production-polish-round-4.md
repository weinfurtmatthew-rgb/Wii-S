# Build plan: Production polish, round 4 (on top of round 3)

**Dropped 2026-12-26** (the owner: "Yes, drop round 4 and go to the new look"). Its useful parts move into the new
bottom screen: tap to play from console and collection pages, the emulator Play will really use, and saying when none is installed.

## Decisions (they win over the text below)

Confirmed by the lead, 2026-12-23, under the owner's free range:
- Every "Lead's choice" in this plan, including the 96 dp card.
- Games no installed emulator can open are left out of "Tap to play"; the card still counts them.
- The Emulator name is the one Play will use.
- Built as its own change, after round 3 is reviewed and merged.

**Round 4 plan: not blocked.** It is read-only, I ran no Gradle and changed nothing in the repo. It builds on round 1, the Home button, round 2 and round 3, all merged.

Paths: R = `(the repo)`, APP = `R/app/src/main/kotlin/app/wiis/launcher`. Line numbers are from before rounds 1 to 3 land.

**Fix before building:** the mock does not fit the app. It draws the bottom tab row 36 dp high, but the app's is 44 dp. The real page area is 506 x 382 dp, and the console page as drawn needs 390, so the second row of games would be lost. **Lead's choice:** the top card is 96 dp, not 104.

## 1. The request
Lead: "plan "Production polish, round 4", the last section of docs/DESIGN.md". Home and Apps share the status pill's right edge, and the bottom Details pages for a game, a console, a collection and an app are redesigned. The user's rule: "I'm giving you free range to alter the design plan as you see fit in order to make the front end more polished."

## 2. What it means
- **Top screen:** Home's console grid and pinned row, and the Apps grid, end on the pill's edge. Focus order and buttons do not change.
- **Bottom screen:** four new Details pages. Stats, Achievements, Quick, Now playing, Settings, keyboard, crash screen and the `artDock` layout stay as they are. In `minimal` and `info`, the game page stays as it is. The console, collection and app pages are the same in `art`, `minimal` and `info`.
- **Workbench:** the corrections in section 4.
- **Backend:** one "open this app" request to the top screen, a "which installed emulator" helper, a tap-to-play ordering function and a larger app icon. No new storage, network, permission or key use.
- **Docs:** DESIGN.md and BLUEPRINT.md.

## 3. Behaviour

**Game page (`art`)**
- Cover on the left, up to 236 x 280 and no wider than 47% of the page. It keeps its ratio (already clamped to 0.4 to 2.5): wide gives 236 wide, tall gives 280 high, no art gives the colour card at 0.75.
- Beside it: console badge, title, then Play and Pin/Unpin.
- Along the bottom: Played, Last played and Emulator tiles, each only if `showPlaytime`, `showLastPlayed` or `showEmulator` is on. Shown tiles share the width. With all three off there is no row.
- The Emulator tile names the emulator Play would really use (the first installed one). Today it names the first listed one, installed or not. `info` uses the same helper.
- No installed emulator: Play is not shown, a line says "No installed emulator opens this game.", Pin stays, and the tile reads "None installed" ("None set up" if the system lists none).
- Play and Pin use `requestLaunch` and `requestTogglePin`, as now.

**Console and collection page**
- Card: drawing (console) or cover mosaic (collection), name, one line.
  - Console: "6 games · 4 played · melonDS". All games has no emulator. `showEmulator` off drops the emulator.
  - Collection: "4 games · 4 consoles". Use "1 game" and "1 console".
- Under it, "Tap to play" and up to 8 games: last played first (newest first), then the never-played A to Z.
- **Only games an installed emulator can open are offered.** The card still counts all games.
- One console with none installed: no tiles. A note reads "No emulator for Nintendo DS is installed." and "Install melonDS to play these games." (the first listed emulator). If none is listed: "No emulator is set up for Nintendo DS."
- All games or a collection with nothing playable: "No installed emulator opens these games."
- Empty collection: no mosaic wash, "0 games", and "On a game, press Select, then Add to collection."

| Games offered | Layout at 538x468 |
|---|---|
| 0 | note only |
| 1 to 3 | one row of 160 dp tiles, from the left |
| 4 | one row of four at 117 |
| 5 to 8 | two rows, four across |
| more, or hundreds | first 8 only, no "see all" |

- Whole rows only. Tile size = the smallest of the width fit and the height fit for two rows. Under 88 dp, show one row. If not even one row of 88 fits, leave out the heading and tiles.
- Narrow: if four across would be under 88 dp, use three across.
- Tiles crop tall and wide covers to a square. No art: colour card with the title. Console colour ring, no corner mark.

**Tapping a game**
- Tap calls `graph.shared.requestLaunch(game)`, so `vm.launchGame(fromPlay = true)`: the same animation, sounds, errors and target display as Play today. The tile makes no click sound of its own.
- Double tap, or a second tile while one is launching: ignored by the existing `launching != null || director.busy` guard.
- While a game is running, the bottom shows Now playing, so there are no tiles.
- Failures that can't be known in advance (needs a file path, refused) show the existing message on top. No dead tap.
- A swipe that starts on a tile pages and does not launch.
- If the top focus changes under a finger, the old tile leaves and the press is cancelled.
- With a popup or menu open on top, it behaves as Play does today.
- After the game, Home returns to the Jump back in card, or to the tile in a system view or below Home, as now.

**App page**
- Icon, name, **Open**.
- Open sends `requestOpenApp(app)` to the view model, which calls the same `launchApp(app)` as A on the top tile: **the top screen** (`shared.topDisplayId`), with the same failure messages.
- It is ignored while a game launch is in progress, so it cannot cancel it.
- A double tap just asks Android twice, as two presses of A would.
- On the Stats and Achievements tabs, an app keeps showing the app page (the four tabs stay, as now).

**Focus:** the bottom window still never takes focus. `FLAG_NOT_FOCUSABLE` is set in `CompanionActivity.kt:121` and `CompanionPresentation.kt:26`. New controls are touch only, and nothing sets `canFocus = true`.

**Motion, theme, environment**
- Off, Calm, Normal: these pages add no animation. A pressed tile dims at once in all three. The pager keeps its current behaviour.
- Light and dark: theme tokens only.
- Permissions and network: none needed. Covers come from the local cache and reload when art arrives. With box art off, every tile is a colour card.

**Loading covers while focus moves fast**
- The card's name and drawing change at once.
- The game list, counts and emulator check run on `Dispatchers.IO`. `currentGames()` reads and parses the library file (`Library.kt:142`), and today this happens on the main thread.
- Tiles appear after the highlight rests for 120 ms.
- The result is stored with the console or collection it belongs to, and drawn only if that still matches. `produceState` keeps its old value when keys change, so without this a tap could launch another console's game.
- Each tile is wrapped in `key(game.stableKey)`, or `rememberArt` shows the previous cover in that slot.
- All tap tiles ask for one decode size.
- Recompute when the subject, the session or the app list changes, so play order and newly installed emulators show.

**Large text and short screens**
- Titles and names, and the fact values, stop growing at 1.3x (the existing `StatLead` pattern). Labels, lines and buttons scale fully and wrap.
- Game title: 28 sp up to 3 lines, then 22 sp up to 4, then an ellipsis.
- Fact tiles are at least 72 dp and grow.
- When cover, title and buttons would not fit above the facts, leave out all three facts, then give the title fewer lines. Play and Pin are always whole.
- Stack Play over Pin when their column is under 220 dp or a label would be cut.
- Card: at least 96 dp, grows with text. Name up to 2 lines.
- App page: the icon shrinks (not under 64) before the button is pushed off. Name up to 2 lines.

**Top screen sizes**
- **Consoles:** `gridW = innerW - heroW - gap`, without `- roomS`. The existing `bleed(room)` keeps 16 dp of focus room into the 28 dp padding, so nothing clips.
- **Page dots:** at 833 the dots span x 816 to 822 and a focused ring reaches about 813, so they stay clear. With a theme padding under 24 they would not. Then shorten the grid by just enough to keep 1 dp clear.
- **Pinned row:** `n = round((innerW + gap) / (size + gap))`, `tile = (innerW - (n - 1) x gap) / n`. If the tile is taller than both the theme size and the height left under the consoles, use `n + 1`.
- **Apps:** `n = round((innerW + gap) / (136 + gap))`, height 120. Use `GridCells.Fixed(n)`, so pixel rounding can't drop a column.

| Screen width | 641 | 700 | 720 | 800 | 833 | 900 | 960 |
|---|---|---|---|---|---|---|---|
| Pinned: tiles x dp | 5 x 102.6 | 6 x 92.3 | 6 x 95.7 | 7 x 90.9 | 7 x 95.6 | 8 x 89.8 | 8 x 97.3 |
| Apps: tiles x dp | 4 x 132 | 4 x 147 | 4 x 152 | 5 x 134 | 5 x 141 | 6 x 125 | 6 x 135 |

Across every width from 641 to 960, pinned tiles run 86.5 to 107 and Apps tiles 120 to 155.

## 4. Files
- `APP/companion/CompanionPages.kt`: replace `SystemDetailsPage` and `CollectionDetailsPage` with one group page. Add the game and app pages. Keep them stateless, taking data as parameters, so screenshot tests can draw them.
- `APP/companion/CompanionActivity.kt`: `DetailsFor` (273), `GameDetails` (382, `art` branch), `NothingHighlighted` (254, app case), `PlayAndPin` (415). `Facts` (455) uses the new helper. `CoverPanel` stays for Now playing.
- `APP/home/HomeModel.kt`: pure `tapToPlay(games, lastPlayed, canPlay, 8)`. A to Z via `gamesFor(ALL, ...)`, then a stable sort by last played.
- `R/emulator/src/main/kotlin/app/wiis/emulator/EmulatorLauncher.kt`: `usableChoice(systemId)`, also used by `prepare` (line 57).
- `APP/AppGraph.kt` (next to `requestLaunch`, 514): `requestOpenApp`. `APP/home/HomeViewModel.kt` (by 212): collect it, apply the busy guard, call `launchApp` (414).
- `R/core/system/src/main/kotlin/app/wiis/system/AppRepository.kt` and `APP/ui/Images.kt`: an icon at 128 dp with the size in the cache key. Today icons are rendered at 72 dp (line 47) and would blur. Package refresh must clear both sizes. Give the interface method a default so test fakes still compile.
- `APP/ui/CardParts.kt`: `CoverMosaic` gets `titles = false` and keys its cells.
- `APP/home/HeroHome.kt`: `HomePage` (about 1284), `PinnedRow` (1649), `ArtTile` size as Dp (1746), `GlassApps` (1957, using round 2's `columns` parameter on `WholeRowsGrid`).
- Tests: update `CompanionScreenshots` and `HeroScreenshots`. Add a `tapToPlay` test and launch and open guard tests.
- `R/design/workbench.html`: bottom tab row 44 high, card 96, order last played first, playable games only plus the no-emulator and empty states, "1 game", `showEmulator` in the card line, pinned-row height rule.
- `R/docs/DESIGN.md`: change 104 to 96 and add the section 5 rows. `R/docs/BLUEPRINT.md`: note tap to play and Open on the bottom screen, and the new row sizes.
- Reuse: `requestLaunch`, `launchApp`, `Cover`, `SystemRing`, `ConsoleMark`, `CoverMosaic`, `ConsoleGlyph`, `SystemBadge`, `SettingButton` with round 1's `outlined`, `rememberAllColor` (round 1), `bleed` (`Glass.kt:81`), `cssLinearGradient`, `softShadow`, `formatPlaytime`, `formatLastPlayed`. No second launch path, emulator check or whole-rows grid.

## 5. Design values
**Existing:** `glass.*` (fill, text, textMuted), `colors.text`, `tabActiveFill` / `tabActiveText`, `systemColors`, `cardRadius` 24, `tileRadius` 18, `tileGap` 18, `screenPadding` 28, `recentTileSize` 96, `wordmarkWeight`, `labelSize` 13, `tileTitleSize` 17, the tile shadow, 48 dp Play and Pin.

**Already in the DESIGN round 4 rows:** cover 236 x 280, title 28, fact tiles 72, drawing 72, name 26, tiles 117 and 160, icon 128, app name 28, Open 220 x 52, Apps 141 x 120.

**New, all Lead's choice 2026-12-23:**

| Value | Why |
|---|---|
| Card 96 dp, not 104 | Two rows fit |
| Tap tile gap 12, radius 14, smallest 88; heading 14 sp semibold with 12 above and 8 below | As mocked, plus a floor |
| Card line 14 sp medium, muted; wash 22% to 4% at 110 degrees | As mocked |
| Fact tile radius 16, gap 10, value 16 sp bold; cover to text 22, facts gap 16 | As mocked |
| Tap tile no-art title 13 sp, stops at 1.3x | Words stay whole |
| Pressed tile: 12% black, no movement | Works with Motion Off |
| 120 ms rest before tiles load | No decode pile-up |
| 1.3x cap, title step to 22 sp, fact and row drop order | Large text and short screens |
| Page-dot and pinned-row height guards | Other themes and widths |
| Words: the four no-emulator and empty messages in section 3, "None installed" | Plain, and only what Wii-S knows |

## 6. Acceptance checks
1. At 833x468 the right edge of the pill, the third console column and the seventh pinned tile agree within 2 dp. Home's pinned tiles are about 95.6.
2. Focused right-column consoles show the whole ring, growth and shadow, and do not touch the dots. Same at rest, mid-slide and in dark.
3. Apps shows five tiles across, 141 x 120, both edges on 28 and 805.
4. At 641, 720, 900 and 960 wide the counts match the table, no tile is cut, and Up, Down and scrolling still land on whole tiles.
5. With no pins the hint card looks as before.
6. The game page matches the mock at 538x468 for tall, square, wide and no-art covers, light and dark.
7. Each of the three settings turned off removes only its tile. All off removes the row.
8. With a system's first emulator missing and its second installed, the Emulator tile and card line name the second.
9. With none installed there is no Play and no tap tile, and the right message shows.
10. All games and a mixed collection offer only playable games, in the stated order (unit test).
11. Counts 0, 1, 3, 4, 5, 8 and 500 lay out as in the table. Two full rows show at 538x468 on the Thor's density.
12. A tapped tile starts that game on the top screen with the same animation as Play. A double tap, or a second tile mid-launch, starts one game only.
13. A swipe starting on a tile changes page and launches nothing.
14. Flicking across consoles never shows one console's tiles or covers under another's name, and no library read happens on the main thread.
15. After playing, the played game is first in its console's list.
16. Open starts the app on the top screen, exactly like A. A removed app gives the existing message. Open during a launch does nothing.
17. The large icon is sharp.
18. After any bottom tap, the controller still drives the top screen.
19. At 1.3x and 2x, on a 360 dp high and a narrow bottom screen, every button and tile is whole and Play and Pin are reachable. A 100-character title follows the title rule.
20. `minimal` and `info` game pages, `artDock`, Now playing and the other tabs look as before.
21. Screenshots of each page and state, light and dark, plus Home and Apps, match the corrected workbench. One known difference stays: the workbench shows only Details and Quick tabs for an app.
22. DESIGN.md and BLUEPRINT.md are updated, the tests pass, and there is no new network, storage or key use.

## 7. Risks
- **Wrong game on tap** from stale results or slots: guard with the matched subject and `key()`.
- **Second row lost to pixel rounding:** 2 rows fit with no slack, so size tiles from the measured height.
- **Apps dropping to four columns:** use `GridCells.Fixed`.
- **Clipped focus ring** from the wider console grid: check 2 in motion, not only at rest.
- **Stutter:** keep the file read and emulator checks off the main thread.
- **Merge conflicts** in `HeroHome.kt` and `CompanionActivity.kt`: start only after rounds 1 to 3 are merged.
- **Screenshot tests** can miss work done on `Dispatchers.IO`: test the stateless pages.

## 8. Questions for the user
None blocking. For the lead to confirm with the Lead's choices: unplayable games are **left out** of "Tap to play", and the Emulator name now means the one Play will use.

Seen in passing, not in this plan: the `artDock` dock opens apps without naming a display (`CompanionActivity.kt:217`). I did not check where that lands on the Thor.
