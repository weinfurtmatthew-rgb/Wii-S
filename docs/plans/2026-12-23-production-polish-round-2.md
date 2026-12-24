# Build plan: Production polish, round 2

Shipped as 0.8.6 on 2026-12-24.

## Decisions (they win over the text below)

The user's answers, 2026-12-23:
- **B after "See all games"** goes back to Collections. If a collection exists by then, the grid shows with focus on its first card.
- **`layout.gridTileSize`** is removed, with its workbench control. Old theme files still load.
- **Shift** keeps the app's dark key when on, with the bar for caps lock. **"Light or dark"** keeps the moon icon in the quick panel. **Quick page tiles that need permission** say "Allow on the top screen" with no lock.

From the lead:
- The hint "X Pin" in a collection opened from the Collections section must work: widening the X guard covers it. Fix the lost focus on B after playing a game from such a collection too.
- **Choice popups at large text (added from the 0.8.3 review):** when opening a card row at its end would hide the cards' titles (the row overflows by more than 60 dp), show the plain list instead, decided before focus is requested. Today the Launch animation popup at 641 dp and 2x opens with no "On", "Short" or "Off" in view. The list shows a caption only where it fits whole, and fades its last 28 dp while more is below. Same rule in the workbench (`stPopupTopHtml`), with its list row gap at 4 dp like the app's. Tests: `launch.anim` is a list at 641 x 468 and 2x; every popup keeps its cards at 833 dp. Lead's choice 2026-12-23; add the DESIGN.md row and correct the "word too wide" row beside it.
- **Settings detail panes: fade at the top too (from the Home button review).** A pane scrolled down cuts its top line in half (the "Home button" heading while App info is focused). Fade the top 28 dp while more is above, as the choice popup already does at both edges; the focused control is never under a fade. Every detail pane, app and workbench. Lead's choice 2026-12-23; add the DESIGN.md row.
- **Workbench: focus after a choice popup.** Picking an option returns focus to the row that opened it, as in the app; today it drops to the list. The same when a focused button disappears.
- Start after round 1 and the Home button are merged into this branch.

Read-only work, no Gradle, nothing edited. The design-polish tip is now 90a4961. That commit adds round 3 mock-ups, still Proposed. **Do not build any round 3 item** (menu icons, "Add a tile" subtitle inside a kind, Choose sounds, Box art sources, Wi-Fi page, Report page).

Root of the branch: `/home/user/Wii-S/.claude/worktrees/design-polish`. `APP` below means `app/src/main/kotlin/app/wiis/launcher`. Line numbers are at the current tip, before round 1 merges.

## 1. The request

"Production polish, round 2", the section of that name in `docs/DESIGN.md`, matching `design/workbench.html`. Mock-up change: `git diff 083c57b 8e03ce5 -- design/workbench.html`.

Scope: game grids six across; collections four across; two empty pages; bottom Quick page and quick panel in the workbench's look (keeping the plane icon and the 12/24-hour setting); keyboard; bottom screen while Settings is open; Add a tile; error screen.

User's answers on record (DESIGN.md and the lead):
- Everything in the section is approved as shown.
- The 23 help lines are approved as written ("The lines are fine, keep going"). They are final text.
- Grids: "Six games a row, lined up with the title and the right edge (tiles about 114 dp, were 116)".
- Quick page and panel: "white cards where only the icon turns dark when something is on, visible slider cards, long sliders in the panel. The app's plane icon and 12-hour clock stay".

## 2. What it means, per surface

- **Top screen:** system, All games and collection grids become exactly six columns. The collections grid becomes four columns on the title and status-pill edges. "No collections yet" becomes the "Make your first collection" card with a "See all games" button. The empty page below Home becomes dashed places plus an "Add a tile" card. The quick panel is restyled. Add a tile is reordered and gets icons. The error screen gets a new layout and keeps plain Android views. Home, Apps, Settings rows and the classic shelves/grid layouts stay as they are.
- **Bottom screen:** Quick page (also the Quick sheet over art mode), keyboard, and the Settings card. It never takes focus. Info, Stats and Achievements pages and art mode stay as they are.
- **Workbench:** already shows almost everything. A few edits keep it equal to the app (section 4, last file).
- **Backend:** no new permission, network call, key or storage. One new view state (`InSystem.back`), one computed `TextEntry.secret`, and one theme setting removed if Q2 is answered that way.
- **Docs:** DESIGN.md, SETTINGS.md, BLUEPRINT.md.

