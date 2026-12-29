# Settings (0.7.0): the build spec

Every visual value here is a **proposal** until the owner approves it (see DESIGN.md, "Settings"). Build exactly this; where something is unclear, pick the simplest choice that fits the rest of Wii-S and write it down in DESIGN.md as "Proposed".

**Text size (2026-12-24):** Wii-S stops growing its text at 1.3x, whatever the system is set to (DESIGN.md, "Text size cap"). "Large text" below means up to 1.3x.

The owner's answers (2026-12-14):

- **Top screen:** full-screen Settings like their Switch-style concept, plus a quick panel opened by holding Start.
- **Wi-Fi and Bluetooth:** handled in Wii-S, with Android's help where Android requires it. Wii-S lists the networks and Bluetooth devices. You pick a network and type its password in Wii-S, then Android's "Save this network?" sheet confirms. For Wi-Fi on/off, Bluetooth off and airplane mode, Wii-S opens Android's own panel.
- **Bottom screen:** two things, both wanted.
  - While Settings is open on top, the bottom screen shows hints only (changed 2026-12-15, your answer: no copy of the top screen): the card Settings is in (revised 2026-12-16, your answer: its drawing, colour and title, large), the buttons the controller has, a large Back, and the keyboard when a text popup is open.
  - At any time, a Quick settings page on the bottom screen, swiped to like Stats and Achievements.
- **Animations (2026-12-16, revised):** the small panels balloon out of the status pill, Settings grows out of the same pill over Home (it no longer flips), pages slide. See "Animations" below.
- **Settings feel (2026-12-16, your answers: option 3 for the transition, everything for the pass, a colour per card):** each card has its own colour, the landing cards show their row icons, the detail panes say only what the row name does not and lead with one big value, the choices have previews, the bottom screen shows the card. See "Card colours" and "Detail pane" below; values are Proposed in DESIGN.md › Settings feel (2026-12-16).
- The owner's references are three images of a Switch-style concept:
  - Big rounded cards with line drawings, each card showing a grey list of what it holds.
  - Inside a card: a breadcrumb, a list of rows with chevrons, and a detail pane on the right with an explanation, a drawing and one full-width button.
  - A choice popup with big option cards.

## Contract (already in the tree; don't change signatures without saying so)

