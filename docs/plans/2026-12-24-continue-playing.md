# Build plan: Continue playing

## Decisions (they win over the text below)
The owner, 2026-12-24:
- Wii-S **may close an emulator in the background** (for "Start over" and switching where needed): yes.
- Continuing a game goes **straight back**, without the 3D cartridge animation.
- Their test: opening an emulator from its own icon, starting a game, pressing Home and tapping the icon again **also starts over**. So for at least that emulator something outside Wii-S closes it; this change fixes Wii-S's own part and must not claim more.
- They use NetherSX2 for PlayStation games; also RetroArch, Dolphin and DS/3DS emulators.

The owner, 2026-12-24, after testing:
- At large text, when the focused game is open and the hints don't all fit, "X Pin" gives way, so "Select Menu" stays.
- Keep saying "Continue" after the emulator is opened as an app.
- Eden landing on its own menu after being closed is accepted as built.

Lead's choice, 2026-12-24: Eden is brought back with its launcher intent; "Start over" takes two presses.

**Read this first.** Android's source explains the reset for PlayStation (DuckStation), PS2 and 3DS: Wii-S passes "clear the running game" on every A. Switch (Eden) restarts because Eden reloads whenever it is handed the game again. It does **not** explain resets on RetroArch, Dolphin, PPSSPP or melonDS. Their source says today's launch should already return to the running game, yet `docs/plans/2026-12-24-experience-fixes.md` records them as seen. Something on the Thor, or a different emulator build, may be closing the game. Run check 7A before anyone claims this is fixed for those four.

## 1. The request
- "When I leave an emulator or game, there should be a continue playing the puts me back into the emulator. Every time I leave a game to go home and click on the game again it fully resets"
- Recorded in the repo: "going back into a game returns to where it was left, instead of restarting the emulator. Seen with RetroArch, Dolphin, DS/3DS and PlayStation/PSP emulators."

## 2. What it means
- **Top screen:** A on a game that is still open goes back into it. The Jump back in chip reads "Continue playing", the hint reads "A Continue", and the Select menu gains "Start over". Nothing else changes.
- **Bottom screen:** the Play button and the "A Play" hint read "Continue" for an open game.
- **Workbench:** the same labels and menu line, with a mock "a game is open" switch.
- **Backend:** Wii-S remembers which game it last started in each emulator, and uses a non-restarting start for that game.
- **Docs:** BLUEPRINT launch flow, DESIGN Proposed rows, and this plan saved in `docs/plans`.
- **Unchanged:** play-time counting (each A still starts a new session), the Home button service, and the shelves/grid layouts' fixed "A Play" hints.

**What Wii-S can know.** It cannot know whether an emulator is still running without new access. "Open" means: Wii-S started this game in that emulator, the tablet has not rebooted, the emulator has not been updated, and Wii-S has not started another game in it since. Usage access is not proposed: it shows when an app was used, not whether it is still alive. The Home button's accessibility service must not be widened for this.

## 3. Behaviour

### Three kinds of start
| Kind | When | What is sent |
|---|---|---|
| **Continue** | The record for this emulator package matches this exact launch | The same intent with `NEW_TASK` only, never `CLEAR_TASK` or `CLEAR_TOP`. Method `front` (Eden) sends the app's launcher intent with `NEW_TASK` and `RESET_TASK_IF_NEEDED` instead |
| **New** | No record, or a different game | The intent with the emulator's `flags` from emulators.json. Where `closeToSwitch` is set, close the emulator's background process first |
| **Start over** | Chosen in the menu | Close the background process, then the intent with `CLEAR_TASK` and `CLEAR_TOP` |

"Close" means `ActivityManager.killBackgroundProcesses`, and depends on question 1. If refused, skip the close and keep the rest. It happens inside `start()`, never `prepare()`, so B during the animation closes nothing.

