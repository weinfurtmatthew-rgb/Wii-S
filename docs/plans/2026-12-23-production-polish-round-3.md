# Build plan: Production polish, round 3 (on top of round 2)

Shipped as 0.8.8 on 2026-12-27.

## Decisions (they win over the text below)

Lead's choice, 2026-12-23, under the owner's free range:
- **"Remove from <collection>"** gets the collection card with a minus. **"Change app"** gets the four-squares Apps icon.
- **SteamGridDB popup:** "Fills: Games the others miss", and "Get a key" stays as a third button once a key is saved.
- **A failed "Get a key"** says so on the Box art sources page, not under RetroAchievements.
- **Bluetooth devices** takes the same row look as Wi-Fi networks: the mint ring on the focused row, "Connected" in the card's colour and a tick.
- Built as its own change, after round 2 is reviewed and merged.

Read-only, no Gradle, nothing edited. design-polish is at 9cb2f19. `R` = `(the repo)`, `APP` = `R/app/src/main/kotlin/app/wiis/launcher`. Line numbers are before rounds 1 and 2 land, so match by name. I rendered the workbench pages at 833x468 with no errors.

## 1. The request

"Production polish, round 3", the last section of `R/docs/DESIGN.md`. User's answers: menus as shown; Choose sounds, Wi-Fi networks and Report as shown, but "Saved and hidden networks are in Android's Wi-Fi panel." stays under the Wi-Fi list, and "Use the theme's sound" appears only once the user has picked their own file; Box art sources exactly as shown, without the small lines or the key note. Mock-up: `git diff 8e03ce5 9cb2f19 -- design/workbench.html` and `stPage` (events, sources, networks, report).

## 2. What it means

- **Top screen:** Select menus, the subtitle inside Add a tile, and four Settings pages.
- **Bottom screen:** no new work. These pages are top only (`SettingsPage` has one caller, `SettingsScreen.kt:732`). Round 2's bottom card shows the new page titles automatically, and the keyboard is unchanged.
- **Workbench:** pin the Wi-Fi note under the list, plus whatever section 8 changes.
- **Backend:** one new popup type (`SettingsPopup.Info`). No new permission, network call, key or storage.
- **Unchanged:** Bluetooth devices page, controller test, card pages, choice popups, emulator picker, collection picker layout.

## 3. Behaviour

No new animation. Page slide and popup balloon follow Off/Calm/Normal as now. Colours are tokens, so dark follows.

### 3.1 Select menus
- A 20 dp icon before every line. The button badge stays at the right.
- "Size" shows "1 × 1", "2 × 1" or "2 × 2" (existing `sizeLabel`) at the right. A cycles it, the value updates, and the menu and focus stay.
- A tile's subtitle is just "Below Home".

| Line | Icon |
|---|---|
| Pin to Home, Unpin from Home | new `pin` |
| Add to collection | new `collectionAdd` |
| **Remove from <collection>** (not in mock) | proposed `collectionRemove`: the same card with a minus (Q1) |
| Emulator / Another game | existing `gamepad` / `dice` |
| Open, Open full screen, Press | new `open` (arrow) |
| RetroAchievements settings / Wii-S settings | existing `trophy` / `settings` |
| **Change app** (dock app, not in mock) | proposed `SectionIcon("apps")` (Q1) |
| Move / Size / Remove, Delete | new `move` / `resize` / `trash` |
| Add a tile here | existing `plus` |
| Keep / Rename / Hide | existing `check` / new `rename` / new `hide` |

- **"..." removed** (all stay in Wii-S): "Add to collection", "Emulator", "Rename", "Change app", "Add a tile here" (both places).
- By the same approved rule, also "New collection" (collection picker) and "Choose your widgets folder" (Add a tile, Your own widgets), which open Wii-S's own popup or Settings.
- **No menu line leaves Wii-S**, so none keeps "...". Settings buttons that open an Android or AYN screen or file picker keep it: Wi-Fi on/off, Airplane mode, Turn off, Location settings, Wi-Fi panel, AYN controller settings, Turn on in Android, App info, Accessibility settings, More volume, Battery saver, Performance & fan, Manage storage, Date, time & time zone, System update, Import a theme file, Choose/Change folder, Use my file.
- Inside Add a tile, the subtitle is "Add a tile" (was "B to go back"). B still goes back a step.
- The note in the Widgets detail becomes "Select › Add a tile here".
- **Tall menus:** `QuickMenu` does not scroll. By my count, a resizable Random game tile's menu is about 554 dp, more than 468. When a menu does not fit, keep the title fixed and scroll the lines by whole rows.

