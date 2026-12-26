# Plan: the new look, step 1

## The owner's answers (2026-12-26, from the mock sheets; they win over the text below)
1. Console tiles on Home: **solid colour, white drawings** (colours deepened until white reads; the faint art behind goes).
2. Bottom bar: **two pills** (dock, then hints).
3. Logo: **"Wii-s"** with the blue curve.
4. Dark mode cards: **navy**.
The other values in section 5, and the mock builder's changes to them, are still Proposed.


**BLOCKED ON QUESTIONS for app code.** The mock (change 1) can be built now, showing both sides of each question, so the owner answers from pictures.

Nothing was edited and Gradle was not run. Line numbers come from `/home/user/Wii-S/.claude/worktrees/round3` at 9c1ad76, which had uncommitted edits to `PageParts.kt`, `Pages.kt` and `workbench.html`. Build from main after round 3 and Continue playing are both merged. Continue playing changes `DockRow`, the hint gaps and the card's chip, so those lines will move.

## 1. The request

The task: "the glossy look on every screen (raised soft cards, coloured icon tiles, pill shapes, the Wii-s wordmark as in the concepts, the dock and hint bar), light and dark."

Recorded owner answers (`/home/user/Wii-S/docs/plans/2026-12-26-concept-design.md` and the session record):
- Wanted: "The glossy look", "Scenes behind Home", "Richer bottom screen". "New pages" (My Thor page, icon grids, carousel) was not picked.
- Order: "Look, then backgrounds".
- "Yes, use the concepts". "Yes, drop round 4 and go to the new look".
- Dotted background: "Yes, use the dark version".

**Not in this step:** background choices, the four Home layouts, the bottom screen redesign, online information, a title pill on every page, and the concept's coloured dock circles. The dock keeps the real icons of the apps the owner chose.

**Dotted background:** the look does not need it first. Soft shadows lift white cards on today's background. The mock shows Home on both backgrounds so the owner judges it fairly.

## 2. What it means

- **Top screen:** cards and floating panels become raised and soft: a slight top-to-bottom shade, a bright rim, a thin bottom lip and a deeper tinted shadow. Console tiles become solid colour (Q1). The wordmark gets a blue curve underneath. The nameplate gets a thin divider. The hints sit in their own pill (Q2). Layout, sizes, focus ring, focus order, buttons, wording and sounds stay.
- **Bottom screen:** the same card surfaces and shadows, and page tabs become full pills. The wordmark on the idle page gets the curve. Layout, content and touch targets stay.
- **Workbench:** first a switchable "New look (proposed)" entry, later the default.
- **Backend:** theme tokens only. No data, permission or network changes. No new setting.
- **Docs:** a new DESIGN.md section, "The new look (2026-12-26)". SETTINGS.md is unchanged.

**Surface rules**
- **Raised** (shade, rim, lip, shadow): top-level cards, tiles and floating panels. That covers system, board, collection and Settings cards, the status pill, nameplate, dock, hint pill, Settings panes, quick panel and Quick cards, popups, bottom cards and keyboard keys.
- **Flat:** anything nested inside a raised surface (rows, segments, sliders, the strip on a card).
- **Art tiles** (covers, Jump back in art): the deeper shadow only. No rim or lip over art.
- **Unchanged:** the crash screen, Android and HTML widget contents, and the launch 3D scene.

## 3. Behaviour

No new buttons, taps, states or animations.

- **Focus:** the shadow grows from rest to focused on the existing focus spring (Normal). Calm and Off keep the existing 120 ms tween. Grow, lift, bob and the mint ring are unchanged. There is still one ring at a time.
- **Press:** the existing press scale.
- **Fades and slides** (dock rise, page slide, Settings balloon, Calm fades): shadows stay visible and uncut on every frame.
- **Launch:** the flying card's first frame matches the resting tile, so nothing jumps.
- **Light and dark:** both get their own values. A switch updates both screens at once.
- **Hint pill:**
  - It hugs only the hints actually placed.
  - There is no pill when there are no hints or hints are switched off.
  - It never costs a hint that shows today.
  - It does not animate.
  - In Settings it is drawn around the hints and takes no layout room. Popups stop 8 dp above the drawn pill.
  - Hints inside popups, the header caption and the bottom screen get no pill.