## 3. Behaviour

None of this adds animation, so Off, Calm and Normal differ only through existing transitions (section slide, popup balloon, page slide). With Off, all of them stay instant. Colours come from theme tokens, so dark follows automatically. The error screen is always dark, as now.

### 3.1 Game grids (system, All games, collection)
- Always six columns. Tile size = floor((width - 5 x gap) / 6), where width = screen - 2 x screenPadding and gap = 18. At 833 dp that is 114. Use `GridCells.Fixed(6)` so the sixth column reaches the right edge (within 1 dp).
- Two whole rows: size = the smaller of that and the largest size whose two rows plus focus room fit; never under 72 (today's floor). If height limits it, keep six columns by making the grid 6 x size + 5 x gap wide, left-aligned on the title.
- Expected sizes (approximate, from a 468 dp measurement): 960x540 about 135; 833x468 114; 731x411 about 92; 686x386 about 80; 641x360 falls to the 72 floor and shows one whole row, as today.
- Focus room (`room(style,size)`, 15 dp at 114) lies outside the content edges. No focused tile in column 1 or 6 is clipped.
- Unchanged: whole rows, scrolling by rows, up/down by column (`VerticalNav`), initial focus on the first game, B back to its card, hints.
- 1.3x/2x: covers keep their size. Names inside covers and the nameplate keep today's behaviour.
- **`layout.gridTileSize`** no longer affects anything (see Q2). No `coverSize` theme token exists; `mock.coverSize` is only a workbench variable.

### 3.2 Collections grid
- Four columns: width = floor((inner - 3 x gap) / 4), 180 at 833 (132 at 641, 212 at 960). Edges on the title and status pill, focus room outside (18 dp at 180).
- Height: two rows fit, clamped 96 to 136 (the upper limit was 160).
- Long names, "Suggested" badge, Select menu, focus after Hide/Delete: unchanged.

### 3.3 No collections
Shown only when the list is empty (no own collections and no suggested series left).
- One focusable card, full width, up to 262 dp. It takes focus when the section opens, and after the last collection is hidden or deleted. Up and Down move between it and the dock as with the grid.
- Contents: title, body, a pill with an A badge and "See all games", and three console cards at the right.
- Hints: **A Select, B Home**, with no nameplate title. Select opens Settings (as on other items without a menu). X and Y do nothing. B goes to Home.
- A, or a tap: opens All games in the Collections section. The dock keeps Collections lit. The header reads "B All games N games". Focus is on the first game. Hints are the usual grid hints (A Play, X Pin/Unpin, Select Menu, B Back). X must really pin here.
- B from there: per Q1. Recommended: back to the Collections card. If the user has meanwhile made a collection (the card tells them to: Select, Add to collection), B shows the four-across grid with focus on its first card.
- L1/R1 or a dock tab leaves as usual. Pressing the Collections tab while already there does nothing, as inside a collection today.
- After playing a game from this grid: today's rule moves the section to Home/games. The grid stays open on that game, and `back` is cleared, so B goes to the All games tile.
- No games folder, scanning, or zero games: no pill, card not focusable (as today's empty card), hints as today.
- Short or narrow screens: art hidden when the text column would be under 330 dp. The pill always shows whole; the body gives up lines first.
- 1.3x/2x: title capped at 1.3x; body scales; art hides when needed.
- Press A then B mid-slide: the view reverses cleanly, and focus is on the card.

### 3.4 Empty page below Home
- With no tiles and not arranging: all boardColumns x boardRows places drawn as dashed outlines. The card covers the first two places of row 1, so at 6x3 there are 16 outlines.
- Outlines are decoration only: no focus, no tap, not announced.
- The card: plus circle, "Add a tile", "Game, app or widget". A or tap opens the picker. Select opens the existing menu. The nameplate stays "This page is empty / Below Home", hint A Add. B and Up go Home as now. The key stays `board:empty`.
- After the first tile is added the outlines and card go. Removing the last tile brings them back with focus on the card.
- Arranging an empty page still shows the "+" cells, as now.
- Card span: three places (if columns allow) when two are under 240 dp or font scale is above 1.3. Title capped at 1.3x, label up to 2 lines.

### 3.5 Add a tile
- Order: Games, Apps, Collections, Widgets, Your own widgets, Android widgets, Shortcuts. No "..." on these lines.
- Each line has a 20 dp icon and a count. Widgets and Shortcuts now show counts. "Your own widgets" with no folder chosen shows no count (there is nothing to count). Android widgets with none shows 0.
- Initial focus: Games. B inside a kind returns to that line. B on the list closes and returns to what opened it.
- Inside a kind nothing changes, including "B to go back".

### 3.6 Quick panel (top)
- 320 dp wide, 16 dp from the edges. Time (12/24 from the setting) and regional date, battery at the right.
- Rows: brightness slider, volume slider (icon, track, percent, **no word**), Wi-Fi, Bluetooth, "Light or dark", Menu sounds, All settings.
- Spoken labels stay: each slider row has content description "Brightness" or "Volume", plus round 1's state description.
- Without write-settings permission the first row stays a worded row: "Brightness … Allow" or "Not allowed", with the hand-off arrow, as now.
- Unchanged: starts on Brightness; Left/Right steps and repeats; focus cannot leave; B, Back, Start and a tap outside close it; opens and closes mid-balloon as now; scrolls if taller than the screen (below about 460 dp, or large text). Rows are at least 42 dp and grow with text.

### 3.7 Quick page (bottom)
- Four white glass tiles. Only the 42 dp icon well turns dark when on; the card never does.
- Wi-Fi: state from `QuickValues.wifi`; without nearby permission "Allow on the top screen" and a tap opens Settings, Wi-Fi on the top screen (today's rule). Bluetooth likewise. Lock glyph: see Q3.
- Airplane mode: plane icon, "On · Android's panel" or "Off · Android's panel", tap sends the same hand-off as now. No corner arrow (as shown). The wording does describe the tap: it opens Android's Internet panel (`core/system/.../AndroidScreens.kt:37`).
- Menu sounds: On/Off.
- Brightness and volume cards with word labels. Without permission the brightness card reads "Brightness … Allow on the top screen".
- Battery card, then a full-width "All settings".
- At 538x468 and 1x nothing scrolls, including in the Quick sheet. At large text tiles grow (minimum 74), state wraps to 2 lines, names are capped at 1.3x, and the page scrolls (as the app does now).
- Sliders still drag without swiping the pager.

### 3.8 Keyboard (bottom)
- Top row: Cancel pill, centred label (up to 2 lines), and **Show/Hide for passwords and keys only** (otherwise an equal-width gap). Field 56 dp, "Type here" when empty. Keys 60 dp.
- Show toggles the same shared `masked` value as the top popup's switch, so both screens agree. A new password entry starts hidden.
- Shift, Delete, ?123 and ABC are soft grey. The action key (Join, Save and test, Done) is dark. Characters are unchanged. Hold-delete repeats as now. Shift states: see Q3.
- Short bottom screens: keys shrink evenly; below 44 dp the field drops to 48 dp; keys never under 40; nothing is clipped.
- Large text: letters scale within the key. Cancel, Show, ?123/ABC, action and label are capped at 1.3x; the action may take 2 lines.
- Cancel and Show are drawn 38 dp with a 44 dp touch area.
- Never takes focus; no system keyboard.

### 3.9 Bottom screen while Settings is open
- The card fills the space above the Back/Done row. Centred in it: drawing 176x132, name, one line, then the controller hints.
- Landing page: the highlighted card's drawing, title and line. Inside a card: the highlighted row's drawing, name and line. Inside a page (networks, devices and so on): the page title with that row's drawing and line.
- While a choice or confirm popup is open: the row's drawing, name and line stay.
- Battery not charging: the `battery_idle` drawing (round 1).
- Changes follow the highlight at once. The bottom buttons and their actions are unchanged. The keyboard still replaces this view while typing.
- Large text: title capped at 1.3x, line scales, hints wrap, drawing shrinks from 132 toward 48 dp high and then hides. No "..." in the line.

### 3.10 Error screen
- Left: "Wii-S stopped", the new text, then "Start Wii-S" (light, main), "Start with the top screen only", and the note. Right: "Report" card with the report and Share, Copy, Save. Same actions and toasts as now.
- **Start focus: Start Wii-S** (today it is Share). Use `isFocusedByDefault` as well as `requestFocus()`, so the first D-pad press lands there even in touch mode.
- Controller: Down/Up between the two left buttons. Right from either goes to Share. Left/Right across Share, Copy, Save. Up from any of the three goes to the report. Left from Share or the report goes to Start Wii-S. A activates (keep the existing BUTTON_A key-up handling).
- Report scroll: the ScrollView is focusable. Up/Down scroll it. At the bottom, Down moves to Share. At the top, focus stays. The stick works through Android's default D-pad fallback. It shows a focus ring.
- Make the report text non-selectable, because selectable text takes focus and swallows arrows. Copy still copies the whole report.
- Narrow screens: card width = the smaller of 400 dp and 45% of the width. Below 600 dp, one scrolling column. The left column scrolls at large text.
- B and the bottom screen's message are unchanged. The fallback "Wii-S couldn't start" report uses the same layout.

No network, game or permission state changes the error screen, keyboard or Add a tile beyond what is listed.

## 4. Files, in build order

Start only after round 1 is merged into design-polish (see section 7).

**Step 1, data and theme**
- `APP/settings/SettingsHelp.kt` (new): one `internal val SETTINGS_HELP: Map<String, String>`, keyed by card id (thor, wiis, help) and by the 20 row ids. Copy the text of `ST_HELP` in `design/workbench.html` (about line 5387) character for character. It is the only place in the app.
- `APP/settings/SettingsModel.kt` (about line 70): add `val TextEntry.secret get() = id.contains("password") || id.endsWith(".key")`. In `APP/settings/SettingsPopups.kt` (about line 367) use it in place of the inline test.
- `APP/settings/rows/Details.kt` (`DETAIL_TEXT`, about line 111): add `internal fun rowArt(rowId: String, charging: Boolean): String?` including the `battery_idle` rule. Use it in `rows/DetailParts.kt` too. In the "bottom" text change “Top screen only” to “Start with the top screen only”.
- If Q2 = remove: `core/designsystem/src/main/kotlin/app/wiis/designsystem/ThemeSpec.kt:197` and `core/designsystem/src/main/assets/theme/default.json:16`, drop `gridTileSize`. Old themes still load (`ignoreUnknownKeys`).
- `core/designsystem/src/main/kotlin/app/wiis/designsystem/Icons.kt` (`TILE_ICON_PATHS`): add `"phone"` = `M8.5 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM10.8 17.8h2.4`.

**Step 2, `APP/home/HeroHome.kt`**
- `GamesGrid` (1836) and `twoRowCover` (1256): six-column sizing from 3.1.
- `WholeRowsGrid` (2011): add a `columns: GridCells = GridCells.FixedSize(cellW)` parameter. `GlassApps` is unaffected.
- Pass `Modifier.bleed(room.dp, 0.dp)` as `GlassApps` does (1972). `GamesGrid`'s `clipToBounds()` must not cut that side room: clip vertically only, or bleed outside the clip.
- `CollectionsHome` (1860): new width, height 136, bleed; replace the empty branch with the card (its own small composable).
- `Focused` (334): add `SeeAll`. Handle it in `captionFor` (near 1046), `menuTitle`/`menuFor` (731, 748), and the Select branch (about 552).
- X handler (about 562): also allow it when `state.view is HomeView.InSystem`.
- `HeroBody` (about 1151): under `Section.Collections`, render `HomeView.InSystem` with `SystemGames`.
- `HeroActions` (about 211 and 280): pass the `back` value through `openSystem`.

**Step 3, `APP/home/HomeViewModel.kt`**
- `HomeView.InSystem(systemId, back: String? = null)` (80).
- A constant key for the empty card, such as `collections:empty`.
- `openSystem` (278) takes `back`.
- `selectSection` (230) and `hideCollection` (316) target that key when the list is empty.
- `closeView` (286): use `back`; if it is the empty key and collections now exist, use `colKey(first)`.
- `onReturnedHome` (about 906): when it forces `section = Games`, clear `back`.

**Step 4, `APP/home/BoardPage.kt`**
- `EmptyBoard` (440) and its caller: outlines with the existing `dashed()` (392) and `Geometry` (250); new card face.
- `AddTilePicker` (749+): order, icons through `MenuRow`'s `leading`, counts, initial focus (already index 0). Use `TileIcon` for gamepad, widget, code, phone, settings, and `SectionIcon` for apps and collections. Round 1 already renames "Your own widgets".

**Step 5, controls, panel, Quick page**
- `APP/settings/controls/Controls.kt`: extend, do not copy. `SettingSlider` gets `showLabel` (off: set the content description), `ringThumb` (white thumb, 2 dp ring in the fill colour) and `height`. `SettingChoiceRow` and `SettingSwitch` get `height`. `ControlRow`/`SliderTrack` must allow an explicit 44 dp on touch (today it clamps to 48 and the track is 52). Defaults stay, so Settings pages do not change.
- `APP/settings/quick/QuickPanel.kt`: margin, padding, gap, row heights, header sizes, "Light or dark".
- `APP/settings/quick/QuickPage.kt`: tiles, slider cards, Allow card, battery card, full-width button.
- In both, provide `LocalCardColour` = `style.tabActiveFill` so fills and switches match the mock in any theme (`settings/CardColour.kt:14`). Reuse `QuickValues`, `rememberClockText` and round 1's `regionalDate`.

**Step 6, keyboard and bottom Settings**
- `APP/settings/keyboard/BottomKeyboard.kt`: sizes from section 5, Show button through the existing `onEdit`. `KeyboardState.kt` characters are unchanged.
- `APP/settings/SettingsBottom.kt`: fill-height card, row art via `rowArt`, `SETTINGS_HELP`, wrapping hints (`FlowRow`). Remove the separate `under` line. Reuse `PAGE_TITLES` (`settings/rows/Pages.kt:45`), `Illustration`, `controllerLine` and `BottomButton`.

**Step 7, `APP/CrashScreen.kt`**
Still plain views only: no Compose, no theme loading, no app graph. `CrashLog.kt` logic is unchanged; only its comments that quote the old button name.

**Step 8, `design/workbench.html`**
- Quick page heights: slider and Allow cards 44, battery 48, button 48 (the code says 50/56/46, but the browser squeezes them; see section 5).
- Bottom Settings: keep the row drawing during popups (drop `&& !r.popup` in `renderSettingsBottom`, about line 5390).
- "See all games" and B: match the Q1 answer.
- Q2 = remove: drop the control at about line 1572, `gridTileSize` in the `proposal` JSON, and `twoRowCover`/`mock.coverSize` (about 3743 to 3768).
- Match the Q3 answers.

**Step 9, docs**
- `docs/DESIGN.md`: a Proposed table for section 5's new rows. Mark as superseded: line 143 (system games size), the board "Empty page" row (about lines 196 to 210), and line 255 (lock) if Q3 follows the mock.
- `docs/SETTINGS.md`: quick panel and bottom screen sections (about lines 150 to 216), and line 68.
- `docs/BLUEPRINT.md`: lines 101, 102, 114 (crash buttons) and 183 (`twoRowCover`).

**Step 10, tests** under `app/src/test/kotlin/app/wiis/launcher/`: `screenshots/HeroScreenshots.kt` (top-16 to 19, board, add), `QuickScreenshots.kt`, `SettingsScreenshots.kt`, `SettingsLargeTextTest.kt`, `LaunchSmokeTest.kt:322-340`, and a new help-lines test.

## 5. Design values

**Existing tokens** (no change): screenPadding 28, tileGap 18, tileRadius 18, glass radius 18, panel radius 24, `room()`, focus ring 3 and gap 1, dashed stroke 1.6 with inset 2, row radius 14, crash ring #3FD39A 3 dp, accent (#23212D light, #ECEAF3 dark; equals the mock's "pill").

**Approved as shown** (from the mock; dp/sp):

| Surface | Values |
|---|---|
| Grids | 6 columns (about 114); collections 4 columns, 180 x 136 |
| Empty collections | 262 tall; padding 0/36, gap 24; text gap 10; title 28/700, line 1.15; body 15/500, line 1.45, max 330, muted; pill 44, radius 22, padding 12 left 20 right, gap 10, 15/700, 24 A badge; art 300x200, three 104x138 cards radius 14 at (18,36,-9°,n64), (178,36,+9°,gc), (98,22,0°,nds), gradient system colour +25% white to +12% black, shadow 0/4/12 at 16%, 60 white console glyph |
| Empty board | outline alpha 0.32 (was 0.35); card 2 places; padding 22; gap 16; circle 44, plus 24 stroke 2.4; title 20/700; label muted |
| Add a tile | icons 20, glass text |
| Quick panel | 320 wide, margin 16, padding 16, gap 6; rows 42; time 28/700, line 1.05; date 13/500; battery 14/600; sliders' percent 13/600, width 34; All settings 48, radius 24, 4 above |
| Quick page | gaps 10; tiles 74, radius 18, padding 14, gap 12; well 42, icon 22, off fill 9% text; name 15/600; state 12/500 muted; slider cards radius 16, padding 16, gap 12, icon 20, label 14/600 width 78 (minimum), value 13/600 width 38; track 8, thumb 24 with 2 ring; battery radius 16, gap 14, icon 22, percent 20/700, bar 10 radius 5 at 12%, fill Thor card colour, line 12 |
| Keyboard | padding 14/12/12, gap 10; top row 40; Cancel 38, radius 20, padding 16, 14/600; label 14/600; Show 38, 13/600; field 56, radius 14, 20/500; keys 60, radius 12, gap 4, 21/500; row 3 inset 24; Shift and Delete 74 (Delete 48 in symbols); ?123/ABC 74, 15/600; symbols `<` `>` `?` 48; space flexible, 14 muted; action 122, 16/600; soft keys glass text at 9%, no border; icons 24, stroke 2 |
| Bottom Settings | padding 16/20, gap 14; card radius 20, padding 16/20/18; inner gap 8; drawing 176x132; title 28/700, line 34, 8 above; line 17/500 muted, line 1.4, max 400, balanced; hints gap 18, 6 above; buttons 56 |
| Error screen | background #17151F, text #F4F2FA, muted #B9B6C6, buttons #34323F, card #211F2B, main button #F4F2FA with #23212D text; padding 32, column gap 28; title 32/700; body 16, line 1.5; main 56; second 48, gap 12; note 13 centred; card 400, radius 24, padding 16, gap 12; "Report" 16/600; report monospace 12, line 1.55; three buttons 40, 14, gap 8 |

**New, to add to DESIGN.md as Proposed**

| Value | Why |
|---|---|
| Grid on short screens: shrink to fit two rows, minimum 72, six columns left-aligned | The mock only covers 833x468 |
| Empty collections: art hidden when text would be under 330; title cap 1.3x; body gives up lines first | Narrow, short and large text |
| Empty board card spans 3 places when 2 are under 240 or font above 1.3; title cap 1.3x | Text would not fit |
| Quick page slider cards 44, battery 48, button 48 | What the approved picture actually shows (43.6 and 48.8); the written 50/56 do not fit 468. Total = the app's 382 exactly |
| Quick page at large text: tiles grow, names capped 1.3x, state 2 lines (the mock ends it in "..."), page scrolls | No cut words |
| Panel keeps the app's icon 20 and track 6/thumb 14 to 18 (mock 19 and 5/14) | 1 dp differences in shared controls |
| Keyboard on short screens: keys down to 40, field 48 when keys are under 44 | Fit |
| Keyboard large text: word keys and label capped 1.3x, action 2 lines; Cancel/Show touch 44 | Fit and touch size |
| Bottom Settings drawing shrinks to 48 high then hides; hints wrap | 2x text |
| Error screen: card min(400, 45%), one column under 600; ring drawn with 1 gap; ring on the report area | Other widths, and a visible ring on the light button |

## 6. Acceptance checks

Grids and collections
1. At 833x468, All games, a system and a collection each show exactly 6 columns and 2 whole rows; first tile's left = title's left (28); sixth tile's right within 1 dp of the status pill's right.
2. At 731x411, 960x540 and 686x386 there are 6 columns and 2 whole rows. At 641x360: 6 columns, one whole row, no half row.
3. Focused tiles in columns 1 and 6, top and bottom rows, show the whole ring and growth.
4. Down/Up keeps the column; scrolling moves whole rows; returning from a game lands on its tile.
5. Collections shows 4 columns, 180x136 at 833, on the same edges, ring unclipped.
6. A theme file with `"gridTileSize": 96` loads and still gives 114. (Q2 = remove: the field and workbench control are gone.)

Empty collections
7. With none, the card is focused on entering; hints are A Select, B Home; B goes Home; Select opens Settings.
8. A and tap open All games with the Collections tab lit, focus on the first game; X pins and unpins.
9. B returns per Q1.
10. From there, add a game to a new collection, press B: the grid shows with focus on a card (focus never lost).
11. Delete the last collection: the card appears and has focus.
12. With no games folder or zero games there is no pill and nothing crashes or traps focus.
13. After playing a game from that grid, the grid still shows and B goes to the All games tile.
14. At 2x and at 641x360 the pill is whole; no overlap with the art.

Empty board and Add a tile
15. A 6x3 empty page shows one card over two places and 16 dashed outlines that neither focus nor tap.
16. A on the card opens Add a tile; after adding, outlines are gone; removing the last tile restores them with focus on the card. Arranging still shows "+" cells.
17. The list is in the stated order, without "...", each with an icon; counts on every line (none only for unchosen own-widgets folder); focus starts on Games.
18. B from inside a kind returns to that line; B again closes and restores focus.

Quick panel and Quick page
19. The panel's slider rows have no visible word, and are found by the spoken labels "Brightness" and "Volume" with their percent.
20. Left/Right still steps and repeats; focus cannot leave; B, Start and outside tap close it, including during the balloon.
21. 12 and 24 hour settings both show correctly in the header.
22. Without write-settings, panel and page show the worded Allow row or card, and it leads where it does today.
23. Quick page at 538x468, 1x: no scroll in the pager or the sheet; heights 74/44/48/48; only icon wells turn dark.
24. Airplane shows the plane icon and "Off · Android's panel"; tap opens the panel on the top screen.
25. At 2x no text is clipped or "..."-ed in a tile; the page scrolls to All settings.
26. Dragging a slider does not swipe the pager.

Keyboard
27. 538x468: keys 60 dp, nothing clipped, in letters, symbols, password and "Save and test" states.
28. Show appears only for passwords and keys; toggling updates the top popup's switch, and the reverse.
29. At 2x and at a 360 dp high bottom screen all keys and the action label are whole.
30. No key is focusable; the source contains no `canFocus = true`; no typed text is logged.

Bottom Settings
31. All 3 cards and 20 rows show exactly the workbench line (unit test comparing `SETTINGS_HELP` with `ST_HELP`, and every tree id has one).
32. The card reaches down to the buttons; drawing 176x132; name; line.
33. Highlight a row: it updates. Open a page: page title with the row's art and line. Open a popup: the row's drawing stays.
34. At 2x the title, line and hints are whole, and Back/Done stay on screen.

Error screen
35. No Compose imports in `CrashScreen.kt`; Start Wii-S is focused first and A starts the app.
36. Every button and the report are reachable by D-pad as in 3.10; a long report scrolls to both ends and focus can leave.
37. Share, Copy, Save behave as before; the second button leaves the bottom screen off.
38. At 686x386 and 2x every control is reachable.

General
39. Screenshots, light and dark, at 833x468 and 538x468 of each changed surface, compared with the workbench; large-text shots for the keyboard, Quick page, bottom Settings and empty card.
40. All existing tests pass, including the workbench parity tests.
41. Motion Off: nothing animates.
42. Docs updated as in step 9, new values listed as Proposed; no round 3 item built; no model names.

## 7. Risks, guards and merge order

**Merge order:** round 1 (`polish-r1`), then the Home button branch, then round 2 built on that result, then round 3.
- **polish-r1** (tip 76fc1c4, plus uncommitted `ui/WholeRows.kt` and tests when I looked) changes files round 2 needs: `HeroHome.kt`, `BoardPage.kt`, `HomeViewModel.kt`, `CompanionActivity.kt`, `QuickPanel.kt`, `Controls.kt`, `Details.kt`, `DetailParts.kt`, `Icons.kt`, `Illustrations.kt` (`battery_idle`), `ThemeSpec.kt`, `default.json`, `WholeRows.kt`, `workbench.html`, DESIGN.md. It must land first.
- **home-button** (tip 17aebdb) has uncommitted fixes in `HomeButtonLogic.kt`, `settings/rows/Details.kt` (Home button section) and its plan doc, plus tests and small workbench/script lines. Its `Details.kt` hunk does not overlap round 2's. Committed state merges cleanly with polish-r1. It can go in whenever ready; do not hold round 2 for it.

Risks:
- Six columns silently becoming five or seven through px rounding. Use `Fixed(6)` and test a non-integer density (the Thor's).
- Side room clipped by `clipToBounds()`. Checks 3 and 5.
- Lost focus around the new Collections path (empty key gone, section forced to Games). Checks 10, 11, 13.
- Changing `Controls.kt` alters Settings pages. Keep defaults identical and compare Settings screenshots.
- Keyboard fits 468 with zero spare: any extra padding overflows.
- A shown password must never be logged or saved; Show must not persist to the next entry.
- The error screen must not gain dependencies, because it has to work when everything else fails.
- Check on the Thor that Android's Internet panel really offers an airplane switch. The code cannot show this. If it does not, `AndroidScreen.Airplane` exists (`AndroidScreens.kt:41`); ask the user before changing.
- Disk and CPU are short: run Gradle one job at a time, and never `./gradlew --stop`.

**Seen in passing, not part of this plan:** in a collection opened from the Collections section, the hint says "X Pin" but the X guard (`HeroHome.kt` about 562) ignores it. After playing a game from such a collection, the section switches to Games and B may lose focus. The lead may want to raise these.

## 8. Questions for the user

1. **After "See all games", what should B do?**
   Recommended: go back to the Collections card, since B elsewhere returns you where you were. The mock-up goes to Home instead.
2. **The theme setting "Game tile size inside a system" no longer does anything with six games a row. Remove it?**
   Recommended: remove it and its workbench control (old theme files still load). The alternative keeps it as a maximum size, so a low value would make smaller tiles that stop short of the right edge.
3. **Three states the mock-ups did not really show you. Take these?**
   Recommended: (a) keyboard Shift when on: keep the app's dark key, with the bar for caps lock (the mock's one-tap Shift is a grey barely different from off); (b) quick panel "Light or dark": keep the app's moon icon (the mock shows a sun in light mode, like Brightness above it); (c) a Quick page tile that needs permission: follow the mock, words only ("Allow on the top screen"), without the 15 dp lock the app has now (that lock is still Proposed).