### How Android treats the same intent (AOSP 13, `ActivityStarter` and `Task`)
- **Game still alive, ordinary launch mode:** the task comes to the front and nothing is delivered to the emulator. This is a true resume.
- **`singleTop`, `singleTask`, `singleInstance`:** the emulator receives `onNewIntent` and decides for itself.
- **Task gone** (swiped away, force-stopped): the game boots.
- **Process killed, task kept:** Android recreates the screen from the same intent, so the game boots or the emulator restores itself.
- **Extras do not identify a task.** A different game sent only in extras is treated as the same intent, so without `CLEAR_TASK` the old game can stay on screen.

### Per emulator
| Emulator | Launch mode (public manifest) | Same game re-sent | Different game, no clearing | Plan |
|---|---|---|---|---|
| RetroArch | singleInstance | Latest source: same ROM and core only stores the intent, so it resumes | Restarts itself | `intent`, no flags (as today) |
| Dolphin | standard; `TvMainActivity` finishes after starting the game | Should resume | Old game stays (a fault today) | `intent`; **add** CLEAR flags and `closeToSwitch`. Its "ignore launches while a game runs" guard would otherwise likely show its menu |
| PPSSPP | singleInstance | "Game already running, ignoring"; confirm when its pause menu is up | Boots the new one | `intent`, no flags |
| melonDS | singleTask | Ignored if the same ROM is running | Asks "stop emulation?" | `intent`, no flags |
| Azahar | singleTop | Latest source ignores a relaunch of the running game | Swaps itself | `intent`; keep flags for New only |
| Cemu | singleTop, no `onNewIntent` | Resumes | Old game stays (a fault today) | `intent`; **add** flags and `closeToSwitch` |
| Eden | singleTop | **Restarts** (any intent with data is a ROM swap) | Swaps itself | **`front`**, no flags (question 2) |
| GameNative | singleTop | Brings the running game forward | Its own handling, as today | `intent`, no flags, `canStartOver: false` (closing could cut off downloads) |
| DuckStation | unknown (closed, rewritten) | Thor only | Thor only | `intent`; keep flags for New |
| NetherSX2 | unknown (closed) | Thor only | Thor only | `intent`; keep flags for New |
| XenDroid | unknown | Thor only | Thor only | `intent`; **add** flags for New |

If a Thor test shows an `intent` emulator still restarting, change it to `front` in the JSON. No code change is needed.

