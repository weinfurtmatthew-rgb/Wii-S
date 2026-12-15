# Seventy-Five: design

The approved look is called **Linen & Matcha**. The screens are in `design/screenshots/` (2× PNGs of 390 × 844 pt frames; `00-overview.png` shows them all). The exact values are in `design/tokens.css` and in the inline styles of `design/mockup-source/*.dc.html`. When this document and a screenshot disagree, the screenshot wins for looks and `SPEC.md` wins for behavior.

## 1. The idea, and why

A quiet daily ledger: warm paper neutrals, one green that only ever means done, vintage serif numbers for the countdown, and a clean sans for everything you tap.

- **Clean girl, translated.** Warm neutrals, porcelain cards and a lot of air. It should feel like linen and ceramics on a vanity, not a gym app.
- **One color means done.** Matcha green appears only when something is finished, so a green calendar reads at a glance. Missed days stay a neutral oat, never red.
- **Vintage serif, modern sans.** Cormorant Garamond, drawn after Claude Garamond's 16th-century types, sets the countdown and the titles. Jost, inspired by 1920s geometric sans faces, keeps the checklist easy to scan.
- **Quiet and native.** No quotes, streak nags or confetti; the numbers do the talking. 44 pt touch targets, a glassy floating tab bar and AA-contrast text make it feel at home on iPhone.

## 2. Color

| Token | Hex | Use |
|---|---|---|
| linen | `#F3EEE6` | App background (`html`, `body`, every screen) |
| porcelain | `#FBF9F5` | Cards, sheets, the selected segment |
| oat | `#E6DDD0` | Missed days, empty ring track |
| oat-soft | `#EFE8DD` | Chips, tags, round icon buttons |
| oat-pressed | `#E9E1D5` | Segmented control track, active tab pill |
| hairline | `#DDD3C6` | Input borders, section rules |
| hairline-soft | `#EEE7DC` | Row dividers inside cards |
| card-border | `#E4DBCF` | Card and list-group borders |
| latte | `#715F50` | Secondary text |
| latte-light | `#9A8B7B` | Checkbox outline, strike line, missed tick (non-text) |
| tick | `#D3C8B9` | Upcoming ticks, sheet grabber, switch off |
| disabled | `#B9AC9C` | Disabled dates |
| espresso | `#221A15` | Text, primary buttons, today ring |
| matcha | `#7C8E64` | Done: checked boxes, green days and ribbons, done ticks, switch on |
| matcha-deep | `#4A5C34` | Green text ("Day 22 complete"), end-date ring |
| matcha-pale | `#E3E8DA` | Selected date range in the date picker |
| chart-line | `#C9BDAE` | Thin line joining daily weigh-ins |
| scrim | `rgba(34,26,21,.40)` | Behind sheets |

Rules:
- Matcha only marks done things. It is never decoration, and never used for text (use matcha-deep).
- Missed is oat. There is no red anywhere, including for destructive actions, which use espresso text plus a confirmation step.
- No gradients. The only real shadow is the tab bar's. The selected segment and the switch knob get tiny ones.

Measured contrast:
- latte text: 5.26:1 on linen, 5.78:1 on porcelain, 4.52:1 on oat
- espresso on matcha: 4.82:1
- espresso on linen: 14.8:1
- matcha-deep on linen: 6.33:1
- non-text: matcha against linen is 3.08:1, and the porcelain check on matcha is 3.38:1 (both meet the 3:1 rule)

## 3. Type

Self-hosted from `assets/fonts` (latin subset, SIL Open Font License). Set `font-variant-numeric: lining-nums` on all Cormorant numbers, and `tabular-nums` on numbers in columns (weights in lists, "5/8").

