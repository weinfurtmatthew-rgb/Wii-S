# Home layouts (the design rework, Home page)

Asked by the owner 2026-12-27: "Let's continue working on it with the home page". Builds on docs/plans/2026-12-26-concept-design.md (four layouts as themes; three backgrounds; scenes behind Home) and the new look (docs/plans/2026-12-26-new-look-step-1.md).

## What changes
Home gets four arrangements (Big banner, Big clock, Game shelf, Dots and shapes) over one of three backgrounds (Dotted, the default; Your picture; Game art). Header, nameplate, dock, hint pill, the page below, grids, Apps, Collections and the bottom screen stay as they are. Weather and the game details page are later steps. Original art and the player's own only.

Body 777 dp wide: lead band 210, gap 18, bottom row 96.

| Layout | Lead band | Bottom row |
|---|---|---|
| Big banner | Continue banner 489 x 210, consoles 3 x 2 (78 x 96) | Pins |
| Big clock | Clock card 360 x 210, consoles 3 x 2 | Continue tile 210 x 96, then pins |
| Game shelf | Continue cover 170 x 210, upright covers 103 x 150 on a shelf line, This week over Latest achievement (226 wide) | Consoles |
| Dots and shapes | Clock over 2 pins, Continue picture 247 x 210, This week over Latest achievement | Consoles |

Variant b for Big banner and Big clock, as in the owner's pictures: clock and week cards replace the consoles, and a Consoles tile opens a console grid.

Shelf order: Continue game, then pins newest first. Pins only (owner, 2026-12-27).

## Behaviour
Buttons are unchanged in every layout (A play or open, Y emulator, X pin, Select menu, L1/R1, Start, B). Default focus is Continue. Clock, This week and achievement cards on Home are display only. Down from the bottom row slides to the page below. Banner keeps today's D-pad order; Clock runs left and right along each band; on the shelf Right stops at the end and Down goes to the console under; in Dots and shapes Up and Down go between pins or Continue and the consoles.

States: today's empty and scanning screens; no pins shows the hint card; not signed in to RetroAchievements leaves the achievement card out; large text shrinks the lead band, never consoles under 56 dp.

Choosing: Settings, Wii-S, Theme gains Home (four cards) and Background (three). Stored on the device. Game art sends game names to SteamGridDB (key only to steamgriddb.com); a game without wide art uses blurred box art, then dots.

## Proposed values
Banner width 489; big clock 72 sp, date 18 sp; shelf covers 170 x 210 and 103 x 150; shelf line 6 dp; shapes columns 247 with 18 gaps; soft circles #7FD6B0 r170, #B9A3F5 r190, #9CC4F8 r130 at 35% light, 18% dark (dotted only); dot spacing 13.3 dp, radius up to 4.1 dp; veil over sharp art and own picture 25% fading to 0 (dark 55% / 15%).

## Order
1. Mock-up (design/workbench.html switches theme.homeLayout, theme.homeConsoles, theme.homeBackground; design/concepts/home-layouts.js writes sheets to dist/home-layouts/), then the owner's answers.
2. Ship the new look.
3. Backgrounds: Dotted, Your picture, Game art.
4. Layouts: Big banner, Big clock, Game shelf, Dots and shapes (new home/HomeLayouts.kt reusing HeroCard, SystemsGrid, PinnedRow and the board faces).

## Mock checks
Switches off gives pixel-identical pictures; all layouts and backgrounds render light and dark with no errors; nothing clipped at 1x and 1.3x; whole tiles only; arrow keys reach everything with one ring; no third-party art; text at least 4.5:1; new values listed Proposed in DESIGN.md; no app file changed.

## Questions for the owner
1. Answered 2026-12-27: consoles stay on Home (variant a). Variant b is not built.
2. Answered 2026-12-27: pins only.
3. Answered 2026-12-27: yes; layout and background chosen separately, Big banner replaces today's Home as the default.
4. Answered 2026-12-27: sharp with a soft veil.

**Lead's choice 2026-12-27:** in dark mode the veil is 55% at the top (was 40%), so the wordmark reaches 4.5:1 over a picture or art. To be measured when built.