### Cases
1. **Same game again:** Continue. A uses the emulator the game is open in, even if it is not the default.
2. **Different game, same emulator:** New. The record is replaced, so going back to the first game starts it afresh. One game is open per emulator.
3. **Different emulator:** New there. The first record stays, so both can be continued while Android keeps them.
4. **Reboot** (`Settings.Global.BOOT_COUNT` changed), or emulator updated or removed (`lastUpdateTime`), or its launch template changed by a Wii-S update (flags alone don't count): the record is dropped, labels return to Play and "Jump back in", and A is New.
5. **Android closed the emulator in the background:** Wii-S cannot tell, so it still says Continue. With `intent` the game boots. With `front` (Eden) Eden's menu appears, and "Start over" gets into the game.
6. **Game quit inside the emulator, app still on its menu:** Continue shows that menu. "Start over" is the way out. This applies to RetroArch, PPSSPP and similar.
7. **Emulator opened as an app from Wii-S** (dock, Apps, shortcut tile, bottom screen): keep the record but mark it `openedAsApp`. Opening it this way can change the task's root, so the next Continue adds `REORDER_TO_FRONT`. That avoids a second copy of the game. Never for `front` (Eden: the launcher intent already brings it up) or where the registry says `launcherFinishes` (Dolphin).
8. **Y (emulator picker):** same emulator and core as the record is Continue. Any other is New.
9. **A Continue start throws:** try a New start once before showing any error.

### Controls, states, screens
- **Start over** appears in the Select menu after "Emulator…", only for an open game whose emulator allows it. It applies to the hero card, pinned games, grid games, and Game, Last played and Random tiles.
- **Confirm** (question 4): the first A changes the row to "Press again to start over", and the second starts. Moving focus, B, Select or Start cancels.
- **Launch animation** (question 3): with "straight back", Continue takes the plain path at every Launch animation setting, with the usual launch sound and card veil. Start over and New are unchanged.
- **Motion (Off, Calm, Normal), light and dark:** labels swap instantly, with no new motion or colour.
- **Second A while starting** does nothing, as today. A tap on the bottom button and A on top at the same time give one start.
- **Permissions and network:** none needed for Continue, and it works offline.
- **DS/3DS:** Continue restarts the session with `usesBothScreens`, so Wii-S leaves the bottom screen to the emulator.

## 4. Files
- `emulator/src/main/assets/emulators.json`: add `resume` ("intent" default, or "front"), `closeToSwitch` (default false), `canStartOver` (default true), and the flag additions above.
- `emulator/.../Registry.kt` (`EmulatorDef`, line 26): the three fields.
- `emulator/.../IntentSpec.kt`: a pure `signature()` (package, activity, action, category, data, all extras; no flags), and a pure decision `plan(signature, record, bootCount, updateTime, startOver)` returning Continue, New or StartOver.
- New `emulator/.../OpenGames.kt`: record per package (game key, signature, emulator id and vars, boot count, update time, start time, `openedAsApp`) in prefs `wiis_open`. Expose a `StateFlow` of open game keys and `refresh()`. Follow the pattern of `SessionStore.kt`. Never crash on bad data.
- `emulator/.../EmulatorLauncher.kt`:
  - Take an optional `OpenGames` (default null, because existing tests construct the class with two arguments).
  - `prepare(game, choice, startOver)` (line 45): choice order is explicit, then the record's, then first installed. Put the kind in `Ready`.
  - `start()` (line 75): close if needed, build the intent per kind, fall back, and write the record only on `Launched`.
  - `toIntent()` (line 105): take the kind instead of always applying the clear flags.
- `app/.../AppGraph.kt` (launcher at line 116): create and wire the store.
- `app/.../home/HomeViewModel.kt`:
  - `HomeUiState.openGames`.
  - `startOver(game)` through `launchGame` (801), `launchPlain` (813) and the `LaunchOps` (853), including `fallback()`.
  - `refresh()` in `onReturnedHome` (920), outside the `ended != null` block.
  - Mark `openedAsApp` in `launchApp` (429) and `openShortcut` (568).
- `app/.../home/HeroHome.kt`:
  - `play()` (1104-1106) and the tile hints (1164-1165).
  - The chip text in `JumpBackStrip` (`PromptChip(spec.hero.prompt)`).
  - The menu entry beside "Emulator…" (794), and `HeroActions`.
- `app/.../home/Overlays.kt`: `MenuEntry` gains an optional confirm label, handled in `QuickMenu`.
- `app/.../companion/CompanionActivity.kt`: button (427), hint (565), `onApp` (218).
- `app/src/main/AndroidManifest.xml`: `KILL_BACKGROUND_PROCESSES`, only if question 1 is yes.
- `app/src/main/res/xml/data_extraction_rules.xml`: exclude `wiis_open.xml` wherever `wiis_session.xml` is excluded (line 17).
- `core/designsystem/.../ThemeSpec.kt` (`HeroTokens`, line 399) and `assets/theme/default.json` (line 188): `continuePrompt`.
- `emulator/.../EmulatorDiagnostics.kt` and `app/.../settings/rows/Report.kt`: per installed emulator, its launch mode (read from `ActivityInfo.launchMode`, no permission), resume method, and "game remembered: yes/no" without titles. Also "Don't keep activities: on/off" (`Settings.Global.ALWAYS_FINISH_ACTIVITIES`).
- `design/workbench.html` (chip near line 2907; hints near 3054-3056, 3406-3407, 3849), `docs/DESIGN.md`, `docs/BLUEPRINT.md`, new `docs/plans/2026-12-24-continue-playing.md`, and tests.

Do not add a second launch path. Do not reuse `wiis_session`, which is cleared on return to Home.

## 5. Design values (all text; no new colour, size or motion)
| Value | Status |
|---|---|
| Chip "Continue playing" (`hero.continuePrompt`) | **New**, the user's own words; chip style existing |
| Hint "A Continue" | **New**. DESIGN.md line 153 shortened this hint so "X Pin" fits beside the dock, so fit must be checked |
| Bottom button and hint "Continue" | **New** |
| Menu "Start over" | **New** |
| "Press again to start over" | **New**, depends on question 4 |
| "Launching…" veil, "Jump back in" for games not open | Existing |

All new rows go in DESIGN.md as Proposed.

## 6. Acceptance checks
1. A Continue start never carries `CLEAR_TASK` or `CLEAR_TOP`, for every emulator in the JSON.
2. New starts carry exactly the JSON flags. Start over carries both clear flags.
3. Eden's Continue is the launcher intent with no ROM data. If that intent is null, a New start is used.
4. After a start, the same game shows "Continue playing", "A Continue" and the bottom "Continue".
5. Starting game B in the same emulator removes those from game A.
6. Starting a game in another emulator leaves both open.
7. A changed boot count, a changed update time or an uninstall returns the labels to Play.
8. A on a game opened with a non-default emulator uses that emulator.
9. A refused, failed or B-cancelled launch writes no record and closes nothing.
10. A throwing Continue falls back once to New.
11. After opening the emulator app from Wii-S, the next Continue carries `REORDER_TO_FRONT`, except for Eden and Dolphin.
12. "Start over" shows only for open games where `canStartOver` is true (never GameNative). Confirm and cancel work as in section 3.
13. A second A while starting does nothing.
14. The record survives Wii-S being killed, is excluded from backup and transfer, and corrupt prefs mean "nothing open".
15. Close is called only for `closeToSwitch` New starts and for Start over. A `SecurityException` is swallowed.
16. Screenshots, light and dark, at text 1.0x and 1.3x: chip (short and long title), pinned dock with "A Continue · X Unpin · Select Menu", bottom button, menu with "Start over" and its confirm state. No whole hint is lost that fitted before. If one is, ask the user.
17. Play-time and session tests still pass unchanged.
18. The report shows the new lines and no game titles or paths.
19. The workbench matches in both modes, with no console errors.
20. DESIGN, BLUEPRINT and the plan are updated. The full check in WORKFLOW.md passes.
21. No `canFocus = true`, and no new permission beyond the one approved.

## 7. Risks and testing on the Thor

### Risks
- **The cause is outside Wii-S** for some emulators: check A decides.
- **Public source is the latest code**, not necessarily the installed build.
- **Stale "Continue" after Android closed the game:** unavoidable. `intent` still starts the game.
- **Closing an emulator skips its save-on-exit.** It is therefore limited to Dolphin, Cemu and Start over.
- **Switching games loses unsaved progress** in the old one. NetherSX2, DuckStation and Azahar already do this today. Dolphin and Cemu currently show the old game, and will now switch.
- **Android 14 and later ignore the close call for other apps**, and Google advises against it. The Thor is Android 13, which the project targets only.

### A. Diagnosis, about 2 minutes per emulator that resets (before building if possible)
1. Open the emulator from its own icon, start a game, press Home, tap the icon again. If it restarts here too, the Thor or the emulator is closing it, and Wii-S alone cannot fix it.
2. Start the game from Wii-S, press Home, then run:
   - `adb shell pidof <package>`: is it still running?
   - `adb shell dumpsys activity exit-info <package>`: if closed, why.
   - `adb shell settings get global always_finish_activities`: 1 means "Don't keep activities" is on, which would cause exactly this.
3. Press A again, then run `adb shell dumpsys activity activities`. It shows whether there is one copy of the game or two.
4. Note the firmware version.

### B. After the build, for each emulator
1. Start a game, play to a clear spot, Home, A. You should be at the same spot.
2. Start another game on that emulator. It should open the new one.
3. Use Select › Start over. It should boot from the beginning.
4. Swipe the emulator away in recents, then A. The game should boot (Eden: its menu).
5. Run `adb shell am kill <package>` from Home, then A. This is the same as Android reclaiming memory.
6. Reboot. The card should say "Jump back in".
7. DS/3DS: both screens should come back.
8. Send Settings › Report a problem.
9. On an emulator that loads a save state by itself (RetroArch), check that Select › Start over really starts from the beginning, not from the saved state.
10. XenDroid: read its launch mode in Settings › Report a problem. Start game A, Home, start game B, Home, A on B: it must resume B, not restart it. If it restarts, set `resume`: `front` (ask the owner: a closed app then lands on its menu).

## 8. Questions for the user
1. **May Wii-S close an emulator that is in the background?** It is used for "Start over", and for switching GameCube, Wii and Wii U games. Android shows no prompt and Wii-S learns nothing from it. It stops working on Android 14 or newer.
   - a) Yes (recommended).
   - b) No. "Start over" and switching on some emulators may then just show the old game or the emulator's menu.