| Role | Font | Size / line-height | Notes |
|---|---|---|---|
| Countdown | Cormorant Garamond 500 | 112 / 0.8 | letter-spacing −0.03em. Today |
| Weight input | Cormorant Garamond 500 | 84 / 1 | Weigh-in sheet |
| Big figure | Cormorant Garamond 500 | 72 / 0.9 | Current weight on Progress |
| Days left | Cormorant Garamond 500 | 60 / 0.8 | Calendar |
| Screen title | Cormorant Garamond 600 | 34–36 / 1.05 | 34 on tab screens, 36 on Settings, Habits, Set your dates and sheets |
| Italic label | Cormorant Garamond 500 italic | 28 / 1 (22 on Calendar) | "days to go", "days left", month names (17) |
| Card title | Cormorant Garamond 600 | 25 / 1 | "Today" card |
| Heading | Cormorant Garamond 600 | 21–22 | "Recent", month name in the date picker, "New habit" (22) |
| Body | Jost 400 | 17 | Checklist rows, buttons, back links |
| List / input | Jost 400 | 16 | Settings rows, inputs (never under 16 in inputs) |
| Secondary | Jost 400 | 15 | Dates, counts, "N of M done", segmented labels |
| Caption | Jost 400–500 | 13 | Tags, tab labels, section labels, legends. Nothing smaller. |

Use sentence case everywhere: no all-caps labels and no tracked capitals.

## 4. Layout

- The reference frame is 390 × 844 pt (iPhone 15/16/17 class); also check 375 × 667 (SE) and 430 × 932 (Pro Max).
- Screen side padding is 20. Content starts under the status bar: the mockups use 54 pt, which in the app is `env(safe-area-inset-top)` plus 0–6 px.
- **Floating tab bar**:
  - Position: left and right 16, bottom `var(--tabbar-bottom)` (22 pt on Face ID iPhones).
  - Box: height 64, radius 32, fill `rgba(251,249,245,.84)` with an 18px backdrop blur, a 1px `rgba(221,211,198,.9)` border, and shadow `0 6px 20px rgba(34,26,21,.06)`.
  - Three equal items, each a 22px icon over a 13px label. The active item gets an oat-pressed pill 52 tall with espresso text at weight 500; inactive items are latte at weight 400.
  - Scrolling screens need bottom padding of at least the bar height + its offset + 16.
- **Cards**: porcelain with a 1px card-border, radius 24 (checklist card) or 20 (settings and list groups).
- **Rows**: 48 tall (44 in dense lists), side padding 18 in cards and 16 in list groups, hairline-soft dividers.
- **Sheets**:
  - Porcelain, with radius 30 on the top corners and a 38 × 5 grabber in the tick color, 10 from the top, over the scrim.
  - Heights in the mockups: weigh-in 500, day detail 620, habit editor 650.
  - On smaller phones, keep the sheet's top edge at least 100 below the safe top and let its content scroll.

## 5. Components

- **Checkbox (26)**:
  - To do: a 1.5px latte-light ring.
  - Done: a matcha fill with a porcelain check (2.4 stroke, path `M5 12.5l4.5 4.5L19 7.5` in a 24 box). The label turns latte with a latte-light line-through.
  - The whole row is the button (`aria-pressed`).
- **Count ring (26)**:
  - An oat 2.5 track with a matcha 2.5 arc (round cap) starting at 12 o'clock; its length is count/target.
  - At the target it becomes the done checkbox.
- **Count stepper**: "−" (40 × 44, latte icon), then the value ("5/8", 15, latte, tabular), then "+" (44 × 44 with a 30 oat-soft circle).
- **Tag**: an oat-soft pill, 13 espresso, padding 3 × 10.
- **Icon button**: a 44 × 44 target holding a 30–32 circle (oat-soft, or espresso with a porcelain icon for "+" on Habits).
- **Primary button**: espresso fill, porcelain 17 / 500 text, 54 tall, full width, pill radius.
- **Text button**: latte, 15–17, 44 tall.
- **Chip**: 44 tall, pill radius, 15 / 500. Selected is espresso with porcelain text; unselected is oat-soft with espresso text.
- **Segmented control**: an oat-pressed track, 44 tall with 3 padding. The selected segment is porcelain with the segment shadow and espresso text; unselected segments are latte.
- **Switch**: 51 × 31, matcha when on and tick when off, with a 27 porcelain knob and the knob shadow (`role="switch"`).
- **Back link and large title** (pushed screens): "‹ Today" in 17 espresso, 44 tall, with a 36 Cormorant 600 title under it.
- **Section label**: 13 latte, above a list group (margin 20 / 18 top, 6 bottom).
- **Calendar cell**: 44 tall, number 15.
  - Complete: a matcha band 34 tall behind an espresso number at 500. Bands touch their neighbours in the same row (no gaps) and are only rounded at the ends of a run.
  - Missed: a 34 oat circle.
  - Today: a 34 circle with a 1.5 espresso ring and the number at 600.
  - End date: a 1.5 matcha-deep ring with a matcha-deep number at 600.
  - Upcoming: a latte number.
  - Outside the challenge: an empty cell.
