# Seventy-Five: the app

Vite + React + TypeScript. Everything is stored in IndexedDB (Dexie) on the phone. No backend.

```bash
npm install
npm run dev        # http://localhost:5173  (add ?today=2026-12-01&safe=47 to match the screenshots)
npm test           # unit tests for dates, schedule, status, weight, CSV
npm run build      # type-check + production build into dist/ with the service worker
npm run preview    # serve dist/ to test install and offline
```

In a dev build, Settings → *Load sample data* imports `src/dev/sample-data.json`. With `?today=2026-12-01` every screen should match `design/screenshots/`.

Behaviour: `../docs/SPEC.md`. Look: `../docs/DESIGN.md`. Platform notes: `../docs/PWA-IOS.md`. Choices made along the way: `../docs/DECISIONS.md`.

## Layout

| Path | What |
|---|---|
| `src/lib/` | Dates, schedule and status rules, weight maths, CSV, Dexie schema and actions |
| `src/screens/` | Today, Calendar, Progress, Settings, Habits, Setup, Install |
| `src/sheets/` | Weigh-in, Day detail, Habit, Date picker, Confirm |
| `src/components/` | Tab bar, day strip, chart, ruler, controls, bottom sheet |
| `src/styles/` | `tokens.css` (from the design), `fonts.css`, `app.css` |
| `public/` | Fonts and icons |
