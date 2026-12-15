# Seventy-Five: product spec

Version 1, December 2026. This is the source of truth for behavior. `DESIGN.md` covers how it looks; `PWA-IOS.md` covers the platform.

## 1. Summary

Seventy-Five is a personal habit tracker for a 75-day challenge inspired by 75 Hard. Every day the owner ticks off a fixed list of habits (plus any custom ones), logs a morning weight, and watches a countdown to an end date they chose. A calendar shows every fully completed day in green, and a progress tab charts the weight trend.

It is an iPhone web app (PWA). It is installed from Safari, works offline, and keeps all data on the phone. There is no account and no server.

## 2. Decisions already made

Made by the owner (do not change without asking):

| Topic | Decision |
|---|---|
| Daily habits | Weigh myself, 30 min exercise, 5 min stretch, 8 cups of water, Clean meals, 1 hour walking, 10+ pages of a book |
| Custom habits | Yes, with repeat options: once, daily, weekly, specific days, every few days |
| Missed day | The day is marked missed and the challenge keeps going. No reset to Day 1. The end date never moves by itself. |
| End date | The owner picks it. Default: 75 days from the start date. |
| Weight | Asked every morning, the first time the app is opened that day. Weight trend chart. |
| Reminders | None. No push notifications. |
| Tone | No coaching or motivational messages anywhere. Labels and numbers only. |
| Look | Modern, minimal, vintage serif, "clean girl" aesthetic (see `DESIGN.md`) |

Made by the designer (fine to keep; ask before changing):

- Weight defaults to pounds, with a lb/kg switch in Settings.
- The calendar shows the whole challenge on one screen, and consecutive complete days join into ribbons.
- Each habit has a "Counts toward a complete day" switch. Optional habits never block a green day.
- Past days can be edited from the calendar. A forgotten tick shouldn't cost a green day.
- Habit edits apply from today forward, so past days keep their result.
- App name "Seventy-Five" is a placeholder.

## 3. Features

### 3.1 Today (home tab)
- Countdown: days to go until the end date, "Day N of L", and "Ends {Sat, Jan 23}".
- Day strip: one tick per challenge day, colored by status.
- Checklist card "Today": every habit scheduled today. Tapping a check habit toggles it. A count habit (water) has − and + buttons and a progress ring. The weigh-in habit opens the weigh-in sheet. The header shows "N of M done" and a + button that opens New habit.
- When every counting habit is done, "Day N of L" becomes "Day N complete" in green, and today's tick turns green.
- A slider icon (top right) opens Settings.

### 3.2 Morning weigh-in (sheet)
- Opens by itself the first time the app comes to the foreground on a new day (rules in §6.7).
- The value is prefilled with the most recent weight. The −/+ buttons step 0.1, the field can be typed into (decimal keypad), and a ruler below follows the value.
- Shows the change since the previous weigh-in.
- "Save" stores today's weight and ticks Weigh myself. "Skip today" closes it for the rest of the day.

### 3.3 Calendar (tab)
- The whole challenge in one grid, with weeks running Sunday to Saturday. It spans from the week of the start date to the week of the end date, and month names sit in a left column.
- Day states: complete (matcha, joined into ribbons within a week row), missed (oat circle), today (espresso ring), end date (matcha-deep ring), upcoming (plain number).
- Header: days left, "N complete", "N missed", "Day N of L". There is a legend below the grid.
- Tapping a complete or missed past day opens Day detail. Tapping today goes to the Today tab. Upcoming days can't be tapped.

### 3.4 Day detail (sheet)
- Shows the date, "Day N", a "Complete" or "Missed" pill and "N of M done". Below that is the morning weight (tap to edit it) and the habits that were scheduled that day.
- Tapping a habit changes it, the same way as on Today (count habits get the stepper). The pill and the calendar update live.

### 3.5 Progress (tab)
- The current weight (latest weigh-in) and its change.
- Range switch: "7 days" or "All" (the whole challenge so far).
- Chart: daily weigh-ins as dots joined by a thin line, a bold 7-day average line, and the latest point emphasised.
- Stats: Start, Lowest, 7-day avg.
- "Recent": weigh-ins newest first with their day-to-day change. The screen scrolls through all of them. Tapping one edits it in the weigh-in sheet, for that date.