- **Day strip**:
  - One 2px tick per challenge day, spread across the content width and aligned to the bottom (22 tall overall).
  - Ticks by status:
    - complete: matcha, 14 tall
    - missed: latte-light, 6 tall
    - today: espresso, 22 tall (matcha once done)
    - upcoming: tick color, 10 tall
- **Weight chart** (SVG, drawn at the real pixel size):
  - Grid lines: 1px hairline.
  - Daily points: joined by a 1.2 chart-line; the dots are a 5 round-capped latte-light stroke.
  - 7-day average: espresso 2.2 with round joins.
  - Latest point: espresso, r 5, with a 2.5 linen outline.
  - Labels: Y labels on the right and X labels underneath, both 13 latte. The legend sits under the chart.
- **Ruler** (weigh-in):
  - Covers ±1.5 around the value in 0.1 steps.
  - Whole numbers: 22 tall in latte-light, labelled in 13 latte.
  - Halves: 15 tall in disabled.
  - Tenths: 9 tall in tick.
  - Needle: espresso, 3 × 34.
  - Dragging the ruler is a nice extra; stepper and typing are required.

## 6. Icons

Inline SVG with a 24 viewBox, `stroke="currentColor"`, no fill, stroke width 1.6–1.8 (2–2.4 for checks), round caps and joins. Paths:

| Icon | Path |
|---|---|
| Today (sun) | `<circle cx="12" cy="12" r="4"/><path d="M12 2.5v2.2M12 19.3v2.2M2.5 12h2.2M19.3 12h2.2M5.3 5.3l1.6 1.6M17.1 17.1l1.6 1.6M5.3 18.7l1.6-1.6M17.1 6.9l1.6-1.6"/>` |
| Calendar | `<rect x="3.5" y="5" width="17" height="15.5" rx="3"/><path d="M3.5 10h17M8.5 3v4M15.5 3v4"/>` |
| Progress | `<path d="M3.5 16l5-5.5 4 3.5 8-8.5"/><path d="M3.5 20.5h17"/>` |
| Settings (sliders) | `<path d="M4 7h9.5M18.5 7H20M4 17h3.5M12.5 17H20"/><circle cx="16" cy="7" r="2.5"/><circle cx="10" cy="17" r="2.5"/>` |
| Plus / minus | `<path d="M12 5v14M5 12h14"/>` / `<path d="M5 12h14"/>` |
| Check | `<path d="M5 12.5l4.5 4.5L19 7.5"/>` |
| Chevron left / right | `<path d="M15 5l-7 7 7 7"/>` / `<path d="M9 5l7 7-7 7"/>` |
| Close | `<path d="M6 6l12 12M18 6L6 18"/>` |
| Drag handle | `<path d="M5 8.5h14M5 15.5h14"/>` |
| Share (install) | `<path d="M12 3.5v11M8 7.5l4-4 4 4"/><path d="M6.5 11H6a1.5 1.5 0 0 0-1.5 1.5v6A1.5 1.5 0 0 0 6 20h12a1.5 1.5 0 0 0 1.5-1.5v-6A1.5 1.5 0 0 0 18 11h-.5"/>` |
| Add to Home Screen | `<rect x="4" y="4" width="16" height="16" rx="4"/><path d="M12 8.5v7M8.5 12h7"/>` |

The app icon is in `assets/icons` (porcelain, with "75" in Cormorant Garamond as outlines and a matcha bar).

## 7. Screens

The copy below is exact. Sample values come from the sample data.

