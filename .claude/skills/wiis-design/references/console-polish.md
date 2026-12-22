# Console polish

How to make Wii-S look like a finished console interface instead of generated web UI. Adapted from a console design guide the owner supplied on 2026-12-22 for a different kind of device (one touch screen plus a TV dock).

Numbers here are starting points. An approved DESIGN.md value beats them, and any new one goes to the owner as Proposed.

**Contents:** 1. Handheld and TV · 2. Input · 3. Look · 4. Type and status · 5. Words and data · 6. Layouts · 7. Where the guide and Wii-S differ

## 1. Handheld and TV

The same person sees Wii-S from about 14 inches in the hand and from about 10 feet on a TV. A TV screen is not the handheld screen made bigger.

| | On the Thor | On a TV |
|---|---|---|
| Edges | The screen's normal padding | Keep everything important inside a 5% safe margin. TVs can crop the picture |
| Density | Several tiles at once | Fewer, larger tiles; drop secondary details |
| Text | The theme's sizes | About 1.2x larger, body text at least 18 on a 1080p picture; check it from across a room |
| Input | Controller on top, touch on the bottom | Controller only; nothing may need a touch |

The agreed plan for the TV is `docs/plans/2026-12-22-tv-mode.md`: start from its canvas and margins. Screens never scroll like a web page. A row or list moves inside a fixed screen.

## 2. Input

- **Predictable focus.** Up, down, left and right always go to the neighbour the eye expects, and the focused item scrolls fully into view.
- **Focus memory.** Closing a menu, popup, detail page or game returns to the exact item the person left.
- **One focus.** Touch and controller share it, so switching between them never shows two highlighted things.
- **One tap acts.** On a touch screen, a tap does the thing. Never make someone tap once to select and again to open.
- **Room for fingers.** At least 44 dp, better 48 dp where it fits, with about 12 dp between separate targets and extra care near the edges. Panels close with a tap outside.
- **Honest button hints.** They name what the button does to the focused item right now ("Play", "Pin", "Unpin"), and never show a button that does nothing.
- **Instant response.** Every press gets an answer at once, in movement, sound or both. Animation never blocks the next press.

## 3. Look

- **Game art is the colour.** Let the art and the console's colour carry the screen, over calm surfaces, with one accent for focus. A rough guide is 60% canvas, 30% surfaces, 10% accent.
- **Readable over art.** Put a scrim that follows the layout between art and text, and check contrast on the brightest and busiest art you can find. Aim for 7:1 over art; 4.5:1 is the floor.
- **Changing art crossfades**, about 300 to 450 ms, and fast scrolling must not queue the fades up.
- **Kind to panels.** Large areas of pure white glare on a TV, and pure black can smear on OLED while moving. Prefer near-white and near-black for big moving surfaces. Screens that are meant to be off are exactly `#000000`.

## 4. Type and status

- Numbers that change in place (clock, battery, progress, play time) must not make their neighbours jump. Use the font's tabular figures if it has them, or a fixed width.
- Status shows real hardware only: battery and charging, Wi-Fi, time, and the TV when one is connected.

## 5. Words and data

- **Labels do a job**: "Play", "301 GB free". No slogans, no praise, no exclamation marks.
- **Never invent data.** Show a developer, rating, size or play time only if Wii-S really knows it. When it does not, leave it out and let the layout close up. Invented details are the quickest way to look fake. In a mock-up, use believable sample games and say that they are samples.
- **Never show a control Wii-S cannot carry out**, such as a power profile, a frame-rate limit or a store.
- **Missing art gets a designed fallback** (the console's drawing and colour), never a grey box.

## 6. Layouts

These patterns suit a console. Use them where they fit what the owner has already chosen:
- **Stage and row**: a large area about the focused game, above a row of tiles. It suits TV Home.
- **Overlay**: quick controls over the dimmed screen, which stays as it was underneath.
- **List and detail**: a narrow list on the left with its content on the right. Settings works this way.

## 7. Where the guide and Wii-S differ

Follow the Wii-S side unless the owner says otherwise.

| The guide says | Wii-S does |
|---|---|
| Fonts such as Outfit or Space Grotesk, with a monospace font for numbers | Poppins throughout |
| Dark obsidian surfaces with off-white text | Light and dark themes, both first-class; light glass is pure white |
| L1/R1 switch Home, Library, Store and Media | L1/R1 switch Home, Apps and Collections. There is no store |
| A quick menu that slides in from the side | The quick panel balloons out of the status pill |
| A glow around the focused tile | A 3 dp mint ring with a 1 dp gap and no glow |
| Touch targets of 48 px | At least 44 dp |
| Power, frame-rate and dock controls | Not offered |
| Developer, rating and storage badge on every tile | Tiles stay clean; details live on the detail page and the bottom screen |
| Web code (`100vh`, `scrollIntoView`, `backdrop-filter`, arrow keys) | Compose in the app; web code only in the workbench |