### 3.2 Menu sounds page
- Title "Menu sounds". A 300 dp list of ten sounds, with a pane beside it for the highlighted one.
- Names as in the mock. Two change: "Start game" to "Start a game", "End of row" to "Edge bump".
- Row: music icon, name, and "The theme's" or the file name.
- List: A or tap plays (also with menu sounds off, as now). Right moves into the pane, onto Play. B returns to the card page. Hints "A Play, B Back" (as mock).
- Pane: name; "Your file: x" or "The theme's sound. Choose your own file (OGG, MP3 or WAV) to use instead."; Play (main), "Use my file…", and "Use the theme's sound" **only with an own file**.
- In the pane, Up/Down move between buttons, Left or B return to the same list row (B must not leave the page), and that row is a dark pill while the pane has focus.
- **Use the theme's sound:** move focus to "Use my file…" first, then clear the file, so focus never jumps to the list.
- After the file picker returns, focus is on "Use my file…", and the third button appears if the import worked.
- Errors and confirmations stay as the existing line at the top of the page. The old footnote goes. The 5 MB limit is still stated by the import error.
- **All ten in whole rows:** `WholeCardsColumn`, rows 52, gap 4. Six show at 468, Down reaches Power-on, and no row is ever cut.

### 3.3 Box art sources
Title "Box art sources"; "Tried in this order" joins the breadcrumb. Three full-width rows.

| Control today | Becomes |
|---|---|
| Art folder row (A picks a folder) | Row "1 Your art folder", folder name or "None", chevron. A opens popup "Your art folder": Folder fact, **"Choose a folder…"** (choose or change) |
| "Remove" beside it | **"Remove"** in that popup, only with a folder; the existing `art.removeFolder` confirm follows |
| libretro row with On/Off | Row "2 libretro thumbnails" with "On/Off" and the switch inside. **A or tap toggles** as now |
| SteamGridDB row (A types a key) | Row "3 SteamGridDB", "Key saved", "No key" or "Checking the key…", chevron. A opens popup "SteamGridDB": Key ("Saved · works" or "None") and Fills |
| Add a key | **"Add your key"** (no key) opens the existing "Save and test" keyboard |
| Change and test | **"Change key"** opens the same keyboard. Testing is still "Save and test"; the key is saved only if it passes |
| "Remove key" | **"Remove key"** in the popup; the existing `art.removeKey` confirm follows |
| "Get a key" | In the popup, with the hand-off arrow (see Q2 for when a key is saved) |

- The popup starts on its first button. B closes it and returns to the row. Its hints are "A OK, B Back".
- A confirm or keyboard replaces the popup. Closing either returns to the row.
- "Choose a folder…" and "Get a key" close the popup first.
- Messages ("Art folder set…", "Couldn't connect…", "Key removed…") stay as the line at the top. Keep it: the page re-reads its values from it.

### 3.4 Wi-Fi networks
Title "Wi-Fi networks". Rows: signal bars, name, second line, lock if secured, tick if connected. The focused row has the mint ring.