### 01 Install from Safari (`01-install.png`)
- Shown only in iOS Safari when the app isn't installed (`PWA-IOS.md` §1). Centered column, no tab bar.
- Content, top to bottom:
  - App icon at 96 (radius 24, porcelain, card-border).
  - "Seventy-Five" in Cormorant italic 40.
  - "Add it to your Home Screen so it opens full screen, like an app." (17, latte, max 290 wide).
  - A porcelain card of three numbered steps, each with an icon on the right:
    1. "Tap ••• next to the address bar, then **Share**"
    2. "Scroll down and tap **Add to Home Screen**"
    3. "Leave **Open as Web App** on and tap **Add**"
  - Footnote (15, latte): "Then open Seventy-Five from your Home Screen. Your habits and weigh-ins are saved in the installed app, on this iPhone."

### 02 Set your dates (`02-setup.png`)
- Small italic "Seventy-Five" label (21, latte), then the title "Set your dates".
- Card:
  - Rows: "Start" / "Tue, Nov 10, 2026" and "End" / "Sat, Jan 23, 2027" (bold).
  - Chips: "30 days", "60 days", "75 days", "90 days".
  - A month calendar with previous and next buttons:
    - Days before the start are disabled.
    - Days from the start up to the day before the end sit on a matcha-pale band.
    - The end day is an espresso circle with porcelain text.
    - Tapping a day makes it the end date.
- Under the card: "{75} days. Tap a date to end on a different day." Then the primary button "Start", pinned 34 above the bottom.
- Tapping the Start row switches the calendar to choosing the start date (same component).

### 03 Morning weigh-in (`03-weigh-in.png`)
- A sheet over a dimmed Today.
- Content, top to bottom:
  - Date "Tuesday, December 1" (15, latte).
  - Title "Morning weigh-in" (34).
  - A row: "−" button (52 circle, oat-soft), the value "147.8" (84 Cormorant) with "lb" (20, latte), and a "+" button.
  - The ruler.
  - "−0.4 lb since yesterday" (15, latte).
  - A flexible gap, then the primary button "Save" and the text button "Skip today".
- The input is `inputmode="decimal"`, right-aligned, 176 wide.

### 04 Today (`04-today.png`) and 05 Today, all done (`05-today-complete.png`)
- Header row (44): "Tuesday, December 1" (15, latte) on the left; the settings icon button on the right.
- Countdown: "53" (112) with "days to go" (28 italic) baseline-aligned to its right. Under it, 14 below, a row with "Day 22 of 75" on the left and "Ends Sat, Jan 23" on the right (15, latte).
- Day strip, 12 below.
- Checklist card, 20 below:
  - Header row: "Today" (25), "3 of 8 done" and the + icon button.
  - Rows in habit order. Weigh myself shows "147.8 lb" on the right once logged. Water uses the ring and stepper. Non-daily habits show their schedule tag ("Tue, Thu").
- When everything is done, "Day 22 of 75" becomes a check icon plus "Day 22 complete" in matcha-deep 500, and today's tick turns matcha.
- The floating tab bar, with Today active.

### 06 Calendar (`06-calendar.png`)
- Header: "Calendar" (34) on the left and "Day 22 of 75" (15, latte) on the right.
- Below it: "53" (60) with "days left" (22 italic). On the right, "19 complete" (with a 10 matcha dot) above "2 missed" (with a 10 oat dot, latte text).
- Weekday letters S M T W T F S (13, latte), with a 34-wide left column for month names (Cormorant italic 17, latte), placed on the first row and on each row that contains the 1st of a month.
- An 11-row grid for the sample (44 per row).
- Legend: "Complete", "Missed", "Today", "End".
- Tab bar with Calendar active.

### 07 Day detail (`07-day-detail.png`)
- A sheet over the dimmed Calendar.
- Top row: "Thursday, November 26" (15, latte) with a close button (30 oat-soft circle in a 44 target).
- "Day 17" (36) with the status pill on the right: "Missed" in an oat pill, or "Complete" in a matcha pill, 13 / 500 espresso.
- "6 of 8 done" (15, latte).
- A weight row on linen (radius 16, 52 tall): "Morning weight" on the left, and "149.1" (24 Cormorant) plus "lb" on the right.
- The habit rows for that day (46 tall, same states as Today).

