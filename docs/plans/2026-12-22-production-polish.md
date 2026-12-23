# Production polish, round 1: build plan (2026-12-22)

Shipped as 0.8.5 on 2026-12-23.

## Decisions after the plan was written (these win over the text below)

- **Q1, clearer colours: yes, as shown in the picture.** Light mode only; dark mode is unchanged. Copy the workbench: `clearOn`, `atLightness`, `tileInk`, `tabInk` and the 20 dp header in `systemViewHtml`. Home tiles: the drawing's first colour is the console colour lowered in lightness (hue and saturation kept) until 3:1, the second is 18% darker. Corner tabs: a dark drawing (#23212D) where white is under 3:1. Tiles, edges and tabs keep their colours.
- **Q2, Menu sounds: "10 sounds" with nothing beside it** once any sound is the user's own; "from the theme" only when none are.
- **Q3, a scan that finds nothing: "nothing new"** beside "22 games" until the page is left.
- **Q4, corner tab line: keep 2.4**, as drawn in the approved picture; DESIGN.md is corrected.
- "All consoles" on the bottom screen in dark mode is nearly invisible in the app (1.19:1): draw it as the workbench does, in the last-played console's colour.
- Round 2 (Quick page, quick panel, six games a row, empty pages, keyboard and more) is separate. Do not build it here.

# 1. The request

The task: "Write the build plan for 'Production polish, round 1'... The mock-up is design/workbench.html on this branch; the app must match it."

Later message: "The user has now approved everything in 'Production polish, round 1'. That covers the second set of console drawings (all 18, both sizes) and the big values that were waiting... Plan them as normal steps... Still open: any colour change for a drawing below 3:1 on its tile."

User answers, as passed on in the coordinator record (their author is not established there; `docs/DESIGN.md` at 83c1aaa records the same approvals):
- Console drawings first: "Redraw some", "Not recognisable" (DS or 3DS, Game Boy or Color, PSP or Switch, Wii or Wii U, Nintendo 64). Second set: "Approve all".
- Settings changes, the new bottom screen, and the big values: "Approve as shown".
- Dates: follow the device's region everywhere.

# 2. What it means

**Top screen.** Each of the 18 consoles gets its own drawing on Home tiles (today 18 consoles share 10 shapes). Settings pages get their own drawings and lead with a big value. Repeated facts go. Some wording changes. Dates follow the region. Navigation, focus, buttons and the left list's short values stay as they are.

**Bottom screen.** Stats shows one big total with a trend line and a three-line facts card, all in the console's colour, with up to 6 recent sessions. Achievements shows whole rows only, with "N more" under them. Pin gets a visible edge. Console drawings and dates change here too. Tabs, pager, Quick page numbers and Play stay. The bottom screen still never takes focus.

**Workbench.** It is already the mock-up. It needs a few fixes where it overlaps or disagrees with itself (step 8).

**Backend.** Recent sessions go from 4 to 6. A date-format helper is added. The unused `statColors` theme setting is removed. Theme name becomes "Wii-S". No new permissions, network calls, stored data or key handling.

**Docs.** `DESIGN.md`, `SETTINGS.md`, `BLUEPRINT.md`.

# 3. Behaviour

No new buttons, keys or screens. No new animation except the settle on the Achievements list.

**Console drawings**
- Box of 28 dp or more, and the console has a detailed version: draw the detailed one, outline 1.6, details 1.05 (some 1.7), whatever width the caller asked for.
- "all" at 28 dp or more: width 1.6.
- Under 28 dp: the simple version at the caller's width.
- Unknown id: the "pad" drawing.
- Light/dark: same shapes, existing colours. Focus, press and Motion levels behave as today.

**Settings (top screen)**
- Big values update live while the pane is open: brightness, volume, art progress, scan, charging, theme import.
- The caption sits beside the value if both fit on one line. Otherwise it goes under the value. They never overlap or get cut.
- Screen and Sound sliders in the panes show no number. Left/Right still steps 5% and the big value follows. The slider's spoken value is still announced. Quick settings (top panel and bottom page) keep their numbers.