| Piece | File |
|---|---|
| Device state and actions | `core/system/.../controls/SystemControls.kt` (interface and data), `AndroidSystemControls.kt` (real: system-layer work), `PreviewSystemControls.kt` (fake for tests and samples) |
| Where Settings is | `app/.../settings/SettingsModel.kt`: `SettingsRoute`, `SettingsPopup`, `TextEntry`, `SettingsCommand`, `SettingsTree` (cards and rows) |
| Shared between screens | `SharedState.settings` / `openSettings` / `moveSettings` / `closeSettings`, `SharedState.text` / `setText` / `editText`, `SharedState.settingsCommands` / `sendSettingsCommand` (AppGraph.kt). `AppGraph.systemControls` |
| Top screen | `SettingsScreen(route, onClose, onPickRomFolder)` (settings/SettingsScreen.kt), drawn by HeroHome over everything when `state.settings != null` |
| Quick panel (top) | `QuickPanel(onClose, onOpenSettings)` (settings/quick/QuickPanel.kt). HeroHome already opens it when Start is held for `motion.holdMs`; a short press opens Settings when Start is let go |
| Bottom hints | `SettingsBottom(route)` (settings/SettingsBottom.kt). CompanionScreen shows it instead of everything else while `shared.settings != null` (the keyboard instead while a text popup is open) |
| Motion | `SettingsMotion.kt`: `MotionLevel` (Off, Calm, Normal), `LocalSettingsMotion` (tests override it), `RevealHost` (Settings growing out of the pill), `smooth()`, `LocalHomePill`, `SlideHost`, `FadeHost`, `BalloonHost`, `balloonLayer`, `PillTouchTarget` (the status pill's button), `LocalQuickLink` |
| The pill morph (Normal) | `PillMorph.kt` (the values as pure functions, and what Home, Settings and the panel share), `quick/QuickMorph.kt` (the growing glass and the travelling copies), `ui/StatusPill.kt` (the one status pill) |
| Bottom keyboard | `BottomKeyboard(entry)` (settings/keyboard/BottomKeyboard.kt). CompanionScreen shows it while `shared.text != null` |
| Bottom Quick page | `QuickPage()` (settings/quick/QuickPage.kt), the last page of the bottom pager (`CompanionPage.Quick`) |
| Drawings | `ILLUSTRATIONS` and `Illustration(...)` (core/designsystem Illustrations.kt), 160 × 120 grid. Row icons are `TILE_ICON_PATHS` (Icons.kt). Both are mirrored in design/workbench.html |

## Structure

**Level 1: the landing page.** Start opens it, or opens wherever Settings was when it last closed in this session. It shows three cards, all visible at once:

| Card | Title | Grey list (on the card) | Rows (level 2) |
|---|---|---|---|
| `thor` | My Thor | Wi-Fi; Bluetooth; Controllers… | Wi-Fi, Bluetooth, Controllers, Screen, Sound, Battery, Storage, Date & time |
| `wiis` | Wii-s | Theme; Clock & hints; Menu sounds… | Theme, Clock hints & motion, Menu sounds, Box art, Widgets, Games folder, Bottom screen, Home app |
| `help` | Accounts & help | RetroAchievements; Report a problem… | RetroAchievements, Report a problem, About, Android settings |

**Level 2: a card's page.**
- The rows are on the left. Each row has an icon, a title, and its current value at the right in grey (for example "Home-5G", "On · 1 connected", "76%").
- The highlighted row's detail is on the right and changes as focus moves.

**Level 3:**
- A page opened from a row: `route.page`, with what's highlighted in `route.item`.
- Or a popup: `route.popup`.

| Row | Value | Detail (right pane) | Level 3 |
|---|---|---|---|
| Wi-Fi | network name, "Not connected", "Off", "Airplane mode" | Status: name, signal, speed, IP, internet OK. Buttons: **Choose a network** (page), **Wi-Fi on/off…** and **Airplane mode…** (Android's Internet or Wi-Fi panel over Wii-S) | `networks` ("Wi-Fi networks"): connected first, then by signal; bars, name, "Connected" (in the card's colour, with a tick) or the security, and the band; a lock when secured. The breadcrumb says "Scanning…", then "Updated just now" for a minute. A line under the list points to Android's Wi-Fi panel for saved and hidden networks. Wi-Fi off, airplane mode and Location off each get a drawing, a line and a button. Y scans again. A on an open network → join sheet. A on a secured one → Text popup "Password" (masked, Show toggle, action "Join") → `joinWifiIntent` → Android's sheet. Enterprise → "Set up in Android" (Wi-Fi settings). The connected one → its facts. Without permission: an explanation and **Allow** (asks "Nearby devices" and precise location); denied twice → "Open Permissions, then allow Nearby devices and Location (Precise)." and **Open app settings**. The line of an empty list takes focus, and A scans |
| Bluetooth | "On · 2 connected", "Off" | Paired devices (kind icon, connected, battery). Buttons: **Pair a device** (page), **Turn on** (Android's dialog) or **Turn off…** (Android's Bluetooth screen) | `devices`: rows like the Wi-Fi ones (kind icon, name, kind · Connected · battery; a connected one in the card's colour with a tick). Paired, then "Found nearby" while searching (12 s; Y searches again). A on a found one → pair (Android confirms). A on a paired one → popup with its facts and **Connect, disconnect or forget in Android**. With nothing found, the line that says so takes focus and A searches again |
| Controllers | "Thor + 1" | Connected controllers (built in, Bluetooth; battery). **Test buttons and sticks** (page); A on a controller rumbles it ("This one") | `test`: a drawing of the Thor's controls; buttons light up when pressed, sticks and triggers move. Hold B for 1 s to leave (B is shown, not used). **AYN controller settings…** when installed. Under these, the **Home button** section (see "Controller Home button") |
| Screen | "62%" | Brightness slider (Left/Right 5%, hold to repeat). Auto-brightness switch. "Screen off after" choice: 30 s, 1, 2, 5, 10, 30 min. Without "Modify system settings": an explainer and **Allow** (Android's page for Wii-S). A note that the bottom screen's own brightness is in AYN's menu (the AYN button) | — |
| Sound | "60%" | Media volume slider. **More volume…** (Android's volume panel). A note that Menu sounds are in Wii-s › Menu sounds | — |
| Battery | "76% · Charging" | Large percent bar, charging and its source, temperature, health, "Full in about 40 min". **Battery saver…** and **Performance & fan…** (AYN's settings when installed) | — |
| Storage | "301 GB free" | A bar per volume (internal, SD card): used and free. Wii-s data: box art and remote image cache sizes. **Clear box art** (confirm, then they're fetched again as needed). **Manage storage…** (Android) | — |
| Date & time | "9:41 · 24-hour" | A large clock and the date, time zone. Wii-s clock: Follow Android, 12-hour, 24-hour (choice). **Date, time & time zone…** (Android) | — |
| Theme | theme name · Light/Dark | Appearance: As the theme says, Follow Android, Light, Dark (choice popup with 4 option cards). The pane names the theme (built in or imported) and its font. **Import a theme file…**. **Use the built-in theme** (confirm; only with an imported theme) | — |
| Clock, hints & motion | "Hints on · Motion Normal" (adds " · Launch Short" or " · Launch Off" when changed) | Button hints (switch), Motion (choice: Off, Calm, Normal), Launch animation (choice: On, Short, Off; separate from Motion; Short skips the unboxing; Android's "remove animations" forces Off), Show the date (switch). These override the theme on this device (stored in prefs; the theme stays as is) | — |
| Menu sounds | On/Off | A switch (it overrides a theme that has sounds off). **Choose sounds** (page) | `events` ("Menu sounds"): the ten events in a list, all on one screen, each with "The theme's" or your file's name ("Your file" where the name is too long), and a pane beside it for the highlighted one. A plays it (in the pane the hint says "A OK"); Right goes into the pane, on **Play**; **Use my file…**; **Use the theme's sound** (only with your own file). Left or B goes back to the list |
| Box art | "On · 3 sources" | Switch (off now also hides art already fetched). **Fetch missing art now**. "Last problem: …" after a fetch that failed. **Sources** (page) | `sources` ("Box art sources", tried in this order): 1 art folder (the folder's name, "Folder set" where it is too long; popup: Choose a folder…; Remove, with confirm), 2 libretro (switch), 3 SteamGridDB (popup: Add your key or Change key → Text popup masked "Save and test"; Remove key, with confirm; Get a key) |
| Widgets | folder name or "No folder" | Leads with the number of your own widgets. **Choose a folder…**, **Remove folder** (confirm). How your own widgets and Android widgets work, in two short lines | — |
| Games folder | folder name | The ROM folder, games and systems found ("Not scanned yet" when the saved library belongs to another folder; the page reloads whenever the library is saved). A note when the last scan couldn't read some folders (it names them; a quiet scan like that keeps the old list; one you ask for replaces the list for the folders it read in full, but a folder it couldn't finish reading, or that was cut off by an error or the file limit, keeps the games it already had, with their pins and collections, until a clean scan of it says they are gone; Settings then says "N games kept from folders that couldn't be read" with a **Drop them** button that removes them from the library (their pins and collection entries stay saved but hidden, and come back if a later scan finds the games). Which folder a game was in is read from its document id, so a provider whose ids don't name their folders keeps nothing), else the "very big" note. **Change folder…**, **Look for new games** (rescan) | — |
| Bottom screen | "On" / "Off" | Switch: Show the bottom screen (also undoes the crash screen's "Start with the top screen only"). Drawn by: Wii-s or A separate app (choice). **Re-place it** (A separate app only) | — |
| Home app | "Wii-s" or "Another app" | Whether Wii-s is Android's home app. **Make Wii-s the home app** (Android's role dialog) | — |
| RetroAchievements | username or "Not signed in" | Signed in: user and points, **Sign out** (confirm). Not signed in: **Sign in** → Text popups Username, then Web API key (masked), "Save and test". **Get your key** (browser) | — |
| Report a problem | — | What the report includes. **Create the report** (page) | `report`: the report on a card (Up/Down scroll it), with **Share** and **Save to Downloads** as two equal buttons under it; what a save did is said between them |
| About | "Wii-s 0.7.0" | Leads with "Wii-s x.y.z, on <maker model>"; lists Android, security patch (a long date), chip and memory. **System update…** (when the device has one) | — |
| Android settings | — | "Everything else is in Android's settings." **Open Android settings** | — |

**What each pane leads with** (Production polish, round 1): a big value on every page that has one. Screen and Sound: the percentage (the slider then has no number of its own). Theme: its name, "built in" or "imported". Menu sounds: "10 sounds", with "from the theme" until one is your own. Box art: "20 of 22, games have art". Widgets: "2 widgets, of your own". Games folder: "22 games, on 6 consoles" ("nothing new" after a look that found none, until the page is left). Bottom screen: "Showing" or "Not showing". Home app: "Wii-s, is the home app" or "Another app". Android settings has none. A caption drops under its value when both don't fit on one line. Every row has its own drawing, and the battery has a bolt only while charging. Dates follow the device's region.

## Top screen: looks

Everything below is "Proposed". It reuses existing tokens wherever possible.

**Frame**
- Settings covers the whole top screen with the same background as Home.
- Padding is `spacing.screenPadding`.
- Header, 44 dp:
  - Left: the breadcrumb (11–12 sp muted: "Settings" on a card's page, "Settings › My Thor › Screen" style on a deeper page) above the title (display font, `wordmarkSize × 0.9`).
  - Right: the status pill (time, Wi-Fi, battery), as on Home.
- Footer, 32 dp: hints at the bottom right (`HintBar`): A OK, B Back, plus page buttons (Y Scan, L R Card).

**Landing page**
- Three glass cards (the glass radius, 18 dp, as the radius scale says; the colour edge below instead of the 1 dp border), about 250 × 300 dp with 24 dp gaps, centred.
- Each card has its drawing (about 120 dp tall, in the card's colour) in the top half, the title (18 sp SemiBold), and a strip of the card's real row icons (`TILE_ICON_PATHS`, 20 dp, 8 dp apart, in the card's colour; two even lines when a card has more than six rows). Nothing is cut off, and there is no grey list.
- Each card has a colour edge of its own width, 2 dp (`shape.cardEdgeWidth`; not the focus ring's). The focus ring is still the one mint ring around it.
- Focus: the usual `WiisTile` ring, grow and lift.
- Left/Right moves between cards and A opens one.

**A card's page**
- Rows column, 324 dp wide:
  - Rows 44 dp, radius 14, 4 dp apart. Icon 20 dp, title 15 sp, value 13 sp muted at the right. A value shows whole or not at all: it is never cut off with "…" ("Signed out", not "Not sign…"); the title always comes first. The row whose controls are open also wears its card's colour as a 4 × 20 dp bar at its left edge.
  - The focused row has the dock's light highlight.
  - The row whose detail is showing keeps a darker pill (`tabActiveFill`) while focus is in the detail pane.
  - The list scrolls with whole rows.
- Detail pane: the rest of the width, a glass card, radius 24, padding 20 at the sides and 12 above and below. It contains, in order:
  1. the row's drawing (about 96 × 72 dp, right-aligned at the top, in the card's colour, optional);
  2. no heading (the row on the left already names the pane); status panes (Wi-Fi, Bluetooth, Controllers, Screen, Sound, Battery, Time, RetroAchievements) lead with one big value (32 sp bold, 26 on the bottom screen) and a small caption: Wi-Fi the network's name with signal bars, Battery "76%", and so on; Storage leads with its bars;
  3. a line of explanation (muted) only when it says something the row's name and the controls do not: a permission, a caveat, where something is. A sentence that only restates the title is cut;
  4. status facts, demoted below the lead;
  5. controls stacked full width: switches, sliders and choice rows 48 dp tall, and buttons 48 dp, full width, radius 24, the first one emphasised.

**Pages (level 3)**
- Same header and footer.
- A full-width list (or list and detail).
- Rows 50 dp, glass.

**Popups**
- Glass over the dimmed screen (`PopupLayer` look).
- Choice with 2–4 options: big option cards side by side that share the popup's width evenly (the popup is at most the screen less 64 dp wide). Each has the picture or icon in a 50 dp band at the top, the title right under it and a grey caption of up to 4 lines (all of it at a larger font size); every card is as tall as the tallest. Appearance shows a small light swatch and dark swatch (the theme and Android options show both, split in half); Motion shows still frames of Off, Calm and Normal; other choices show their icon, 40 dp. The current option has a check in a 22 dp circle at the top right; unfocused cards dim by their fill only. At a large font size the popup stops above the hint bar and, if still too tall, its cards scroll (Up and Down; a soft fade shows at an edge with more beyond it). On a card narrower than 144 dp the picture shrinks so the check clears it.
- Choice with more options, or with cards too narrow for their longest word at the current font size (a narrow screen with large text): a list with a check mark. A row's caption shows only when it fits whole.
- Confirm: title, one line, **Cancel** (focused first) and the action.
- Text: the label, the field (masked with a Show switch), the action button, and the line "Type on the bottom screen or with Android's keyboard".

**Controls**
- Switch: a 44 × 26 pill, "On"/"Off" text beside it. A flips it.
- Slider: a track with the value as text. Left/Right change it 5% per step, and holding repeats every 120 ms.
- Choice row: shows the current option with a chevron, and A opens the popup.
- Every row that hands off to Android or AYN shows a small "opens Android" arrow icon after its label.

**Buttons**
- D-pad: moves.
- A: confirm.
- B: one step back (`SettingsRoute.back()`); on the landing page it closes Settings. In the detail pane, B goes back to the row.
- Right from a row, or A on a row with controls: into the detail pane. Left in the detail pane goes back to the row, except on sliders, where Left changes the value.
- Start: closes Settings from anywhere.
- L1/R1: previous and next card while inside a card (wrapping).
- Y: page actions (scan).
- Select: nothing.

**Memory and returning**
- Each card remembers its last row.
- When Wii-S comes back from an Android screen, the same control has focus and the values are re-read (`systemControls.refresh()`).

**Typing**
- A Text popup sets `shared.setText(TextEntry(...))`. The bottom screen then shows the keyboard.
- The top field also opens Android's keyboard when focused.
- Done on either side sets `done = true`. The owner reads the text, clears the entry with `setText(null)`, and acts.
- B cancels and clears it.

**Android hand-offs**
- Started from the top screen activity.
- The bottom screen sends `SettingsCommand`s; the top screen's `SettingsScreen` collects `shared.settingsCommands` and runs them.
- Permissions use `rememberLauncherForActivityResult`. Each one shows a Wii-S explainer first.

## Quick panel (top, hold Start)

**Look**
- A glass panel 320 dp wide.
- It is full height minus 16 dp margins, at the right edge. At Motion Normal the status pill grows into it, the time and battery moving to the panel's header (see Animations); Calm balloons out of the pill; Off is instant. Tapping the status pill opens it too.
- Home stays visible and dimmed 25% to the left of it.

**Contents, top to bottom**
1. Time (28 sp, 12 or 24 hour) and the regional date, the battery at the right.
2. The brightness and volume sliders: icon, track and percent, no word (screen readers hear "Brightness" / "Volume" and the value). Without write access, brightness is a row "Brightness … Allow" (or "Not allowed") with an arrow.
3. A Wi-Fi row (network name; A opens Settings › Wi-Fi networks).
4. A Bluetooth row (state; A opens Settings › Bluetooth devices).
5. A "Light or dark" row (moon icon): a choice that cycles As the theme says, Light, Dark.
6. A Menu sounds switch.
7. **All settings** (48 dp).

Rows are at least 42 dp and grow with the text; the panel scrolls if it is taller than the screen.

**Buttons:** B, Back or Start close it. Focus never leaves it.

**Opening Settings from it:** use `onOpenSettings(SettingsRoute(...))`.

## Bottom screen

All of this is touch only: the window never takes focus.

**While Settings is open on top (`SettingsBottom`): the card, large**
- No copy of the lists, rows or switches: the top screen is the one place Settings is drawn, and `SharedState.settings` stays the shared route.
- One glass card with the card's colour edge fills the space above the buttons: a drawing (176 x 132) of the highlighted row, its name (28 sp), one line on what it is for (17 sp, `SETTINGS_HELP`, the same texts as `ST_HELP` in the workbench) and the top screen's button hints. On the landing page it shows the focused card; inside a page the title is the page's. A popup leaves the row's drawing in place.
- With large text the drawing shrinks to 48 dp and then hides; hints wrap.
- **‹ Back** (56 dp): back one step, like B (a text popup also clears its field); "Close Settings" on the landing page.
- **Done** (56 dp, 0.6 times Back's width): closes Settings.
- The keyboard (`BottomKeyboard`) fills the screen instead, only while a text popup is open.
- Everything that used to be touched here is done with the controller on top. The Quick page is still there when Settings is not open.

**Keyboard (`BottomKeyboard`)**
- A top row: **Cancel** (does `setText(null)`), the field's label, and **Show** / **Hide** for passwords and keys only (a new one starts hidden).
- The field (56 dp): "Type here", or the text with a caret.
- Keys 60 dp tall (down to 40 on short screens), corners 12, 4 dp apart:
  - 1234567890
  - qwertyuiop
  - asdfghjkl
  - ⇧ zxcvbnm ⌫
  - ?123 / ABC, space, and the action key ("Join"/"Save"/"Done", sets `done = true`).
- Shift, Delete, ?123 and ABC are the soft grey. Shift turns dark when on, with a bar under the arrow for caps lock (double tap).
- The symbols page has the usual ASCII punctuation. Each tap plays the Move sound.

**Quick page (`QuickPage`)**
- Four white tiles (2 × 2): Wi-Fi, Bluetooth, Airplane mode, Menu sounds. Only the icon's 42 dp well turns dark when something is on.
  - Tapping Wi-Fi or Bluetooth opens Settings at that page on top.
  - Airplane reads "On/Off · Android's panel"; tapping it sends `OpenAndroid(InternetPanel)`.
  - Tapping Menu sounds toggles it.
- Two slider cards (44 dp): Brightness and Volume, the same values as the top screen. Dragging one never swipes the pages.
- A battery card (48 dp): percent, bar, charging, temperature.
- **All settings** (48 dp) at the bottom. Nothing scrolls at 538 x 468 with normal text; with large text the tiles grow and the page scrolls.
- Wherever a permission is missing, the control says **Allow on the top screen**.

**artDock layout:** a small "quick settings" button in its dock opens the same page over it. The page has a close button.

## Not possible on Android 13 for a normal app (say so in the UI, never pretend)

The UI never pretends to do these. Instead it offers the hand-off described:

- Turning Wi-Fi on/off: the Wi-Fi panel.
- Turning Bluetooth off: Android's Bluetooth screen.
- Airplane mode: the Internet panel or Android's screen.
- Connecting to a saved network directly: the Wi-Fi panel lists them.
- Forgetting networks or devices: Android's screens.
- Setting the clock.
- AYN's performance, fan and per-screen brightness: AYN's own menu.
- Sleep: press the power button.

## Tests

**Screenshot tests** (Robolectric, existing harness, at Thor sizes; top 833 × 468 and bottom 538 × 468 dp) for:
- the landing page;
- each card's page with a row's detail;
- Wi-Fi networks;
- the password popup with the bottom keyboard;
- Bluetooth devices;
- the controller test;
- Screen without permission;
- a choice popup;
- a confirm popup;
- the quick panel;
- the bottom screen (landing, a card, a page, a choice popup, the keyboard; light and dark), with every touch target at least 44 dp;
- the choices (Appearance with its swatches, Motion with its frames, a plain icon choice; light and dark);
- settings-motion-*: a page slide (forward, back, between cards), the balloon in and out (and B during it), Settings stretching out of the pill and back (frames at about 25%, 50% and 75% for Normal, the corner pill's arrival, Calm and Off, light and dark; Start during the opening turning it round; from the quick panel), the quick panel growing from the pill and back (light, dark, large text), mid-slide edges, with the animation clock paused and stepped by hand; plus a test that tapping the status pill opens the quick panel;
- the bottom Quick page;
- light and dark for the landing page and a card.

**Keyboard-navigation tests:**
- Start → landing → A → card → Right → detail → B → B → closed.
- L1/R1 between cards.
- Hold Start → quick panel → B.
- The bottom screen's Back and Done moving or closing Settings, and a route moved with `by = Bottom` moving the top focus;
- B pressed again while a popup is still deflating steps back at once.

**Unit tests** for:
- `SettingsRoute.back` and `forOldPage`;
- the brightness curve;
- signal bars;
- network grouping and sorting;
- byte formatting;
- the keyboard's shift and symbol state.

## Animations

Revised 2026-12-16 (the owner's words: "Instead of flipping, find a better animation that's still within the motion and design docs"; the answer: grow out of the status pill). All values are proposals in DESIGN.md › Settings motion, › Settings feel (2026-12-16) and › 0.9.1: the pill morph.

**Where**
- **The pill becomes the quick panel (Normal, 0.9.1):** the pill's glass grows into the panel with the balloon's spring; the time, battery icon and percentage fly to the header and take its sizes; the Wi-Fi icon and a date in the pill fade where they are; the rest of the panel fades in late. Closing runs it back in 220 ms and turns round from where it is. They only fly while the panel is unscrolled and the date sits beside the battery; otherwise the header fades in with the contents. A theme with no status pill keeps the balloon.
- **Balloon:** the quick panel at Calm (and at Normal with no status pill), choice popups, confirm popups and the password (text) popup inflate from the status pill (Wi-Fi, battery, clock) at the top right. They start as a speck at the pill (scale 0, transform origin at the pill's centre relative to the panel's own bounds), grow with a springy overshoot like a balloon inflating, and settle. Closing deflates back into the pill, quicker and without overshoot. The dim fades with them. Popups opened inside Settings inflate from the pill in Settings' header (each pill reports its bounds; with no pill, the top right corner).
- **Settings grows out of the status pill (`RevealHost`):** opening Settings (Start tapped, the Select menu entry, the quick panel's rows and "All settings", the bottom Quick page's "All settings") at Motion Normal stretches the status pill itself (its glass, with its contents fading at the end edge) to the whole screen, 505 ms on `smooth()` (a critically damped spring, no overshoot), the page fading in inside it from 30% to 85%; at 93% a corner pill arrives from 1.7 times and settles on Settings' own. From the quick panel it stretches from the panel's rectangle instead, the panel's contents fading over it. Calm fades as before. Settings is laid out at full size and only revealed, not scaled; Home stays under it, dimmed up to 25% (the quick panel's dim). The pills line up: Settings' header pill sits exactly where Home's does (`LocalHomePill`), so nothing jumps at the end. Closing (B on the landing page, Start, the bottom screen's Back or Done) makes the corner pill swell and fade (120 ms), then shrinks the shape back into the pill (475 ms) and Home un-dims; closing from a deeper page first steps back page by page. Start or B mid-motion turns it round at once from where it is (one animation, retargeted: it never restarts or queues). Changing Motion mid-reveal: Off takes effect at once (the reveal snaps to where it is heading); Calm and Normal changes wait until the reveal is settled (fully open or closed), and reversing mid-motion keeps the level being drawn. The page that is leaving takes no focus, keys or taps; a tap on the pill works only on the page that is arriving. Opening Settings from the quick panel stretches from the panel itself at Normal (its contents fading over the growing page, taking no taps) and snaps it shut otherwise (no deflate), so the panel and the reveal never fight and there is no double dim. After closing, focus goes back to the Home element that opened it, as soon as the close starts (Home is already visible under the shrinking shape, and keys must work to turn it round).
- **Slide:** inside Settings, going from the landing page into a card, moving between the three cards with L1/R1 and going to a deeper page and back slide horizontally (forward, deeper or next card, comes from the right; back from the left). No rotation. Only the page area moves: the header and the hint bar stay.
- **Cross-fade, not a slide:** the detail pane changing as focus moves between rows.
- **The status pill is a button:** tapping it on Home or in Settings' header opens the quick panel (same as holding Start). Its touch area is at least 44 dp tall, it has the label "Quick settings", and it is never reachable with the controller (the controller holds Start).

**The Motion setting** (Wii-s › Clock, hints & motion):

| Choice | What happens |
|---|---|
| Off | No animation; everything is instant |
| Calm | A quick fade with a small scale from the pill (no overshoot); Settings fades in over Home (220 ms); pages a short slide and fade. About 160 to 250 ms |
| Normal | The pill growing into the quick panel, popups ballooning with overshoot, Settings stretching out of the pill (505 ms open, 475 ms close) and the page slide. The Motion row says: "Grows out of the status pill, pages slide" |

- Stored with the device's other choices. The old Reduce motion switch's value keeps working: on is Calm, off is Normal.
- Until you choose, Android's "remove animations" counts as Off, else the theme's own `reduceMotion` counts as Calm, else Normal.

**Never in the way**
- A popup or panel that is deflating takes no focus, keys or taps; B pressed again goes back one more step at once. The same for Settings while it shrinks back into the pill.
- A page that is sliding away takes no focus. Each page remembers its own focus.
- Tests provide `LocalSettingsMotion` (Off for the usual screenshots); `settings-motion-*` pause the test clock and step it by hand.

## Controller Home button (2026-12-22)

A section at the bottom of the Controllers detail pane (not a row of its own). A controller's Home or Guide button (`KEYCODE_BUTTON_MODE`) goes to Wii-s Home on the top screen from a game or app, through the "Wii-s Home button" accessibility service (`controller/HomeButtonService.kt`; the rules are in `HomeButtonLogic.kt`).

| State | Big value and caption | Below it |
|---|---|---|
| Off (the default) | "Off" | What it does, the privacy note, **Turn on in Android…** (Accessibility settings), the restricted-settings note, **App info…** |
| On | "On", "hold to go Home" or "press to go Home" | **Go Home on** (Hold or Press), the note about pads that already go Home, **Accessibility settings…** |
| On in Android but not connected | "Not running" | "Switch it off and on again in Android's Accessibility settings." and **Accessibility settings…** |

- Only Android switches it on or off; the pane reads it again on return. If the pressed button is gone, focus goes to the section's first control.
- Hold (default, `motion.holdMs`, 500 ms): nothing is consumed; a tap reaches the game as before. The game also sees the start of a hold, so its menu may flash up.
- Press: the game never sees the button; letting go goes Home.
- Never acted on: `KEYCODE_HOME` (the Thor's Home and AYN buttons, and pads that send it, such as Switch pads), Nintendo's Capture button (`BUTTON_MODE` from vendor 0x057E), and anything while Wii-S Home is in front, the screen is off or locked, or a crash report is showing. Another button on the same controller cancels the press.
- The mode is stored as `home_button_mode` in the `wiis` preferences (backed up). The Report says only `Home button: on` or `off`.

## Card colours (2026-12-16)

My Thor, Wii-s and Accounts & help each own one of the theme's system colours (`SettingsCard.colour`; Proposed in DESIGN.md › Settings feel (2026-12-16)). The colour is used for the backdrop glow (`BgSubject.OfColour`; the focused card's colour on the landing page, the card's own inside it), the card's drawing, the landing card's edge and icon strip, the open-row marker, and the on side of switches and sliders (`LocalCardColour`, `cardAccent()`). The focus ring stays the one mint ring; hint badges and focused text keep their colours; text contrast stays at least 4.5:1 and controls and focus at least 3:1 (`CardColourTest` checks the colours against both themes' glass).