### 08 Progress (`08-progress.png`, `08b-progress-7-days.png`)
- Header: "Progress" (34) on the left and "Morning weight" (15, latte) on the right.
- The value row: "147.8" (72) with "lb" (18, latte) on the left, and on the right the segmented control "7 days" | "All".
- The change line: "−4.6 lb since Nov 10" or "−1.2 lb in the last 7 days".
- The chart (350 × 200), then the legend: "Daily weigh-in" (dot) and "7-day average" (line).
- A stats card with three columns: "Start" 152.4, "Lowest" 147.8, "7-day avg" 148.8 (labels 13 latte, values Cormorant 26).
- "Recent" (22), then rows of three columns:
  - "Tue, Dec 1"
  - "147.8 lb" (tabular)
  - "−0.4" (right-aligned, latte)
- Tab bar with Progress active.

### 09 Settings (`09-settings.png`)
- Back link "‹ Today", then the title "Settings".
- Groups, each under a section label:
  - "Challenge (75 days)": Start date, End date (values in latte, with chevrons).
  - "Habits": Edit habits, "7 daily, 4 custom".
  - "Morning weigh-in": "Ask when I first open the app" with a switch, and "Units" with lb | kg.
  - "Data": Export as CSV, Back up data, Restore from backup, Start a new challenge.
- The footnote (13, latte).
- No tab bar on pushed screens.

### 10 Habits (`10-habits.png`)
- Back link "‹ Settings" with an espresso + button on the right, then the title "Habits".
- Groups:
  - "Every day": 7 rows (44 tall). Summaries: "Morning prompt" for Weigh myself, "Count to 8" for water.
  - "Custom": "Tue, Thu", "Weekly, Sun", "Every 3 days, optional", "Once, Dec 4, optional".
- Every row ends with a drag handle.

### 11 New habit (`11-new-habit.png`, `11b-new-habit-once.png`, `11c-new-habit-every-few-days.png`, `11d-new-habit-count.png`)
- A sheet over the dimmed Habits.
- Header grid: "Cancel" (latte), "New habit" (22 Cormorant), "Add" (espresso 600).
- "Name": a 48 input on linen with a hairline border and radius 14.
- "Track as": "Check off" | "Count". Count adds a "Target per day" row with a stepper.
- "Repeat": chips "Once", "Daily", "Weekly", "Specific days", "Every few days" (they wrap onto 2 lines). Under the chips is the sub-control:
  - Once: a "Date" row with a chevron.
  - Daily: "Every day until Sat, Jan 23".
  - Weekly and Specific days: seven 44 weekday circles.
  - Every few days: "Every" with a stepper showing "3 days".
- Below a divider: the switch "Counts toward a complete day", then the preview line ("First: today, Tue, Dec 1").

## 8. States to design in the same language

Before start, final day, finished summary, empty Progress, optional habits on Today, edit habit (Save, and "Delete habit" as an espresso text button at the bottom), the confirmation sheets, the restore error, and the date picker sheet opened from Settings. The behavior for each is in `SPEC.md` §7. Use only the existing components and tokens.

## 9. Motion

- Check: the fill and check scale in over 150 ms; the line-through fades in.
- Ring: the arc length animates over 200 ms.
- Sheets: slide up over 280 ms (`cubic-bezier(.2,.8,.2,1)`) while the scrim fades. Closing reverses it.
- Pushed screens slide in from the right over 280 ms. Tab switches are instant.
- Pressed states: a slightly darker fill, or 0.7 opacity, while touching.
- Under `prefers-reduced-motion`: no slides; fades of 100 ms or less.

## 10. Accessibility

- Use real buttons and links; `aria-pressed` on habit rows and segments; `role="switch"` with `aria-checked` on switches.
- Icon-only buttons need labels: "Settings", "Add habit", "Remove a cup", "Add a cup", "Close", "Previous month", "Next month", "Decrease by 0.1 pound".
- Calendar cells read like "Nov 26, missed". The chart is `role="img"` with a one-line summary, and the Recent list carries the actual numbers.
- Visible focus for keyboard users. The layout must survive 120% text zoom without overlapping.