### 3.6 First run
- In iOS Safari, before the app is installed, show the Install screen (see `PWA-IOS.md` §1).
- In the installed app with no data: Set your dates → Start → seed the 7 habits → weigh-in sheet (if the start date is today or earlier) → Today.

### 3.7 Settings (pushed from Today)
- Challenge: Start date, End date (each opens the date picker sheet).
- Habits: "Edit habits", with a summary like "7 daily, 4 custom".
- Morning weigh-in: "Ask when I first open the app" switch, and Units (lb or kg).
- Data: Export as CSV, Back up data, Restore from backup, Start a new challenge. The mockup shows two of these rows; add "Back up data" and "Restore from backup" in the same style, between them.
- Footnote: "Everything is saved on this iPhone. Nothing is sent anywhere."

### 3.8 Habits list and habit sheet
- Habits (pushed from Settings): groups "Every day" and "Custom". Each row shows its schedule summary (§6.3) and a drag handle. Drag to reorder, tap to edit, + to add.
- Habit sheet, in New and Edit modes. Fields:
  - Name
  - Track as: Check off or Count (with "Target per day")
  - Repeat: Once (date), Daily, Weekly (one weekday), Specific days (several weekdays), Every few days (every N days)
  - "Counts toward a complete day"
  - A preview line: "First: today, Tue, Dec 1", "First: Thu, Dec 3", "…, then every Sunday", or "…, then every 3 days". If no weekday is picked: "Pick at least one day".
- New mode: the header buttons are "Cancel" and "Add". Edit mode: title "Edit habit", buttons "Cancel" and "Save", plus a "Delete habit" text button at the bottom that asks for confirmation first.
- The weigh-in habit can be renamed, reordered, set to not count, or deleted, but its type can't change.

## 4. Navigation

- Floating tab bar: Today, Calendar, Progress.
- Pushed screens: Settings (from the Today slider icon) → Habits. Each has a back link at the top left: "‹ Today", "‹ Settings".
- Sheets: Weigh-in, Day detail, Habit editor, Date picker, and confirmations. They close with their buttons, a tap on the scrim, or a swipe down (nice to have).
- Hash routes: `#/today` (default), `#/calendar`, `#/progress`, `#/settings`, `#/settings/habits`. Sheets are not routes.

## 5. Data model

All dates are `DateKey` strings, `YYYY-MM-DD` in the device's local time.

```ts
type DateKey = string; // 'YYYY-MM-DD', local calendar day

interface Settings {
  id: 'app';
  unit: 'lb' | 'kg';
  askWeighIn: boolean;              // auto-open the weigh-in sheet once a day
  weighInDismissedOn: DateKey | null; // set by "Skip today"
}

interface Challenge {
  id: string;
  startDate: DateKey;               // Day 1
  endDate: DateKey;                 // last day, inclusive
  createdAt: string;                // ISO timestamp
  endedAt: string | null;           // set when a new challenge replaces it
}

type Recurrence =
  | { type: 'once'; date: DateKey }
  | { type: 'daily' }
  | { type: 'weekly'; weekday: number }          // 0 = Sunday … 6 = Saturday
  | { type: 'weekdays'; weekdays: number[] }     // "Specific days", sorted, non-empty
  | { type: 'interval'; every: number; anchor: DateKey }; // "Every few days", every >= 2

type HabitKind = 'check' | 'count' | 'weighIn';

interface HabitVersion {
  from: DateKey;                    // this definition applies from this day on
  name: string;
  kind: HabitKind;
  target: number | null;            // count only, e.g. 8
  unit: string | null;              // count only, e.g. 'cups'
  recurrence: Recurrence;
  countsTowardDay: boolean;
}

interface Habit {
  id: string;                       // stable across edits; entries point here
  order: number;                    // display order everywhere
  archivedFrom: DateKey | null;     // deleted: not scheduled on or after this day
  versions: HabitVersion[];         // sorted by `from`; versions[0].from = first day it applies
}

interface Entry {                   // one per habit per day, only when something was recorded
  habitId: string;
  date: DateKey;
  done?: boolean;                   // check habits
  count?: number;                   // count habits, 0…target
  updatedAt: string;
}

interface WeighIn {                 // one per day
  date: DateKey;
  value: number;                    // as entered, rounded to 0.1
  unit: 'lb' | 'kg';                // unit it was entered in
  createdAt: string;
}
```

