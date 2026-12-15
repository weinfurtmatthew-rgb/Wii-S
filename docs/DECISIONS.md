# Decisions

Choices made while building where `SPEC.md`, `DESIGN.md` and the screenshots were silent or needed a call. Each is cheap to change.

## Build

- **Plain global CSS, one file (`app/src/styles/app.css`)** on the token variables, instead of one CSS Module per component. Class names are short and prefixed by area (`.habit`, `.cal-*`, `.mcal-*`, `.sheet`). Easier to compare against the mockups; no new dependency either way.
- **Toolchain** is whatever `npm create vite@latest` gave on the build date: Vite 8, React 19, TypeScript 7, Vitest 5, `vite-plugin-pwa` 2. `npm audit` reports moderate advisories in `glob`/`minimatch` pulled in by `workbox-build`. They only run at build time and are not shipped to the phone.
- **Unit tests** are in `app/src/lib/logic.test.ts` (dates, DST, every recurrence, versioning, status, 7-day average, CSV, kg). They also run the acceptance numbers against `sample-data.json`.
- **Dev helpers**: `?today=YYYY-MM-DD`, `?screen=install`, and `?safe=47` (fakes the iPhone status-bar inset so screens line up with the screenshots on a desktop browser). All dev-only.

## Behaviour

- **Start a new challenge** ends the old challenge when you press *Start* on the date screen, not when you confirm the sheet. If the app is closed in between, you land back on Today with nothing lost. The date screen shows a quiet *Cancel* in this mode only.
- **Changing the start date in Settings** moves the first version of any habit that began on the old start date, so habits don't vanish from the days that moved into range. If the new start is after the end date, the end date moves to match.
- **Moving the start date on the Set your dates screen** keeps the challenge length.
- **Editing a habit that repeats every N days** keeps its original first day when N is unchanged, so editing the name doesn't shift the rhythm.
- **Weekly** defaults to today's weekday. **Specific days** starts empty (Add is disabled until one is picked), as the checklist requires.
- **The weigh-in habit** shows only Name and "Counts toward a complete day" in its sheet (its type and repeat can't change).
- **Weigh-in sheet for another date** (from Progress or Day detail) says *Cancel* instead of *Skip today*. Dismissing today's sheet by scrim, swipe or Escape counts as *Skip today* only when today has no weigh-in yet.
- **CSV weight** is in the unit currently chosen in Settings; the `unit` column says which.
- **Finished state** summary shows complete, missed, first and last weigh-in and the change.
- **Singular wording**: "1 day to go", "1 day to start".
- **Calendar**: a complete day that is also today or the end date shows as a green day (today still taps through to Today). The end ring and the today ring show only while those days aren't complete. Complete numerals use weight 600 because that is how the screenshots render, although the mockup markup says 500.
- **Reordering habits** is by dragging the handle. There is no keyboard or VoiceOver alternative yet.
- **Deploying** is not done yet; see `README.md`.