- **No games, network or permission:** those states keep their content and get the same surfaces.
- **Imported theme.json:** it gets the new look through the token defaults, derived from its own glass colour.

## 4. Files

### Change 1: mock only, then stop for the owner
- `/home/user/Wii-S/design/workbench.html`
  - Teach `glassCss` (line 2719), `xmbTileHtml` (2936), `hintsHtml` (2163), the header and wordmark (2192, 3014) and the tile shadow to read an optional `theme.gloss`.
  - With no `gloss`, the pictures must be pixel-identical to today's.
  - Add a `LOOKS` entry, "New look (proposed)" (line 1776), with switches for Q1 to Q4.
  - Do not touch `#proposal` (line 398). The `WorkbenchParityTest` sync test (ThemeSpecTest.kt:124) requires it to equal `default.json`.
- `/home/user/Wii-S/design/concepts/new-look.js`: new Playwright script, following `dotted-background.js` there. It writes today-beside-new sheets to `/home/user/Wii-S/dist/new-look/` at `deviceScaleFactor: 2`.
- `/home/user/Wii-S/docs/DESIGN.md`: the Proposed table from section 5.

Pictures needed, light and dark:
- Home with the card focused and with a console focused, plus Home over the dotted background.
- The page below Home, Collections, a game grid, Apps and the Select menu.
- Settings landing, one detail pane, one choice popup and the quick panel.
- Bottom screen Details, Stats, Achievements and Quick.
- A close-up of each question's options.

### Change 2: app, only after approval, only the chosen options
All under `/home/user/Wii-S/`. Paths below are those of the merged main.
- **Theme:** `core/designsystem/src/main/kotlin/app/wiis/designsystem/ThemeSpec.kt`
  - Add `GlossTokens` and `DarkTokens.gloss`.
  - Handle them in `resolve` (116) and `upgraded` (109).
  - Hold numbers to a range as the launch tokens are: offsets and blurs 0 to 40, mixes 0 to 1.
- **Data:** `core/designsystem/src/main/assets/theme/default.json` and the workbench `#proposal`, changed together. Remove the temporary `LOOKS` entry.
- **Surfaces:** `core/designsystem/src/main/kotlin/app/wiis/designsystem/`
  - `Glass.kt`: put the shade, rim and lip inside `glass()` (49), so every `glassBox` caller gets them. Add one `raised()` modifier built on `boxShadow` (117). Use `mix` (99) and `bleed` (89). Build shadow objects in `drawWithCache`, not on every frame.
  - `Tile.kt`: apply the same surface when the fill is the glass fill. `softShadow` (267) reads the new tokens.
  - `ClearInk.kt`: add the coloured-tile ink function, using `contrastOf` (28). Do not reuse `tabInk` (91), which always returns white in dark mode.
- **Wordmark:** one `Wordmark()` composable in `app/src/main/kotlin/app/wiis/launcher/ui/Common.kt`. It replaces `home/HeroHome.kt:890` and `:900`, `home/HomeScreen.kt:202` and `companion/CompanionActivity.kt:265`.
- **Hints:** in `ui/Common.kt`, `HintBar` (145) gets `pill: Boolean = false`, turned on at `settings/SettingsScreen.kt:386` and `home/HomeScreen.kt:151`. `Hint` (168) gets a full pill for multi-letter badges.
- **Home:** `home/HeroHome.kt`
  - `DockRow` (about 846): draw the pill and do the width maths there, keeping Continue's tight gaps.
  - `Nameplate` (1006): add the divider and include its width in the `withSub` fit.
  - `XmbTile` (1716): coloured tile.
  - `StatusPill` (947) and `NavDock` (2540): raised.
