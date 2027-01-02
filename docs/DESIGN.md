# Design decisions

**Rule (owner's instruction, 2026-11-13):** the owner has complete control over the design. Every detail, however small, is theirs to decide. Values I put in are proposals until they're approved.

**Free range (owner's instruction, 2026-12-23):** "I'm giving you free range to alter the design plan as you see fit in order to make the front end more polished." Design decisions made under it are marked **Lead's choice** with the date: they can be built without asking first, the owner is shown them, and the owner can change any of them. "Approved" still means the owner said so. What the owner has rejected or chosen stays as they chose it.

## How it works

- **Theme as data.** Every visual and audio detail is a token in one theme file (`theme.json`, schema 1). The launcher draws only from it; nothing visual is hard-coded in screens. The proposal lives in `core/designsystem/src/main/assets/theme/default.json`.
- **Design Workbench** (`design/workbench.html`, published privately at https://claude.ai/artifact/VPcG1tqcsKakm9WAkhXM5s). It shows a live mockup of both Thor screens at true proportions (top 833×468 dp, bottom 538×468 dp) with all 359 details editable, and each detail has an **Approve** button.
  - Changing an approved value un-approves it.
  - Notes to Claude can be left per group.
  - Choices save to the workbench's store, where I read them.
  - Motion uses the same spring maths as Compose.
  - Sounds come from the same synthesiser as the launcher. A unit test checks the two produce the same samples.
- **On-device preview.** Export `theme.json` from the workbench, then on the Thor go to System → Theme → Import. Any Google Fonts family downloads once.
- **Baking.** When details are approved, I copy those exact values into `default.json`, record them below, and ship a build. Values that aren't approved stay as proposals and stay listed as open.
- **Design Outline** (`design/outline.html`, published privately at https://claude.ai/artifact/LRMxPnLTb2qKpCQAkFTU19). A numbered, read-only summary of the current draft: both screens, palette with contrast ratios, type scale, tile anatomy, spacing, motion curve, sounds. Tweaks are made there with the Tweak buttons or by item number in chat. Rebuild with `design/tools/`.
- **Custom sounds** are a device setting (System → Sounds → Use my file…), not part of the theme. They override the theme's sound for that event on that device.

## What's not a token yet

These are fixed for now. Each can become a token if you want control over it:

- The size and padding of System-screen panels.
- The bottom screen's cover panel width (220 dp).
- The scrim gradient behind titles on art.
- The glow blur radius (22 dp).
- Dialog title size.

## Decision register

| Date | Detail | Value | Status |
|---|---|---|---|
| 2026-11-13 | Overall mood | Hybrid: modern dark layout, warm, chunky, colourful tiles, playful sounds | **Approved** (direction only) |
| 2026-11-13 | All 143 workbench details | Proposal 1 (`default.json`) | Proposed, awaiting review |
| 2026-11-13 | Draft 1 (yours, `design/themes/draft-1-2026-11-13.json`) | Focused tile centred in its row (`layout.scrollAnchor: center`); bar before row titles (`shelf.marker: bar`); sine wave for the move sound (`sounds.events.move.wave: sine`) | **Draft, open to change.** Not approved, not built into the launcher |
| 2026-11-14 | Base look (from your inspiration pictures) | Frosted light panels and tiles over the focused game's art, blurred and darkened | **Your answer** (direction) |
| 2026-11-14 | Top screen | "Jump back in" card for the last game + systems grid beside it + recent games row | **Your answer** (direction) |
| 2026-11-14 | Bottom screen | The focused game's art with an Android app dock and app-drawer button | **Your answer** (direction) |
| 2026-11-14 | Tiles | Full box art in a thin ring of the console's colour, small console mark top right | **Your answer** (direction) |
| 2026-11-14 | Focus | ~~Grow and bounce only; no focus ring, no glow~~ Superseded: you said remove or refine, so it is the 3 dp mint ring with a 1 dp gap (see "Focus ring" below and "Design audit fixes") | Superseded |
| 2026-11-14 | Console marks | Original line drawings of console shapes (no makers' logos) | **Your answer** (direction) |
| 2026-11-14 | Draft 2 (`design/themes/draft-2-2026-11-14.json`, now the proposal in `default.json`) | Implements the answers above, keeps Draft 1's three changes; every other value is my proposal | **Draft, open to change.** Not approved |
| 2026-11-14 | Your edits to Draft 2 (`design/themes/draft-2-your-edits-2026-11-14.json`) | Systems A to Z; grey accent `#C2C2C2`; grey active tab `#999999`; Recently played `#008CB4`; glow colour `#1A0A52` (shows on the bottom screen in this layout); bottom screen "Large cover + details" | **Draft, open to change.** Not approved. Note: white tab text on `#999999` is 2.9:1 |
| 2026-11-14 | Active tab fill `#999999` with white text | Kept as is, despite 2.9:1 contrast | **Your answer** |
| 2026-11-14 | Navigation | The dock becomes the top screen's navigation, along the bottom: Home, Apps, System (L1/R1) + app shortcuts; tabs leave the header | **Your answer** (direction) |
| 2026-11-14 | Caption placement | In the header between wordmark and status pill (alternative: just above the dock) | Proposed |
| 2026-11-14 | Draft 3 (`design/themes/draft-3-2026-11-14.json`, now the proposal in `default.json`) | Draft 2 + your six edits + the navigation dock | **Draft, open to change.** Not approved |
| 2026-11-14 | Draft 3 built into the launcher (0.3.0-i3) | Every value from `default.json` (= Draft 3). Screenshot tests compare the device rendering with the workbench | **Built as a draft.** Still not approved |
| 2026-12-19 | Launch sequence (round 1 preview, workbench Version 19) | Every value in "Launch sequence (2026-12-16)" below, as previewed | **Approved** (owner: "It all looks good") |

### Proposed, not in the workbench (0.3.0-i3)

Building Draft 3 on the device needed a few details the workbench doesn't show. Each is my proposal and yours to change:

| Detail | What 0.3.0 does | Status |
|---|---|---|
| Jump back in before anything has been played | Shows the first game A to Z, with the same "Jump back in" prompt; the recent row stays hidden | Proposed |
| Order inside a system | Games A to Z (All games: every game A to Z) | Proposed |
| All games tile squares | Colours of the systems you played last, then your biggest systems not shown yet | Proposed |
| Dock apps | Default: your browser, then video, Play Store, music, files, chat apps if installed, then other apps A to Z (emulators left out). **Y on a dock app** opens a picker to change that spot; the caption shows "Y Change" | Proposed |
| Bottom screen when a system is highlighted | "Large cover + details" shows the idle message, as the workbench does. Alternative: show the system's console drawing and game count | Proposed; your call |
| Background change between games | Instant, as in the workbench. A short fade is possible | Proposed |
| Game counts | "1 game" / "6 games" | Proposed |
| System screen | Keeps its dark panels from 0.2.0; the workbench sketches it frosted | Proposed |
| Apps grid | A focused tile at the left edge isn't cut off (the workbench mock clips it) | Proposed |
| Emulator and dock-app pickers | Popups like the others, see "The new look" (not drawn in the workbench; was dark dialogs as in 0.2.0) | Proposed |

### Draft 4 directions (2026-11-14, from your iiSU and Cocoon references)

Three whole looks to compare with Draft 3, in the workbench under **Try a look** and as files in `design/themes/look-*-2026-11-14.json`. Review page: https://claude.ai/artifact/RCwi4oEs8crTPdWceYL6xT

| Look | What changes | Status |
|---|---|---|
| A · Draft 3, calmer | Dark art kept (veil 62%), Lexend, 14 dp minimum text, sentence-case caption, XMB system icons, corner tabs, no count badges | Proposed |
| B · Light (Cocoon + iiSU) | Light dot-grid background with a soft colour glow, solid white surfaces, ink text, Poppins, nameplate + hints beside the dock, mint focus ring and glow, firm spring (no bounce, no bob), XMB icons, corner tabs | Proposed (my pick) |
| C · Light over your art | B over the focused game's art washed light, Outfit | Proposed |

New setting values (workbench only until you choose; the launcher draws them once a look is picked): `tile.consoleIcon: "tab"`, `systemTile.style: "xmb"`, `nav.captionPlace: "nameplate"`, `colors.backgroundStyle: "dots"` and `"artLight"`. Don't import a look file on the Thor before then: 0.3.0 would draw a light look's text on its dark fallback background.

### Draft 4 (2026-11-14): your choices from the look review

| Detail | Value | Status |
|---|---|---|
| Direction | Look B (light, Cocoon + iiSU), with a light **and** a dark mode | **Your answer** |
| Corner tab on game cards (iiSU) | Yes, top left, console drawn in white | **Your answer** |
| XMB system icons | Yes; no count or name on the tile, the nameplate names it | **Your answer** |
| Nameplate at the top, hints beside the dock | Yes | **Your answer** |
| Focus motion | Grow and bounce, as in Draft 3 (stiffness 400, damping 0.55, lift 4, idle bob) | **Your answer** |
| Focus ring | Refined instead of removed: 3 dp mint, 1 dp gap, no glow | Proposed (you said remove or refine) |
| Ring can't reach the title pill | Big cards grow by at most 8 dp a side (new setting `motion.focusGrowMax`); gap below the header 24 dp (was 16); compact title pill | Proposed |
| Typeface | Poppins | **Your answer** |
| Accent on light | Ink #23212D | **Your answer** |
| Dark palette | Background #15141C → #1D1C26, surfaces #23222D (glass now navy, see "The new look"), text #ECEAF3 / #A9A5B9, light active tab and hint badges, mint ring kept | Proposed |
| Light or dark | Follows Android's dark theme (setting `appearance`); System → Theme → Appearance on the Thor overrides | Proposed |
| Bottom screen pages | Details, Stats, RetroAchievements, swiped by touch, labels at the top (`companion.pageStyle`, or dots) | **Your request**; page designs proposed |
| Stats page | Total time, sessions, average, longest, first played, this week Monday to Sunday with today in the console colour; for a console: total, games played, top three, this week | Replaced by "Production polish, round 1" (2026-12-22) |
| Achievements page | Unlocked count, points and a progress bar, then each achievement (earned first, locked dimmed with RetroAchievements' grey badge); for a console: every game with progress, most recent first | Proposed |
| Draft 4 | All of the above, now the proposal in `default.json` (`design/themes/draft-4-2026-11-14.json`) | **Draft, open to change** |

### Bottom-screen Stats and Achievements from your two mocks (2026-11-15)

Your answers: tabs on top with Stats on one screen, gold/silver/bronze by rarity, and all four extras. The two styles are drawn in the workbench to compare before either goes into the launcher: **option 1** keeps Draft 4's calm dark, **option 3** is the neon dark ("Try a look" → "Draft 4 · neon dark (option 3)", with Dark mode ticked). Light mode is the same in both.

| Detail | Value | Status |
|---|---|---|
| Layout | Page tabs with icons across the top (Details, Stats, Achievements); Stats fits one screen; the achievement list scrolls | **Your answer** |
| Trophies | By rarity on RetroAchievements: gold if fewer than 1 in 10 players have it, silver under 1 in 3, bronze the rest | **Your answer**; the thresholds are proposed |
| Extras | Trend line under each number, progress ring, play time on Achievements, chart range switch | **Your answer**; since "Production polish, round 1" (2026-12-22) only the total has a trend line |
| Style | Option 1, calm: Draft 4's dark, no glow | **Your answer**; built into the launcher in 0.5.0 |
| Stats for a game | Total time, sessions, average session, average per week; beside the chart, recent sessions | Replaced by "Production polish, round 1" (2026-12-22) |
| Stats for a console | Total time, games played, average per week, plays per week; beside the chart, Top games with covers and bars in each game's console colour | Replaced by "Production polish, round 1" (2026-12-22) |
| Big numbers | Hours with one decimal ("3.2 h"), minutes under an hour ("48 min"), as in the mock | Proposed |
| Colour per number | Blue #2F86F6, green #1FA968, purple #8A5CF6, orange #F28C28 (the chart uses the blue) | Replaced by "Production polish, round 1" (2026-12-22) |
| Trophy colours | Gold #E9AE25, silver #A3AEBE, bronze #C9773D | Proposed |
| Chart | Bars with dashed guides; the current week (or day, or month) in full colour, the rest at half; opens on the last 12 weeks; a menu switches to this week or the last 12 months | Proposed |
| Achievements for a game | Cover, title, RetroAchievements tag, trophy counts; All / Locked / Unlocked; each row: badge, name, two lines of description, then "Unlocked" with date and time, or "Locked" with how many players have it; ring in the console colour; play time box above it | Proposed |
| Achievements for a console | Console tile, mastered and beaten counts; All / In progress / Finished; each game with a progress bar, its award and last unlock; ring over every game played | Proposed |
| Left out from the mocks | The side rail, A/B hints and selection outline (touch-only screen), the repeated percentage bar, the info footer | Proposed |
| Neon dark (option 3) | Navy #090D24 → #121A45, cards #121937 with glowing blue edges, electric-blue active items #2F7BFF with glow, cyan focus ring #4CC3FF with glow, a blue-to-magenta line around both screens | To compare |

New settings the launcher draws from 0.5.0: `companion.sparklines`, `companion.chartRange`, `companion.achievementsRing`, `companion.achievementsPlaytime`, `companion.trophyGold/Silver/Bronze`. The glow settings (`colors.activeGlow`, `edgeGlow`, `frameGlow`) and the neon look stay in the workbench only, for reference: you chose calm, so the launcher doesn't draw glows.

### Bottom-screen cover and dock motion (2026-11-15)

| Detail | Value | Status |
|---|---|---|
| Bottom-screen cover | No panel around it: the cover at its own shape with the console-colour outline (2 dp, `tile.systemRing`, approved 2026-12-22; it was 5 dp) and corner tab, and the tiles' resting shadow. Without art, a card in the console's colour with the title | **Your answer** (outline + corner tab) |
| Dock pill | Glides and stretches between Home, Apps and System while the labels fold and unfold (`nav.pillMotion`) | **Your answer** |
| Dock motion | Smooth, no bounce, 250 ms (`nav.motionMs`) | **Your answer**; the duration is proposed |
| L1/R1 badges | Dip like keys when pressed: 84% size, 1.5 dp down, 220 ms (`nav.badgePress`) | **Your answer**; the values are proposed |
| Focus highlight | The light highlight glides along the dock; around app icons it shows as a halo 4 dp out (`nav.focusGlide`) | **Your answer**; the halo is proposed |
| Dock rise | Rises 24 dp into place when Home opens or you come back (`nav.riseIn`) | **Your answer**; the distance is proposed |
| Dock slide | When the hints beside it change width, the dock slides to its new place instead of jumping | Replaced in 0.5.4: the dock no longer moves |
| Dock items | No longer grow on focus: the gliding highlight shows it | Proposed |

### Whole rows, a fixed dock and pinned games (2026-11-17, from your photos)

| Detail | Value | Status |
|---|---|---|
| Overflow | Only rows that fit completely are drawn, nothing cut and no sliver (or shadow) of the next row; moving past the last row scrolls one whole row in. Systems stay 3 × 2, the third row slides in when you move down. Also the Apps grid, a system's games and the pinned row | **Your answer** (whole rows only) |
| System pages | Whole cards only: a card that doesn't fit waits below until focus moves into it, then the page scrolls so it sits at the top. A card taller than the page (the Report text, the RetroAchievements sign-in) can't fit whole and stays cut | Proposed, how your answer applies to the settings cards |
| Focus near hidden rows | From outside a grid, only the rows it shows take focus, so Up from the pinned row or the dock never lands on a row out of sight | Proposed |
| A system's games | Covers shrink from the theme's 132 dp just enough for two whole rows: about 121 dp on the Thor (`layout.gridTileSize` stays the largest size). **Superseded** by round 2: six a row, about 114 dp; the token is gone | **Your report** (one row was an issue); the size rule is proposed |
| Dock place | Its left edge lines up with the content above and never moves; the hints follow it, 18 dp after the dock and 14 dp apart | **Your answer** (dock fixed left); the gaps are proposed |
| Hints that don't fit | Left out whole from the last one back (in a system's games, "B Back" goes first; the B badge stays in the header) | Proposed |
| Bottom row | Games you pin, newest first; no limit (it scrolls a whole tile at a time). Jump back in still shows the last game played | **Your answer** (only pins); the order is proposed |
| Pinning | X on any game (Jump back in, a system's games, the row itself) pins or unpins it; the hints read "X Pin" or "X Unpin". The select sound when pinning, the back sound when unpinning; no message | **Your answer** (X); the sounds are proposed |
| Unpinning from the row | Focus moves to the game that takes its place (or the one before it), or to Jump back in when the row empties | Proposed |
| Empty row | One glass card at the row's height: an X badge, "Pin your games here", "Press X on any game to add it to this row." | **Your answer** (a hint card); the wording and look are proposed |
| Pinned row width | As many whole tiles as fit between the left padding and the screen edge less the focus room (7 on the Thor), always from the left: the theme's centre scroll anchor no longer applies to this row | Proposed |
| Jump back in hint | "A Play" (was "A Jump back in"; the card's own chip still says Jump back in) so "X Pin" fits beside the dock | Proposed |

### Navigation audit (2026-11-22, from your report)

| Detail | Value | Status |
|---|---|---|
| Holding a direction | One step per repeat. The focused tile's lift and bob no longer move where focus search thinks it is, so holding Down goes card, pinned row, dock and stops (0.5.4 bounced left and right along the row) | Fix |
| Up and Down in a grid | The next row: the same column, or the row's last tile when it is shorter, so a row out of sight slides in from any column. In a system's games the column stays the same (0.5.4 could jump to the end of the row above) | Proposed |
| Up and Down elsewhere | The nearest element directly above or below (the most overlap, then the leftmost). From the right end of the pinned row, Up goes to the tile above it (0.5.4 went to the far-left column) | Proposed |
| Down from Jump back in | The first pinned game (was the one under the card's centre) | Proposed |
| Up from a System page | Back to the tab it was opened from (the open page's tab the first time), not the nearest tab | Proposed |
| Cards waiting below | From outside a System page (Up from the dock) only a card that shows takes focus | Proposed |
| Left and Right | Unchanged: Android's search, no wrap at the ends | Unchanged |

### Collections, the Select menu and the settings popup (2026-11-23)

Your answers: a page below Home reached with Down, a grid of sized tiles, holding apps, HTML widgets (your own files), collections, built-in and Android widgets, single games and shortcuts; both edit modes to try. Those come in 0.6.1 and 0.6.2. 0.6.0 brings:

| Detail | Value | Status |
|---|---|---|
| Third section | Collections replaces System in the dock and L1/R1 (stacked-cards icon, `header.tabCollections`) | **Your answer** |
| Finding series | About 60 well-known series by name anywhere in the title (Pokémon, Mario, Zelda, Sonic, Grand Theft Auto…), and titles that start alike (two shared words in two games, or one uncommon word in three). One game on two consoles is not a series. Named without "collection" | **Your answer** (suggested from titles); the rules and list are proposed |
| Suggestions | After your collections, with a "Suggested" badge. Select → Keep, Rename, Hide; adding or removing a game keeps it; a hidden series is never offered again | Proposed |
| Order | Yours A to Z, then suggestions, largest first | Proposed |
| Collection card | Its covers by count (one fills it, two side by side, three as one tall and two stacked, four in a square, 2 dp apart), name and count below; four across, two whole rows | **Your answer** (cover mosaic); the layouts are proposed |
| Inside a collection | Its games A to Z in the two-row grid; B goes back to its card | Proposed |
| Select | A menu for whatever is highlighted, "Wii-s settings" last; Select no longer switches Games and Apps | **Your answer** (like iiSU) |
| Menu look | Glass panel 380 dp wide over the screen dimmed 40% (55% in dark), the item's name and console or count on top, each row showing the button that does it directly (X, Y, A, Start), a line above Wii-s settings. B or Select closes; focus goes back where it was | Proposed |
| On a game | Pin / Unpin (X), Add to collection, Remove from the collection (inside one), Emulator (Y) | **Your answer**; Add to collection lists New collection, yours, then suggestions |
| On a collection | Open (A), Keep (suggestions), Rename, Hide (series) or Delete (yours) | Proposed |
| Naming | A popup with the Android keyboard; Save or the keyboard's Done | Proposed |
| Settings popup | Start, or the menu's last row. 785 × 412 dp: categories on the left (the page follows focus), the page on the right, B closes, focus stays inside | **Your answers** (centred popup, Start); the details are proposed |
| Bottom screen | A highlighted collection: its covers, name, games, played and consoles; Stats for its games together; Achievements ask you to highlight a game | Proposed |
| Older layouts | The shelves and grid layouts keep the settings as their third page | Proposed |

### The page below Home (2026-11-23)

Your answers: keep pressing Down to reach it, a grid of sized tiles like Cocoon 3, built-in widgets, single games, shortcuts, collections and apps, and both edit modes to try. HTML and Android widgets come in 0.6.2.

| Detail | Value | Status |
|---|---|---|
| Getting there | Down from Home's bottom row (the pinned row, or the card and systems when nothing is pinned): Home slides up and the page below slides in, one whole page. Up from its top row slides back. The dock stays and is reached from its last row; Up from the dock goes to the page that shows | **Your answer** |
| Slide | 380 ms, smooth with no bounce (`motion.pageSlideMs`); nothing is drawn past the body while the pages move; instant with reduce motion | Proposed |
| Back where you were | Crossing between the pages returns to the element you came from when it is still above or below you. B on the page below goes back to Home where focus was | Proposed |
| Page dots | Two 6 dp dots at the right edge, 8 dp apart; the page that shows is darker (`layout.pageDots`) | Proposed |
| Grid | 6 × 3 cells filling the page (`layout.boardColumns`, `layout.boardRows`), the theme's tile gap; a cell is about 115 × 98 dp on the Thor | **Your answer** (sized tiles); the grid is proposed |
| Sizes | 1×1, 2×1 and 2×2. Each kind starts at its own: apps, shortcuts, games and the random game 1×1; collections, clock, last played and this week 2×1; recent achievements 2×2 | Proposed |
| Tile look | Glass, like the system tiles and collection cards. Games show their cover (2×2 with a glass strip naming it, 2×1 the cover beside the name); collections their mosaic; apps their icon and name; shortcuts a line icon and name | Proposed |
| Widgets | Clock: time with the date under it. Last played: the Jump back in game. This week: the total and a bar per day, Monday to Sunday, today darkest. Recent achievements: the last three unlocks in 30 days with their badges, or "Sign in" (A opens that setting). Random game: a new pick each time you come back, Y for another | **Your answer** (built-in widgets); the looks are proposed |
| Shortcuts | Wi-Fi, Bluetooth, Display, Sound and Android settings open Android's page; an emulator opens the emulator, where its settings are | **Your answer** |
| First page | Clock, Last played (large), This week, Random game, Wi-Fi, Recent achievements, two collections and two apps (well-known apps first, none already in the dock). It starts full | Proposed |
| A on a tile | Plays the game (focus comes back to the tile afterwards); opens the app, the shortcut or the collection (B comes back to the tile) | Proposed |
| Y and X on a tile | Games: Y the emulator picker, X pin. Random game: Y another | Proposed |
| Arranging, option 1: Select | Select on a tile: its own entries, then Move, Size: n × n (changes in place, the menu stays open), Remove, Add a tile here. Move lifts it: the D-pad carries it, A or B puts it down | **Your answer** (both to try) |
| Arranging, option 2: hold A | Hold A (500 ms, `motion.holdMs`) lifts a tile and the page starts arranging: dashed outlines on every tile and "+" in empty cells. The D-pad carries the lifted tile, Y changes its size, A puts it down, A on another picks that one up, B is done. Leaving the page ends it | **Your answer**; the details are proposed |
| Carried tile | Lifted 6 dp, 5% bigger, with a shadow; the other tiles glide out of its way in about 230 ms | Proposed |
| Moving | One cell per press; a cell it can't take is skipped. Into empty cells it simply goes; otherwise the arrangement that moves the fewest other tiles wins (a swap on a full page, a big tile pushed along) | Proposed |
| Removing | Leaves its cells empty; nothing else moves. While arranging the cells show "+" | Proposed |
| Adding | "Add a tile here" (Select) or A on "+": Apps…, Games…, Collections…, Widgets…, Shortcuts…, then the one you want. It goes in that cell (or before the tile), at its kind's size, smaller where that doesn't fit; "There's no room on this page" when it is full | Proposed |
| Empty page | One card: "Add tiles to this page", A opens Add | **Superseded** by Production polish, round 2 |
| Bottom screen | Follows the tile: a game, an app, a collection. This week and Recent achievements show All games' stats and achievements | Proposed |
| Hints | A tile: its buttons, then "Hold A Arrange" and "Select Menu". Arranging: A Pick up, Y Size, B Done. Carrying: D-pad Move, Y Size, A Drop | Proposed |
| Nameplate | A widget says "Widget" under its name (it said "Clock Clock"); This week shows its total, Recent achievements how many | Proposed |

Recent achievements come from RetroAchievements' recent-unlocks list (the last 30 days), asked for only when the page has that tile. Your key stays on the device and goes only to retroachievements.org, as before.

### SteamGridDB, HTML widgets and Android widgets (2026-11-23)

Your answers: "Use steamdb as well as what's currently being used" (read as SteamGridDB, the art site in the earlier proposal; SteamDB has no art to offer), and from the widgets questions: your own HTML files, shown live, offline and sandboxed, A opens one full screen; and Android widgets.

| Detail | Value | Status |
|---|---|---|
| Art sources | 1. your art folder, 2. libretro thumbnails, 3. SteamGridDB, tried in that order: SteamGridDB fills what the others miss (Switch, Steam, file names libretro doesn't know) | **Your answer** (as well as the current ones); the order is proposed |
| SteamGridDB key | Your free API key (steamgriddb.com → Preferences → API), pasted in Settings → Box art; saved only after a test search works; kept with the RetroAchievements key (never backed up), sent only to steamgriddb.com | Proposed |
| Finding a game | By its title without region tags and with a trailing ", The" put first; the result with the same name (a verified one first), or the first result when one name starts with the other; otherwise no art rather than another game's | Proposed |
| Which cover | The best-rated portrait cover (600 × 900, 342 × 482 or 660 × 930), still images only, never NSFW, joke or flashing art; one over 400 KB is kept as JPEG at its size | Proposed |
| HTML widgets: where | A folder you choose in Settings → Widgets; each .html file, and each folder with an index.html (its pictures, fonts and scripts beside it), is one widget | **Your answer** (your own files) |
| Sandbox | No internet (every request outside its own files is refused, and a Content-Security-Policy blocks fetch, XHR and WebSockets), no file or app access, no permissions, can't navigate or open windows; each widget has its own storage | **Your answer** (offline and sandboxed); the rules are proposed |
| In a tile | Live, edge to edge, its own background (transparent by default), only to look at: A or a tap opens it full screen. Wii-S tells it its size and light or dark (`?w=…&h=…&dark=1`). It runs only while the page below Home shows | **Your answer** (live in a tile); details proposed |
| Full screen | The widget in a glass frame over the dimmed screen, its name and "B Close" on top; the page gets the D-pad (arrow keys) and A (Enter); B closes and focus goes back to its tile | **Your answer** (A opens it full screen); the frame is proposed |
| Sizes | HTML widgets start at 2 × 2 (also 2 × 1, 1 × 1); Android widgets start at the size that fits their smallest size (2 × 2, 2 × 1 or 1 × 1) | Proposed |
| Android widgets | Add → Android widgets… lists every installed widget (its name, its app). The first time, Android asks whether Wii-S may create widgets; a widget with its own setup shows it next. Cancelled anywhere, nothing is added | **Your answer** |
| Using one | Touch works on it as on any home screen; A presses its largest button (usually the whole widget), or opens its app when it has none. While arranging, taps move tiles instead | Proposed |
| Removing one | Removing its tile also removes the widget from Android | Proposed |
| Add | Two more kinds after Widgets: HTML widgets… (or "Choose your widgets folder" when none is set) and Android widgets…; B from a list goes back to the kind you came from | Proposed |
| Settings | A Widgets page between Box art and RetroAchievements: the folder, what it found, how widgets work | Proposed |
| Workbench | "Make an HTML widget": write one, see it live at 1 × 1, 2 × 1 or 2 × 2, then download the .html file. Two samples (Night Sky, Pomodoro); the sample page shows Night Sky and a mock Android weather widget | **Your answer** (made in the workbench) |

Older theme files (schema 3 and before) have one palette; the launcher and the workbench use it in both modes, so an imported Draft 3 looks the same in light and dark.


### Settings overhaul (2026-12-15)

Your answers: Settings is full screen with three cards (My Thor, Wii-s, Accounts & help) opening a list with a detail pane, with a quick panel on hold Start; Wi-Fi and Bluetooth are listed in Wii-s and you type passwords in Wii-s, with Android confirming; the bottom screen gets a Quick page at any time (and, while Settings is open on top, hints only: see Settings motion below). Everything below is **proposed** until you answer.

| Detail | Value | Status |
|---|---|---|
| Start | A tap opens Settings; holding Start for half a second opens the quick panel | **Your answer** (quick panel on hold); the half second is proposed |
| Landing cards | Three cards with line-art drawings; gap between cards 24 dp; each card's grey list cuts on whole items and ends ", …"; titles stay level when a card lifts | **Superseded** by Settings feel (2026-12-16): the icon strip replaces the grey list |
| Rows column | Title first and never cut short; the value is right-aligned and hidden when under 48 dp of room remains | **Superseded** by Settings feel (2026-12-16): a value shows whole or not at all |
| Lists (level 3) | Fixed right-hand button slots: 330 dp (sound events), 240 dp (box art sources); 8 dp top margin | Proposed |
| Scrolling | Detail panes and lists scroll to the focused item and fade at the bottom (28 dp) when more is below | Proposed |
| Choice popup | Option cards 176 dp wide (was 150); the unfocused cards at 75 percent (was 55) | Proposed |
| Quick panel | Rows 7 dp apart (was 4) so the focus ring never touches the next row; a row without permission says "Allow" | Proposed |
| Quick tiles | A tile that needs a permission looks off, with a 15 dp lock and its subtitle | **Superseded** by round 2 (your answer: the workbench's look, words only, no lock) |
| Bottom screen in Settings | Replaces the touch twin (2026-12-15, your answer): the breadcrumb and page title, a card with one line on what the controller does and its button hints, a 56 dp Back ("Close Settings" on the landing page) and a Done 0.6 times its width; no copy of the lists or switches; the keyboard fills it while a text popup is open | **Superseded** by Settings feel (2026-12-16): the card, large |
| Bottom tabs | With more than three pages only the open tab shows its label; the strip is 44 dp tall | Proposed |
| Quick button (art dock) | A round 40 dp glass button at the top right under the clock opens the Quick page | Proposed |
| Bottom Details | Play (filled) and Pin / Unpin side by side, half the width each, 8 dp apart, under the facts | Proposed |
| Bottom touch targets | Filter chips and the range chip 44 dp tall, its menu rows at least 44 dp (menu 56 dp down); "Set up" at least 44 dp; page dots keep their size but each has a 44 dp tap box | Proposed |
| Icons | Headphones and keyboard line icons (also in the workbench) | Proposed |
| Wi-Fi password | 8 to 63 printable characters; a 64-digit hex key is not accepted, since Android would refuse it | Proposed |
| Big folders | "The folder is very big, so some games may be missing. Pick a folder closer to your games." under Found in Games settings | Proposed |

### Settings motion (2026-12-15)

Your answers (first round): the flip style was "slide and flip" and the panels folded out. **Revised, your answers:** the small panels balloon out of the status pill instead of folding; Home flips to Settings like a card; pages inside Settings just slide; tapping the status pill opens the quick panel. You choose the strength in Settings. Everything below is **proposed** until you answer; rows marked superseded are what the revision replaces.

| Detail | Value | Status |
|---|---|---|
| Motion setting | Wii-s › Clock, hints & motion › Motion: Off, Calm, Normal (replaces the Reduce motion switch). The old switch's stored value still works: on becomes Calm, off becomes Normal. Not chosen yet: Off when Android's "remove animations" is on, else Calm when the theme says reduce motion, else Normal | Proposed |
| Off | Nothing animates in Settings, the quick panel or popups; every change is instant. The rest of Wii-S treats Off and Calm as "reduce motion" | Proposed |
| Calm | No 3D, no overshoot. Balloon: fades in over 220 ms while scaling from 85% (from the pill), out in 160 ms. Settings over Home: a 220 ms fade (revised 2026-12-16). Pages: 24 dp slide with a fade, 220 ms. Row detail fade 120 ms | Proposed (new) |
| Normal | Balloon in about 0.55 s (spring), out 220 ms; Settings reveal 380 ms (revised 2026-12-16; superseded by "0.9.1: the pill morph"); page slide 360 ms; row detail cross-fade 160 ms | Proposed (new) |
| Easing | The Android standard ease (fast out, slow in) for the slide and the fades; the balloon's own curves are below | Proposed (reuses the ease the app already has) |
| Balloon origin | The centre of the status pill (Home's header, or Settings' header for things opened in Settings), as a transform origin relative to the panel's own bounds; with no pill, the screen's top right corner | Proposed (new) |
| Balloon in | Scale 0 to 1 on a spring (damping 0.6, stiffness 200: overshoots about 9.5% to 1.095, settles in about 0.55 s); fades in over the first quarter; the dim fades in with it. For the quick panel at Motion Normal this is superseded by "0.9.1: the pill morph" (popups unchanged) | Proposed (new) |
| Balloon out | Scale back to 0 in 220 ms (fast-out-linear-in, no overshoot); stays opaque until the last quarter; the dim fades out with it. For the quick panel at Motion Normal this is superseded by "0.9.1: the pill morph" (popups unchanged) | Proposed (new) |
| Home flip | The whole top screen turns about its vertical axis: 0 to 90 degrees on Home, then -90 to 0 on Settings (never mirrored), 640 ms, standard ease; closing runs it backwards. It shrinks by up to 22% at edge-on so the near edge stays on the glass. Camera distance 28 times the screen density (about as strong as the old page flip) | **Superseded** by Settings reveal (2026-12-16) |
| Page slide | **The 16 dp of slack at the sides is superseded by "0.9.1: the pill morph's" page slide edge (the screen's edge).** The new page slides in a full width of the page area from the right (forward) or the left (back) while the old one leaves the other way; both fade to 40% on the way; 360 ms. The page area is clipped (16 dp of slack at the sides, 6 dp above and below) only while it moves. Back mirrors it | Proposed (new) |
| Row detail | Moving between rows is a quick cross-fade, never a slide | Proposed |
| Status pill button | The pill on Home and in Settings' header opens the quick panel on tap; at least 44 dp tall touch area, label "Quick settings", not reachable with the controller | Proposed (new) |
| Closing never blocks | A deflating popup or panel, and Settings while it shrinks back into the pill, takes no focus, keys or taps; B pressed again steps back at once | Proposed |
| Tests | Screenshot tests run with Off, except settings-motion-* which pause the clock and step it by hand | Proposed |
| Page flip (first round) | Slid in 30% and turned in from 62 degrees about the near edge; old slid out 55% and turned 22 degrees; flip 480 ms | **Superseded** by Page slide |
| Popup fold (first round) | Hinged on its top edge, from 38 degrees and 62% height, fold 400 ms | **Superseded** by Balloon in / out |
| Quick panel fold (first round) | Hinged on its right edge, from 68 degrees and 55% width | **Superseded** by Balloon in / out |
| Old Calm and Normal timings (first round) | Calm page and fold 250 ms; Normal page flip 480 ms, fold 400 ms | **Superseded** by the Calm and Normal rows above |

### Settings feel (2026-12-16)

You asked: "Let's look at settings again, it feels too ai generated. Instead of flipping, find a better animation that's still within the motion and design docs." Your answers: the transition grows out of the status pill (option 3); everything in the pass (tier 3); a colour per card; colour the drawings in the card's colour; shorten the bottom card and show the card's drawing, colour and title large. **Every value below is Proposed until you answer.**

| Detail | Value | Status |
|---|---|---|
| Settings reveal | **The Normal part is superseded by "0.9.1: the pill morph"; Calm and Off stand.** Settings is laid out at full size and revealed through a rounded rectangle that grows from the status pill's bounds to the whole screen; its corner eases from the pill's (half its height) to none. Normal: 380 ms on `smooth()` (the critically damped spring Home's dock already uses, no overshoot). Calm: a 220 ms fade of Settings over Home. Off: instant. Closing shrinks it back into the pill. Retargets at once from where it is. Changing Motion mid-reveal: Off takes effect at once (the reveal snaps to where it is heading); Calm and Normal changes wait until the reveal is settled (fully open or closed), and reversing mid-motion keeps the level being drawn. | Proposed |
| Reveal dim | Home stays under it, dimmed up to 25% (the quick panel's existing dim) | Proposed (reuses the existing 25%) |
| Reveal and the quick panel | **At Motion Normal superseded by "0.9.1: the pill morph" (the stretch grows from the panel).** Opening Settings from the quick panel snaps the panel shut instead of deflating it, so the two never fight or double-dim | Proposed |
| Header pill | Settings' header pill is placed exactly on Home's status pill (same bounds), so the reveal ends on it without a jump | Proposed |
| Card colour: My Thor | `systemColors.recent`, #008CB4 (teal). The device itself; cool and calm. Contrast: 3.9:1 on light glass, 4.0:1 on dark glass | Proposed |
| Card colour: Wii-s | `systemColors.snes`, #8C6CF0 (violet). The launcher's own look; the most distinct from the other two. Contrast: 3.8:1 on light glass, 4.1:1 on dark glass | Proposed |
| Card colour: Accounts & help | `systemColors.nes`, #E4483C (coral red). Warm, for the one card about you and about asking for help. Contrast: 4.0:1 on light glass, 3.9:1 on dark glass | Proposed |
| Where the colour shows | The backdrop glow (the focused card's colour on the landing page, the card's own inside it), the drawings (lines in the colour, the second stroke in the text colour), the landing card's edge and icon strip, a 4 × 20 dp bar at the left of the open row, and the "on" side of switches and sliders. The mint focus ring, hint badges, focused text and the primary buttons keep their colours (white on these colours is only 3.8 to 4.0:1, under the 4.5:1 text rule) | Proposed |
| Landing card edge | 2 dp (its own value, `shape.cardEdgeWidth`; it no longer follows the focus ring's width) in the card's colour, instead of the 1 dp glass border | **Approved** by the user 2026-12-22 (2 dp) |
| Landing card radius | The glass radius, 18 dp (the radius scale's "cards and glass tiles"), instead of 24 | Proposed |
| Landing icon strip | The card's real row icons, 20 dp, 8 dp apart, in the card's colour; two even lines when a card has more than six rows; 48 dp tall for every card, 8 dp under the title. Replaces the grey list ending ", …" | Proposed |
| Detail panes | No heading; sentences that only restate the title are cut; a line stays only when it says something the row's name and the controls do not. The drawing is 96 × 72 dp in the card's colour | Proposed |
| Big value | Status panes lead with one value, 32 sp bold (26 on the bottom screen), a 14 sp muted caption beside it; Wi-Fi shows the network's name with 32 dp signal bars | Proposed |
| Row values | Shown whole or not at all, never cut with "…"; "Not signed in" becomes "Signed out" | Proposed |
| Choice cards | The picture or icon in a 50 dp band at the top, the title right under it and a grey caption of up to 4 lines below; the current option's check at the top right in a fixed 22 dp circle; plain icons 40 dp (were 30 dp in the corner) | Proposed |
| Appearance previews | A 76 × 50 dp mini Home in the theme's light colours, in its dark colours, or both split in half (As the theme says, Follow Android) | Proposed |
| Motion previews | 76 × 50 dp still frames: Off the end state only; Calm one panel at three fade strengths; Normal a pill growing into a panel from the top right corner | Proposed |
| Motion subtitle | Normal: "Grows out of the status pill, pages slide" (was "Panels fold out and pages flip") | Proposed |
| Bottom card | The card hugs its content and sits right above Back and Done (the room left over is above it, not inside it); the card's drawing 140 dp tall (64 dp at the largest font) in its colour, its title 28 sp bold, the page or row under it 15 sp muted, the button hints, a 2 dp colour edge (`shape.cardEdgeWidth`, approved 2026-12-22), radius `shape.cardRadius` less 4 dp (the scale's bottom-screen cards); the label and the sentence are gone. Back and Done unchanged (56 dp) | Proposed |
| Card colour guard | A card's colour keeps 3:1 against the theme's glass over its background in light and dark, for every theme: when it would not, the same hue is darkened or lightened until it does (the default theme's three colours are unchanged) | Proposed |
| Focused landing card | The colour edge is hidden while a card is focused, so only the one mint ring shows (as Home's tiles hide the console colour) | Proposed |
| Long names | A big value never ends in "…" and is never cut: over 14 characters it drops to 22 sp (and stops growing with the font past 1.3x), wraps as many lines as it needs (at hyphens first, mid-word only inside one unbreakable token), and its caption goes under it | Proposed |
| Storage and About leads | Storage: the free space ("301 GB free", "of 512 GB"); About: the device name with "Wii-s 0.8.1" beside it | Proposed |
| Rows column width | 324 dp (was 300), so "Signed out" fits beside "RetroAchievements" | Proposed |
| Calm hand-over | Home fades out over the first 45% of the 220 ms, then Settings fades in over the rest, so their text never mixes; the theme's background sits under both so the window never shows between | Proposed |
| Hint-bar badges | Each badge is at least 22 dp and grows with its letters, so a large font does not cut them; the bar sits 6 dp under the panes at every size | Proposed |
| Card colour fallback | A theme that lacks a card's system colour gets the default palette's, still through the 3:1 guard, so the three cards always differ | Proposed |
| Large font | The landing card title may take two lines; the header and hint bar grow instead of clipping | Proposed |
| Landing header | The title "Settings" keeps the tail of its "g" (the line's full height is kept) | Proposed |

### Kept games (2026-12-20)

| Item | Proposal | Status |
|---|---|---|
| Games folder, kept line | Under the folder facts, when a rescan kept games from a folder it couldn't finish reading: a muted 13 sp note, "N games kept from folders that couldn't be read" ("1 game kept…" for one) | Proposed |
| Drop them | A plain (not primary) button under "Look for new games", shown only while games are kept | Proposed |
| Folder with no saved library | When the saved library belongs to another folder than the one set now, the Found fact reads "Not scanned yet"; the kept line, the Drop them button and the old counts are hidden | Proposed |
| Dropped message | After the smaller list is saved: "Dropped the games that were kept." (said only once the save is done); it goes away by itself after 5 seconds, the same time the message bar's messages stay (no new timing value) | Proposed |
| Looking message | "Looking for new games…" under the Games folder row goes away when the scan ends (no new text) | Proposed |
| Focus after Drop | When the kept games are gone, focus moves to Look for new games (the primary button) so it is never lost | Proposed |
| Drop confirm | Title "Drop the kept games?", body "They leave your library and its shelves. Their pins and collections stay saved but hidden, and come back if a later scan finds the games. Your files stay where they are.", confirm "Drop them" | Proposed |

### Design audit fixes (2026-12-15)

From the whole-app audit; you said to go ahead with all of it. Every value below is a proposal until you approve it.

**One radius scale.** Every corner comes from one of these, so nothing is a one-off:

| Shape | Radius |
|---|---|
| Cards and glass tiles (Jump back in, systems, collections, apps, pinned, board tiles) | The theme's `glass.radius` / `shape.tileRadius` (18 dp) |
| The focus ring | The tile's own radius plus the ring's offset (1 dp gap + 3 dp ring), so it stays concentric; a circle stays a circle |
| Bottom-screen cards | `shape.cardRadius` less 4 dp, at least 10 dp |
| Popups | `shape.dialogRadius`, at most 28 dp |
| Menu rows | 14 dp |
| Dock and header pills | Fully round |
| Dock apps | Rounded square, 12 dp (same family as the Apps grid) |
| Badges and chips | Fully round |

| Detail | Value | Status |
|---|---|---|
| Focus ring everywhere | The same 3 dp mint ring, 1 dp gap, on tiles, cards, dock tabs and dock apps (it glides along the dock). Fills stay only for menu rows. The console-colour edge on a focused card steps aside so there is one ring, not two | Proposed |
| Focus ring follows the tile | The ring takes its corner from the tile's own shape, unless a radius is given | Proposed |
| Dock apps | Rounded squares (12 dp), not circles | Proposed |
| All games icon | A shelf of books (two spines and one leaning) in the Icons file and the workbench, so it no longer matches the Collections tab | Proposed |
| Pin hint card on a short page | Keeps at least 44 dp: the second line goes first, then the card waits out of sight (whole rows) | Proposed |
| "Suggested" badge | Beside the game count under a collection's name, not over the covers; the same badge in the Add to collection menu | Proposed |
| Add to collection | A check mark before collections that already hold the game; a plus before "New collection" | Proposed |
| Nameplate | Left out where the card already names the item (Jump back in, collections, whose card now carries the Suggested badge); in a grid it adds the place ("Nintendo DS · 8 of 22"); on Apps it reads "3 of 24" | Proposed |
| Button hints | A game: "A Play", "X Pin", "Select Menu" (Y Emulator lives in that menu); a system, collection, app: "Select Menu" last; in a system's games "B Back" after it; the dock: "A Open, L1/R1 Switch, Start Settings, Hold Start Quick"; an empty page: "B Home, Hold Start Quick" | Proposed |
| Held buttons | L1, R1 and Select act once per press; a held key does not repeat them. D-pad hold-to-scroll is unchanged | Fix |
| Launching | With the launch animation On or Short, the tile lifts into the launch sequence and the veil is not shown. With it Off, the card dims (black at 55%) and says "Launching…" (with the title on the big card) until the launch fails, the screen changes, or 4 s pass; a second A does nothing meanwhile | Proposed |
| Space under the header | At least ring + gap + card growth + lift + 12 dp (28 dp), so the focused card's ring never touches the nameplate | Proposed |
| Bottom: achievements list | Fades out over its last 28 dp while more is below, as Settings does | Proposed |
| Bottom: trophy counts | A line "Unlocked of total, by rarity" (10.5 sp, muted) under the three counts | Proposed |
| Bottom: page tabs | 16 dp between the last tab and the clock (was 10) | Proposed |
| Bottom: Set up | "Opens on the top screen" under the button | Proposed |
| Bottom: System details | The cover's colour wash is clipped to the card's rounded corners | Fix |
| Not changed | Tile title clipping and the "DS" corner tab clipping appear only on the test fixtures' placeholder art, so nothing was changed | Note |

### Backend audit fixes (2026-12-16)

From the backend audit, fixes 1 to 10. You said to use the eight messages as written and the 4 hour cap. No colour, size, shape or motion changes. Every text and limit below is a proposal until you approve it.

| Id | Where | Text or value | Status |
|---|---|---|---|
| M1 | Home message bar, after "Look for new games" when some folders couldn't be read | One folder: `Couldn't read the "snes" folder, so some games may be missing.` Several: `Couldn't read 3 folders, so some games may be missing.` | Proposed |
| M2 | Settings › Games folder note (before the "very big" note, which then waits) | `Couldn't read "snes", "psx" and 2 more, so some games may be missing. Try Look for new games again.` Up to three folders are named in full; with more, two are named and the rest counted | Proposed |
| M3 | Home message bar, the game list couldn't be saved | `Couldn't save the game list. The storage may be full.` | Proposed |
| M4 | Home message bar, an app didn't start (from Home, or from the bottom screen's dock) | `{app} isn't installed any more.` or `Android wouldn't open {app}.` | Proposed |
| M5 | Settings › Theme, importing a theme couldn't be saved | `Couldn't save the theme. The storage may be full.` | Proposed |
| M6 | Settings › Sounds, picking a sound couldn't be saved | `Couldn't save that sound. The storage may be full.` | Proposed |
| M7 | Settings › Box art, "Last problem" | `Couldn't save art. The storage may be full.` | Proposed |
| M8 | Settings › Box art, "Last problem" | `{source label}: didn't send a picture (a Wi-Fi sign-in page?)` | Proposed |
| L1 | Sound limits (a theme's sounds are clamped to these, so a bad theme.json heals) | 32 notes; each note 1 to 20,000 Hz; note length 1 to 2,000 ms; attack 0 to 2,000 ms; decay 0 to 3,000 ms; pitch glide within 48 semitones; the whole sound within 5 seconds. The seven default sounds are unchanged | Proposed |
| L2 | Box art circuit breaker | 8 failed lookups in a row end a run; the next run tries again | Proposed |
| L3 | Play time after the launcher was killed mid-game | A session recovered from storage counts at most 4 hours | Proposed |

Behaviour that is not a visual value: a message that already has a text in the app (a scan that failed, "Pick a short sound (under 5 MB).", "That file is too large to be a theme.") is unchanged. Poppins is built into the app (weights 400, 500, 600 and 700), so the Poppins in the first frame is the one that was always meant; the 8 badge letters set in ExtraBold draw in Bold on the device, as they did before (the screenshots used the 800 file from the build machine, so those letters look slightly heavier there).

### Launch sequence (2026-12-16)

A game's box art flies to the middle of the top screen, a cartridge or disc slides out of it, drops across the hinge and clicks into a slot drawn on the bottom screen. A glow then spreads over both screens and fades to black. Round 1 is the preview in the workbench (group "Launch sequence", every value editable). **Approved by the owner on 2026-12-19 as previewed in workbench Version 19 ("It all looks good").** Round 2 builds these exact values into the app. All shapes are original: no text, logos or maker marks, and the label is only the game's art.

World and camera

| Id | Value | Proposal | Why | Status |
|---|---|---|---|---|
| hingeGapDp | Gap between the screens | 72 dp | A guess at the bezel; judge the feel | **Approved** 2026-12-19 |
| bottom placement | Bottom screen | centred under the top screen | Assumed from the device | **Approved** 2026-12-19 |
| eyeDp | Eye distance | 1,400 dp, at the centre of both screens | About 39 degrees, mild perspective | **Approved** 2026-12-19 |
| near, far | Clip planes | 100 and 4,000 | | **Approved** 2026-12-19 |
| slotMouthDp | Slot mouth above the bottom screen's bottom edge | 90 dp (70 dp with one screen) | Room for the slot plate | **Approved** 2026-12-19 |
| slotRiseDp | Slot plate slides up | 24 dp | The plate arrives with the dim | **Approved** 2026-12-19 |

Timing (ms)

| Id | Value | Proposal | Status |
|---|---|---|---|
| On | Fly, unbox, drop, seat, glow, fade | fly 0-420, unbox 420-840, drop 840-1240, seat 1240-1400 (click 1340), glow 1400-1800, fade 1700-2000 | **Approved** 2026-12-19 |
| Short | Swap, flight, seat, glow, fade | swap 0-110, flight 110-590, seat 590-690 (click 650), glow 690-950, fade 800-1100 (about 1 s) | **Approved** 2026-12-19 |
| Short fade, glow, dim | Fade starts at 800 and lasts 300; the glow grows over 260; the dim rises over 350 | Retimed for the ramp floors below (the first draft had a 160 ms fade and a 180 ms glow); still about 1 s | **Approved** 2026-12-19 |
| Ramp floors | The dim lasts at least 350 ms, the fade at least 300 ms, the glow at least 250 ms | Over a near-white screen a shorter ramp steps brightness by more than 15% in 50 ms (a flash); the dim (up to 70% of the screen, and its curve is 1.5 times steeper than its average) needs 350. Short's dim moved from 300 to 350 ms for this. A theme or slider below a floor is raised to it. The dim levels dimLight and dimDark are held to 70% at most | **Approved** 2026-12-19 |
| Fade after the click | The fade starts at the click or later | A theme can never end the sequence before the game's click; an earlier time is raised to the click | **Approved** 2026-12-19 |
| B cancel limit | B works only before the cancel time and before the click | The cancel time can never go past the click; after the click B does nothing | **Approved** 2026-12-19 |
| Camera limits | Eye between 300 and 20,000 and positive, near positive and at most half the eye distance, far beyond near; reverse speed above 0 and at most 10 | A theme that gives other values gets 1,400, 100, 40 times near and 1.5x (a too-small or too-large number is brought to the nearest limit) | **Approved** 2026-12-19 |
| Number rule | One rule for every number in a theme's launch group, the same in the app and in the workbench | A value that is not a plain number (null, quoted text such as "12", true, a list) counts as missing and takes its default (Short's own in the Short group, so a partial Short group keeps Short's other values); milliseconds and counts are rounded to whole numbers; a decimal too small for a Float (under about 1e-38) is 0, one too big (over about 3e38) counts as missing; then each number is held to its range | **Approved** 2026-12-19 |
| Number ranges | Every launch number is held to a range, so no theme can make the scene non-finite, put anything within 40% of the eye distance of the eye (z at most 60% of it), or make a shape larger than 1,000 dp | Sizes 1 to 1,000 dp; cardScale and cartShowScale 0.2 to 4; keyZ 0.2 to 1; keyX and keyY -1 to 1; glowRadiusDp 50 to 5,000; dropSplit 0.05 to 0.95; discTiltDeg 0 to 85; fractions (dims, glows, shadows, ambient) 0 to 1 or 1.5; the card centre on the top screen. A value outside is brought to the nearest limit | **Approved** 2026-12-19 |
| Card picture | The card is a picture of the real tile, taken when the tile is focused | Only the focused tile's picture is kept, and none are taken when Launch animation is Off. The picture's cache key is a content hash of the tile's markup and of the theme (except the launch group and sounds), so any change to the tile's look takes a new one. The picture and the textures are freed within 1 s of the overlay leaving. Web fonts come only from Google's stylesheet and fonts.gstatic.com, 1.5 s for all of a face; a face that fails is asked for again a second later and the card uses the system font until then | **Approved** 2026-12-19 |
| Keys during a launch | The keys are locked when they go down, not when they come up | A key pressed during the sequence does nothing when it is let go, even after the overlay is gone. B before the click turns the sequence back | **Approved** 2026-12-19 |
| Reverse and lost view | If the 3D view is lost while the sequence turns back (B or a failed launch) | It ends as that cancel or failure, never as a launch | **Approved** 2026-12-19 |
| Glow cap | The glow's peak is at most 55% whatever a theme says | | **Approved** 2026-12-19 |
| reverseSpeed | Cancel plays back at | 1.5x | **Approved** 2026-12-19 |
| B cancel until | Before the click | 1,300 (On), 600 (Short); other buttons are ignored | **Approved** 2026-12-19 |
| holdMs | Black holds until Home stops, or | 4 s from A (the workbench has no Home, so its overlay lifts 4 s after A) | **Approved** 2026-12-19 |
| releaseFadeMs, lateFailFadeMs | Overlay fade-out | 300 ms (200 ms after a late failure); the release fade is at least 300 ms | **Approved** 2026-12-19 |
| prerollMs, soundLeadMs, resultWaitMs | Pre-roll limit, sound lead, result wait | 350 ms, 30 ms, 1.5 s. A pressed before the tile's picture is ready waits for it up to the pre-roll (the tile stays as it is, the keys are locked), then the drawn stand-in is used. The result wait is for the launcher (round 2) and is not editable in the workbench, which has no launch result | **Approved** 2026-12-19 |
| ledUpMs, ledDownMs, ledRest | LED pulse | 60 ms up, 100 ms down to 80% | **Approved** 2026-12-19 |
| cardDriftZ | The fading card sinks away from you | 40 dp | **Approved** 2026-12-19 |
| slideOutMs | The cartridge slides out of the card over | 300 ms | **Approved** 2026-12-19 |
| cardFadeAtMs, cardFadeMs | The card starts to fade this long into the unbox, and fades over | 120 ms and 300 ms (Short: 0 and 110 ms) | **Approved** 2026-12-19 |
| dropInMs | The ease-in part of the drop | 300 ms (Short 340 ms) | **Approved** 2026-12-19 |
| slotInAtMs, slotInMs | The slot plate slides up from this time, over | 120 ms and 400 ms (Short 0 and 250 ms) | **Approved** 2026-12-19 |
| On dimMs | The dim rises over | 420 ms (Short 350 ms, above) | **Approved** 2026-12-19 |
| Play-start card scale | A launch from the bottom Play button starts the card at | 0.8 of its size, clear, growing to the middle | **Approved** 2026-12-19 |
| Glass, dark and rim colours | Fixed, not tokens (the same in every theme) | glass #BDDBF2, dark plastic #131219, rim #CCCFDB | **Approved** 2026-12-19 |
| Metal and rim shine | Fixed | power 24, strength 0.9 | **Approved** 2026-12-19 |
| Glass shine | Fixed | power 120, strength 1.0 | **Approved** 2026-12-19 |
| LED shading | The LED's brightness (fixed) | 0.25 + 1.1 x its pulse | **Approved** 2026-12-19 |
| Shadow height ramp | A shadow fades in as the object lifts (fixed) | smooth(z / 12 dp) | **Approved** 2026-12-19 |

Motion

| Id | Value | Proposal | Status |
|---|---|---|---|
| cardLiftZ | Card lift | +180 dp | **Approved** 2026-12-19 |
| cardScale | Card size in the middle | 1.30x of the tile as it looks on screen, perspective included (the lift toward you already adds about 15%, so the card itself is 1.13x) | **Approved** 2026-12-19 |
| cardMarginDp | The flying card keeps this much of the top screen clear on every side | 16 dp (new). The card's size is capped so all of it stays on the glass, also for the hero tile; a tile that would not fit is held to the room there is | **Approved** 2026-12-19 |
| cardMinDp | The card is at least this big on its shorter side | 240 dp as it looks on screen (new: a small tile would not cover the cartridge behind it) | **Approved** 2026-12-19 |
| cardCenterX, cardCenterY | Card centre | (416.5, 190) | **Approved** 2026-12-19 |
| cardTiltDeg | Card tilt, settles to 0 | 8 degrees | **Approved** 2026-12-19 |
| cartShowZ, cartShowScale | Cartridge in the unbox | z +240 dp, 1.45x (was 1.25x, so it reads bigger in the middle of the top screen) | **Approved** 2026-12-19 |
| slideOutGapDp | Slide-out gap | 14 dp | **Approved** 2026-12-19 |
| dropTipDeg | Nose-down during the drop | 10 degrees | **Approved** 2026-12-19 |
| unboxTurnDeg | Three-quarter turn (yaw) while shown and dropping | 34 degrees (was 30, turned face-on during the slide-out); it eases face-on as it reaches the slot, so the side and thickness show in flight | **Approved** 2026-12-19 |
| viewPitchDeg | Nose-up (pitch) in the same view | 12 degrees, easing to flat with the turn; in Short the cartridge appears already turned | **Approved** 2026-12-19 |
| dropMinDp | The cartridge falls at least this far into the slot | 40 dp. With one screen the slot sits low, so the cartridge comes out of the card no lower than this above it and never rises to the slot | **Approved** 2026-12-19 |
| discTiltDeg | Disc tilt at the slot | 65 degrees | **Approved** 2026-12-19 |
| insertDepth | Insert depth | 62% of the cartridge's length | **Approved** 2026-12-19 |
| clickPushDp, clickReboundDp | Click | 2.5 dp past, 1.5 dp back | **Approved** 2026-12-19 |
| dropSplit | Share of the drop that eases in | 85%, ease-in (0.4,0,1,1) then ease-out | **Approved** 2026-12-19 |
| shortLiftDp, shortStartScale | Short: start lift and scale | 60 dp, 0.9x | **Approved** 2026-12-19 |

Dim, glow, fade

| Id | Value | Proposal | Status |
|---|---|---|---|
| dimLight, dimDark | Dim over the screens | black 60% in light, 70% in dark | **Approved** 2026-12-19 |
| glowMix | Glow colour | console colour mixed 35% to white | **Approved** 2026-12-19 |
| glowPeak | Glow peak | 55% opaque, additive, rising in a straight line | **Approved** 2026-12-19 |
| glowRadiusDp | Glow radius | 0 to 1,300 dp (was 1,100; 1,300 reaches the farthest corner of both screens when the Short fade begins) | **Approved** 2026-12-19 |
| glowFalloff | Brightness falls off with distance from the slot | (1 - distance / radius) to the power 1.2, so it is brightest at the slot | **Approved** 2026-12-19 |
| glowFront, glowFrontW | A brighter front rides the spreading edge | extra strength 0.35, width 10% of the radius | **Approved** 2026-12-19 |
| glowSoft | Soft edge | 45% | **Approved** 2026-12-19 |
| fade | Fade to black | 300 ms (On), 300 ms (Short) | **Approved** 2026-12-19 |

Light and material

| Id | Value | Proposal | Status |
|---|---|---|---|
| key | Key light | direction (-0.35, -0.55, 0.76), white at 0.90 | **Approved** 2026-12-19 |
| ambient | Sky and ground | 0.55 and 0.30, tinted #8A89A6 | **Approved** 2026-12-19 |
| plastic | Highlight | power 40, strength 0.45 | **Approved** 2026-12-19 |
| label | Lamination | power 90, strength 0.60 | **Approved** 2026-12-19 |
| rim | Rim light | strength 0.25, power 3 | **Approved** 2026-12-19 |
| contactColor | Contacts | #D9B24A | **Approved** 2026-12-19 |
| shellLighten, gripDarken, bezelDarken | Shell, grip ribs, label bezel | console colour lightened 8%; ribs 18% darker; bezel 40% darker | **Approved** 2026-12-19 |
| shadow | Soft blob on the screen plane | opacity 35% (light), 50% (dark); blur 8 + 0.12 per dp of height | **Approved** 2026-12-19 |
| shadowReach | How far the shadow falls from the height | 0.25 of the key light's slope (new; was 0.5, which left it detached) | **Approved** 2026-12-19 |
| shadow follows | The shadow sits under the object as drawn | Centred on its projection and sized as drawn, so it stays under the cartridge across the hinge | **Approved** 2026-12-19 |
| hinge frame | The frame that shows the cartridge on both screens | On, t = 970 ms; it is on both from 940 to 1,000 ms. The first plan said about 1,070, from a smaller cartridge that dropped later | **Approved** 2026-12-19 |
| Card picture | The flying card at t = 0 is a snapshot of the clicked tile | Its plate, corner tab, badge and title, so nothing changes when the tile hides. The focus ring is not carried (it was in the first approval, with the plane growing by the ring's width) | **Approved** 2026-12-19; ring dropped, changed by the user 2026-12-20 |
| Disc, no art | The placeholder title | Laid along the label ring, over the top, not across the hub | **Approved** 2026-12-19 |
| lip | Slot-lip occlusion | 14 dp gradient to 55% dark | **Approved** 2026-12-19 |
| msaa | Anti-aliasing | 4x (for the launcher, round 2; not editable in the workbench, whose preview asks the browser for it) | **Approved** 2026-12-19 |
| slot colours | Plate, lip, interior | #2B2A36, #4A4960, #0A0A0F; the LED strip is the console colour | **Approved** 2026-12-19 |

Shapes (rest size w x h x thickness, dp). The system map is data and can be changed in the workbench; Switch, Steam and unknown systems use the generic shape.

| Family | Systems | Size | Shape and slot | Status |
|---|---|---|---|---|
| card | DS, 3DS | 106 x 112 x 8 | Small card with a notched corner, ribbed back, contact strip; narrow slot | **Approved** 2026-12-19 |
| handheld tall | GB, GBC | 98 x 110 x 14 | Chamfered shoulders, label recess, ribbed top; wider slot with rails | **Approved** 2026-12-19 |
| handheld wide | GBA | 132 x 80 x 14 | As above, wide | **Approved** 2026-12-19 |
| cart | NES, SNES, N64, Genesis | 132 x 112 x 22 | Chunky slab, stepped shoulders, label recess, grip grooves; wide top-loading mouth with a back flap | **Approved** 2026-12-19 |
| disc | PS1, PS2, GC, Wii, Wii U, Xbox 360 | 150 across x 4 | Hole radius 8, hub ring to 24, label ring to 72, silver rim; slot-loading slit with a light strip | **Approved** 2026-12-19 |
| umd | PSP | 116 x 118 x 9 | One cut corner, round window showing a small disc with the label; small square door slot | **Approved** 2026-12-19 |
| generic | Switch, Steam, others | 96 x 108 x 12 | Slim card with a bottom notch; rounded slit | **Approved** 2026-12-19 |

Sounds (each a synth recipe the current engine renders; the workbench sliders now go to 600 ms note and 200 ms attack for them)

| Event | Recipe | Haptic | Status |
|---|---|---|---|
| whoosh (Fly) | sine 220 Hz, 380 ms, attack 90, decay 220, sweep +9, lowpass 2600, noise 0.85, volume 0.30 | off | **Approved** 2026-12-19 |
| seat (Click) | square 180 and 140 Hz, 14 ms, attack 1, decay 70, sweep -5, lowpass 4200, noise 0.35, volume 0.55 | medium | **Approved** 2026-12-19 |
| hum (Power-on) | triangle 98 Hz, 450 ms, attack 120, decay 260, sweep +19, lowpass 1800, noise 0.06, volume 0.40 | off | **Approved** 2026-12-19 |

The hum is shared by On and Short. Older themes without these sounds use the defaults. Bump plays for a failure and Back for a cancel.

Setting (Settings > Wii-s > Clock, hints & motion, under Motion; in the app in round 2, mirrored in the workbench now)

| Option | Text | Status |
|---|---|---|
| On | Cartridge flies to the middle, drops into the slot, then a glow. About 2 seconds | **Approved** 2026-12-19 |
| Short | Straight to the slot, then the glow. About 1 second | **Approved** 2026-12-19 |
| Off | Instant, as before | **Approved** 2026-12-19 |
| Note | Separate from Motion. Short skips the unboxing. | **Approved** 2026-12-19 |
| Row value | "On", "Short", "Off", shown in the Clock row's value only when not On | **Approved** 2026-12-19 |
| Choice card text lines | Every option-card popup (Launch animation, Appearance, Motion, Bottom screen and the rest) shows up to 4 lines of the option text (was 2) so no approved text is cut off | **Approved** by the user 2026-12-20 (4 lines, for every popup) |
| Choice card alignment | On every option card the icon or picture sits in a fixed 50 dp band at the top and the title right under it, so icons and titles are at the same height on all cards. The grey text hangs below at its own length (no 2-line minimum) | **Proposed** (chosen by the user 2026-12-20, values Proposed) |
| Choice card height | Every card in a popup is as tall as the tallest card's content (not a fixed 172 dp): cards stay even, grow with the font size, never clip text at 1.3x or 2x; a popup of short texts has shorter cards. With a larger font size the cards widen (176 dp times the font scale, as far as the screen allows; the text limit is in "Choice card text lines above 1x") | **Proposed** (chosen by the user 2026-12-20, values Proposed) |
| Choice card dimming | A card that is not focused dims its fill only (fill 4.5% of the text colour, 12% when focused); the icon, title and caption stay at full strength so the caption passes 4.5:1 in light and dark (was the whole card at 75%) | **Proposed** (chosen by the user 2026-12-20, values Proposed) |
| Choice card check mark | The current option's check is a fixed-size mark in a 22 dp circle: it does not grow with the system font size | **Proposed** (chosen by the user 2026-12-20, values Proposed) |
| Launch timing: tile picture delay | The tile takes its picture for the launch 100 ms after it is shown (so the first draw is done) | **Proposed** (was a code constant) |
| Launch timing: lost view limit | A top 3D view lost for more than 300 ms before the click skips to the click | **Proposed** (was a code constant) |
| Launch timing: first frame grace | When the tile's picture is not in hand at A, the run waits for it up to the pre-roll limit (350 ms, approved); once it has come in, or been given up on at the limit, the first frame has 100 ms more before the run is dropped to the plain launch. A picture already in hand at A has no such grace | **Proposed** |
| Launch timing: start timeout | A start of the game that has not been reported 15 s after the click stops holding back new launches (until then, a second A, a third and the emulator picker do nothing; they never launch the plain way). A late report of that start is still handled once, unless a newer launch has begun since: then it is dropped, so it never replaces the newer launch's session. The same rule holds for a launch with the animation Off or any plain launch (a second A does nothing until the start is reported or 15 s pass) | **Proposed** (15 s; was none) |
| Launch timing: 3D view warm-up | When a window resumes, its 3D view stays in the window, 1 dp by 1 dp and drawing only a cleared frame, until its shaders are built: up to 1500 ms when a surface exists, 300 ms when none does; then it is hidden until a run begins. A run that ends keeps the view up 120 ms (the park delay, was fixed in an earlier round) so the clearing frame is shown before it is hidden | **Proposed** (1500 ms, 300 ms, 1 dp are new; 120 ms was the old park time) |
| Choice popup: width | A card popup is at most the screen's width less 64 dp (32 dp each side) wide; its cards (up to four) share the width evenly, never a fixed 176 dp, so on a narrow screen (about 641 dp) every card is still at least 100 dp wide and readable | **Proposed** (chosen by the user 2026-12-20; the 64 dp is new) |
| Choice popup: clear of the hint bar | At a large font size the popup never reaches down onto the A/B hint bar, wherever Settings sits in the window (the bar's place is measured in the Settings screen's own space): it stops 8 dp above the bar and, if its cards are still taller, the row of cards scrolls (the controller's Up and Down scroll it, 60 dp a press; was 120 px). The popup is at least 140 dp tall only when there is room for that above the bar (it is then lifted off the centre to stay clear of it); on a window with less room the bar wins and the popup is as tall as the room | **Proposed** (chosen by the user 2026-12-20; the 8 dp, 140 dp and 60 dp are new) |
| Choice popup: room for the focus | The scrolling card row has 20 dp on every side of the cards inside the part that scrolls (the part reaches 16 dp beyond the room it takes, so the 4 dp the cards had is unchanged). At 1x and 1.3x the focus ring is never cut, also while the card bobs. At 2x the focused card is taller than the row: the row opens scrolled towards the card's end (its bottom and ring in view) and the top fade covers the card's top until Up is pressed. The cards' spacing and the popup's size are unchanged | **Approved** by the user 2026-12-22 (the 20 dp, was 16; and the 2x behaviour: "accepted by the user 2026-12-22") |
| Choice popup: a list when words don't fit | A popup of up to four cards becomes the list layout (as for more than four options) when a card is too narrow for its longest word, measured at the current font size: at 641 dp and 2x, Appearance. At the Thor's 833 dp every popup keeps its cards at 1x, 1.3x and 2x | **Your answer** (2026-12-22: "switch to a list") |
| Choice popup: what counts as not fitting | Any word of a card's title or caption (broken at spaces and after hyphens) wider than the card less its 12 dp on each side, with no spare margin | **Proposed** |
| Choice popup: the list in that case | 380 dp wide, as the other list; a row's caption shows only when it fits whole beside the title, and is left out otherwise; the popup stops 8 dp above the hint bar and its rows scroll | **Proposed** |
| Choice card text lines above 1x | With the system font larger than 1x, an option card's caption has no line limit, so its text is always whole (at 1x it stays at 4 lines). This is what makes a popup tall at 2x; its card row then scrolls | **Approved** by the user 2026-12-21 |
| Choice card: narrow cards | On a card narrower than 144 dp (the check mark's 22 dp, its 12 dp inset and 34 dp each side leave less than the 76 dp picture), the picture or icon shrinks about its centre to the card's width less 68 dp (never under 0.4 of its size) so the check mark sits clear of it. The 50 dp band, the title, the caption and the check do not move. Cards 144 dp or wider are unchanged | **Approved** by the user 2026-12-22 (the 144 dp threshold; chosen 2026-12-21). The 68 dp clearance is Proposed |
| Choice popup: edge fade | A card row that scrolls fades 28 dp at each edge that has more beyond it (top when scrolled down, bottom when more is below), the same 28 dp fade as the Settings detail pane's bottom fade | **Proposed** (chosen by the user 2026-12-21; reuses the 28 dp fade, now on both edges) |
| Choice card check mark: drawing | The check inside the 22 dp circle is a 14 dp mark drawn with a 2.6 stroke | **Proposed** |
| Launch card corner: Play | A launch from the bottom screen's Play button has no tile to copy a corner from: the stand-in card's corner is 18 dp | **Proposed** (was a code constant) |
| Console-colour edge on game cards | The edge in the console's colour on every game card is 2 dp: the Home tiles and the bottom-screen cover (`tile.systemRing`, was 5 dp), the Settings landing card and the bottom screen's Settings card (`shape.cardEdgeWidth`, new, was the focus ring's 3 dp). The mint focus ring stays 3 dp with its 1 dp gap | **Approved** by the user 2026-12-22 (2 dp) |
| Launch message: preparing failed | `Couldn't get it ready`, when checking the game before a launch breaks off or never comes back | **Proposed** (wording in use) |
| Launch spoken announcement | `Starting {title}`, read by a screen reader when a launch animation begins | **Proposed** (wording in use) |

### Controller Home button (2026-12-22)

A "Home button" section at the bottom of Settings › Controllers. It uses the existing sub-heading, big value, note, button, choice row and choice cards: no new size, colour or style.

| What | Value | Status |
|---|---|---|
| Place | A section inside the Controllers pane, not a row or card icon of its own | **Approved** by the user 2026-12-22 |
| Default mode | Hold | **Approved** by the user 2026-12-22 |
| Hold time | 500 ms (the existing `motion.holdMs`) | **Approved** by the user 2026-12-22 |
| Hold time limits | A theme's `motion.holdMs` is kept to 200 to 3000 ms here | **Proposed** |
| Section heading | "Home button" | **Approved** by the user 2026-12-22 |
| Values | "Off", "On", "Not running"; options "Hold", "Press" | **Approved** by the user 2026-12-22 |
| Captions | "hold to go Home", "press to go Home" | **Approved** by the user 2026-12-22 |
| Explanation | "Takes you to Wii-s from a game or app with a controller's Home or Guide button." | **Approved** by the user 2026-12-22 |
| Privacy note | "Android sends Wii-s every button press to do this. Wii-s only looks for that one button, and keeps and sends nothing." | **Approved** by the user 2026-12-22 |
| Buttons | "Turn on in Android…", "App info…", "Accessibility settings…" (none emphasised; each with the hand-off arrow) | **Approved** by the user 2026-12-22 |
| Restricted note | "If Android says Restricted setting: open App info, choose ⋮, then Allow restricted settings, and try again." | **Approved** by the user 2026-12-22 |
| Choice title | "Go Home on" | **Approved** by the user 2026-12-22 |
| Hold option | "Hold": "A quick tap still reaches the game. Holding goes Home", the `clock` icon | **Approved** by the user 2026-12-22 |
| Press option | "Press": "Goes Home at once. The game never sees the button", the `gamepad` icon | **Approved** by the user 2026-12-22 |
| Pad note | "Some controllers, such as Switch pads, already go Home on their own." | **Approved** by the user 2026-12-22 |
| Not-running note | "Switch it off and on again in Android's Accessibility settings." | **Proposed** |
| Android service label | "Wii-s Home button" | **Proposed** |
| Android summary | "Home/Guide button goes to Wii-s" | **Proposed** |
| Android description | "Press or hold a controller's Home or Guide button to go to Wii-s. Android shows Wii-s every button press. Wii-s only looks for that one button. Nothing is kept or sent." | **Proposed** |

### Production polish, round 1 (2026-12-22)

From the review of every screen for anything that looks generated or unfinished. The user chose what to mock up, then approved the bottom screen and Settings as shown. The redrawn consoles were approved the same day. Any colour change to make a drawing clearer on its tile goes to the user first.

| Detail | Value | Status |
|---|---|---|
| Console drawings | One original line drawing for each of the 18 consoles, on a 24-unit grid. From 28 dp up (Home's tiles, the bottom screen): outline 1.6, details 1.05 (screens, D-pads, sticks, buttons). Smaller (the corner tabs): a simple version, line 2.4. Was four shared shapes for eleven consoles | **Your answer** (a drawing for each, then "not recognisable" for DS, 3DS, both Game Boys, PSP, Switch, N64, Wii and Wii U, which were redrawn; the other nine got the same line weights); the second set is **Approved** by the user 2026-12-22, as shown |
| Console drawings: colours, light mode | On Home tiles the drawing uses the console colour lowered in lightness until 3:1 on the tile, 18% darker at the other end of the gradient; in the corner tabs a dark drawing (#23212D) where white is under 3:1 (DS, Game Boy, N64, Wii, Wii U, PlayStation, Xbox 360); in a console page's title the same 3:1 rule. Tiles, edges and tabs keep their colours; dark mode is unchanged | **Approved** by the user 2026-12-22, as shown (tiles, tabs, and dark mode unchanged); the page title at 3:1 in light mode is **Lead's choice** 2026-12-23. The dark corner-tab drawing, and dark mode's unchanged tab colours, are **superseded** (your answers 2026-12-28, "0.9.1: white drawings on the corner tabs") |
| Menu sounds with your own files | "10 sounds" with nothing beside it once any sound is your own | **Your answer** |
| Look for new games, none found | "22 games, nothing new" until the page is left | **Your answer** |
| Stats: lead | The total in 36 sp bold with "Played in total", its trend line beside it (44 dp tall), never under the words; replaces the four equal boxes | **Your answer** (one lead); the values are **Approved** by the user 2026-12-22, as shown |
| Stats: other facts | Three plain lines in one card, 12 sp names and 14 sp values: Sessions, Time per session, Time per week (a game); Games played, Sessions per week, Time per week (a console) | **Approved** by the user 2026-12-22, as shown |
| Stats: colour | Everything in the console's colour, kept at 3:1 on the card; replaces blue, green, purple and orange | **Your answer** |
| Stats: titles and rows | No icons beside the card titles; up to 6 recent sessions (was 4) | **Approved** by the user 2026-12-22, as shown |
| Achievements: facts | Their icons in the muted text colour | **Approved** by the user 2026-12-22, as shown |
| Achievements: list | Whole rows only, stops on a row, and "9 more" under it (12 sp, muted) | **Your answer** (whole rows); the line is **Approved** by the user 2026-12-22, as shown |
| Bottom Details: Pin | Glass fill with a 1.5 dp line in the muted text colour (was a fill with 1.05:1 against the page) | **Approved** by the user 2026-12-22, as shown |
| Settings: drawings | Every row has its own (Menu sounds, Clock, Home app and Android settings used another row's); the battery has a bolt only while charging | **Approved** by the user 2026-12-22, as shown |
| Settings: big values, shown in the pictures | Menu sounds "10 sounds, from the theme"; Games folder "22 games, on 6 consoles"; a big value leads every page that has one | **Approved** by the user 2026-12-22, as shown |
| Settings: big values, not in the pictures | Box art "20 of 22, games have art"; Widgets "2 widgets, of your own"; Bottom screen "Showing"; Home app "Wii-s, is the home app"; Theme "Wii-s, built in" | **Approved** by the user 2026-12-22, as shown |
| Settings: said once | A slider has no number of its own when the big value shows it; About leads with "Wii-s 0.8.3, on AYN Thor" and lists only Android, Security patch, Chip and Memory. The list on the left keeps its short values | **Approved** by the user 2026-12-22, as shown |
| Dates | Follow the device's region everywhere ("Dec 14" or "14 Dec") | **Your answer** |
| Plain words | "HTML widgets" is "Your own widgets"; "Method: Window / App" is "Drawn by: Wii-s / A separate app"; the theme's name "Draft 4" is "Wii-s"; "13 (API 33)" is "13" | **Approved** by the user 2026-12-22, as shown |
| Big value and its caption | The caption drops under the value when the two don't fit on one line | **Proposed** |
| Stats at large text: top cards | The total stops growing past 1.3x; fact names wrap and values are never cut; the two cards grow past 88 dp. Past 1.3x the total and the facts are stacked, each the page's width, with 8 dp above and below | Replaced by "Text size cap" (2026-12-24) |
| Stats at large text: below them | Past 1.3x the chart drops its "Play time" title and its guide numbers (the range button stays) and is as wide as 1 to the list's 1.2. A console's "Top games" is left out, since not one of its rows fits, and the chart takes the width | Replaced by "Text size cap" (2026-12-24) |
| Achievements at large text | If not one whole row fits, the list scrolls like any list, with no "9 more" | Replaced by "Achievements when a row and \"N more\" don't fit" below |
| Achievements with Motion off | Nothing glides: a slow release jumps to the row, and a fling (over 400 dp a second) jumps to the whole row nearest to where it would have carried the list, and at least one row on from where the drag started (a fling back the other way may return there), stopping at either end. One exception: a list that scrolls like any list (a row too tall to come to rest whole, or the first row drawn cut) still glides | **Proposed** |
| Clock widget | The short date where the long one doesn't fit. On a one-row tile with large text the lines close up and the time and AM/PM shrink, so the date is never cut | **Proposed** |
| State wording | "No games yet", "1 game has art", "No folder yet" (Games folder), "No widgets yet" and "Looking…" (Widgets), "on this Thor" (About, when the model is unknown), "Not showing" (Bottom screen) | **Proposed** |
| Your own widgets: wording | The confirmation text now says "Your own widgets"; one of them is "Your own widget" | **Proposed** |
| Font that could not be loaded | The line saying so stays on the Theme page | **Proposed** |

**Fixes for text that was cut** (the user gave the lead free range over design details on 2026-12-23):

| Detail | Value | Status |
|---|---|---|
| Bottom screen tabs | Every label when each fits whole in an equal tab (measured). Otherwise only the open tab keeps its label, at least the width the four-tab row gives it and more if it needs it, but never so wide that another tab is under 44 dp, and the others show their icon alone. If even the open label doesn't fit, its icon alone. Icon-only tabs keep their spoken names; every tab takes taps over its whole 44 dp. The clock is never cut | **Lead's choice** 2026-12-23 |
| Bottom screen clock with the date | Where the date would leave a page tab under 44 dp, the clock gives way: the full date, then the date without the year, then the time alone. At 1x nothing changes | **Lead's choice** 2026-12-23 |
| Achievements: header and filters | Shown whole or not at all. "RetroAchievements" drops its cup before it would be cut, and moves under the box art where it can't sit beside it. "Unlocked of total, by rarity", the counts and the filter chips wrap | **Lead's choice** 2026-12-23 |
| Achievements: facts beside the list | Labels and values wrap (the second line close under the first); the icons go before a word would be cut, and a word still too wide gets smaller letters. A label and its value are never shown apart: where they would need letters under 11 sp at 1x, both are left out. When facts and ring don't both fit, the lines close up; if that is still too tall, the list takes the whole width and the facts and the ring are its last cards | **Lead's choice** 2026-12-23 |
| Achievements when a row and "N more" don't fit | The header, the filters and the rows (and those cards) are one list that scrolls as a whole, in whole rows. "N more" counts rows only; where only the cards are left below, the line is blank. Replaces "Achievements at large text" above | **Lead's choice** 2026-12-23 |
| The ring's percentage | Stops growing with the font past 1.3x, to stay inside the ring | **Lead's choice** 2026-12-23 |
| Buttons with long labels | A button's label takes up to two lines and the button grows from 48 dp; its arrow stays beside it. Every Settings button, and Play and Pin | **Lead's choice** 2026-12-23 |
| Lists of whole rows | A list with any row too tall to come to rest whole scrolls like any list. Where a row is more than half the room or 120 dp, and in the one-list form of Achievements, a drag released slowly moves on to the next row in its direction; a fling (over 400 dp a second) carries on and settles on a row (with Motion off it jumps there at once). "N more" is as tall as its words | **Lead's choice** 2026-12-23 |
| Play time range menu | Opens over the Stats page, under its button and inside the screen; all three ranges whole, each at least 44 dp; a tap anywhere else closes it | **Lead's choice** 2026-12-23 |
| Line heights on the bottom screen | As the design workbench draws them: the Stats total on a 39.6 dp line (so both top cards are 88 dp; they were 94.5), play-time facts on 14.3 and 18 dp lines, the ring's percentage on a 22 dp line 1 dp under its trophy. The range menu has no shadow, as in the app | Proposed |
| Settings facts | A name and value that don't fit on one line go on two, the value right-aligned; neither is cut | **Lead's choice** 2026-12-23 |
| Settings explanations | No three-line limit; the pane scrolls | **Lead's choice** 2026-12-23 |
| Clock widget, AM/PM | A long word is never cut: the time shrinks to make room, then the word | **Lead's choice** 2026-12-23 |
| Settings row names | Never cut: a name takes a second line and its row grows; the list shows whole rows only. The value goes first. A name whose longest word has no room loses the icon, then gets smaller letters | **Lead's choice** 2026-12-23 |
| Switch, slider and choice row names | Wrap, and the row grows. "On" and the switch stay whole; where a choice's value or a slider's track has no room beside the name, it goes under it | **Lead's choice** 2026-12-23 |
| Achievements' header when the page opens | With large text the header drops the "Unlocked of total, by rarity" line, and if that is not enough the RetroAchievements chip, so that one whole achievement shows | **Lead's choice** 2026-12-23 |
| Stats: an empty "Recent sessions" card | Left out, the chart taking the width, when it would be only its title: not one session fits, or with no sessions its one line doesn't | **Lead's choice** 2026-12-23 |
| Session times | A session's time is whole, AM or PM with it, on a second line where it must be | **Lead's choice** 2026-12-23 |
| Tab padding | A tab's padding is 4 dp a side inside its glass line (34 dp around its label, was 36), so three labels fit beside "12:00 PM" | **Lead's choice** 2026-12-23 |
| Session length on its own line | Where it can't sit beside the day and time, it goes under them, at the right | **Lead's choice** 2026-12-23 |
| Stats facts | Never less than 4 dp between two facts | **Lead's choice** 2026-12-23 |
| Top games titles | Up to two lines, then "…" | **Lead's choice** 2026-12-23 |
| Achievements: no whole row beside the ring | The ring (and the facts) go to the end of the list, which takes the whole width. If even then no row can show, the list scrolls like any list and the first row is drawn cut | **Lead's choice** 2026-12-23 |

### Production polish, round 2 (2026-12-22)

From the second review (quick panel, Quick page, grids, empty pages, keyboard, bottom screen in Settings, Add a tile, error screen). Built in 0.8.6, app and workbench.

| Detail | Value | Status |
|---|---|---|
| Quick page and quick panel | The app takes the workbench's look: white cards where only the icon turns dark when something is on, visible slider cards, long sliders in the panel. The app's plane icon and 12-hour clock stay | **Your answer** |
| Game grids | Six games a row, lined up with the title and the right edge (tiles about 114 dp, were 116) | **Your answer** |
| Collections grid | Four cards a row on the same edges as the title and the status pill | **Approved** by the user 2026-12-22, as shown |
| Collections, none yet | One card, full width and 262 dp tall: "Make your first collection" (28 sp), "Keep games together, from any console. On a game, press Select, then Add to collection.", a pill "See all games" (A) that opens All games, and three original console cards | **Approved** by the user 2026-12-22, as shown |
| Page below Home, empty | All 18 places drawn as dashed outlines (32%), the first two holding "Add a tile", "Game, app or widget" | **Approved** by the user 2026-12-22, as shown |
| Keyboard | Keys 60 dp tall (were 46), letters 21 sp, corners 12; Shift, Delete, ?123 and ABC in the soft button grey so they stand out; the characters stay as in the app | **Approved** by the user 2026-12-22, as shown |
| Bottom screen in Settings | The card fills the space above the buttons: the highlighted row's own drawing (176 x 132), its name (28 sp) and one line on what it is for (17 sp); the card's drawing and line on the landing page | **Approved** by the user 2026-12-22, as shown |
| Bottom screen in Settings: the lines | One for each of the 3 cards and 20 rows (`ST_HELP` in the workbench) | **Approved** by the user 2026-12-22, from the full list |
| Add a tile | An icon and a count on every line, Games first, no "..." (nothing leaves Wii-S) | **Approved** by the user 2026-12-22, as shown |
| Error screen | "Start Wii-s" is the one light button, "Start with the top screen only" under it with "Leaves the bottom screen off until the next update."; the report in its own card with Share, Copy and Save. Text: "Something went wrong last time. Start it again, and share the report if it keeps happening." | **Approved** by the user 2026-12-22, as shown |
| Large text: choice popups | When the row of cards would overflow by more than 60 dp (opening at its end would hide the titles), the plain list instead, decided before focus. A list row's caption shows only where it fits whole; rows 4 dp apart; the list's last 28 dp fade while more is below | **Lead's choice** 2026-12-23 |
| Settings detail panes | The top 28 dp fade while there is more above (the bottom already did); the focused control is never under a fade | **Lead's choice** 2026-12-23 |
| Nameplate, not enough room | It takes only the room between the wordmark and the status pill, at least 12 dp from each, and moves off centre if it must. No word is cut: the second line of text (the place or count) goes first, then the title's last words, ending in "…" | **Lead's choice** 2026-12-24 |
| Game grids, short screens or large text | Covers shrink so two whole rows fit, never under 72 dp; then six columns stay, left aligned | Proposed |
| Collections grid, height | 136 dp at 833 x 468: the rows' focus room reaches up to 8 dp past the grid's area | Proposed |
| Empty collections, small or large text | The art hides when the words would get less than 330 dp; the title grows to 1.3x at most; the body gives up first (full, then only how, then none); the pill is always whole | Proposed |
| Empty page, small or large text | The card takes 3 places instead of 2 when two are under 240 dp or the text is over 1.3x; the title grows to 1.3x at most, the line under it takes two lines | Proposed; "or the text is over 1.3x" replaced by "Text size cap" (2026-12-24) |
| Quick page heights | Slider and Allow cards 44 dp, battery 48, All settings 48 (the mock-up's 382 dp page, no scrolling at 538 x 468) | Proposed |
| Quick page, large text | Tiles grow from 74 dp, their state takes two lines, names grow to 1.3x at most, the page scrolls | Proposed |
| Quick panel sliders | The row keeps its 20 dp icon; track 6 dp, thumb 14 to 18 dp | Proposed |
| Quick panel rows | Name 14 sp semibold, value 12 sp medium, 8 dp after the icon (the mock-up's sizes), so "As the theme says" stays beside "Light or dark" | Proposed |
| Keyboard, short screens | Keys shrink to 40 dp at least; the field is 48 dp when the keys are under 44 | Proposed |
| Keyboard, large text | Letters scale within their key; Cancel, Show, ?123/ABC, the action and the title grow to 1.3x at most, the action takes two lines; Cancel and Show keep a 44 dp touch height | Proposed |
| Bottom screen in Settings, large text | The drawing shrinks to 48 dp, then hides; the title grows to 1.3x at most; hints wrap | Proposed |
| Error screen, sizes | The report card is 45% of the width, at most 400 dp; under 600 dp one scrolling column; the focus ring (3 dp mint, 1 dp off) also goes round the report | Proposed |
| Nameplate, widest | 420 dp | Proposed |
| Nameplate, one word too long | The word is set smaller until it fits, down to 12 sp; then it ends in "…". Screen readers get the full name and second line | **Lead's choice** 2026-12-24 |
| Cover names with no art, too long | No Latin word is broken over two lines: set smaller until the longest word fits, down to 12 sp. A word still too wide is cut with "…" and the name ends there. Japanese, Chinese, Korean and emoji wrap between characters; Thai wraps between words, found by Android's dictionary (BreakIterator); a run of Thai the dictionary cannot break, too wide even at 12 sp, wraps between letters at the usual size. A name with too many lines ends after a word, in "…". New lines and tabs count as spaces. Under the console tab the name starts below it (a top inset of the tab's 28 dp) | **Lead's choice** 2026-12-24 |
| Cover names with no art, no room | Where not one whole line fits (a tile too small for the tab's inset and a line), no name is drawn; a screen reader still gets it | **Lead's choice** 2026-12-24 |
| Cover names with no art, collection covers | The whole name (smaller if need be, down to 11 sp) or none: a cell never shows a cut name | **Lead's choice** 2026-12-24 |
| Jump back card, large text | When the "Played" line, or the name's first word, would not fit beside the chip, the chip goes on its own line 8 dp below; the name is cut after a word. Where the card is too short for all three (a top screen narrower than the Thor), the "Played" line is left out | **Proposed** |
| Home, large text with pinned games | The pinned tiles stay their full size; the Jump back in card and the console tiles give up height (console tiles never under 56 dp). At normal text, see "0.9.2 fixes" | **Proposed** |
| Wide game tiles below Home, little room | The name comes first. At every text size, 1x included, a name that does not fit is set smaller, down to 12 dp, until it is whole in two lines, and only then ends in "…" (wide collection tiles too); "Played …" and then the label show only where each fits whole | **Lead's choice** 2026-12-24 |
| Week card (2x1) and wide collection tile, large text | The week's total is whole, set smaller if need be (down to 12 dp); "This week" and "Collection" show only where each fits above without cutting the rest | **Proposed** |
| "Random" chip on a small tile, large text | Where the dice and the word don't both fit, the word alone (1.15x and 1.3x on the Thor); where the word doesn't fit either, the dice alone | **Proposed** |
| "Random" chip on a small tile, where the console tab is drawn | Beside the tab, 5 dp after it, not over it (without a tab, 7 dp from the corner as before) | **Proposed** |
| Button letters on fixed round badges, large text | The letter keeps its drawn size (the A on "Jump back in", the X on "Pin your games here", the controller test's buttons). Every hint badge, those included (A, X, B, L1, R1, and the badge at the end of a menu row), is never narrower than it is tall | **Proposed** |
| "Launching…" on a small tile, large text | May go below 12 sp (to 12 dp) so the word stays whole | **Proposed** |
| Bottom Details and Now playing, long name | The name takes the lines left after the rest of the column (three at most), so Play and Pin stay; no word is broken | **Proposed** |
| Bottom Details facts, large text | The label column grows with the text up to 1.25x, so "Emulator" is not broken | **Proposed** |
| Cover names with no art, padding under the console tab | 6 dp at the sides and 4 dp at the foot (10 dp all round without the tab), so two lines still fit a small tile | **Proposed** |
| App and shortcut tiles (1x1) below Home | The icon gives up height and stays square, never under 22 dp; the name is one line, set smaller down to 12 dp until it is whole, and only then ends in "…". "Android settings" takes two lines | **Proposed** |
| Achievements tile, large text | An unlock's title is a name: two lines, set smaller down to 12 dp, then "…", at every text size. Above 1x the other lines are whole (set smaller down to 12 dp) or left out, and the label and the game line give way to the title. A line left out takes no room (a screen reader still gets it), so an unlock's words stay centred on its badge. Every unlock shown has its title, and a tile with unlocks to list never shows its header alone | **Proposed** |
| Achievements tile, no unlocks to list | Signed out, loading, nothing lately: each line whole or left out, set smaller down to 12 dp, on two or three lines where needed. A failed load shows its message where it fits whole, no word broken (two lines in the 2x1, four in the 2x2), else "Couldn't load achievements." | **Proposed** |
| Names on other tiles and cards (2x1 app and shortcut, the panel on a 2x2 game, the 2x2 collection tile, collection cards) | As on wide game tiles: set smaller, down to 12 dp, before any "…", at every text size; two lines on the app, shortcut and game panel, one on the collection tile and card | **Proposed** |
| A tile with nothing to show ("App not installed" and the like) | The words are whole or left out, up to three lines, 12 dp at the sides | **Proposed** |
| Captions beside names | A small line ("Random", "Last played", "Played …", "This week", "Collection", a game count, what an app is, "Recent achievements", an unlock's game) and "Suggested" are never set larger than the name or value beside them | **Proposed** |
| Widget tile notes ("Choose your widgets folder", "This widget is gone…") | Whole, set smaller down to 12 dp; where the tile has no room for that, the widget icon alone (a screen reader still gets the note) | **Proposed** |
| Short lines on tiles below Home (what an app or shortcut is, "Played …", "This week" and its total, "Collection", the game count, "Random" and "Last played" above a name) | Set smaller down to 12 dp, left out if that does not fit, never half shown | **Proposed** |
| Clock, 1x1 tile, large text | The time shrinks to the tile's width, so its last digit is not cut | **Proposed** |
| Collection cards, large text | The game count and "Suggested" grow with the text, never larger than the name; "Suggested" is set smaller where needed, down to 12 dp, and left out if there is no room, word and pill together. 8 dp beside the count and at the badge's sides | **Proposed** |
| Menu rows with a second text (Add a tile, Widgets), large text | The second text shows only where both fit on the row with 10 dp between | **Proposed** |
| "All games" and collection headings | The row is 36 dp at least, taller with large text | **Lead's choice** 2026-12-24 |
| Quick page, large text | Airplane state two lines at most and capped at 1.3x like the name; both sliders start at the same place (one label width, 78 dp at least); the page's last 28 dp fade while more is below | **Lead's choice** 2026-12-24 |
| Quick panel, large text | The last 28 dp fade while more is below, and the first 28 dp while there is more above; the date takes its own full-width line when it cannot sit beside the battery | **Lead's choice** 2026-12-24 |
| Keyboard under 380 dp high | Rows 6 dp apart and keys 2 dp apart, so keys stay at least 44 dp | **Lead's choice** 2026-12-24 |
| Keyboard Cancel and Show, pressed | The focused-tile fill | **Lead's choice** 2026-12-24 |
| Collection cards | The count row is as tall as the "Suggested" badge with or without it, so names line up | **Lead's choice** 2026-12-24 |
| Empty collections body | 330 dp beside the art, the whole column if 330 dp would leave one word alone on the last line, and the whole column without the art | **Lead's choice** 2026-12-24 |
| Empty page, large text | The line under "Add a tile" grows to 1.3x at most, like the title | **Lead's choice** 2026-12-24 |
| Error report, foot and head | 28 dp fade where there is more | **Lead's choice** 2026-12-24 |

### Text size cap (2026-12-24)

| Detail | Value | Status |
|---|---|---|
| Largest text | **Cap Wii-s at 1.3x**: "Wii-s stops growing its text past 1.3x, whatever the Thor is set to. Removes most of these faults, but very large text is no longer supported." Every window Wii-s draws (both screens, dialogs, popups, the error screen); below 1.3x nothing changes. This supersedes what the rows in this file say about text above 1.3x ("above 1.3x", "above 1.5x", "up to 1.5x" and the like): those sizes are no longer reached | **Approved** by the user 2026-12-24 |
| What the cap reaches, noted after the approval | Not covered, being drawn by others: a live Android widget (its own app) and Android's toasts (the system). Your own HTML widgets get the same capped text size | **Proposed** (not shown to the user) |

### Continue playing (2026-12-24)

The request, in the owner's words: "there should be a continue playing the puts me back into the emulator". Plan: `docs/plans/2026-12-24-continue-playing.md`.

| Detail | Value | Status |
|---|---|---|
| Going back into an open game | Straight back, with no 3D launch animation; the usual launch sound and card veil | **Your answer** 2026-12-24 ("Straight back") |
| Chip on the Jump back in card, game open | "Continue playing" (`hero.continuePrompt`), in the chip's existing style | **Proposed** (the words are the owner's) |
| A hint, game open | "A Continue" | **Proposed** |
| Bottom screen's button and hint, game open | "Continue" | **Proposed** |
| Bottom screen's button, large text | The two buttons stay equal halves until the first one's word no longer fits; then Pin gives it the room, so "Continue" is never broken | **Proposed** |
| Select menu, game open | "Start over" after "Emulator" (not for GameNative, where closing it could cut off downloads) | **Proposed** |
| Start over, first press | The line reads "Press again to start over"; moving away, B, Select or Start takes it back | **Proposed** |
| Start over's menu icon | A round arrow, 20 dp | **Proposed** |
| Jump back in card: a long name beside the chip | After "The", "A" or "An" the next word must fit beside the chip too, else the chip goes on its own line (extends the large-text row "Jump back card, large text") | **Proposed** |
| Bottom Details, "Emulator", game open | The emulator the game is open in | **Proposed** |
| The Select menu when a game starts or Home is left | It closes, so "Press again to start over" never waits | **Proposed** |
| Hints that don't all fit, focused game open | "X Pin" (or "X Unpin") gives way, so "Select Menu", which holds "Start over", stays (Home hero, pinned games, system and collection grids) | **Your answer** 2026-12-24 ("Drop 'X Pin'") |
| The same, on Game and Last played tiles (no "Select Menu" hint there) | "X Pin" is what is left out at large text | **Proposed** (lead's reading of your answer) |
| Hint gaps beside the dock, open game, when that lets another hint in | 8 dp between hints, 10 dp after the dock (from 14 and 18); keeps "Hold A Arrange" on the Random tile | **Proposed** |
| "Continue" after the emulator is opened as an app | Kept, even though another game may have been loaded inside it | **Your answer** 2026-12-24 ("Keep 'Continue'") |
| Switch: Eden was closed, so "Continue" lands on its menu | Accepted; "Start over" gets back into the game | **Your answer** 2026-12-24 |

### Production polish, round 3 (2026-12-22)

From looking at the menus and the pages inside Settings. Built in 0.8.8; the workbench shows the same.

| Detail | Value | Status |
|---|---|---|
| Menus (Select) | A 20 dp line icon before every line, chosen by what the line does; a tile's size sits at the right ("1 x 1") instead of in the label; no "..." on lines that stay in Wii-S; under a tile's name only "Below Home" | **Approved** by the user 2026-12-22, as shown |
| Add a tile, inside a kind | "Add a tile" under the title instead of "B to go back" | **Approved** by the user 2026-12-22, as shown |
| Choose sounds | The workbench's page: the sounds in a list, the highlighted one's buttons (Play, Use my file, and Use the theme's sound once you have picked your own file) in a pane beside it, instead of a button floating beside every row | **Approved** by the user 2026-12-22, as shown |
| Box art sources | The workbench's page: full-width rows with the value, switch or arrow inside the row; no small lines under the names and no key note | **Approved** by the user 2026-12-22, as shown |
| Wi-Fi networks | The workbench's page: the mint ring on the focused row, "Connected" in the card's colour and a tick; the line "Saved and hidden networks are in Android's Wi-Fi panel." stays under the list | **Approved** by the user 2026-12-22, as shown |
| Report | The workbench's page: the report first, Share and Save to Downloads as two equal buttons under it | **Approved** by the user 2026-12-22, as shown |
| Menu lines not in the mock-up | "Remove from <collection>": the collection card with a minus. "Change app": the four-squares Apps icon | **Lead's choice** 2026-12-23 |
| SteamGridDB popup | "Fills: Games the others miss" (it is asked for any game the others don't have); "Get a key" stays once a key is saved | **Lead's choice** 2026-12-23 |
| Bluetooth devices | The same row look as Wi-Fi networks | **Lead's choice** 2026-12-23 |
| Collection previews with no art | The user was asked: "Collection previews with no cover art are plain blue squares at 1.3x. Add a faint console icon?" Each no-art cell that shows no name shows its game's console icon | **Approved** by the user 2026-12-24 ("yes") |
| That icon's size and strength | 24 dp (smaller where the cell is smaller), white at 40% | **Proposed** |
| Counts and "Suggested" on collection cards | The user was asked: "The game counts and 'Suggested' labels vary in size between collection cards at 1.3x. Make them all one size?" One count size and one badge size across the grid | **Approved** by the user 2026-12-24 ("yes") |
| Those sizes | Count 11 sp and badge 10 sp, or, where any card's name on the grid is set smaller, that smallest name's size on every card (never under 12 dp), so neither is larger than a name | **Proposed** |
| Failed achievements | The user was asked: "A failed achievements load can show raw technical text. Say 'No internet connection.' instead?" Network failures (unknown host, no route, refused, reset, timeout) say that; no other failure shows the exception's text ("Couldn't load achievements.", or RetroAchievements' own plain answers as before); never the address or the key. The bottom screen says "Couldn't load achievements" once when there is no reason to add | **Approved** by the user 2026-12-24 ("yes") |
| Menu layout | 12 dp kept above and below the menu; a menu taller than that keeps its title and scrolls its lines, whole ones only; a line's words take two lines, set down to 12 dp, at least 44 dp tall; 10 dp before the button badge | **Proposed** |
| A collection name too long for its line | "Remove from collection" where the name can't be shown whole in two lines | **Proposed** |
| Location off (Wi-Fi networks) | "Location is off. Android lists Wi-Fi networks only while Location is on. Turn it on in Android, or pick a network in Android's Wi-Fi panel." with **Location settings…** and **Wi-Fi panel…** | **Proposed** |
| "Updated just now" | In the breadcrumb for 60 s after a scan | **Proposed** |
| Report's message | A 12 sp muted line between the report and the two buttons, only when there is one | **Proposed** |
| Large text and narrow screens | Page rows grow with their words (50 dp at least, 2 dp above and below the words: **Proposed** 2026-12-28; were 52 and 4, and the shorter page lost a row); a value shows whole or not at all; the breadcrumb's note goes when the line has no room; the drawing beside an explanation goes under 480 dp wide, and the explanation scrolls if it must; the sounds list takes 42% of the page, never over 320 dp | **Proposed** |
| Long menus and the Menu sounds list | The user was asked: "Round 3 (menus and four Settings pages) is built; testing found faults that are being fixed. Four choices are yours. First: in a long menu or sound list, nothing shows that more lines are below. Add a mark?" The answer: "Rework it to try to fit it all on one screen. If not possible then arrows are fine". Everything is on one screen at 1x and 1.3x on the Thor | **Approved** by the user 2026-12-24 |
| How the sounds list fits | The ten rows share the height under the title (52 dp at most, 29 dp at least; was 30, which left the tenth sound 1 dp short on the Thor at 1.3x: **Proposed** 2026-12-28), 4 dp apart; a sounds message sits in the pane under its words; the list takes 42% of the page, at most 320 dp | **Proposed** |
| How a long menu fits | Only a menu taller than the screen is drawn tighter: lines at least 36 dp, 2 dp apart, 3 dp each side of a divider, 6 dp under the title, 12 dp inside and 6 dp above and below the menu | **Proposed** |
| Menu sounds list too narrow for "The theme's" | It widens (to 55% of the page, at most 320 dp). If "The theme's" still does not fit, every row's icon is dropped. If it still does not, every theme row reads "Theme", with the icons if they then fit. | **Proposed** |
| Empty Wi-Fi or Devices list, on its line | One hint: "A Scan" (Wi-Fi) or "A Search" (Devices), no Y beside it | **Proposed** |
| Add to collection and Add a tile, long lists | Whole rows only, as tall as the screen less 12 dp above and below, with the arrows | **Proposed** |
| Settings header at large text | Stays 44 dp (the pill stays where Home has it); the gap under it grows by 44 dp × the extra text scale (13 dp at 1.3x) | **Proposed** |
| Random-game tile menu while its game is open (10 lines) | Too tall even when tight, at 1x and 1.3x: it scrolls, with the arrow | **Proposed** |
| The arrows | Only where even that is too tall (a smaller screen): a 14 x 5 dp muted chevron, 2 dp line, 4 dp past the last line that shows at each end that hides lines; the sounds list then keeps 6 dp under the title for it | **Proposed** |
| Long lists after a drag or fling | Add a tile, Add to collection, long menus, the Settings cards' rows and the Settings page lists settle on the nearest row top, never more than half a row away: a glide, at once with Motion off. At the end, where the next top is out of reach, it goes back to the cut row. Cut rows are drawn while the list moves; whole rows only once it rests (the "nothing cut and no sliver" answer applies at rest). Achievements is not one of these: it keeps its own direction rule ("Lists of whole rows") | **Lead's choice** 2026-12-27 |
| A long sound file or art folder name | The user was asked: "When a sound file or art folder name is too long for its row, the row is blank and looks unset. Show something instead?" The answer: "Short stand-in": the row says "Your file" or "Folder set"; the pane or popup keeps the whole name | **Approved** by the user 2026-12-24 |
| Hint on the pane's buttons (Menu sounds) | The user was asked: "On the Menu sounds page you approved, the hint says 'A Play', but on the two buttons at the side A does something else. Change it there?" The answer: "Say 'A OK'". The list still says "A Play" | **Approved** by the user 2026-12-24 |
| Wi-Fi permission refused twice | The user was asked: "If Android has refused Wi-Fi permission twice, the page sends you to app settings without saying what to switch on. New wording?" The answer: "Yes". It says "Open Permissions, then allow Nearby devices and Location (Precise)." | **Approved** by the user 2026-12-24 |
| An empty Wi-Fi or Devices list | Its line is a clear row (50 dp at least, 18 dp at the sides, 6 dp above) that takes the mint ring, so the controller can reach it; A looks again (the hint says "A Scan" on Wi-Fi) | **Proposed** |
| Offline and failed key tests | SteamGridDB and RetroAchievements sign-in say "No internet connection." when the site can't be reached, else "Couldn't connect. Check the key and the Wi-Fi." or "Couldn't sign in. Check the username, the key and the Wi-Fi.", never the exception's own words | **Proposed** |

### Production polish, round 4 (2026-12-23)

Made under the owner's free range. Mocked up in the workbench; not built yet.

| Detail | Value | Status |
|---|---|---|
| Home: shared right edge | The consoles and the pinned row end on the status pill's edge (consoles were 18 dp short, the row ran 3 dp past). The pinned tiles follow the theme's size, nudged so whole tiles fill the width (95.6 dp at 833) | **Lead's choice** 2026-12-23 |
| Apps: shared right edge | Five tiles across, 141 x 120 dp (were 136 wide and 25 dp short) | **Lead's choice** 2026-12-23 |
| Bottom Details, a game | A larger cover (up to 236 x 280 dp) with the console, title (28 sp), Play and Pin beside it; Played, Last played and Emulator as three 72 dp tiles along the bottom | **Lead's choice** 2026-12-23 |
| Bottom Details, a console | A 96 dp card washed in the console's colour with its drawing (72 dp), name (26 sp) and one line ("3 games · 1 played · RetroArch"); under it "Tap to play" and up to eight of its games that an installed emulator can open, last played first and then A to Z (4 across at 117 dp, or up to 3 at 160 dp). Replaces the tall empty panel | **Lead's choice** 2026-12-23 |
| Bottom Details, a collection | The same page with the collection's covers as its picture and "4 games · 4 consoles" | **Lead's choice** 2026-12-23 |
| Bottom Details, an app | Its icon (128 dp), name (28 sp) and an Open button (220 x 52 dp), centred | **Lead's choice** 2026-12-23 |
| Bottom Details, nothing to play | No tiles; one line instead: "No emulator for Nintendo DS is installed." with "Install melonDS to play these games.", "No emulator is set up for Nintendo DS.", "No installed emulator opens these games.", or for an empty collection "On a game, press Select, then Add to collection." A game page says "No installed emulator opens this game." and leaves out Play | **Lead's choice** 2026-12-23 |
| Bottom Details: small values | Tap tiles 12 dp apart, corners 14, never under 88 dp, 12% black while pressed; heading and card line 14 sp; the wash 22% to 4%; fact tiles 10 dp apart, corners 16, value 16 sp; covers load after the highlight rests 120 ms | **Lead's choice** 2026-12-23 |
| Bottom Details: large text and short screens | Titles, names and fact values stop growing at 1.3x; a long title goes from 28 to 22 sp; the fact tiles leave before Play and Pin would be cut | **Lead's choice** 2026-12-23 |

### The new look (2026-12-26)

The glossy look, step 1 (plan: docs/plans/2026-12-26-new-look-step-1.md). **Built** in the app (2026-12-27) and in the workbench, where it is now the only look. The values are theme tokens (`gloss`, `dark.gloss`, `type.logoSize`, `header.wordmark`, the glass rim and the shadow colour), so an imported theme takes it with its own glass colour. Layout, sizes, radii, fonts, motion, focus ring and sounds are unchanged; the dotted background is not part of this step.

| Detail | Light | Dark | Status |
|---|---|---|---|
| Card shade (top-level cards, tiles, floating panels, pills, keys; nested parts stay flat; art gets the shadow only) | `glass.fill` at the top to 7% #5B5FC7 mixed in at the bottom | `glass.fill` at the top to 21% #000306 mixed in at the bottom (navy: #2A2E52 to #212542) | **Proposed** |
| Rim (`glass.border`, width) | #FFFFFF, 1.5 dp (was #DCDAE5, 1) | #454B78, 1.5 (was #383645) | **Proposed** |
| Bottom lip, inside the card; top highlight | 2 dp, 20% #322896 in the fill (#D6D4EA on white); 1 dp #FFFFFF | 2 dp, 50% #000006 in the fill (#15172C on navy); 1 dp white 10% | **Proposed** |
| Shadow colour | #4C4F8F (was #4A4766) | #000000 | **Proposed** |
| Shadow depth e, rest and focused | 8 and 16 (were 3 and 12), as two shadows: y 0.22e, blur 0.45e, 14%; and y 0.75e, blur 2e, 30% | the same at 18% and 39% | **Proposed** |
| Coloured console tile (Q1) | Solid console colour; sheen 22% white at the top, 2% at 45%, 8% black at the bottom; 3 dp lip (colour with 22% black); 1.5 dp top highlight white 55% and 1 dp inner edge 18%; shadow tinted with the colour (35% shadow colour); no coloured outline, no faded art | 12% #15141C mixed in first; highlight 25%, edge 6% | **Proposed** |
| Drawing on a coloured tile | White solid shape, screens and buttons cut out in the tile's colour (cut lines 1.15, dots 1.9 units); 60% of the shorter side (was 56%); shadow 2 dp down, 1.5 blur, black 20% | same | **Proposed** |
| Keeping the drawing readable | The console colour is deepened (same hue) until white is at least 3:1 at the tile's centre | same | **Proposed** |
| All games tile | #F6EFDF, #23212D books, lip 14% black, sheen 50% white | #3A3630, #ECEAF3 books, sheen 10% | **Proposed** |
| Wordmark size; logo text (Q3) | 30 sp (`type.logoSize`, was 26; headings keep 26), in the same line box; "Wii-s" | same | **Proposed** |
| Curve under the wordmark | #7FB2F5, 3 dp, round ends, from 9.5% to 76.5% of the width, ends 5 dp under the baseline, dipping 3 dp | #8CC0FF | **Proposed** |
| Nameplate divider | 1 x 16 dp, text colour at 18%, 10 dp each side | same | **Proposed** |
| Home hint pill (Q2) | Raised glass, dock height, padding 6 left and 10 right, 14 dp after the dock (was 18; 6 when an open game's hints close up, was 10), may end 12 dp from the screen edge | same | **Proposed** |
| Settings and older-layout hint pill | 4 dp above and below the hints, 6 left, 10 right; in Settings 10 dp off the screen's foot, as Home's pills; 8 dp at least between it and the page, at both text sizes (the page keeps the height it had before the pill: see the 2026-12-28 choices) | same | **Proposed** |
| Multi-letter hint badge | Fully round (was 7 dp) | same | **Proposed** |
| Bottom page tabs | Fully round; the open tab has its fill and a shadow, no lip | same | **Proposed** |
| Dark card colours (Q4) | n/a | cards #2A2E52 to #212542, rim #454B78, muted text on glass #B3B6D6 | **Proposed** |
| Plain controls on a card (rows, switches, choices, chips, sliders, the Quick panel's rows, plain buttons, keyboard key pressed) | unchanged (tile colour; focused or pressed, the focused tile colour) | the glass text colour at 9% instead of the tile colour, which vanished on navy (about #343854), as in the mock; 12% focused or pressed (16% put muted words under 4.5:1) | **Proposed** |
| Knob of a switch that is off | unchanged (card colour) | muted glass text, so it stands 3:1 off its track | **Proposed** |
| Wordmark colour when the accent is under 3:1 on the background | glass text, else text, else white or black | same | **Proposed** |
| Bottom Stats "Last 12 weeks" chip outline | 1 dp, glass text 10%, as on the achievement chip | unchanged (the card rim) | **Proposed** |
| Words of a hint inside a pill | the glass text colour, so they read on the pill whatever the theme's background text is | same | **Proposed** |
| A theme's see-through shadow colour | its alpha weakens the raised shadows by as much; clear means none | same | **Proposed** |
| Art tiles (game and collection tiles on the board, game cards, collection cards) | the deeper shadow only: no rim, lip or highlight over the art; the 2 dp console-colour outline on top | same | **Proposed** |
| State marks (arranging dashes, the Settings cards' 2 dp colour outline) | drawn over the lip and rim; the Settings outline at the card's outer edge | same | **Proposed** |
| Emulator and dock app pickers | the raised glass popup of the other popups (420 and 520 dp wide), in place of Android's flat grey dialog | navy glass | **Proposed** |
| Card colour written as words ("Connected" on a network or device) | the card colour darkened (same hue) to 4.5:1 on the row | lightened the same way | **Proposed** |
| Card colour on a card's edge, drawing and switches | 3:1 measured also at both ends of the card shade, so a shade darker in light mode | unchanged | **Proposed** |
| Choice popup as a list | whole rows only, with small arrows where rows are hidden (was a bottom fade over a cut row) | same | **Proposed** |
| Picker lists | whole rows only with the same arrows, and only as tall as the rows that fit; rows 10 dp apart, 14 dp of room for the focus ring at their sides and at the list's ends | same | **Proposed** |
| Closing a popup or menu on Home | focus goes back to the very item it was on (the dock spot, that pinned or grid game) | same | **Proposed** |
| Close Settings, "‹ Back" (bottom screen) and "Pin" (bottom Details) | the raised pill surface; "Done" and "Play" stay dark and flat. Pin loses its outline | same | **Lead's choice** 2026-12-27 |
| Full-page list rows (Wi-Fi, Bluetooth, menu sounds) | stay flat | same | **Lead's choice** 2026-12-27 |
| Name and password fields in popups | the keyboard screen field's shape: 14 dp corners, flat fill, no hard outline; the focus ring's colour round it while it has focus | same | **Lead's choice** 2026-12-27 |

**Approved by the owner, 2026-12-26, from the mock sheets:** Q1 solid colour console tiles with white drawings; Q2 two pills; Q3 "Wii-s" with the blue curve; Q4 navy cards in dark mode. These four choices only; the measures in the table above stay Proposed.

The questions as asked: Q1 console tiles (a solid colour, b today's pale with gloss); Q2 bottom bar (a two pills, b one long bar, c no pill); Q3 logo (a "Wii-s", b "Wii-S"); Q4 dark cards (a navy, b dark grey). With Q1 answered a, "Console drawings: colours, light mode" (approved 2026-12-22) and the faded art of "XMB system icons" no longer apply to the Home tiles (the corner tabs and page titles are unchanged).

#### The owner's answers of 2026-12-27

Relayed by the lead; the ring and the drawings were picked from the mock sheet dist/new-look-app/ring-and-icons.png. The sizes and the colour value are **Proposed** until the owner has seen them built.

| Detail | Light | Dark | Status |
|---|---|---|---|
| The app's name, everywhere a person reads it (app, emulator, Android's labels and service texts, share and clipboard titles, the crash report and its file name, the workbench). A stored or imported theme name or wordmark that is exactly "Wii-S" shows as "Wii-s"; any other text of yours is kept | "Wii-s" | same | **Your answer** 2026-12-27 |
| Line inside the focus ring (`colors.focusEdge`, `shape.focusEdgeWidth`): filling the ring's gap, running half a dp under the mint; with a wider themed gap it stays against the ring; none if the gap or the ring is 0; it fades, grows and glides with the ring. Only where the card glass is light (an imported dark palette gets none). Not round popup text fields or the crash screen | 1 dp solid #23212D ("B: inside, solid") | none | **Your answer** 2026-12-27 (the look); #23212D and 1 dp **Proposed** |
| Console drawing beside a page's title | unchanged: the console colour 15% darker, then 3:1 on the card | the same colour lightened (same hue) until 3:1 on the card ("A: a little") | **Your answer** 2026-12-27. So the approved "Console drawings: colours" row's "dark mode is unchanged" no longer holds for page titles; it still holds for tiles and tabs |

#### Lead's choices of 2026-12-28

| Detail | Light | Dark | Status |
|---|---|---|---|
| Settings' page under the header | the titles are centred on the status pill and the page starts 12 dp under the header, as before the hint pill (at least 8 dp clear of the titles' tails). The page is 12 dp shorter for the pill, taken from the panes' inner padding: 6 dp above and below a card's rows, 3 dp at larger text (was 8), 12 dp above and below the top screen's detail pane (was 20), 6 dp above the report's text (was 16). Rows that were whole stay whole | same | **Lead's choice** 2026-12-28 |
| Name and password fields with focus | the same ring as everywhere: 3 dp mint, 1 dp clear, with the line inside it | 3 dp mint, 1 dp clear | **Lead's choice** 2026-12-28 |
| Picker rows, cells and Cancel | no growth on focus (the ring would cover the row above); the ring only | same | **Lead's choice** 2026-12-28 |
| Picker popup edges | rows and cells 18 dp from the popup's edges, Cancel ending where they end (the ring's room lies over the popup's padding) | same | **Lead's choice** 2026-12-28 |
| Choice popup as a list | only as tall as the whole rows that fit: no blank band | same | **Lead's choice** 2026-12-28 |
| Popups for a screen reader | named by their title, gone through as one group, and what is behind them is hidden | same | **Lead's choice** 2026-12-28 |

### 0.9.1: the pill morph (2026-12-28)

At Motion Normal the status pill becomes the quick panel, and stretches into Settings (the owner picked "Pill becomes panel" and example B, with the Wi-Fi icon not moving). Calm and Off are as before, and so is a theme with no status pill. p is the growth (0 the pill, 1 open). Light and dark are the same. Nothing here is approved yet.

| Detail | Value | Status |
|---|---|---|
| Settings stretch, opening | critically damped spring, `smooth(505 ms)` | **Proposed** |
| Settings shrink, closing | `smooth(475 ms)` | **Proposed** |
| Stretching shape | from the pill's bounds to the screen; corner radius `min(width, height) / 2 x (1 - p^3)` | **Proposed** |
| Its surface | the pill's glass (fill, rim, raised shadow), opaque; rim and shadow fade out over p 0.85 to 1 | **Proposed** (existing tokens, new use) |
| Pill contents inside it | gone over p 0 to 0.25; at the shape's end edge, centred, moving to the top. Closing back from the panel they keep to the top and show only as much as the shape has left the panel's | **Proposed** |
| Settings page | fades in over p 0.30 to 0.85, clipped inside the rim | **Proposed** |
| Corner pill arriving (Settings' own) | at p 0.93; alpha 0 to 1 in 80 ms; scale 1.7 to 1 on the balloon spring (0.6 / 200), about the pill's end edge (the right; mirrored, the left) at half its height | **Proposed** |
| Corner pill leaving | scale to 1.5 and fade, 120 ms, the page still; then the shrink starts | **Proposed** |
| From the quick panel ("All settings", Wi-Fi, Bluetooth) | stretches from the panel's rectangle (radius 24 dp), 505 ms; the panel's contents fade out over p 0 to 0.25, nothing flies; closing shrinks into the pill | **Proposed** |
| Quick morph timing | balloon spring in, 220 ms deflate out | **Proposed** (existing values, new use) |
| Quick panel's glass | pill bounds to panel bounds, radius from the pill's to 24 dp, with the spring's overshoot | **Proposed** |
| Panel contents | fade over p 0.55 to 0.98, rising 8 dp over p 0.55 to 1 | **Proposed** |
| Time and battery | text 13 to 28 sp (time) and 13 to 14 sp (percentage), icon 18 to 22 dp; scaled layers, anchored by left edge and baseline; the travel never overshoots (`min(p, 1)`) | **Proposed** |
| Travel: battery icon and percentage | down over `min(p / 0.2, 1)`, across over `(p - 0.1) / 0.45` held to 0..1 (not at once, so with the date shown the percentage does not run into it early; across before the panel's date shows, so it never crosses it) | **Proposed**, Lead's choice 2026-12-29 |
| Travel: time | across over `(p - 0.15) / 0.85` (held to 0..1), down and size over p | **Proposed** |
| Pill style to header style | time and percentage swap at p 0.5, no cross-fade: the pill's style below it, the header's from it | **Proposed**, Lead's choice 2026-12-29 |
| Width across the swap | both styles of the time (and of the percentage) are drawn to one width: the pill's and the header's natural widths blended over p, at the growth's size | **Proposed** |
| Arrival | once the growth reaches p 1 the time and battery stay on their places; only the glass follows the spring | **Proposed** |
| Wi-Fi icon | fades over p 0 to 0.25 where it is; the panel's Wi-Fi row keeps its own | **Proposed** |
| Date in the pill | fades over p 0 to 0.15 where it is | **Proposed** |
| When they fly | only with the panel unscrolled and the header's date beside the battery; else the header's time and battery fade with the contents and the pill's copies fade over p 0 to 0.25 without moving | **Proposed** |
| No battery percentage | only the icon flies; the header's "-" fades with the contents | **Proposed** |
| Dim behind the panel | 25% | **Proposed** (unchanged) |
| Page slide edge inside Settings | pages are clipped at the screen's edge, not 16 dp past the page | **Proposed** |

Behaviour with no visual value: a detail pane returns to its top when focus is back on the row list.

### 0.9.1: white drawings on the corner tabs (2026-12-28)

"Console icons are white, never dark." Asked how, you answered: white drawing, and on the seven tabs where white was faint only, a slightly deeper shade of the console's colour (same hue, deepened until white has 3:1, as the Home tiles do). This supersedes the dark ink (#23212D) part of "Console drawings: colours, light mode". Asked then about dark mode, where the same seven were faint, you answered: deepen both. So the shades below are the same in light and dark mode. Card edges and every other colour are unchanged. The answers are yours; the exact shades are **Proposed**.

| Corner tab, light and dark | Console colour | Tab colour | White on it | Status |
|---|---|---|---|---|
| Drawing on every tab | - | white | 3:1 or more, both modes | **Your answer** 2026-12-28 |
| DS | #3FA7F5 | #229AF3 | 3.0:1 (was 2.6) | **Proposed** |
| Game Boy | #9CB83A | #859D31 | 3.1:1 (was 2.3) | **Proposed** |
| N64 | #2FB86B | #2BA862 | 3.1:1 (was 2.6) | **Proposed** |
| Wii | #56C6F2 | #119FD7 | 3.0:1 (was 2.0) | **Proposed** |
| Wii U | #22A6C8 | #219FBF | 3.1:1 (was 2.9) | **Proposed** |
| PlayStation | #B4B8C6 | #8E94A9 | 3.0:1 (was 2.0) | **Proposed** |
| Xbox 360 | #7BC043 | #67A337 | 3.1:1 (was 2.2) | **Proposed** |

A console colour an imported theme sets is deepened by the same rule.

### 0.9.2 fixes (2027-01-02)

| Detail | Value | Why | Status |
|---|---|---|---|
| Home message placement (both layouts) | Drawn over the bottom of the page for its 5 s, same place and look; nothing moves; it takes no focus and a tap on it does nothing | It squished the games and removed a row. It covers part of the pin row or the last grid row while shown | **Proposed** |
| Home heights on the Thor at normal text | Console tiles 92 dp (was 96), card 202 dp (was 210), pinned tiles 96 x 96 (were 96 x 88). Also with nothing pinned. The height is what the page leaves, so it can differ by 1 dp with font metrics | The page was 8 dp short. Other choices: 88 dp square pins with consoles kept, or an 8 dp smaller gap under the header | **Proposed** |
