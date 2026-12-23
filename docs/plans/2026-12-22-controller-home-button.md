# Controller Home button (plan, 2026-12-22)

Status: built on the final 0.8.3 code as version 0.8.4 (29); passed the tester, breaker and reviewer and shipped 2026-12-23. Not yet tried on the Thor (checks 27 to 34).

## The user's answers (these win over anything below)

1. **Hold for half a second** goes Home. A quick tap still reaches the emulator. **Press** stays available as the other choice in Settings. The user was told that the emulator also feels the button during a hold, so its menu may flash up. Default Hold and 500 ms (the existing `motion.holdMs`): **Approved by the user 2026-12-22**.
2. **The Thor's own Home button goes Home already and is fine.** Wii-S never touches `KEYCODE_HOME`.
3. **Controllers the user has:** Xbox, PlayStation, Switch Pro or a pad in Switch mode, 8BitDo or similar, and a BigBig Won Gale Hall. All are on the device check list. The Gale Hall's codes in each of its modes are unknown.
4. **The setting goes inside the Controllers panel**, not in a row of its own: **Approved by the user 2026-12-22**. So wherever the plan below says "row", "Home button row" or "nine rows":
   - there is no new Settings row or card icon; My Thor keeps its eight rows and `SettingsModelTest` does not change;
   - the state, the Hold/Press choice, the notes and the buttons form a "Home button" section in the `controllers` detail, under what is there today;
   - returning from Android's Accessibility or App info screens lands back on `controllers`;
   - the Controllers row's own value stays as it is;
   - the panel must stay readable: it scrolls if needed, every control is reachable by controller, and nothing is clipped at 1x, 1.3x and 2x.

The wording and every other new value stay Proposed.

## 0. Findings

**Three corrections to the queued note or the promise**
- The Thor's own Home button does not send the Guide code. It sends Android's Home key. Catching only `KEYCODE_BUTTON_MODE` never touches it.
- Some external pads (Switch mode) also send Android's Home key. Android already goes Home on a tap, and no app ever sees that key.
- A tap **can** still reach the emulator for Guide-code pads. The cost is that a hold reaches the emulator too.

**1. Key codes** (AOSP android13 key layout files: confirmed)

| Pad | Home/Guide arrives as |
|---|---|
| Xbox 360 / XInput mode (045e:028e) | `BUTTON_MODE` |
| Xbox One Bluetooth (02fd, 02e0) | `BUTTON_MODE` |
| Xbox Series over Bluetooth (0b13) | No layout file, so the generic one applies: `BUTTON_MODE` or `HOME`, depending on what the pad sends. Needs a device check |
| DualShock 4, DualSense | `BUTTON_MODE` |
| Switch Pro (057e:2009) | Home button = `KEYCODE_HOME`. **Capture** button = `BUTTON_MODE`, so Nintendo's `BUTTON_MODE` must be ignored |
| 8BitDo SN30 Pro, D-input | `BUTTON_MODE` |
| 8BitDo in XInput / Switch mode | As Xbox 360 / as Switch Pro (general knowledge) |
| Thor built-in pad ("Odin Controller", 2020:0111 or 0112) | `KEYCODE_HOME`, scan code 102 (third party: Thor Pathfinder, not checked on this Thor) |
| Thor AYN button | Also `KEYCODE_HOME`, scan code 194. AYN's firmware opens its own menu. **Must never be matched** (third party) |

- Android consumes `KEYCODE_HOME` before apps see it, but **after** accessibility key filters, so a service can see and consume it (AOSP: confirmed).
- `Generic.kcm` has `BUTTON_MODE { fallback HOME }` (confirmed). An app that ignores Guide already goes Home today. Emulators use the button, so it doesn't.

