# Seventy-Five (built)

The app is built in `app/` and passes the acceptance checklist in `docs/SPEC.md` §9 in a desktop browser (Playwright at 390 × 844, plus an offline reload against the production build). It still needs two things only you can do: a **deploy to an HTTPS host** and a **test on your iPhone**. See `docs/PWA-IOS.md` §10–11 and `docs/DECISIONS.md`. Run it locally with the commands in `app/README.md`.

---

# Seventy-Five, ready for Claude Code

This folder has everything Claude Code needs to build your habit tracker as an iPhone app (a PWA): the build brief, the full spec, the design, fonts, app icons and sample data.

## How to use it

1. Unzip it somewhere easy to find, for example your Documents folder.
2. Open Terminal and go into the folder: `cd ~/Documents/seventy-five`
3. Start Claude Code: `claude`
4. Tell it: **Read CLAUDE.md and build the app.**
5. Claude Code works through the build plan and checks in with you along the way. At the end it helps you put the app online on a free host and gives you a link.
6. On your iPhone, open that link in Safari. Tap ••• next to the address bar, then Share, then Add to Home Screen. Keep "Open as Web App" on and tap Add.

## What's inside

| Path | What it is |
|---|---|
| `CLAUDE.md` | The build brief Claude Code reads first |
| `docs/SPEC.md` | What the app does: features, rules, data, acceptance checklist |
| `docs/DESIGN.md` | The Linen & Matcha design language and every screen |
| `docs/PWA-IOS.md` | iPhone install, offline and deployment notes |
| `design/screenshots/` | Pictures of every screen (start with `00-overview.png`) |
| `design/mockups/index.html` | Clickable mockups; open it in any browser |
| `design/tokens.css`, `design/tokens.json` | Colors, type sizes, spacing |
| `design/sample-data.json` | Example data that recreates the screenshots |
| `assets/fonts/`, `assets/icons/` | Self-hosted fonts and app icons |

## Changing things later

Tell Claude Code what you want, for example a different habit list, colors or app name, and ask it to update the spec too, so the docs stay the single source of truth. "Seventy-Five" is a placeholder name.

Your mockup canvas is also online (private to you): https://claude.ai/artifact/4yhpEHZww7R1kGSJZNaF6V