| Pane | Lead value and caption | Rest of the pane |
|---|---|---|
| Theme | theme name, "built in" or "imported" | Text "Colours, fonts and sounds come from the theme." One fact "Font" (display and body names, once each, joined " and "). "Active theme" and "Fonts" go. A font failure line stays. Buttons unchanged |
| Menu sounds | "10 sounds" (from `SOUND_EVENTS.size`), "from the theme" (see Q2) | Switch, Choose sounds |
| Box art | "{found} of {total}", "games have art" ("game has art" when total is 1). Running: "Fetching…", "{checked} of {total}". Total 0: "No games yet" | Off: line "Off: covers already fetched are hidden too.", lead still shown. The status summary line goes. "Last problem" stays |
| Widgets | "N widgets" or "1 widget", "of your own". No folder: "No folder yet". Empty folder: "No widgets yet". List still loading: "Looking…" | Facts "Folder" and "Widgets" (names). "In it" goes. Note reworded as in the mock |
| Games folder | "N games", "on M consoles" ("1 game", "1 console"). Not scanned: "Not scanned yet". Scanning: "Looking…". No folder: "No folder yet" | Fact "Folder" only. "Found" goes. Unreadable and kept-games notes and buttons stay (see Q3) |
| Bottom screen | Switch off: "Off". On and showing: "Showing". On and no companion: "Not showing" | Line "Turning it on also undoes the crash screen's “Top screen only”." Switch, "Drawn by". "Now" fact goes |
| Home app | "Wii-S", "is the home app". Or "Another app", "is the home app now" | Not home: "Wii-S opens when you press Home once it is Android's home app." and the existing button. Home: note "To use another home app, choose it in Android's settings." "Home app" fact goes |
| About | "Wii-S {version}", "on {maker model}" ("on this Thor" if both blank) | Facts Android ("13", no API), Security patch (long regional date), Chip, Memory. Device, Wii-S and Theme go. System update button stays |
| Battery | unchanged | Drawing has the bolt only while charging; it swaps at once on plug or unplug. "Charging from" only while charging |

**Stats (bottom)**
- Lead row: big total "Played in total", trend line beside it (hidden when the theme has `sparklines` off), facts card to the right.
- Game facts: Sessions, Time per session, Time per week. Console or all: Games played, Sessions per week, Time per week. Missing numbers show "–".
- Drawing colour: `readableOnGlass(console colour, or accent for all/collection)` for trend, chart, recent bars. Top games bars use each game's console colour through the same function.
- No icons beside card titles.
- Recent sessions: up to 6. If they don't all fit (large font), draw only whole rows, same for Top games. No scrolling there.
- "Not played yet" and "Sessions are counted from Wii-S 0.4.0 on." stay.

**Achievements (bottom)**
- All rows fit: list as today, no line.
- Otherwise only rows wholly inside the list are drawn. A drag or fling settles with a row at the top. "N more" counts rows below the last whole one and updates while scrolling. At the end the line is blank but keeps its height.
- Settle: Motion Off jumps; Calm and Normal use the standard settle.
- Not even one row fits: ordinary scrolling, no line.
- Filter change, or a new game or console: back to the top. A filter with no rows says "Nothing here" (as the mock does).
- A horizontal swipe on the list still changes page.
- The top screen changing the highlighted game mid-scroll or mid-swipe shows the new game's list from the top, with no stale count.
- Game facts icons are muted text colour.
- Sign-in, unsupported, offline and loading states are unchanged.

**Pin.** Card-fill button with a 1.5 dp muted outline, label "Pin" or "Unpin". Tap and pressed state as today. Same look when Play is absent. Play unchanged.

**Dates.** Read the region at the time of drawing, so a region change shows on return. Clock widget: if the long date doesn't fit, use the short one; never cut it. Times still follow the existing 12/24-hour setting.

**Permissions, network, games.** No new cases. Without "change system settings", Screen keeps its existing permission control. Offline art fetch keeps its "Last problem" line.

# 4. Files

Short names below; all under the root.

