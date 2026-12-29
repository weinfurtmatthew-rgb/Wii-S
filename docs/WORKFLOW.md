# How every change is made

Your rule (2026-12-15): every change runs through five agents. Your addition (2026-12-24): a sixth, **experience**, audits how it is to use. Your addition (2026-12-27): a seventh, **designer**, designs anything you can see before it is built and checks it afterwards. Nothing ships until the reviewer passes it with no findings.

| Step | Agent | Job | Writes code? |
|---|---|---|---|
| 1 | **decoder** | Turns your request into a detailed plan: what you asked, in your words; what it means on each screen (top, bottom, workbench); every file to touch; the exact behaviour, states and edge cases; acceptance checks the other agents test against; open questions for you; every visual value that would be new (a proposal for you) | No |
| 1b | **designer** | Only for changes you can see. Before the build: draws it (mock pictures, measurements, states, every new value as Proposed). After the build, alongside steps 3 to 5: checks the screenshots match, and finds the same fault elsewhere | Mocks only |
| 2 | **builder** | Builds exactly the plan, in its own worktree: app, workbench and docs, with tests and screenshots | Yes |
| 3 | **tester** | Tests everything the builder built against every acceptance check in the plan: full unit and screenshot suite, lint on all modules, the release build, the workbench in a real browser. Writes the missing tests | Tests only |
| 4 | **breaker** | Tries to break it: odd input, fast and repeated presses, pressing during animations, both screens at once, no permission, no network, rotation and process death, empty and huge libraries, secrets leaking. Every break comes with the steps to repeat it | Failing tests only |
| 5 | **experience** | Audits it as a player would meet it: journeys, button presses, orientation, feedback, dead ends, wording, empty and error states. Runs alongside steps 3 and 4; its faults go to the builder, and anything that changes behaviour or a look goes to you. Also audits the whole app on request | No |
| 6 | **reviewer** | The strictest check there is, design and backend: every pixel against DESIGN.md and the plan in light and dark on both screens, every line of code for correctness, threading, lifecycle, security, performance, accessibility, naming and dead code. Also measures against cited online sources (Android and Compose docs, Material 3, WCAG, comparable console interfaces). Passes only with zero findings, and always gives feedback: what works, what could be better, and approved values worth revisiting | No |

## The loop

1. The lead (the main session) gives your request to the **decoder**. If the plan has questions only you can answer, the lead asks you before anything is built.
2. For a change you can see, the **designer** designs it, and the lead shows you the pictures and asks anything that is yours to decide. The **builder** builds the plan and the design.
3. The **tester**, the **breaker**, **experience** and, for a change you can see, the **designer** run on the builder's work, in parallel.
4. Anything they find goes back to the **builder**. Steps 2 and 3 repeat until the tester and breaker report nothing and experience and the designer have no fault left to fix.
5. The **reviewer** checks the result. Any finding at all sends it back to step 2.
6. Only a reviewer pass ("PASS, zero findings") is merged, pushed and sent to you, together with the reviewer's feedback. Suggestions in the feedback are yours to decide; nothing in it changes without you.
7. If the loop goes three rounds without a pass and only small findings are left, the lead keeps going until the reviewer passes it (your answer, 2026-12-23). If a finding is serious, keeps coming back or needs your decision, the lead stops and tells you what is stuck instead of going round again.

## How well the tester and breaker catch faults

The tester and breaker ran on a lighter model from 2026-12-23 to 2026-12-24. Your answer, 2026-12-23: if their results drop by 5 to 10%, the lead switches them back without asking.

- **Measure**: of the app faults found before a version ships, the share that the tester or breaker found. Faults only the reviewer found count as missed. Design and docs mismatches, code style and workbench-only findings don't count.
- **Before the switch**: design polish round 1 (0.8.5), up to its fourth review: about 16 of 27, or 59%. A rough figure, since some of those faults were added after their last check.
- **Switch back** (to the model they had before, in `.claude/agents`) when the share for a version is 54% or lower, or at once if they miss a serious fault or report something as tested that wasn't. The lead tells you when it happens.
- The lead adds one line per version here.

| Version | Found by tester or breaker | Only by the reviewer | Share |
|---|---|---|---|
| 0.8.5, before the switch | 16 | 11 | 59% |
| 0.8.5, after the switch | 1 | 0 | too few to judge |
| 0.8.6 | about 30 | about 28 | 52% |
| 0.8.7 (Continue playing) | counts not comparable: one feature | 5 breaker, 2 tester, 7 audit, 9 review | - |
| 0.8.8 (round 3) | about 15 | about 40 | about 27%, see below |
| 0.9.0 (the new look) | about 30 | about 20 | about 60%, a rough count |
| 0.9.1 (pill morph, white drawings) | about 11 | about 18 | about 38%, a rough count |

2026-12-24: 0.8.6 came out at about 52% (a rough count), below the 54% line, so the tester and breaker are back on their earlier model.

2026-12-27: 0.8.8 was about 27% (a rough count over eight reviews). The tester and breaker were already on their earlier model.

## What no agent may do

- Approve a design value: every new or changed visual value goes in DESIGN.md as **Proposed** until you answer. The reviewer checks it is listed; it never decides it.
- Ask you directly: agents put questions in their report and the lead asks you.
- Set `canFocus = true` (only ever `false`), run `./gradlew --stop`, push, or put model names in code or commits.
- Log, back up or send the RetroAchievements or SteamGridDB keys anywhere but their own sites, or keep a Wi-Fi password.

## Shared facts for every agent

- Wii-S is a dual-screen Android launcher for the AYN Thor: top screen 833 × 468 dp, controller-driven; bottom screen 538 × 468 dp, touch only (its window never takes focus or Android's keyboard). Kotlin 2.2, Compose, minSdk 33, targetSdk 35.
- Anything the user would see, hear or feel: read `.claude/skills/wiis-design/SKILL.md` first (designing, reviewing and writing the interface).
- Specs: docs/BLUEPRINT.md (intent), docs/DESIGN.md (tokens and the decision register), docs/SETTINGS.md (Settings). The workbench is design/workbench.html and mirrors the app.
- Build flags on the shared machine: `-Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --console=plain`. If the Gradle daemon is killed for memory, run again.
- Full check: `./gradlew testDebugUnitTest :app:lintDebug :emulator:lintDebug :core:designsystem:lintDebug :core:system:lintDebug :app:assembleRelease -Pscreenshots -ProbolectricRepo=https://maven-central.storage-download.googleapis.com/maven2/ -PwiisFonts=/opt/wiis-fonts` plus the flags. Screenshots land in app/build/screenshots at 2×.
- The workbench is checked with Playwright (`require('playwright')`, `chromium.launch()` with no options): screenshots of each state and mid-animation frames, and no console or page errors.