- **Raised top-level panels only**
  - `settings/rows/{DetailParts,PageParts,Pages}.kt`
  - `settings/quick/{QuickPage,QuickPanel}.kt`
  - `settings/{SettingsScreen,SettingsBottom,SettingsPopups}.kt`
  - `settings/keyboard/BottomKeyboard.kt`
  - `home/{Overlays,Dialogs,Widgets,EmptyCollections,BoardPage}.kt`
  - `companion/{CompanionPages,CompanionActivity}.kt` (tabs at CompanionPages.kt:210 and 1209)
- **Tests:** `ThemeSpecTest.kt`, plus new ink, `DockRow` and screenshot tests.

Do not create a second card or shadow style per screen, and do not hard-code colours in screens.

## 5. Design values

**Kept as they are:** all corner radii (18 dp cards, round pills, 12 dp dock apps), focus ring, tile and grid sizes, fonts, motion values, dock highlight and pill, dock divider, corner tabs and the status pill's contents.

All of the following are **new and Proposed** (no token, or a changed one). They come from eyeballing the concepts.

| Detail | Light | Dark | Why |
|---|---|---|---|
| Card shade | `glass.fill` to 7% of #5B5FC7 mixed in (about #F3F4FB) | 5% white mixed at the top to `glass.fill` | Soft roundness, follows any theme |
| Rim (`glass.border`, width) | #FFFFFF, 1.5 dp (was #DCDAE5, 1) | #46445A, 1.5 (was #383645) | Bright concept edge |
| Bottom lip, inside the card | 2 dp #D6D4EA | 2 dp #121118 | Thickness without changing size |
| Shadow colour | #4C4F8F (was #4A4766), at half strength as now | #000000 | Periwinkle tint |
| Shadow depth, rest and focused | 7 and 14 (were fixed 3 and 12), drawn as offset e/2 and blur 1.6e | same | Raised at rest |
| Coloured console tile | 18% white at top to 8% black at bottom, 3 dp lip (colour with 22% black), no coloured edge, no faded art | plus 12% #15141C mixed in first | Concept tiles (Q1) |
| Drawing on a coloured tile | White if at least 3:1 at the tile's centre, else #23212D. Size and line unchanged | same rule | White fails on Wii, PS1, DS, Game Boy and others |
| All games tile | #F6EFDF, #23212D books | #3A3630, #ECEAF3 books | Concept's cream |
| Wordmark size | 30 sp (was 26) | same | Concept is larger; the header does not grow |
| Curve under wordmark | #7FB2F5, 3 dp round ends, from 8% to 78% of the width, dipping 3 dp | #8CC0FF | Concept mark, drawn in code |
| Nameplate divider | 1 x 16 dp, text at 18%, 10 dp each side | same | Concept pill; reuses the dock divider |
| Home hint pill | Raised glass, dock height, padding 6 left and 10 right, 14 dp after the dock (was 18), may end 12 dp from the screen edge | same | Costs no hint room |
| Settings and older-layout hint pill | 6 dp above and below, 6 left, 10 right | same | No layout change |
| Multi-letter hint badge | Fully round (was 7 dp) | same | Concept "Select", "Hold A" |
| Bottom page tabs | Fully round | same | Pill shapes |
| Dark cards, option B (Q4) | n/a | cards #2A2E52 to #212542, rim #454B78, lip #15172C, muted #B3B6D6 | Matches the approved dark dots |

**Approved values or owner choices this would change**
1. **"Console drawings: colours, light mode"** (Approved 2026-12-22): the Home tiles change if Q1 is yes. The corner tabs and page titles do not.
2. **"XMB system icons"** (your answer, 2026-11-14): "no count or name" stays. The faded art behind the drawing goes if Q1 is yes.
3. **Dock place** (your answer: dock fixed left, hints follow): kept. The gap, which was only Proposed, changes.
4. **Screens approved "as shown"** (2026-12-22 and round 3): their surfaces change, their layout and sizes do not. This covers Collections and its empty card, the empty page below Home, Stats, bottom Details and its Pin, Settings on the bottom screen, the keyboard and the round 3 menus and pages. The owner should see them again.
5. **Kept unchanged:** the 2 dp console-colour outlines on game covers and Settings cards (Approved), launch values, the text cap and the choice card rules.