**Step 1: words and theme name**
- `core/designsystem/src/main/kotlin/app/wiis/designsystem/ThemeSpec.kt`: line 35 default name "Wii-S". Add `val ThemeSpec.title` that returns "Wii-S" for names matching `^Draft \d` (mirrors the mock's `themeTitle`, line 4536, so old exported themes read right). Use it in `SettingsValues.kt`, `ThemeDetail` and `Choices.kt`. Reports keep the raw name.
- `core/designsystem/src/main/assets/theme/default.json`: line 3 name "Wii-S".
- `app/src/main/kotlin/app/wiis/launcher/settings/rows/Choices.kt`:
  - `bottom.method` (lines 103-113): title "Drawn by"; `window` = "Wii-S" / "Recommended" / `screens`; `app` = "A separate app" / "Try this if the bottom screen stays empty" / `external`. Ids stay.
  - Line 46: the sub becomes just `says` ("Follows Android", "Light", "Dark"), no theme name.
  - Line ~172: "Your own widgets on the page below Home stop showing. Your files stay where they are."
- "HTML widget(s)" to "Your own widget(s)": `home/BoardPage.kt:789`, `home/HeroHome.kt:1098`, `home/Widgets.kt:449`. Leave the file-type detail "HTML" at `BoardPage.kt:779`.

**Step 2: dates**
- New `app/src/main/kotlin/app/wiis/launcher/ui/Dates.kt`: one function, `android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)` plus format.
- `companion/CompanionPages.kt:987` `shortDate`: skeleton "MMMd".
- `settings/quick/QuickPanel.kt:199`: "EEEEMMMMd".
- `home/BoardPage.kt:630-631`: "EEEEMMMMd" big, "EEEMMMd" small, with the fit fallback.
- `settings/rows/Details.kt:669` security patch: parse `yyyy-MM-dd` with `Locale.US`, show "yMMMMd", raw text if it won't parse.
- Leave alone: `ui/Common.kt` (lines ~124, ~219) and `Details.kt:471`, already regional; diagnostics at `Report.kt:32`, `CrashLog.kt:41,106`, `CompanionPlacer.kt:94`.

**Step 3: console drawings**
- New `core/designsystem/src/main/kotlin/app/wiis/designsystem/ConsoleArt.kt`: copy the inner SVG strings of `CONSOLE_ART` (`design/workbench.html:2694`) and `CONSOLE_DETAIL` (`:2717`) unchanged. Small parser for `path`, `rect` (with `rx`), `circle`, and group or path `stroke-width` (`W2`=1.05, `W3`=1.7, and literal numbers). Parse once and cache.
- `Icons.kt`: remove `ConsoleShape` and `consoleShapeFor` (lines ~24-60) and the old shape drawing. `ConsoleIcon` (line 62, default 1.7) and `ConsoleGlyph` (line 146, default changes 2.2 to 2.0) draw from the new data with the 28 dp rule (mirror `consoleGlyph`, workbench:2738). Keep the grid helper other icons use and the gradient `brush` parameter.
- No call site needs changing. Tab `ui/CardParts.kt:101` keeps 2.4 (Q4).

**Step 4: Settings** (`app/.../settings`)
- `rows/Details.kt`:
  - `DETAIL_TEXT` (101-122): `"clock"` art "theme" to "hints"; `"sounds"` "sound" to "sounds"; `"homeapp"` "about" to "home"; `"android"` "about" to "android". `"theme"` drops "Make one in the Design Workbench."
  - `leadFor` (125-137) or each pane: add the leads in section 3, using `BigValue` and existing data (`graph.art.status`, `LibraryStatus` at `HomeViewModel.kt:61`, `SOUND_EVENTS`).
  - Edit `ThemeDetail` (~478-489), `MenuSoundsDetail`, `ArtDetail` (~515-528), `WidgetsDetail` (~530-546), `GamesDetail` (~565-603), `BottomDetail` (~605-622, label "Drawn by"), `HomeAppDetail` (621-627), `AboutLead` and `AboutDetail` (~659-676).
  - Sliders at lines ~339 and ~362 hide their number.
  - Do not edit `HomeButtonSection` (~275-315).
- `rows/DetailParts.kt`: `BigValue` (line 99): put the caption under the value when they don't fit side by side (reuse the existing long layout, 2 dp). `DetailPane` (line 60): use art "battery_idle" when the battery row is not charging.
- `controls/Controls.kt:168` `SettingSlider`: `valueText: String?`; null hides the 44 dp text at line 240 and lets the track fill. Other callers unchanged.
- `designsystem/Illustrations.kt`: add "battery_idle" (next to line 70) from the mock's `BATTERY_ART` (workbench:4294).
- Do not touch `rows/Report.kt`; `artSummary` stays for the report.

**Step 5: bottom screen** (`app/.../companion`)
- `CompanionPages.kt`:
  - Replace `StatNumber`, `StatCard` and `StatsLayout`'s top row (~250-330) with a lead card and a facts card. Reuse `Sparkline` (328) and `glassBox(style, cardShape(style))`.
  - `GameStatsPage` (257) and `SystemStatsPage` (278) use their `color` parameter. `PlayChart` (356), `RecentSessions` (489) and `TopGames` (511) take it.
  - `CardTitle` (535) loses icon and colour. Delete `statColor` (569).
  - `PlayFact` (599) loses `colorIndex`; `FactsCard` (852) uses `style.glassTextMuted`.
  - Both achievement lists (676, 741): whole rows, snap, "N more". Delete the empty `bottomFade` (918).
- `PageIcons.kt`: delete `History` and `Repeat` if nothing else uses them; keep `Trend`.
- `CompanionActivity.kt`: `StatsFor` (~287-320) passes `style.spec.readableOnGlass(...)` (`ThemeSpec.kt:67-97`); `AchievementsFor` (~354-364) drops colour indexes; `PlayAndPin` (415-430) marks Pin as outlined.
- `settings/controls/Controls.kt:299` `SettingButton`: add `outlined` (touch path, ~463): fill `style.glassFill`, border 1.5 dp `style.glassTextMuted`.
- `ui/WholeRows.kt`: put both new helpers here (a non-scrolling column that places only whole rows; a lazy list that shows and snaps to whole rows with a remaining count). Follow `WholeCardsColumn` (82). Don't write a second copy elsewhere.
- `stats/Stats.kt:123`: `take(4)` to `take(6)`.

**Step 6: remove `statColors`**
- `ThemeSpec.kt:529`, `default.json` (~266), workbench `proposal` JSON (line 394), editor rows (1756-1759), `STAT_DEFAULT`/`statColor` (2294-2295), unused `statCardHtml` (2377).

**Step 7: tests** (see checks 34-38).

**Step 8: workbench** `design/workbench.html`
- Step 6 edits, and name "Wii-S" in the `proposal` JSON (`WorkbenchParityTest`, `ThemeSpecTest.kt:115-162`, requires it to equal `ThemeSpec()`).
- `bigValueHtml` (5072): let the caption wrap under. Today "Another app" and "is the home app now" visibly overlap on the Home app pane.
- `topGamesHtml` (2413): bars use `stReadable`.
- "HTML widgets" in `KIND_NAMES` (3240) and the maker text (373).

**Step 9: docs**
- `docs/DESIGN.md`: add the Proposed rows from section 5; note line 121 no longer has `statColors`; mark old Stats rows (lines 96, 110) as replaced.
- `docs/SETTINGS.md`: rows at lines 58-72 and the looks list around 100-104.
- `docs/BLUEPRINT.md`: Stats description (lines 130-135).

**Overlap with the Home button work.** Testers are in other worktrees; don't touch them.
- Code files in both: `settings/rows/Details.kt` (`HomeButtonSection` must stay as is), `rows/Choices.kt` (`home.mode` is theirs), `rows/DetailParts.kt` (they changed `ChoiceControl`; we change `BigValue` and `DetailPane`). `rows/Report.kt` is theirs and not touched here.
- Shared non-code: `design/workbench.html`, `DESIGN.md`, `SETTINGS.md`, `BLUEPRINT.md`.
- `home-button-break1` (c737ad1) reports two failing cases (stale press, focus pulled from the list). Their fixes will likely land in these areas, so merge that work in before release and re-run both sets of tests.

# 5. Design values

| Value | Status |
|---|---|
| 18 drawings; 1.6 outline, 1.05 details; 28 dp switch | Existing, approved row "Console drawings" |
| Corner tab line 2.4 | Existing in app and mock; the row says 2 to 2.2 (Q4) |
| Stats lead: 36 sp bold total, "Played in total" 13 sp muted, trend 44 dp beside it | Existing, approved "Stats: lead" |
| Lead row layout: widths 1.55 to 1, gap 10, min height 88; lead card padding 12x14, gap 18; facts padding 10x14, spread evenly | Existing, as drawn in the approved mock |
| Facts 12 sp names, 14 sp values | Existing, approved "Stats: other facts" |
| Console colour at 3:1; no title icons; 6 sessions | Existing, approved rows |
| "N more": 12 sp medium, page muted text, 18 dp line, 10 dp above; row gap 6 | Existing, approved and as drawn |
| Pin: glass fill, 1.5 dp muted line | Existing, approved "Bottom Details: Pin" |
| Big values, plain words, regional dates, per-row drawings | Existing, approved rows |
| Whole rows in Recent sessions and Top games | Existing rule (DESIGN line 136) |

**New, add as Proposed**

| Proposal | Why |
|---|---|
| Caption drops under the big value when both don't fit | Prevents the overlap seen in the mock and at large fonts |
| Stats at large text: the total stops growing past 1.3x (the `BigValue` rule); fact names wrap, values are never cut; the row grows beyond 88 | 88 dp can't hold 1.3x or 2x |
| Achievements: ordinary scrolling if no whole row fits; settle jumps when Motion is Off | Keeps the list usable |
| Clock widget uses the short date if the long one doesn't fit | Some regions are much longer |
| State wording not in the pictures: "No games yet", "1 game has art", "No folder yet" for Games, "No widgets yet", "Looking…" for Widgets, "on this Thor", "Not showing" | Each state needs a true lead |
| The new widgets confirm text and "Your own widget" (singular) | Follows the approved rename |
| Font failure line stays on Theme | The mock drops all status; a failure should not be silent |

# 6. Acceptance checks

**Console drawings**
1. All 18 Home tiles show different drawings matching the workbench, light and dark.
2. At 28 dp and up the detailed version shows; corner tabs and the 20 dp header show the simple one. An unknown id shows the pad.
3. A test compares the Kotlin strings with `CONSOLE_ART` and `CONSOLE_DETAIL` and fails on any difference. Every entry parses.
4. Bottom system Details, the achievements console header and the art-dock layout show the same drawing set.

**Stats**
5. Game: total, caption, trend and exactly "Sessions", "Time per session", "Time per week". Console: "Games played", "Sessions per week", "Time per week". No four old boxes.
6. With `sparklines` off, no trend line and no broken gap.
7. Trend, chart and bars are the console's colour, at least 3:1 on the card for all 18 consoles, light and dark.
8. No icons beside card titles. 8 sessions stored shows the newest 6.
9. At 1x, 1.3x, 2x, with totals like "1234 h", nothing overlaps, is cut, or shows a partial row.
10. Never played, one session, and "all consoles" render without crash or blank cards.

**Achievements**
11. With 12 achievements, only whole rows show and "N more" equals the rows below. It updates on scroll and is blank at the end.
12. Every drag or fling ends with a row top at the list top, including at the end of the list.
13. No line when everything fits. At 2x with a very long title, rows stay reachable.
14. Filter change and subject change return to the top; an empty filter says "Nothing here".
15. Horizontal swipe on the list still changes page. Facts icons are muted.

**Pin**
16. Outline visible at 3:1 or better against the page, light and dark; same height as Play; "Pin"/"Unpin" toggles.

**Settings**
17. Clock shows the "hints" drawing, Menu sounds "sounds", Home app "home", Android settings "android".
18. Battery drawing has a bolt only while charging and swaps with the pane open.
19. Each row of the section 3 table shows its lead and facts in every listed state (art: off, running, zero games, one game; widgets: none, empty, one, many long names; games: no folder, not scanned, scanning, one, unreadable folders; bottom: off, showing, not showing; home: both; about: blank maker, blank or bad patch date).
20. No removed fact appears anywhere in these panes.
21. "Another app" / "is the home app now" does not overlap at 1x, 1.3x or 2x. No lead overlaps at any of these, including a 60-character theme or Wi-Fi name.
22. Screen and Sound pane sliders have no number; the big value tracks them; Quick settings still show numbers.
23. Focus order, Up/Down, A, B and L1/R1 work as before. No `canFocus = true`.
24. "HTML widgets", "Method", "Window"/"App" as option titles, "Draft 4" and "(API" appear in no on-screen text outside the Report and crash screen.
25. A theme named "Draft 4" imported from a file shows as "Wii-S". A theme that still has `statColors` imports without error.

**Dates** (Quick panel, clock widget, sessions, unlock dates, security patch)
26. en-US puts month first ("December 22"), en-GB day first ("22 December"), de-DE and ja-JP use their own forms, matching `getBestDateTimePattern`.
27. Security patch 2025-09-05 reads "September 5, 2025" in en-US.
28. Clock widget at both sizes never cuts the date, in de-DE at 2x.

**Backend**
29. `Stats.game` returns up to 6 recent, newest first.
30. No `statColors` or `companion.statColors` left in code, theme or workbench.
31. No new permission, network call or preference; key handling untouched.

**Workbench and docs**
32. Workbench opens with no console errors; Home app pane has no overlap; top games bars are readable.
33. `DESIGN.md` has the Proposed rows, none marked approved by the builder; `SETTINGS.md` and `BLUEPRINT.md` match the app. No model names.

**Tests and screenshots**
34. Update `StatsTest.kt:99-103` (expect 14 down to 9), `BreakerRound6SettingsTest.kt:150` (no "Found"), `CompanionScreenshots.kt:86,105` (no `colorIndex`).
35. New tests: drawing parity, date helper by locale, whole-rows helpers, theme title, caption drop.
36. Existing tests pass, including the parity, KeptGames and Home button tests.
37. Screenshots, light and dark: Home tiles, Stats (game, console, not played), Achievements (top, scrolled, game and console), Details with Pin, each changed Settings pane.
38. The Stats, Achievements and Settings shots also at 1.3x and 2x, with long names.

Disk space is short and testers are using the machine, so the builder should check free space before running Gradle and never use `--stop`.

# 7. Risks

- **Clashing with Home button fixes.** Keep edits to `Details.kt`, `Choices.kt`, `DetailParts.kt` to the named functions and merge their tip before release.
- **Theme parity.** `ThemeSpec`, `default.json` and the workbench JSON must change together.
- **Drawing data drift or slow drawing.** Parity test; parse once, not per frame.
- **`BigValue` affects every pane**, including the Home button "On". Screenshot them all.
- **Whole-rows lists.** Variable row heights can make snap or count wrong; test the last row, one row and filter changes. Hidden rows must not take taps.
- **Date patterns under Robolectric** may differ slightly from a device; assert order and compare with the platform pattern, not hand-typed punctuation.
- **Region dates inside English text** (for example Japanese) are expected from "follow the region everywhere".
- **Removing slider text** must not remove the spoken value or break tests that read it.

# 8. Questions for the user

**Q1. Should faint console drawings get a darker colour?** Not a build step until you say.

Measured on the workbench. Light mode, Home tile drawing as rendered (10th percentile / median); below 3:1:

| Console | Ratio | Console | Ratio |
|---|---|---|---|
| N64 | 1.96 / 2.20 | 3DS | 2.43 / 2.64 |
| PlayStation | 2.07 / 2.27 | GBA | 2.67 / 3.02 |
| Wii | 2.17 / 2.34 | GameCube | 2.76 / 3.07 |
| DS | 2.22 / 2.41 | Wii U | 2.76 / 3.08 |
| Game Boy | 2.25 / 2.48 | | |
| Xbox 360 | 2.28 / 2.53 | | |

- The others are at least 3.06. These used sample box art behind the drawing; real art can move them.
- Dark tiles all pass (lowest 3.06 to 3.21, PS2).
- White drawing on the colour corner tab (both modes): N64 2.56, Game Boy 2.25, DS 2.61, Wii 1.95, Wii U 2.85, PlayStation 1.98, Xbox 360 2.22.
- Small 20 dp header drawing: light Wii 2.69, PlayStation 2.73; dark PS2 2.18, Genesis 2.60, GameCube 2.77, GBA 2.87.
- Achievements console header, white on the colour, at its centre: Game Boy 2.78, Wii 2.50, PlayStation 2.49, Xbox 360 2.75.
- "All consoles" in the app in dark mode is white on near-white, 1.19. This is an existing fault; the mock uses the last-played console's colour there instead.

Recommendation:
- Light tiles only: darken just the drawing's two gradient colours until 3:1, leaving tile and edge as they are. Approximate start colours: N64 #3B9261, PlayStation #868991, Wii #4E91AB, DS #4587B9, Game Boy #809242, Xbox 360 #648D43, 3DS #CB5668, GBA #6875E6, GameCube #8268E6, Wii U #368FA6. The exact rule would push a few borderline others slightly too; recheck on real art.
- Tabs: a dark drawing (#23212D) on those seven colours (5.54 to 8.11).
- Headers: the same "adjust until 3:1" rule.
- "All": do as the mock does.

**Q2. What should Menu sounds say once you've replaced sounds with your own files?** "from the theme" would then be untrue. Recommendation: keep "10 sounds" and write "N of your own" when any are replaced. Until you answer, the build shows "from the theme" only when none are.

**Q3. After "Look for new games" finds nothing, should the caption say "nothing new"?** The mock does; the approved row only shows "on 6 consoles", and the app has no such message. Recommendation: yes, show it until you leave the pane, since today a scan that finds nothing says nothing.

**Q4. Corner-tab line width.** The approved row says 2 to 2.2, but the mock and the app draw 2.4. Recommendation: keep 2.4, as shown in the mock, and correct the row's text.

Contrast scripts and sheets, if wanted: `/tmp/claude-0/s/092770452258/scratchpad/contrast/m.js`, `/tmp/claude-0/s/092770452258/scratchpad/contrast/r.js`, `/tmp/claude-0/s/092770452258/scratchpad/contrast/sheet-light.png`, `/tmp/claude-0/s/092770452258/scratchpad/contrast/sheet-dark.png`.