Dexie schema:

```ts
db.version(1).stores({
  settings: 'id',
  challenges: 'id, startDate',
  habits: 'id, order',
  entries: '[habitId+date], date',
  weighIns: 'date',
});
```

Ids come from `crypto.randomUUID()`. The backup file has the same shape as `design/sample-data.json`: `{ format: 'seventy-five-backup', version: 1, exportedAt, settings, challenges, habits, entries, weighIns }`.

## 6. Rules

### 6.1 Dates
- `today` is the device's local date. Recompute it on launch, on `visibilitychange` to visible, and with a timer set for the next local midnight while the app is open.
- `diffDays(a, b)` = `(Date.UTC(b) − Date.UTC(a)) / 86 400 000`, built from the year, month and day parts. This stays correct across daylight-saving changes. Never parse a DateKey with `new Date('YYYY-MM-DD')`, which reads it as UTC.
- Weekday numbers: 0 = Sunday … 6 = Saturday. Calendar weeks start on Sunday.
- Dev builds accept `?today=YYYY-MM-DD` to fake the date.

### 6.2 Challenge
- There is one active challenge (`endedAt === null`). L = `diffDays(start, end) + 1`, Day N = `diffDays(start, today) + 1`, days to go = `diffDays(today, end)`.
- Phases: before (today < start), active (start ≤ today ≤ end), finished (today > end).
- The end date is picked by the owner and must be ≥ the start date. Quick picks of 30, 60, 75 and 90 days set end = start + n − 1. The default is 75 days.
- The start date defaults to today and may be in the past. Both dates can be changed later in Settings.
- Missed days never move the start or the end date.

### 6.3 Schedule
A habit is scheduled on day d when all of these are true:
1. d is within the active challenge.
2. It has a version with `from ≤ d`. Use the latest such version.
3. `archivedFrom` is null or d < `archivedFrom`.
4. That version's recurrence matches d:
   - `once`: d = date
   - `daily`: always
   - `weekly`: weekday(d) = weekday
   - `weekdays`: weekday(d) is in the list
   - `interval`: `diffDays(anchor, d) ≥ 0` and `diffDays(anchor, d) % every === 0`. The anchor is the first day it applies (shown as "First: …").

Edits and deletes:
- New habit: one version with `from = today`. If the challenge hasn't started, use the start date.
- Edit: if the latest version's `from` is today, update it in place. Otherwise append a new version with `from = today`. Past days keep the definition they had.
- Delete: set `archivedFrom = today`. The habit disappears from today on, and past days still list it. If it was created today and has no entries, remove it completely.

Schedule summary text, used in the Habits list and as tags on Today:
- `daily`: no text. Count habits show "Count to 8"; the weigh-in shows "Morning prompt".
- `weekdays`: short day names in week order, such as "Tue, Thu".
- `weekly`: "Weekly, Sun".
- `interval`: "Every 3 days".
- `once`: "Once, Dec 4".
- In the Habits list, add ", optional" when the habit doesn't count. On Today, the tag shows the summary only. Daily habits have no tag.

### 6.4 When a habit is done
- `check`: the entry has `done === true`.
- `count`: the entry has `count ≥ target`. The count stays between 0 and target; + is disabled at the target and − at 0.
- `weighIn`: a WeighIn exists for that day.

### 6.5 Day status
- outside: before the start or after the end
- upcoming: after today
- complete: every scheduled habit with `countsTowardDay` is done. A day with no counting habits counts as complete.
- missed: before today and not complete
- in progress: today and not complete

### 6.6 Counts on screen
- "N of M done" (Today and Day detail): M = scheduled habits that count, N = the done ones among them.
- Optional habits (not counting) are listed below the counting ones under a small "Optional" label and never change N, M or the day status.
- The Calendar header shows complete days so far, missed days so far, and days to go.

### 6.7 Morning weigh-in prompt
Open the weigh-in sheet on launch or on return to the foreground when all of these are true:
- `askWeighIn` is on
- the challenge is active
- there is no WeighIn for today
- `weighInDismissedOn ≠ today`
- no other sheet is open

