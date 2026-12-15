# Seventy-Five: build brief for Claude Code

You're building **Seventy-Five**, an iPhone-first Progressive Web App for a 75-day habit challenge based on 75 Hard, using the owner's own habits. The design is finished and approved. Your job:
- build it faithfully
- make it install from Safari and work fully offline
- help the owner deploy it

## Read first, in this order

1. `docs/SPEC.md`: what the app does (features, rules, data model, edge states, acceptance checklist).
2. `docs/DESIGN.md`: the design language and every screen, with exact tokens and copy.
3. `docs/PWA-IOS.md`: iPhone and PWA requirements, icons, service worker, testing, deploy.
4. `design/screenshots/`: the approved look. `00-overview.png` shows every screen.
5. `design/mockup-source/*.dc.html`: the mockup markup, with exact sizes, colors and spacing as inline styles. Read it when a screenshot leaves a measurement unclear. `design/mockups/index.html` opens the same mockups in a browser so you can click through them. `design/README.md` explains the format.

## Non-negotiables

- **Match the screenshots**: palette, fonts, spacing, radii and copy. Use only the tokens in `design/tokens.css`. If something isn't covered, extend the existing components rather than inventing a new style.
- **No coaching or motivational copy** anywhere: no quotes, streak nags, confetti or "great job". Labels and numbers only. The owner chose this.
- **Local only**: everything lives in IndexedDB on the phone. No accounts, backend, analytics, trackers or push notifications.
- **Offline**: works fully offline after the first load, and installs from Safari with Add to Home Screen.
- **Dates**: local calendar days stored as `YYYY-MM-DD` strings. Never `new Date('YYYY-MM-DD')`, which parses as UTC and shifts the day in US time zones. All day math goes through one small date-key helper (`SPEC.md` §6.1).
- **Accessibility**: touch targets ≥ 44 pt, AA text contrast (the tokens already pass), safe areas, and `prefers-reduced-motion`.
- **Ask the owner first** before any of these:
  - adding a backend, accounts or sync
  - notifications or analytics
  - a dependency heavier than the stack below
  - changing the design language or the decisions in `SPEC.md` §2

## Stack

- Vite + React + TypeScript, scaffolded into `app/`.
- `vite-plugin-pwa` (Workbox `generateSW`, `registerType: 'autoUpdate'`) for the manifest and service worker.
- Dexie (IndexedDB) and `dexie-react-hooks` (`useLiveQuery`) for storage and live updates.
- Plain CSS (CSS Modules) on the variables from `design/tokens.css`. No UI kit, no Tailwind, no chart or date libraries: the calendar, chart and ruler are hand-built as in the mockups.
- Vitest for the date, schedule and status logic. A Playwright smoke test at 390 × 844 is a plus.
- Tiny hash routing (`#/today`, `#/calendar`, `#/progress`, `#/settings`, `#/settings/habits`). Sheets are overlays, not routes.

## Setup

Keep this package as the repo root and put the app in `app/`, so nothing here gets overwritten:

```bash
npm create vite@latest app -- --template react-ts
cd app
npm i dexie dexie-react-hooks
npm i -D vite-plugin-pwa vitest
mkdir -p public/fonts public/icons src/styles src/dev
cp ../assets/fonts/*.woff2 public/fonts/
cp ../assets/icons/*.png public/icons/ && cp ../assets/icons/favicon.svg public/
cp ../design/tokens.css src/styles/tokens.css
cp ../design/sample-data.json src/dev/
```

Take the `@font-face` rules from `assets/fonts/fonts.css` (point the URLs at `/fonts/`), and the manifest fields from `assets/manifest.webmanifest`.

## Build plan (commit after each step)

1. **Foundation**: scaffold, fonts, tokens, base layout with safe areas, the floating tab bar, hash routing.
2. **Data and logic**: Dexie schema (`SPEC.md` §5); the date helpers; schedule, versioning and day-status logic (§6); seeding the 7 default habits (§8); the dev sample-data loader. Unit-test every rule in §6, including the daylight-saving change and the turn of a month and of a year.
3. **Today**: countdown, day strip, checklist with check, count and weigh-in rows, and the "Day N complete" state.
4. **Morning weigh-in**: the sheet plus the once-a-day rule (§6.7) and the weight rules (§6.8).
5. **Calendar and Day detail**: ribbons, all cell states, editing past days.
6. **Progress**: chart, 7 days / All, stats, the full history list, editing a weigh-in.
7. **First run**: Install screen (iOS Safari, not installed) → Set your dates → first weigh-in → Today.
8. **Settings and habits**: Settings, the Habits list (reorder, edit, delete), the habit sheet with all five repeat types, start a new challenge, CSV export, JSON backup and restore.
9. **PWA**: manifest, icons, service worker precache, iOS meta tags, offline test (`PWA-IOS.md`).
10. **Polish**: motion and reduced motion, VoiceOver labels, every edge state in `SPEC.md` §7. Then run the acceptance checklist in §9 and fix what fails.

## Dev helpers (dev builds only, never shipped)

- `?today=YYYY-MM-DD` overrides "today". The screenshots use `2026-12-01`.
- Settings → "Load sample data" (shown only when `import.meta.env.DEV`) imports `src/dev/sample-data.json` through the normal restore path. With `?today=2026-12-01`, every screen should match its screenshot.

## Definition of done

- Every item in `SPEC.md` §9 passes, unit tests pass, and `npm run build` finishes without warnings you introduced.
- With sample data and `?today=2026-12-01`, each screen matches its screenshot in layout, type, color and copy.
- Installed on an iPhone from the deployed HTTPS URL, the app opens full screen, works in airplane mode, and keeps its data after a force quit.
- Deployed: ask the owner which host they prefer (`PWA-IOS.md` §11), deploy, and hand over the URL and the install steps.

## When in doubt

Behavior: `SPEC.md`. Looks: the screenshots, then `DESIGN.md`. If they conflict or leave a gap, choose the quieter, simpler option and write the choice down in `docs/DECISIONS.md`. Ask the owner only when the choice is expensive to undo.