2. **Switch games (Eden).** Eden restarts whenever it is handed the game again.
   - a) Just bring Eden back (recommended). Your game is where you left it. If the Thor had closed Eden you see Eden's menu, and "Start over" gets you in.
   - b) Keep restarting. The game always appears, but never continues.
3. **Should "Continue playing" show the 3D launch animation?**
   - a) No, go straight back (recommended; quicker).
   - b) Yes, the same as a new start.
4. **"Start over" loses anything unsaved. Ask first?**
   - a) Press twice (recommended).
   - b) One press.
5. **Could you run check 7A on RetroArch, Dolphin and your PSP emulator, and say which emulator apps you use for PlayStation and PSP?**
   - a) Yes, before the build (recommended).
   - b) Build first and test after.

## Sources
- [Tasks and the back stack](https://developer.android.com/guide/components/activities/tasks-and-back-stack)
- [Android 14 changes, all apps](https://developer.android.com/about/versions/14/behavior-changes-all)
- AOSP Android 13 window manager (GitHub mirror): [ActivityStarter](https://github.com/aosp-mirror/platform_frameworks_base/blob/android13-release/services/core/java/com/android/server/wm/ActivityStarter.java), [Task](https://github.com/aosp-mirror/platform_frameworks_base/blob/android13-release/services/core/java/com/android/server/wm/Task.java), [RootWindowContainer](https://github.com/aosp-mirror/platform_frameworks_base/blob/android13-release/services/core/java/com/android/server/wm/RootWindowContainer.java)
- Emulator manifests and launch code: [RetroArch](https://github.com/libretro/RetroArch/tree/master/pkg/android), [Dolphin](https://github.com/dolphin-emu/dolphin/tree/master/Source/Android), [PPSSPP](https://github.com/hrydgard/ppsspp/tree/master/android), [Azahar](https://github.com/azahar-emu/azahar/tree/master/src/android), [melonDS](https://github.com/rafaelvcaetano/melonDS-android), [Cemu](https://github.com/SSimco/Cemu/tree/android), [Eden mirror](https://github.com/eden-emulator/mirror), [GameNative](https://github.com/utkarshdalal/GameNative)
- [AYN Thor multitasking update](https://retrohandhelds.gg/ayn-thor-update-fixes-a-bevy-of-issues/) (search summary only; it shows the firmware has had app-switching faults)
Shipped as 0.8.7 on 2026-12-26. Not yet tried on a Thor.