Then:
- "Save" upserts today's WeighIn, and Weigh myself becomes done.
- "Skip today", a scrim tap or a swipe down sets `weighInDismissedOn = today`.
- Tapping the Weigh myself row always opens the sheet, to add or edit today's weight.
- Before the start and after the end, the sheet never opens by itself, but weights can still be added from Progress.

### 6.8 Weight values
- Stored as entered (`value`, `unit`). Shown in the unit chosen in Settings: kg = lb × 0.45359237, rounded to 0.1 for display.
- Valid range: 50–700 lb or 23–318 kg. "Save" is disabled when the field is empty or out of range.
- Prefill: the most recent weigh-in, converted to the current unit. With none, the field starts empty with the keypad open, and the ruler centres on 150 lb or 68 kg.
- Change line: value minus the most recent earlier weigh-in. Use "−0.4 lb since yesterday" when that weigh-in was yesterday, otherwise "−0.4 lb since Sat, Nov 28". Hide the line when there's no earlier weigh-in. Use the real minus sign (−, U+2212) and "+" for gains, and say "No change" for zero.
- The stepper moves by 0.1 in the display unit.

### 6.9 Progress math
- It covers weigh-ins between the challenge start and today.
- Current: the latest weigh-in. Start: the first weigh-in. Lowest: the minimum.
- Change for the range: the last value in the range minus the first. The text is "−4.6 lb since Nov 10" for All (the date of the first weigh-in) and "−1.2 lb in the last 7 days" for 7 days.
- 7 days means the dates today − 6 through today.
- The 7-day average line has one point per weigh-in date d: the mean of the weigh-ins in [d − 6, d]. The "7-day avg" stat is the same mean for today.
- Y axis: step 2 lb (or kg) when the spread of values is over 3, otherwise step 1. Pad by 0.3, round the bounds out to the step, and label the inner ticks only.
- X labels: for All, every 7th weigh-in date ("Nov 17"); for 7 days, weekday initials.

### 6.10 Export, backup, restore
- Export as CSV: one row per day from the start to min(today, end). The columns are `date, day, status, weight, unit`, then one column per habit in display order, using current names.
  - Check and weigh-in habits get `1` or `0`; count habits get the count.
  - A habit not scheduled that day gets an empty cell.
  - Quote fields that contain commas or quotes.
  - Filename: `seventy-five-YYYY-MM-DD.csv`.
- Back up data: the JSON shown in §5, named `seventy-five-backup-YYYY-MM-DD.json`.
- Delivery: use `navigator.share({ files })` when `navigator.canShare({ files })` is true (on iPhone this opens the share sheet with "Save to Files"). Otherwise fall back to an `<a download>` link.
- Restore from backup:
  1. Pick a file with a file input (`accept="application/json,.json"`).
  2. Check `format` and `version`.
  3. Confirm with "Replace all data on this iPhone?"
  4. Replace every table in one transaction.
  - A bad file shows "That file isn't a Seventy-Five backup." under the row.

### 6.11 Start a new challenge
- A confirmation sheet with the title "Start a new challenge?", the text "Your past days and weights stay saved.", and the buttons "Start new challenge" and "Cancel".
- On confirm: set `endedAt` on the current challenge, then open Set your dates with today as the start date.
- Habits are global, so they carry over. Old challenges are not browsable in v1; their data stays and is included in backups.

## 7. Edge states (not in the mockups; design them in the same language)

- **Before the start:**
  - Countdown numeral = days until the start, with "days to start" in italic.
  - The line below reads "Day 1 is Tue, Nov 10".
  - The strip shows all days as upcoming.
  - The card lists the habits as plain rows without checkboxes, titled "Starts Tue, Nov 10".
- **Final day:** show "Final day" in the hero position (Cormorant italic, 56px) and "Day 75 of 75" below it.
- **Finished:**
  - Hero: number of complete days, with "of 75 days complete" in italic.
  - The full strip.
  - A summary card: complete count, missed count, first and last weight with the change.
  - A primary button: "Start a new challenge".
  - No checklist and no weigh-in prompt. Calendar and Progress stay available.
