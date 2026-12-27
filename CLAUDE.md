# Wii-S

A dual-screen Android launcher for the AYN Thor. Read docs/WORKFLOW.md before any change.

- **Every change runs through seven agents** (.claude/agents): decoder → designer → builder → tester + breaker + experience + designer → reviewer (the designer only for changes a person would see), looping until the reviewer passes it with zero findings. The lead session asks the user any questions the decoder raises and never ships without a reviewer pass. Details: docs/WORKFLOW.md.
- **The user decides every visual value.** New or changed values go in docs/DESIGN.md as Proposed; nothing is approved without the user.
- Never set `canFocus = true` (only ever false). Never run `./gradlew --stop`.
- The RetroAchievements and SteamGridDB keys live only in the `wiis_secrets` prefs, are never backed up or logged, and go only to their own sites.
- No model names in code, commits or docs.