| State | Shows |
|---|---|
| No permission | Drawing beside the mock's text ("To list networks and scan, Android needs two things…"), "Allow". Hint A Allow (as now) |
| Refused twice | Same, "Open app settings" |
| Wi-Fi off | "Wi-Fi is off." and "Wi-Fi on/off…" (keep today's Android target) |
| Wi-Fi off in airplane mode | "Airplane mode is on." and the same button. If Wi-Fi is on during airplane mode, show the list |
| Location off (not in mock) | Same layout: "Location is off. Android lists Wi-Fi networks only while Location is on. Turn it on in Android, or pick a network in Android's Wi-Fi panel." with both existing buttons |
| Scanning | Breadcrumb "Scanning…"; old rows stay |
| Just scanned | Breadcrumb "Updated just now", only within 60 s of `WifiScan.updatedAt` |
| Android refuses to rescan | No breadcrumb status; the existing line "Android limits how often; showing the last list" |
| Empty | "Looking for networks…" or "No networks found." |
| Joining | The existing "Connecting to X…" line |
| List | Second line: "Connected" or "Connected · no internet" (card colour, plus band), else "Open", "Secured", "Secured (WPA3)", "Work login", "Set up in Android", plus band |

- A actions are unchanged: connected opens its facts popup; open network goes to Android's sheet; secured asks for the password; work or other opens Android.
- The note is **pinned under the list**, outside the scrolling rows, in every list state. In the mock it is the last scrolling item and could never be reached by controller on a long list.
- Six whole rows show above it. Y scans. Focus stays on the same network after a rescan; if it vanished, the first row.

### 3.5 Report
- The report card fills the page. Below it, two equal buttons: **Share** (main, hand-off arrow, starts focused) and **Save to Downloads**.
- Up/Down scroll the report (keep the 96 dp step), Left/Right move between buttons, B goes back. Hints as now.
- "Up and Down scroll the report." is removed. The saved or failed message appears as one line between card and buttons, only when there is one.
- "Collecting…" as now.

### 3.6 Large text, narrow, dark
- Rows grow (minimum 52) instead of clipping.
- A right-hand value (file name, folder) shows whole or not at all; the pane or popup has it in full.
- Sounds list is 300 dp or 40% of the width, whichever is smaller. Pane and report buttons may wrap to two lines. The pane scrolls.
- The breadcrumb status is dropped when the whole line does not fit.
- Menu lines may take two lines (long collection names), so row height is a minimum of 44.
- The Wi-Fi note wraps. The explainer scrolls if needed, and at narrow widths the drawing hides before text is cut.
- Dark: same tokens; "Connected" and tick use the card colour.

## 4. Files, in order

1. `R/core/designsystem/src/main/kotlin/app/wiis/designsystem/Icons.kt`: add `pin`, `collectionAdd`, `collectionRemove`, `open`, `move`, `resize`, `trash`, `rename`, `hide` to `TILE_ICON_PATHS`. Copy path data from `MENU_ICONS` in the workbench. `collectionRemove` = `M8.5 4H18a2 2 0 0 1 2 2v9.5M4 10a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM7.5 14h5`.
2. `APP/home/Overlays.kt`: `MenuEntry` gets a required `icon` and optional `detail`. `QuickMenu` passes them to `MenuRow`'s existing `leading` and `detail`, and scrolls when tall (`WholeCardsColumn`). `MenuRow`: minimum height, two lines. "New collection".
3. `APP/home/HeroHome.kt` (`menuTitle`, `menuFor`, about 731 to 810): icons, labels, subtitle, Size detail. Set icons where entries are built; do not copy the mock's label matching.
4. `APP/home/BoardPage.kt`: subtitle, "Choose your widgets folder".
5. `APP/settings/SettingsModel.kt`: `SettingsPopup.Info(id)`.
6. `APP/settings/SettingsPopups.kt`: draw it with the existing `PopupLayer` (440), `PopupTitle`, `SettingFact`, `SettingButton`; make the private `bleed` internal. Put the two Info contents beside `rememberConfirm` in `rows/Choices.kt`.
7. `APP/settings/rows/PageParts.kt`: extend `PageItem` (ring, value or switch inside the row, dark "active" state, minimum height). Defaults unchanged, so Devices stays as it is.
8. `APP/settings/rows/Pages.kt`: titles, sound names, and the four pages. Events pane uses `DetailPane` (name and text in its `lead`, so nothing is cut at 3 lines) with plain `SettingButton`s. **Not `SmallButton`**, which would overwrite `route.item` and lose the selected sound. Lists use `WholeCardsColumn` (rows need no `wholeCard()`). Reuse `RowMessage`, `orderNetworks`, `pickNetwork`, `SignalBars`, `ExplainerCard` (give it the drawing layout), `Illustration`.
9. `APP/settings/SettingsScreen.kt`: breadcrumb status; pane focus per page through `SettingsFocus.inDetail`; `back()` must handle the sounds pane **before** the `r.page != null` branch; Info popup hints.
10. `APP/settings/controls/Controls.kt`: optional two-line label on `SettingButton`.
11. `R/design/workbench.html`: note outside the scrolling list; section 8 answers.
12. `R/docs/DESIGN.md` (Proposed rows) and `R/docs/SETTINGS.md` (page descriptions, about line 64 on; menus).
13. Tests: `SettingsScreenshots.kt` (about 194 to 222 and 468 to 488), `HeroScreenshots.kt` (about 330), `SettingsLargeTextTest.kt`, plus behaviour tests for checks 3 to 9. Run `SettingsModelTest`, `SettingsRound2BreakerTest`, `SettingsRevealBehaviourTest` and `HardeningTest`, which touch these pages.

## 5. Design values

**Existing:** `MenuRow` (height 44, radius 14, 15 sp, icon gap 10), popup widths 380 and 440, page row 52 and radius 16, focus ring, card colour, glass, `DetailPane` spacing.

**Approved as shown:** menu icons 20; row gap 4 (app has 8); signal bars 22; lock 18 muted; tick 20 stroke 2.2; chevron 16; row value 13/500 muted; sounds list 300, gap 16; pane title 20/600; report card radius 24, padding 16/20, monospace 12 with line 1.55; buttons equal, 48, gap 12; Wi-Fi note 12/500 muted, padding 6 top, 4 side; explainer drawing 200x150, gap 28, padding 48, text 15/500 max 360, button 300.

**New, add as Proposed:** `collectionRemove` and the apps icon for Change app (Q1); Location-off explainer text; breadcrumb "Updated just now" lasting 60 s; report message line above the buttons; the large-text and narrow rules in 3.6; tall menu scrolling.

## 6. Acceptance checks

1. Every Select menu (hero, pinned, grid, system, collection, dock app, app, each tile kind, empty cell) has an icon on every line and no "...".
2. A tile's subtitle is "Below Home"; Size changes at the right with focus unmoved.
3. A Random game tile's menu and a game in a long-named collection: every line reachable and whole at 468 and at 2x.
4. Inside each Add a tile kind the subtitle is "Add a tile".
5. All ten sounds are reachable in whole rows at 833x468, 641x360 and 2x.

Note (2026-12-26): Wii-S caps text at 1.3x (`MAX_FONT_SCALE`), so the "2x" checks above are moot: 1.3x is the largest text size the app draws.
6. "Use the theme's sound" is absent without an own file and present with one; pressing it leaves focus on "Use my file…".
7. In the pane, Left and B return to the same row; a second B leaves the page; A in the list plays.
8. Art folder choose, change, remove and libretro on/off all work.
9. SteamGridDB add, change, a failing test (old key kept), a passing test and remove all work; the key is never shown or logged.
10. After each popup, confirm or keyboard closes, focus is on the row that opened it.
11. Every Wi-Fi state in 3.4 shows its text and a focusable button where listed.
12. The note stays visible under a list of 12 networks; rows stay whole.
13. Report: Share focused first, both buttons equal, Up/Down scroll, save message shows.
14. "…" remains on exactly the Settings buttons listed in 3.1.
15. Light and dark screenshots of the four pages and two menus match the workbench; Devices and card pages are unchanged.
16. Motion Off shows no animation; all tests pass; docs updated; no model names.

## 7. Risks, and one change or two

**Build as two changes: round 2 first, reviewed and merged, then round 3.** Both touch `HeroHome.kt`, `BoardPage.kt`, `Icons.kt`, `Controls.kt`, `SettingsPopups.kt`, the workbench and DESIGN.md, so they should not run in parallel. Together the diff would be too large to break and review well, and a fault in Settings focus would hold back round 2.

- Lost focus: disappearing button, popup chains, pane B. Checks 6, 7, 10.
- `PageItem`, `MenuRow` and `SettingButton` are shared. Keep defaults and compare screenshots of Devices, choice lists and card pages.
- "Saved · works" means it passed when saved, not that it was tested now.

**Seen in passing:** a failed "Get a key" reports under RetroAchievements (`SettingsRunner.kt`, `OpenUrl` failure), so this page shows nothing. It is a one-word fix if the lead wants it here. The Bluetooth devices page keeps its old no-ring look, which will now differ from Wi-Fi; raise it with the user later.

## 8. Questions for the user

1. **Two menu lines are not in the mock-ups. Which icons?**
   Recommended: "Remove from <collection>" gets the collection card with a minus (a bin would suggest the game gets deleted). "Change app" on a dock app gets the four-squares Apps icon.
2. **Two things in the SteamGridDB popup.**
   (a) The mock-up says "Fills: Switch and Steam games", but Wii-S asks SteamGridDB for any game the other sources miss. Recommended: "Fills: Games the others miss".
   (b) Once a key is saved, the mock-up drops "Get a key", which the app offers today. Recommended: keep it as a third button, so nothing is lost.