- **No weigh-ins yet (Progress):** "No weigh-ins yet" in secondary text, and a primary button "Add today's weight".
- **One weigh-in:** a single dot, with no average line and no change line.
- **Optional habits today:** listed after the counting ones under a small "Optional" label, with the same row style.
- **A count habit at its target:** the ring becomes the green check, the label is struck through, and + is disabled.
- **Long habit names:** one line with an ellipsis in rows. The full name shows in the sheet.
- **Long challenges** (over about 120 days): strip ticks shrink to 1px. The calendar grid scrolls.
- **Midnight while the app is open:** Today moves to the new day, and yesterday settles as complete or missed.
- **Two sheets competing at launch:** the weigh-in waits until the other sheet closes.

## 8. Defaults

- On the first Start, seed 7 habits, all daily and counting, with `from` = the start date, in this order:
  1. Weigh myself (weighIn)
  2. 30 min exercise (check)
  3. 5 min stretch (check)
  4. 8 cups of water (count, target 8, unit "cups")
  5. Clean meals (check)
  6. 1 hour walking (check)
  7. 10+ pages of a book (check)
- Settings: unit lb, askWeighIn on, weighInDismissedOn null.
- No custom habits. Pilates, Meal prep, Hair mask and Book dentist exist only in the sample data.

## 9. Acceptance checklist

Load `design/sample-data.json` in a dev build with `?today=2026-12-01`, then check each of these.

**Today**
- Shows "Tuesday, December 1", 53 days to go, "Day 22 of 75", "Ends Sat, Jan 23" and "3 of 8 done".
- Water shows 5/8 and Weigh myself shows 147.8 lb.
- Pilates is tagged "Tue, Thu". Hair mask and Book dentist are not listed.
- Ticking the other four and bringing water to 8 shows "Day 22 complete" and "8 of 8 done", and turns today's tick green.

**Calendar**
- Shows 53 days left, 19 complete and 2 missed (Nov 18 and Nov 26), with the end ring on Jan 23 and month labels Nov, Dec, Jan.
- Once today is complete, Dec 1 joins the Nov 29–30 ribbon.

**Day detail for Nov 26**
- Shows "Day 17", "Missed", "6 of 8 done" and 149.1 lb, with Clean meals and Pilates unticked.
- Ticking both shows "Complete" and updates the calendar.

**Progress**
- All: 147.8 lb, "−4.6 lb since Nov 10", Start 152.4, Lowest 147.8, 7-day avg 148.8.
- Recent:
  - Tue, Dec 1: 147.8 lb, −0.4
  - Mon, Nov 30: 148.2 lb, −0.5
  - Sun, Nov 29: 148.7 lb, −0.3
- 7 days: "−1.2 lb in the last 7 days".

**The next day** (`?today=2026-12-02`)
- The weigh-in sheet opens on launch, prefilled with 147.8.
- Hair mask appears under Optional.
- Dec 1 shows as missed.
- After "Skip today", leaving and coming back doesn't reopen the sheet, Weigh myself stays unticked, and tapping it opens the sheet.

**Settings and habits**
- Switching units to kg shows 67.0 kg wherever 147.8 lb was shown, and the stepper moves by 0.1 kg.
- New habit:
  - Every few days, every 3: "First: today, Tue, Dec 1, then every 3 days"
  - Once (Dec 4): "First: Fri, Dec 4"
  - Specific days with none picked: "Pick at least one day", and Add is disabled
- Set Clean meals to not count: today's M drops by one, and Nov 26 still shows as missed.
- Delete Pilates: it's gone from today on, and Nov 26 still lists it.
- Export as CSV gives a header plus 22 rows. Back up then Restore gives back identical data.

**Fresh install**
- Safari shows the Install screen.
- The installed app opens Set your dates (start today, 75 days). Start → weigh-in sheet → Today with the 7 seeded habits.

**Offline and tests**
- Offline: in airplane mode, launching from the Home Screen loads the app with its data.
- Unit tests cover:
  - `diffDays` across the DST change (2027-03-14) and across New Year
  - every recurrence type
  - versioning and archiving
  - day status, including a day with no counting habits
  - the 7-day average
  - CSV quoting
  - kg conversion and rounding

## 10. Not in v1

Accounts or sync, push reminders, progress photos, dark mode, several challenges at once, browsing past challenges, Apple Health, and widgets.