## 6. Acceptance checks

**Change 1, mock**
1. With the new entry off, workbench pictures are pixel-identical to before. With it on, every picture in section 4 exists in light and dark, beside today's.
2. There are no console or page errors, `#proposal` and `default.json` are untouched, and no app file changes.
3. Each option of Q1 to Q4 can be seen in a picture.
4. No other company's art appears.

**Change 2, app**

5. Each value matches the approved row, and the workbench and app agree side by side.
6. No shadow or lip is cut off or shows a hard rectangle, in scrolling lists, grids or clipped parents.
7. No sliver of shadow from a hidden row shows (the whole-rows rule).
8. Mid-frames of the dock rise, page slide, popup balloon and a Calm fade show shadows continuously, with no pop at the end.
9. Nested rows and strips have no second shadow or rim.
10. Card, tile and grid bounds and the header height are unchanged.
11. The hints shown on Home are the same list as before at 1x, 1.15x and 1.3x, with 0 and 5 dock apps, including "A Continue" with "Select Menu".
12. No pill shows when there are no hints or hints are off.
13. Choice popups stay at least 8 dp above the Settings hint pill.
14. Every console drawing is at least 3:1 at its tile's centre in both modes (unit test over all system colours).
15. Text is at least 4.5:1 on both ends of the card shade, measured on both screens.
16. The wordmark and curve show on all four sites and do not touch the body or nameplate at 1.3x.
17. The nameplate with a long title cuts as before, and the divider is absent when there is no second line.
18. The first launch frame matches the resting tile, with launch On and Short.
19. Motion Off, Calm and Normal behave as before, and D-pad focus order is unchanged.
20. Bottom targets stay at least 44 dp, and the three tabs fit beside "12:00 PM" at 1.3x.
21. A schema 3 theme and a schema 4 theme without `gloss` both load, in light and dark. Out-of-range numbers are held to range.
22. Holding Down through a full grid and the 18-cell page below Home allocates no shadow objects per frame.
23. No `canFocus = true` anywhere. The full check in WORKFLOW.md passes.
24. Screenshots cover light and dark, 1x and 1.3x, on both screens.
25. DESIGN.md records the owner's answers with the date, only for what they were shown.

## 7. Risks

- **Clipped shadows.** Many call sites use `.clip(shape).glassBox(...)`, so `raised()` must sit before the clip. Use `bleed` in scrollers.
- **Fading layers.** A `graphicsLayer` with alpha below 1 can clip to its bounds. Use `ModulateAlpha` or draw the shadow outside that layer (the dock rise does this fade).
- **Too much gloss on nested parts.** Putting the surface in `glass()` also reaches rows and strips. Check each `glass` and `glassBox` caller.
- **Lost hints.** The dock row is already full. Check 11 guards it.
- **Performance.** Many blurred shadows on the grids. Cache them.
- **Bright tiles.** The mint ring on green tiles relies on the 1 dp gap. Check the N64 and Game Boy close-ups in the mock.

## 8. Questions for the owner

1. **Should the console tiles on Home be solid colour with a simple drawing, like your pictures?**
   - a) Yes, solid colour. This drops the faint game art behind them. Some drawings are dark where white would be hard to see. **Recommended.**
   - b) Keep today's pale tiles and add only the gloss.

2. **How should the bottom bar look?**
   - a) Two pills: the dock, then the button hints. **Recommended:** it leaves room for your app icons.
   - b) One long bar across the screen.
   - c) As now, hints with no pill.

3. **How should the logo read?**
   - a) "Wii-s" with the blue curve, as most of your pictures show. **Recommended.** Only the logo changes.
   - b) "Wii-S" with the blue curve.

4. **What colour should cards be in dark mode?**
   - a) Navy, to match the dark dotted background you approved. **Recommended.**
   - b) Today's dark grey with the gloss added.