**2. Does the service get gamepad buttons?**
- Confirmed: the filter handles every key event with a keyboard source, one interceptor serves all displays, and only volume keys are delayed by the system first.
- General knowledge: gamepad keys carry the keyboard source.
- Third party, on a Thor: Pathfinder's filter receives "every key of every device". The Thor's D-pad is a stick-like hat and is **not** seen.
- Not seen: keys while the screen is off, and sticks or triggers.

**3. Hold versus tap**
- `onKeyEvent` must answer at once. After 500 ms Android passes the key on anyway (confirmed). A service cannot inject gamepad keys later (general knowledge).
- So in Hold mode Wii-S **never consumes** the Guide press. A tap reaches the emulator exactly as before, and the promise holds.
- On a hold the emulator also gets the press first, so its menu may flash up before Home appears.
- Where it cannot be promised: pads that send `KEYCODE_HOME` (tap always goes Home), and apps that ignore Guide (tap goes Home through Android's fallback).

**4. How to go Home**
- `GLOBAL_ACTION_HOME` injects `KEYCODE_HOME` with no display (confirmed). It therefore goes to whichever screen has focus (general knowledge), which after a bottom-screen touch can be the wrong one. AYN's "Home and Back focus lock" can redirect it too (third party).
- Use instead: with the Home role held, start the `MAIN` + `HOME` intent, `setPackage(Wii-S)`; without it, `MAIN` + `LAUNCHER` for `HomeActivity`, so a copy opened from another launcher comes forward and no second one is made. Both use `setLaunchDisplayId(topDisplayId)`. Keep the global action only as the fallback if that throws.
- Background-start limits do not block it: the home app is always allowed, and accessibility services are bound with "allow background activity starts" (both confirmed).
- Being the default Home app is not required for this (confirmed for the start rule).

**5. Effect on Wii-S**: see section 3. `HomeActivity.onResume` already calls `onReturnedHome()`, so sessions and play time need no new code.

**6. Restricted settings** (confirmed in AOSP)
- It applies when the APK was installed by opening the file (a file manager or browser). Installs over adb are not marked.
- The "Allow restricted settings" menu item appears only **after** the blocked attempt.
- Steps:
  1. Android Settings › Accessibility › "Wii-S Home button": tap it and close the "Restricted setting" message.
  2. Settings › Apps › Wii-S › ⋮ › Allow restricted settings (it may ask for the screen lock).
  3. Go back to Accessibility and switch it on.
- A direct link to the service's own page needs a system permission, so Wii-S can only open the Accessibility list (confirmed).

**7. Smallest configuration**
- `canRequestFilterKeyEvents="true"` and `flagRequestFilterKeyEvents`.
- `canRetrieveWindowContent="false"`, no event types, no package list.
- **No feedback type.** Confirmed in AOSP and the project's Compose 1.9.4: a service with none is not listed to apps, so Compose does not switch on its accessibility work (which could hurt the launch animation).
- Consequence: "is it on?" must be read from `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`, not from `getEnabledAccessibilityServiceList`.
- Android still sends the service **every** button and key press, including an external keyboard's typing. The user must be told this.

**8. Latency**
- Filtering is all or nothing for all keys (AOSP).
- Measured on a Thor by Thor Pathfinder: median 2.9 to 4.9 ms, p99 8.35 to 12.9 ms. Sticks add about 0.16 ms.
- To keep it low: `onKeyEvent` does a few comparisons only, with no disk, no allocation for other keys and no logging. A busy Wii-S main thread would still delay keys (see Risks).

Sources:
- [AOSP frameworks/base, android13-release](https://github.com/aosp-mirror/platform_frameworks_base/tree/android13-release)
- [AOSP Settings app, android13-release](https://github.com/aosp-mirror/platform_packages_apps_settings/tree/android13-release)
- [Thor Pathfinder](https://github.com/KaitonGxx/thor-pathfinder) (README and CLAUDE.md)
- [Thor Wayfinder](https://github.com/Thor-Wayfinder/thor-wayfinder) (mentions AYN's "press Home twice")
- [DroidDeck PR 1643](https://github.com/Droid-Deck/DroidDeck/pull/1643) (search summary only)
- [OdinTools issue 10](https://github.com/langerhans/OdinTools/issues/10) (search summary only)

## 1. The request

- "How do I make the home button on my controller send me home when in an emulator"
- "But for an external controller"
- "2 please. Add it to the list of things to build" (option 2: built into Wii-S with an accessibility service)
- "Everything works, start on the controller home button"

Promised: any controller, built in or external; only Home/Guide is acted on; nothing logged or sent; switched on once in Android's Accessibility settings; press or hold, so a tap can still reach an emulator's menu.

## 2. What it means

- **Top screen:** a new Settings row, "Home button", with its detail pane and a two-option choice popup. Home itself looks and behaves as today.
- **Bottom screen:** nothing new. The Settings card there shows the row's name automatically. No Quick page tile.
- **Workbench:** the same row, pane, popup and Android mock screens.
- **Backend:** one accessibility service in the `app` module, a pure logic class, one stored mode, one "Home is in front" flag, one new Android screen, one new access flag, one Report line.
- **Docs:** BLUEPRINT currently says there is no accessibility-service hack (line ~532 and the trade-off row ~622). Both must change, recording that the user chose this. DESIGN and SETTINGS get the new rows.
- **Unchanged:** launching, emulators, the Thor's own Home and AYN buttons (unless Question 2 says otherwise), and everything while the service is off, which is the default.

## 3. Behaviour (assumes the recommended answers)

**"Our key"** = `KEYCODE_BUTTON_MODE` from a device whose vendor id is not 0x057E. A null device counts as vendor 0.

| State | Down | Up | Result |
|---|---|---|---|
| Service off | not seen | not seen | Exactly as today |
| Any other key | pass | pass | Untouched. If a hold or press is pending on the **same** controller, it is cancelled |
| Wii-S graph not running (crash report showing) | pass | pass | Nothing |
| Wii-S Home is resumed on the top screen | pass | pass | As today |
| Screen off or locked | pass | pass | Nothing |
| Elsewhere, **Hold**, released before the hold time | pass | pass | The app gets an ordinary tap |
| Elsewhere, **Hold**, held for the hold time | pass | pass | Goes Home at the hold time, without waiting for release |
| Elsewhere, **Press** | consume | consume | Goes Home on release, like Android's own Home key. The app never sees it |

**Rules**
- A consumed down always has its up consumed. A passed down always has its up passed. This holds even if the mode or the foreground changes in between.
- A second down on that controller is ignored while it is a repeat or a hold is still timing. Any other new down means the release was lost, and is treated as a new press. State is kept per controller.
- A canceled up never goes Home. An up with no known down is passed.
- A down on our key is ignored for the timer if `repeatCount > 0`. The hold uses its own timer, not key repeats.
- When the hold timer fires, check again:
  - the controller still exists;
  - the screen is on and unlocked;
  - Home is not in front;
  - the mode is still Hold.
- Service unbound or destroyed: cancel all timers and clear state.
- No sound, vibration or message of Wii-S's own when going Home.

**What "goes Home" does**
- Wii-S Home comes to the front on the top screen, whichever screen was last touched.
- `onReturnedHome()` ends the session, records play time and moves focus to the game just played, as with the Thor's Home button.
- The emulator is left in the background and is not closed.
- A single-screen game: the bottom screen goes back to following Home's focus.
- A two-screen game: the companion is placed again by the existing `ensurePlacedFromHome`.
- From Android's own screens, panels or a folder picker opened over Wii-S: they are dismissed and Wii-S returns. Settings stays open where it was.

**When Wii-S is already in front (unchanged)**
- On Home, or in Settings and popups: Android's fallback lands on Wii-S again and nothing visible changes.
- On the Controller test page: the key is swallowed, as today.
- During a launch animation: `HeroHome` already consumes every key, so Guide does nothing. B still cancels.
- During the Settings reveal or a balloon: nothing changes.

**Motion and theme:** Off, Calm and Normal affect only the new row and popup, through the existing components. Going Home uses Android's own transition. Light and dark follow the theme.

**Network, games, permissions:** none are needed.

**Settings row (My Thor, after Controllers)**

| State | Row value | Big value and caption | Controls |
|---|---|---|---|
| Off | "Off" | "Off" | Explanation, privacy note, **Turn on in Android…**, restricted-settings note, **App info…** |
| On | "Hold" or "Press" | "On", "hold to go Home" or "press to go Home" | Choice **Go Home on**, note about pads that already go Home, **Accessibility settings…** |
| On in Android but not connected | "Not running" | "Not running" | "Switch it off and on again in Android's Accessibility settings." and **Accessibility settings…** |

- Turning it on or off happens only in Android. On return, the existing `controls.refresh()` on resume updates the row.
- If the focused button disappears on return, focus moves to the pane's first control, following the `FocusRequester` pattern in `GamesDetail`.
- The mode defaults to Hold, is stored as `home_button_mode` in the `wiis` preferences, and may be backed up.

**Future TV mode:** the service takes its target display from one place (`shared.topDisplayId`), so TV mode can redirect it there.

## 4. Files

**New**
- `app/src/main/kotlin/app/wiis/launcher/controller/HomeButtonLogic.kt`: pure Kotlin state machine. Inputs: key code, action, device id, vendor id, scan code, flags, repeat count, and an environment (mode, Home in front, screen usable, device present, timer scheduler). Outputs: consume or pass, plus "go Home".
- `.../controller/HomeButtonService.kt`:
  - A thin `AccessibilityService`. `onKeyEvent` delegates to the logic.
  - A main-looper `Handler` for the hold timer.
  - `goHome()` as in finding 4.
  - A `@Volatile` static `connected` flag, set in `onServiceConnected` and cleared in `onUnbind` and `onDestroy`.
  - Empty `onAccessibilityEvent` and `onInterrupt`.
  - Check `(application as WiisApplication).isRunning` before touching `graph`.
  - `onKeyEvent` returns false on any exception. No `Log`, no `println`, no `CrashLog`.
- `app/src/main/res/xml/home_button_service.xml`: the configuration in finding 7.
- Tests: `app/src/test/kotlin/app/wiis/launcher/controller/HomeButtonLogicTest.kt`, `HomeButtonServiceTest.kt`, and screenshots added to `screenshots/SettingsScreenshots.kt`.
- `docs/plans/2026-12-22-controller-home-button.md`: this plan.

**Changed**
- `app/src/main/AndroidManifest.xml`: the `<service>` with `android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"`, `android:exported="false"`, the label, the `AccessibilityService` intent filter and the meta-data. No new `uses-permission`.
- `app/src/main/res/values/strings.xml`: service label, summary, description.
- `AppGraph.kt`:
  - `homeButtonMode` flow and setter, copying `bottomMethod` (line 173-178).
  - `@Volatile var homeInFront` in `SharedState` (line 464).
- `home/HomeActivity.kt`: set the flag true in `onResume` (line 138, after the `reporting` return) and false in `onPause` (line 148).
- `core/system/.../controls/SystemControls.kt`: `AndroidScreen.Accessibility` and `Access.homeButton = false`.
- `AndroidScreens.kt`: `page(Settings.ACTION_ACCESSIBILITY_SETTINGS)`.
- `AndroidSystemControls.readAccess` (line 122): enabled = the secure setting holds a component of our own package.
- `PreviewSystemControls.kt`: the default stays off.
- `settings/SettingsModel.kt`: `SettingsRow("homebutton", "Home button", "home")` after `controllers`.
- `settings/SettingsValues.kt`: `rowValue` (line 60), the `SettingsValues` fields, `rememberSettingsValues`.
- `settings/rows/Details.kt`: a `when` branch (line 67), `DETAIL_TEXT` (line 98; drawing "controllers"), `leadFor` (line 122), and `HomeButtonDetail()`.
- `settings/rows/Choices.kt`: choice `"home.mode"`.
- `settings/SettingsRunner.kt`: `rowFor(Accessibility) = "homebutton"` (line 203). "App info…" uses the existing `AndroidScreen.AppDetails`; map it to this row when launched from here.
- `settings/rows/Report.kt`: under "== Home resolution ==" (line 43), `Home button: on` or `off`, and nothing else.
- `app/build.gradle.kts`: version 0.8.4 (29) (the lead may choose another number).
- `design/workbench.html`:
  - The row in the `thor` list (~line 4220), `stValue`, `stDetail`, and the `home.mode` choice.
  - `PREF.homeButton` and `PREF.homeButtonMode`.
  - Mock Android screens for `accessibility` and app info (~line 4764).
  - A state picker for Off, On, Not running.
- `SettingsModelTest.kt` line 54: 8 rows becomes 9.
- `docs/DESIGN.md`, `docs/SETTINGS.md`, `docs/BLUEPRINT.md`: as above, plus a BLUEPRINT permissions-table row.

**Reuse, do not duplicate:** `SettingButton`, `ChoiceControl`, `Note`, `BigValue`, `host.android(...)`, `controls.refresh()`, `onReturnedHome()`, `TILE_ICON_PATHS["home"]`, `motion.holdMs`. No new dialog, popup style or colour. No `canFocus = true`.

## 5. Design values

**Existing:** 44 dp row, the detail pane, the `home` icon, the `controllers` drawing, the My Thor card colour, button, note and choice-card styles, the `clock` and `gamepad` choice icons, `motion.holdMs` = 500 ms.

**New, all Proposed (heading "Controller Home button (2026-12-22)" in DESIGN.md)**

| What | Proposed value |
|---|---|
| Row | "Home button", My Thor, under Controllers. The card's icon strip then holds 9 icons on two lines |
| Values | "Off", "Hold", "Press", "Not running" |
| Captions | "hold to go Home" / "press to go Home" |
| Explanation | "Takes you to Wii-S from a game or app with a controller's Home or Guide button." |
| Privacy note | "Android sends Wii-S every button press to do this. Wii-S only looks for that one button, and keeps and sends nothing." |
| Buttons | "Turn on in Android…", "App info…", "Accessibility settings…" |
| Restricted note | "If Android says Restricted setting: open App info, choose ⋮, then Allow restricted settings, and try again." |
| Choice title | "Go Home on" |
| Hold option | "Hold": "A quick tap still reaches the game. Holding goes Home" |
| Press option | "Press": "Goes Home at once. The game never sees the button" |
| Pad note | "Some controllers, such as Switch pads, already go Home on their own." |
| Android service label | "Wii-S Home button" |
| Android summary | "Home/Guide button goes to Wii-S" |
| Android description | "Press or hold a controller's Home or Guide button to go to Wii-S. Android shows Wii-S every button press. Wii-S only looks for that one button. Nothing is kept or sent." |
| Not-running note | "Switch it off and on again in Android's Accessibility settings." |
| Hold time | the existing `motion.holdMs` (500 ms), limited to 200-3000 ms |

## 6. Acceptance checks

**Logic (unit tests, fake clock)**
1. Service off is the default. Installing changes no key behaviour.
2. Hold: a 499 ms tap passes down and up and never goes Home.
3. Hold: at 500 ms it goes Home exactly once. Down and up are both passed.
4. Press: down and up are consumed, and it goes Home once, on up.
5. A canceled up never goes Home.
6. Every other key code returns false in both modes, including `KEYCODE_HOME` with scan codes 102 and 194.
7. `BUTTON_MODE` from vendor 0x057E is passed and does nothing.
8. Another button on the same controller cancels a pending hold or press. A button on a different controller does not.
9. Home in front, locked, screen off, or graph not running: passed, no Home.
10. Consume/pass symmetry holds when the mode or the foreground flips between down and up.
11. Controller removed, screen off or Home in front before the timer fires: nothing happens.
12. Two controllers holding at once are tracked separately. Ten fast taps in Hold mode never go Home.

**Service and backend (Robolectric)**
13. `goHome` starts `MAIN`/`HOME` for our package (Home role held) or `MAIN`/`LAUNCHER` for `HomeActivity` (not held, or no role service), with `NEW_TASK` on `topDisplayId`. If that throws, the global action is used.
14. `onUnbind` cancels a pending hold.
15. The configuration XML has key filtering only, window content false, no event types, no feedback type. The manifest entry is protected by `BIND_ACCESSIBILITY_SERVICE` and not exported.
16. The service sources contain no logging or file writes.
17. The Report has `Home button: on` or `off` and no key, device or timing detail.
18. `HomeActivity` sets the flag true on resume and false on pause.
19. Returning Home through it records play time once. A second press records nothing more.

**Settings and design**
20. The row, value and pane are correct in all three states, and refresh on return from Android without reopening Settings.
21. After turning it on, focus lands on a control in the pane, not nowhere. B steps back as elsewhere.
22. The choice popup saves at once and survives a restart.
23. Screenshots:
    - Off, On Hold, On Press, Not running.
    - The choice popup, the My Thor card with 9 icons, the bottom Settings card.
    - Light and dark, plus 1.3x and 2x font.
    - No clipped text, and every control can be reached by controller.
24. The workbench shows the same states and words, with no console errors.
25. BLUEPRINT, DESIGN and SETTINGS are updated, and every new value is listed as Proposed.
26. The full check command in WORKFLOW passes, including lint and the release build. The release APK still has the service.

**On the Thor (the user; automated tests cannot prove these)**
27. The restricted-settings steps work, and the service can be switched on.
28. With an external pad in an emulator: a tap opens the emulator's menu as before (Hold), and a hold lands on Wii-S.
29. Press mode: one press lands on Wii-S.
30. It works after touching the bottom screen during the game, and with a two-screen game.
31. The Thor's Home and AYN buttons behave as before.
32. Buttons feel no slower in a timing-sensitive game.
33. It still works after a reboot, after a Wii-S update, and after a crash-report "Start Wii-S".
34. A long hold in an app that ignores Guide does not bring up an assistant.

## 7. Risks

- **A Wii-S crash or restart may leave the service switched on but dead.** Android marks a service whose process dies as crashed (confirmed); whether it reliably rebinds is unproven. The "Not running" state and check 33 cover this. If it fails, move the service to its own process.
- **Updates:** AOSP keeps it enabled and rebinds. Pathfinder reports the Thor switching it off on update. Check 33. Each install by file may also re-mark the app as restricted, which only matters if it has to be switched on again.
- **Force stop switches it off** (confirmed). The row then reads "Off".
- **AYN's "APP Auto Launch Manage" list can block it from starting** (third party). Keep Wii-S off that list.
- **Latency spikes** if Wii-S's main thread is busy while the bottom screen is live during a game. Keep the callback trivial; if check 32 fails, use a separate process.
- **The process now stays or restarts without any screen open.** Test a restart during a game: `companionPlacer.start()` and session recovery must not steal the screen or double-count play time.
- **Press mode removes the button from games** that need it (for example game streaming).
- **Guide plus D-pad shortcuts held 500 ms or more would go Home** on pads whose D-pad is a hat, because the service cannot see them.
- **Unsaved progress:** leaving with Home does not close the emulator. This is the same as the Thor's Home button today.
- Some apps refuse to run while any accessibility service is on.

**Tell the user before the build ships**
- Android will show a strong "full control" warning, and it really does pass every press to Wii-S.
- The restricted-settings steps are probably needed.
