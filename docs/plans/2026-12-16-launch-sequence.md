# Plan: the 3D game launch sequence ("cartridge and disc launch")

Written by the decoder, 2026-12-16. Code read at branch `worktree-agent-aa3fc0b4e29d139c2`, tip 2c25e76 (the backend-fix branch). All file:line references are on that branch, so the builder must start from it, not from ab8c876. That branch already has `Game.stableKey`, the `SoundEngine` pool rebuild and the `Synth` limits, and it heavily changes `HomeViewModel.kt`.

The five questions in section 8 are answered (section 9); the plan below follows those answers.

---

## 1. The request

The user said, verbatim:

> "What if each game was also designed like a cartridge and would fly over to the middle of the screen and enlarge a little bit when clicked and click itself into the bottom of the screen like how you would put in a ds cartridge. Or make it different for each system. The game would fly to the middle and a ds style cartridge would fly out as if it was being unboxed, then click into place. Game discs for consoles with game discs and stylized cartridges for cartridge style systems. This would all be 3d as well. While this animation is happening, the background would go dim and the user would be warped into the game."

The user's answers:
- Cartridges and discs appear only during launch. Home tiles stay box art.
- The tile flies to the middle of the top screen and enlarges a little. The cartridge or disc then drops across the hinge and clicks into a slot drawn on the **bottom** screen.
- About six shape families, original Wii-S designs with no maker logos or real labels:
  - small handheld card (DS, 3DS)
  - handheld cart (GB, GBC, GBA)
  - home cart (NES, SNES, N64, Genesis)
  - disc (PS1, PS2, GC, Wii, Wii U)
  - UMD-style (PSP)
  - generic (apps and others)
  - Do not recreate any real product's trade dress.
- Unboxing: the box art stays a flat card. The cartridge slides out from behind it and the card fades away.
- Label: the game's box art printed as the label, cropped to the label shape, on a cart or disc in the console's colour.
- Warp: "power-on glow". The slot lights up, a glow spreads from it across both screens, then it fades to black as the game starts. The background dims throughout.
- About 2 seconds from A to the game. The game launch may overlap the sequence.
- Real 3D: true meshes rendered by a 3D engine, not 2.5D. Evaluate engines and recommend one. Meshes are generated in code or authored as small original glTF files in the repo. Nothing is downloaded from third-party model sites.
- New setting "Launch animation: On / Short / Off", default On, independent of Motion.
  - On is the full sequence.
  - Short has no unboxing: the cartridge flies straight down and clicks in, then the glow (about 1 s).
  - Off is today's instant launch.
- New synth sounds in the menu-sound family: a whoosh while flying, a firm click on seating, a rising hum with the glow.
- Failure: the cartridge ejects from the slot with the bump sound, flies back to its tile, and the existing error message shows.

---

## 2. What it means

**Top screen (HomeActivity).**
- Pressing A on a game tile (hero card, pinned or grid tile, board tile) lifts that tile out of Compose.
- Its box art (a snapshot of the tile face) becomes a flat card inside a transparent 3D overlay that fills the top window.
- The card flies to the middle, grows about 30%, and a cartridge or disc slides out from behind it. The card fades.
- The cartridge then falls off the bottom edge.
- During the sequence all buttons are ignored on the top screen, except that B cancels until the cartridge seats.
- At the end the glow and fade-to-black cover the top screen.
- With Launch animation Off, nothing here changes at all.

**Bottom screen (CompanionActivity or CompanionPresentation).**
- The same overlay exists in the bottom window. It draws the same 3D world through its own camera.
- It dims the companion UI and shows a slot plate near the bottom, drawn per family.
- The cartridge arrives from the top edge, slides into the slot, and clicks. The slot LED lights.
- The glow spreads out from the slot across both screens, then the screen fades to black.
- Touches are swallowed while the sequence is active. After the emulator opens (or 4 s from A), the overlay lifts and the companion's existing Now Playing page shows.
- If there is no bottom screen, a single-screen variant draws the slot at the bottom of the top screen. See section 3.

**Workbench (design/workbench.html).**
- It gets a "Launch sequence" group. It has two things:
  - a live preview that draws both mock screens with the same world and the same shader source as the app
  - the new values as editable details with Approve buttons
- Pressing A on a game in the mock runs the sequence there.
- The three new sounds are auditioned there, through the existing mirrored synth.

**Backend.**
- `EmulatorLauncher.launch` is split into `prepare` (can fail, fast) and `start` (does `startActivity`). `launch` keeps working as the two in a row.
- `SharedState` gets one cross-window `LaunchSequence` and one clock, so both windows draw the same instant.
- `HomeViewModel.launchGame` branches: Off runs exactly today's code, and On or Short runs the sequence.
- The theme gets a `launch` token group and three new sound events.
- Settings gets the new choice.

**Docs.** DESIGN.md gets a Proposed section, and its 2026-12-15 "Launching" row is amended. SETTINGS.md and BLUEPRINT.md are updated.

**What stays as it is.**
- Home tiles, focus, the Motion setting (Off, Calm, Normal) and everything it drives.
- The Select menu, Settings, the quick panel, the emulator registry and intents.
- Session recording, the 4 s feedback limit (`LAUNCH_FEEDBACK_MS`, HomeViewModel.kt:805), and "a second A does nothing" (HomeViewModel.kt:699).
- The existing "launch", "error" and "bump" sounds.

**Recommended build order (question 1).** Two rounds, each through the full five-agent loop.

- **Round 1: look, data, workbench.** It contains:
  - tokens
  - the three sounds
  - the pure-Kotlin scene, timeline and camera code, mirrored in JS
  - the mesh generator and the .glb files
  - the shared GLSL files
  - the workbench preview
  - the DESIGN.md Proposed table
  - It has no Android GL. The user reviews and approves or changes values in the workbench.
- **Round 2: the Android side.** It contains:
  - the setting
  - the `EmulatorLauncher` split
  - the sequence state machine
  - the view model changes
  - the GL renderer and the stage
  - input lock and fallbacks
  - tests
  - docs

Acceptance checks are tagged [R1] or [R2].

---

## 3. Behaviour

### 3.1 Engine decision (evaluated)

| | Hand-written OpenGL ES 3.0 (**recommended**) | Filament | SceneView | Compose-only 2.5D |
|---|---|---|---|---|
| Licence | Ours | Apache-2.0 (POM) | Apache-2.0 (not checked) | n/a |
| APK cost | About 0, plus meshes and shaders under 300 KB | `filament-android` 1.82.0 (Maven Central, 2026-12-15): `libfilament-jni.so` arm64 is 2.87 MB raw, 1.21 MB in the AAR. The AAR is 5.26 MB with four ABIs. Arm64-only is about +1.2 MB, all ABIs about +4.9 MB. The release APK built on this machine is 3.83 MB. | Filament plus `gltfio` (+1.66 MB arm64) plus utils | 0 |
| Startup | No work until Home has resumed, then a warm-up that compiles 3 programs (tens of ms) | Library load plus Engine create, tens to 150 ms | Same, plus its own scene layer | none |
| Battery | GPU used only for the 2 s sequence. The warm context is parked at 1×1. | Same, more overhead per frame | Same | none |
| Two windows | One GL view, context and render thread per window, off the main thread | One Engine, one SwapChain per surface, driven from the main thread, which Compose also uses | Built for one Compose window | n/a |
| Transparency over Compose | `setZOrderOnTop(true)`, translucent pixel format, premultiplied alpha, cleared to 0 | Same, plus `UiHelper.isOpaque=false` and `View.blendMode=TRANSLUCENT` | Same | n/a |
| Look | Stylised lit plastic and a printed label. That fits the toy-like brief. | Best-in-class PBR (clearcoat, image-based lighting) | Same as Filament | Rejected by the user (2.5D) |
| Workbench parity | The same GLSL runs in the workbench (WebGL2). Same meshes, same scene function. | Cannot match; three.js shading differs | Cannot match | n/a |
| Tooling | None | Needs `matc` (on Maven Central as `com.google.android.filament:matc`) for shaders and `cmgen` for lighting | Same | n/a |
| Tests on this machine | Scene, camera and mesh checks run on the JVM. Shaders run in the headless browser. | JNI cannot load on the JVM | Same | n/a |

Not verified: SceneView's current version. A search result suggested 4.31.0, but the numbering was inconsistent across sources. Filament's 1.82.0 figures and sizes were measured from Maven Central.

**Recommendation: write the renderer by hand** on `GLSurfaceView` with OpenGL ES 3.0. Every Android 13 device (minSdk 33) has it. The reasons:
- The project's rule is that the workbench shows exactly what the app draws, as it does for sounds.
- It adds no APK size and no native library.
- The scene function, camera and meshes can be tested exactly.
- This session's proxy refuses cdnjs (403), so a CDN library could not even be loaded by the builder's browser tests.

Cost: about 700 lines of GL glue that no agent can run on a device. The mitigations are in sections 5 and 7. If the user wants Filament instead, the plan holds, but shading can only match the workbench approximately.

**Workbench renderer.** Use WebGL2 with the app's own GLSL ES 3.00 source. It needs no CDN and no licence.
- If the user prefers three.js, it is `three@0.187.0` (MIT, npm latest at the time of writing) from jsdelivr, as an ES module with an import map.
- A three.js scene cannot share the app's shaders, so it would drift. I do not recommend it.

**Meshes: authored by a script, not generated at runtime.**
- A deterministic Node script, `design/tools/launch-meshes.mjs`, builds each mesh from its own original geometry: extruded outlines with bevels, grip ribs, contact strips, disc rings, and the slots.
- It writes small `.glb` (binary glTF 2.0) files into `core/designsystem/src/main/assets/launch/`, which are committed.
- Both the app and the workbench load the same bytes. The workbench embeds them as base64 in a marked block.
- Nothing is downloaded.
- Each file has named primitives with material names: `plastic`, `label`, `metal`, `glass`, `dark`, `led`, `rim`, `hub`.
- The label primitive carries UVs that cover exactly 0..1 over the label area, so the art maps straight on.
- Files: `card`, `handheld_tall`, `handheld_wide`, `cart`, `disc`, `umd`, `generic`, and one slot per family.
- Budget: about 20 to 60 KB each, 250 KB in total. Triangle budget per object is 6,000 (cart and card) and 4,000 (disc).

### 3.2 One world, two windows

- **World.** Units are dp. x is to the right, y is down, z is toward the viewer. The top screen is the rectangle (0,0)–(833,468). The bottom screen is (147.5, 468+G)–(685.5, 936+G), centred under the top screen. G is the hinge gap (Proposed 72 dp).
- **Camera.** One eye sits at the middle of the combined canvas, 1,400 dp in front of it.
- **Off-axis frustum.** Each window renders the part of the same perspective view that covers its own rectangle. Perspective therefore continues across the hinge, as if the two screens were one big glass.
- **Seam-free handoff.** Anything at z = 0 is drawn 1:1 in dp. At t = 0 the flat card has exactly the tile's rectangle, so handing the tile from Compose to 3D shows no jump.
- **Hinge crossing.** Nothing special is coded. The cartridge has one continuous path through the world:
  - Each window shows its own rectangle.
  - The strip in the gap shows on neither.
  - A cartridge about 110 dp tall in a 72 dp gap is visible on both screens at once for a moment.
- **Shared clock.**
  - The `LaunchSequence` lives in `graph.shared`, the same object both windows already use. Both windows are in one process (HomeActivity plus the CompanionPresentation or CompanionActivity).
  - Time is `SystemClock.elapsedRealtimeNanos()` minus a start time set once.
  - Each GL thread asks for the time at the start of its own frame. The two screens differ by at most one frame (about 16 ms), and a slow frame skips ahead rather than slowing the sequence.
  - A `LaunchClock` function handles forward play, reverse play and clamping, and has unit tests.
- **Single-screen variant.** If `shared.companion.value == null`, or the bottom stage has not reported a first frame by the 350 ms pre-roll limit, the world is only the top screen.
  - The slot is drawn at the bottom of the top screen, 70 dp above its bottom edge.
  - All times are unchanged.
  - This is used when the bottom screen is off, paused by the crash screen, or not ready.

### 3.3 Choreography, Launch animation On (2000 ms, t = 0 at the first drawn 3D frame)

| t (ms) | Phase | Top screen | Bottom screen | Sound |
|---|---|---|---|---|
| 0–420 | Fly | The tile hides in Compose. The flat card (the tile's snapshot) rises in z to +180, moves from the tile to the middle (centre x 416.5, y 190), grows to 1.30× its tile size, and turns by up to ±8° (settling to 0). Standard ease (Compose FastOutSlowIn). The dim rises to its level. | The dim rises. The slot plate fades in and rises 24 dp into place over 120–520. | whoosh at 0 |
| 420–840 | Unbox | The cartridge, already behind the card, slides out of the card's bottom edge (420–720, ease-out) until clear by 14 dp, lifts to z +240 and turns face-on. 720–840 is a hold so the label is seen. The card fades out over 540–840 and drifts back 40 dp. | Nothing moves. | none |
| 840–1240 | Drop | The cartridge tips nose-down by 10° and falls toward the bottom screen. Ease-in (0.4,0,1,1) for the first 300 ms, then ease-out for the last 100 ms, where it straightens to flat and shrinks to its slot size. It leaves the top screen's bottom edge at about 1040. | It appears at the top edge of the bottom screen after the gap, at about 1110, and reaches the slot mouth at 1240. | whoosh at 840 |
| 1240–1400 | Seat | none | It slides into the slot (1240–1340), pushes 2.5 dp past the lip, then rebounds 1.5 dp (the click) and settles by 1400. The LED strip pulses to 100% then rests at 80%. The cartridge is hidden below the lip by the slot's front plate. | click at 1340, with a medium haptic |
| 1400–1800 | Glow | The glow arrives from the bottom: a radial glow centred on the slot, radius 0 to 1,100 dp (ease-out cubic), colour = console colour mixed 35% toward white, peak 55% opaque, additive. | Same glow, strongest here. | hum at 1400 |
| 1700–2000 | Fade | Fades to black. | Fades to black. | |
| 2000 and after | Hold | Stays black until Home stops (the emulator took the screen), or 4 s from A (`LAUNCH_FEEDBACK_MS`). Then the overlay fades out in 300 ms and Home shows again. | Same. If a session exists, the companion's Now Playing page shows through. | |

- **When the game starts.** The `startActivity` call happens at the click, t = 1340. The glow begins at max(1400, the time the launch result is known); if the result is later than 1400 the cart rests seated with the LED lit (cap 1.5 s).
- **From the bottom screen's Play button.** There is no tile rectangle. The card starts at the middle of the top screen (scale 0.8 and transparent, then to 1) during Fly. Everything else is the same.

### 3.4 Choreography, Launch animation Short (1000 ms)

| t (ms) | Phase | What happens | Sound |
|---|---|---|---|
| 0–110 | Swap | At the tile's place, the card fades out as the cartridge fades in (0.9 to 1.0 scale, 60 dp lift). No fly to the middle and no unboxing. | none |
| 110–590 | Flight | The cartridge flies straight to the slot on one eased arc, tipping nose-down and straightening at the end. It crosses the hinge at about 330–380. | whoosh at 110 |
| 590–690 | Seat | Slides in and clicks, as in On. | click at 650 |
| 690–870 | Glow | Same glow, shorter. | hum at 690 |
| 840–1000 | Fade | Fade to black. Same hold and release as On. | |

- `startActivity` at t = 650.
- The dim rises over 0–250.
- B can cancel until t = 600.

### 3.5 Failure and cancel (one mechanism: play the timeline backwards)

The scene is a pure function of time, so a failure or cancel just runs the clock in reverse at 1.5×.

- **Early failure.** Preflight failures (not installed, no emulator for the system, needs a file path, bad template) are known in a few milliseconds.
  - They happen while the card is still flying, so the card flies back to its tile.
- **Failure after seating.** If `startActivity` throws, the glow has not started, because it waits for the result. The cartridge pops out of the slot, then flies back up the same path to its tile.
  - On the way the card fades back in and the cartridge slides back into it.
- **Sound.** The bump sound plays at the moment the reverse starts, with its normal haptic. The existing error sound is not also played. Off mode keeps the error sound as today.
- **At t = 0.** The tile shows again, focused as before, and the existing message bar shows the existing text from `onLaunchResult`.
- **Cancel with B before the click** (On: before t = 1300, Short: before t = 600).
  - The same reverse, with the "back" sound, no message, and `startActivity` never called.
  - After the click, or while reversing, B does nothing.
- **A race at the click.** The commit "seated" and the cancel are one atomic step: exactly one wins.
- **A failure after black has been reached.** There is no reverse. The overlay fades out in 200 ms and the message shows.

### 3.6 Input and focus during the sequence

- At A, the view model sets `launching` (as today) and starts the sequence. A second A does nothing.
- From then until the overlay is released, the top window consumes every key at the root `onPreviewKeyEvent` (HeroHome.kt:456), except B as above. That includes Start and Select, which are ignored silently.
  - There is no sound or haptic for ignored keys.
- Compose focus does not move. The hidden tile stays composed, so focus is still on it when it returns. `canFocus` is never set to true.
- The overlay views are not focusable and not important for accessibility.
- While active, the overlay views swallow all touches in both windows. When parked at 1×1 they swallow nothing.
- **Leaving Home.** If HomeActivity stops (`onStop`, HomeActivity.kt:102) before the click, the sequence is abandoned silently and no game is launched.
  - After the click, nothing is abandoned: the game is already starting.
  - `onReturnedHome` (HomeViewModel.kt:748) ends any leftover sequence at once.

### 3.7 Settings, Motion and accessibility

- **The setting** is Launch animation: On, Short, Off. It is read once when A is pressed. Settings cannot be open during a launch, so it never changes mid-sequence.
- **Default.** On. Until the user chooses, Android's "remove animations" counts as Off (the same rule Motion uses), but an explicit choice always wins.
- **Independent of Motion.** Motion Off, Calm or Normal makes no difference.
- **Off** takes today's path exactly: the card's "Launching…" veil, the launch chime on success, and the error sound on failure.
  - No overlay view is composed in either window.
  - The renderer is never created.
- **With the animation on**, the veil is not shown and the chime is not played (the hum replaces it).
- **Light and dark.** The scene is the same in both, except the dim (60% in light, 70% in dark) and the shadow opacity (35% and 50%).
- **Permissions and network.** None are used. The sequence never fetches art. If the art is not already cached, the label falls back as in 3.8.
- **TalkBack.** One polite announcement, "Starting {title}", when the sequence begins. The overlay is hidden from accessibility.
- **Flashing (WCAG 2.3.1).** There is no strobing.
  - The dim, the glow and the fade are each a single smooth ramp over 250 ms or more.
  - The LED has one pulse of 60 ms up then 100 ms down, over a small area.
  - Rule, tested: the screen-wide brightness never reverses direction more than twice in any 1 s window, and no step is faster than 15% per 50 ms.

### 3.8 Fallbacks

| Case | What happens |
|---|---|
| Renderer cannot start (no GL 3.0, shader or EGL error, out of memory, missing native library on an x86 emulator) | Marked unavailable for this process. Launching uses the Off path. A line in Settings › Report says why. |
| No 3D frame within 350 ms of A | The sequence is dropped and the game launches at once, with the old veil. The tile never disappeared (it hides only after the first frame). |
| Art missing | The label is the card snapshot cropped to the label shape (the system-colour placeholder with the title). |
| No snapshot (launched from the bottom Play) | The label uses the art if cached, else a plain console-colour gradient. |
| A texture upload fails | The label is a flat console-colour panel. |
| Surface or context lost mid-sequence | The view re-creates it and re-uploads. Time keeps running. If it is gone for more than 300 ms before the click, the click and launch happen at once. |
| Bottom display removed mid-sequence | Its overlay is disposed. The top continues and the launch proceeds. |
| Frame hitches | Time is wall-clock, so the sequence still ends on time. |
| Emulator shows its window early | Home stops, and the sequence ends. |
| Game launch never shows a window | At 4 s from A the overlay fades out. |

---

## 4. Files

All paths are in the in-flight branch's checkout. "Reuse" notes name existing helpers; do not duplicate them.

### New files

**`core/designsystem/src/main/kotlin/app/wiis/designsystem/launch/`** (pure Kotlin, no GL, tested on the JVM)
- `LaunchFamily.kt`: the six families, the default `systemId → family` map (data in the theme tokens; unknown ids → generic), and the per-family sizes.
- `LaunchTimeline.kt`: `LaunchMode`, the phase tables for On and Short built from the tokens, easing functions (the Compose standard ease and the drop curves), `LaunchClock` (forward, reverse, clamp). It has no Android types.
- `LaunchScene.kt`: `evaluate(t, params, out)` fills a reusable `SceneState` (card, cart and slot transforms and alphas, dim, glow centre and radius, fade, LED level). No allocation per call. Mirrored in JS.
- `LaunchCamera.kt`: the world layout and the off-axis frustum for each window.
- `GlbMesh.kt`: a minimal `.glb` reader (JSON chunk and BIN chunk, positions, normals, UVs, 16- or 32-bit indices, named primitives).

**Assets** in `core/designsystem/src/main/assets/launch/`
- the `.glb` meshes
- `lit.vert`, `lit.frag`, `card.frag` and `fx.frag` (three programs: lit meshes; the textured rounded card; full-screen dim, glow, fade and soft shadow)
- `launch.json`, which holds only what the app needs beyond the theme (the mesh file list)

**Tools**
- `design/tools/launch-meshes.mjs`: the mesh generator
- `design/tools/embed-launch.mjs`: copies the shaders and meshes into the workbench's marked block
- `design/tools/check-launch.js`: the Playwright run that captures frames

**`app/src/main/kotlin/app/wiis/launcher/launch/`**
- `LaunchSequence.kt`: the immutable state and the state machine (section 3.5), with atomic commit and cancel.
- `LaunchRenderer.kt`: the GLES 3.0 draw code.
- `LaunchGlView.kt`: a `GLSurfaceView` subclass (EGL config 8888 with depth 16 and 4× MSAA if available, translucent, `setZOrderOnTop(true)`, clear to 0, premultiplied alpha, non-focusable, not accessibility-important).
- `LaunchStage.kt`: the Compose host, `LaunchStage(side)`. It is composed only while the effective mode is not Off. It parks the GL view at 1×1 dp and sizes it to fill while a sequence is active.
- `LaunchTextures.kt`: card and label bitmaps (snapshot, centre-crop, 512 px cap, mipmaps).
- `LaunchSources.kt`: `Modifier.launchSource(game)` and a registry of tile bounds and snapshots.

### Existing files to change

- **`core/designsystem/.../ThemeSpec.kt`**
  - New `LaunchTokens` (section 5) in `ThemeSpec`, with defaults, so imported older themes keep working.
  - `SOUND_EVENTS` (ThemeSpec.kt:511) gains `whoosh`, `seat`, `hum`.
  - `DEFAULT_SOUNDS` (:513) and the default haptics map (:~530) gain them.
- **`core/designsystem/.../Feedback.kt:12`**: `UiEvent` gains `Whoosh("whoosh")`, `Seat("seat")`, `Hum("hum")`.
- **`core/designsystem/src/main/assets/theme/default.json`**: the `launch` group, the three sound specs, the three haptics.
- **`app/.../sound/SoundEngine.kt`**
  - `soundFile` (:~218) falls back to `DEFAULT_SOUNDS[event]` for the three new events, so a theme file imported before this change still has them.
  - No other behaviour change.
  - `play` (:87) already honours menu sounds and volume.
- **`app/.../settings/rows/Pages.kt`**: `EVENT_LABELS` (:55) gets "Fly", "Click" and "Power-on". The sounds page (:212) lists ten events.
- **`app/.../settings/rows/Choices.kt`**
  - A `launch.anim` choice next to `motion.level` (:64): On, Short, Off, each with a one-line description and a plain icon.
  - Picking writes `graph.setLaunchAnimation`.
- **`app/.../settings/rows/Details.kt`**
  - `ClockDetail` (:~437) gets `ChoiceControl("launch.anim", "Launch animation")` directly under Motion.
  - A one-line note directly under the Launch animation control (not under "Show the date"): "Separate from Motion. Short skips the unboxing."
- **`app/.../settings/SettingsValues.kt:78`**: the Clock row value gets " · Launch Short" or " · Launch Off" when not On.
- **`app/.../AppGraph.kt`**
  - A `launchAnimation` state (prefs key `launch_anim`; "on", "short", "off"; null means not chosen), modelled on `bottomMethod` (:158).
  - An `effectiveLaunchMode()` function, pure, taking the chosen value and Android's "remove animations".
  - `SharedState` (:415) gets the `LaunchSequence` flow and clock.
  - Expose `ThemeRepository.animationsOff` as a read-only property for the rule.
- **`emulator/.../EmulatorLauncher.kt`**
  - `prepare(game, choice)` returns `Ready` or a `LaunchResult` refusal. This is lines 33–51 of today's `launch`.
  - `start(ready, displayId, animated)` is lines 53–62. When `animated`, the options also set `makeCustomAnimation` with a 0 ms enter and exit, so the emulator window pops in under the black overlay instead of sliding in.
  - `launch` is `prepare` then `start`, and behaves exactly as now.
- **`app/.../home/HomeViewModel.kt`**
  - `launchGame` (:696): the effective mode picks the path. Off is the existing code, untouched.
  - The new path runs the steps in 3.5, and `onLaunchResult` (:713) takes an `animated` flag that suppresses the chime and the error sound.
  - A `cancelLaunch()`.
  - Sound cues (`UiEvent.Whoosh`, `Seat`, `Hum`) are emitted from a coroutine that waits on the shared clock, each fired `soundLeadMs` early to cover audio latency.
  - `onReturnedHome` (:748) also ends any sequence.
- **`app/.../home/HeroHome.kt`**
  - Root `onPreviewKeyEvent` (:456): lock keys while a sequence is active (B cancels).
  - Provide a local for the sequence.
  - Add `LaunchStage(Side.Top)` as the last child of the root Box.
  - Add `Modifier.launchSource(game)` at the hero tile (~:1339) and the pinned and grid tile (~:1732).
- **`app/.../home/BoardPage.kt:368`**: the same for board game tiles.
- **`app/.../ui/CardParts.kt:155–175`**: `LaunchVeil` draws nothing while a sequence is hiding this game's tile.
- **`app/.../home/HomeActivity.kt`**: `onStop` (:102) abandons a not-yet-seated sequence, and `onResume` (:132) already calls `onReturnedHome`.
- **`app/.../companion/CompanionActivity.kt:172`**: rename the body to `CompanionScreenContent` and wrap it in a Box with `LaunchStage(Side.Bottom)` on top. The early returns (keyboard, Settings, art dock) are inside the wrapper, so the stage covers all of them.
- **`app/build.gradle.kts`**: `ndk.abiFilters += "arm64-v8a"` is not needed with the recommended engine, because there is no native library of ours. Nothing else changes except the version bump the lead does.
- **Settings › Report page**: one line, "Launch renderer: OK (GLES version, first frame ms)" or the failure reason.
- **`design/workbench.html`**
  - Add the group "Launch sequence" (tokens as editable details with Approve).
  - Mirror the `launch.anim` choice (near :3355) and the Clock row value (:3276).
  - `SOUND_EVENTS` (:393) gets the three events.
  - Hook A on a game (:2775 and :2793) to start the preview.
  - Add the embedded meshes and shaders in a marked block, and the preview canvases over `#topScreen` and `#bottomScreen`.
  - Update the "143 details" count wherever it appears.
- **Docs**
  - DESIGN.md: a new section and an amended row (below).
  - SETTINGS.md: the Clock row text (:63) and the sounds page ("the seven events" becomes ten).
  - BLUEPRINT.md: §4.3 sequence diagram gets the animated path, and the status table (:640) drops "launch feedback" from "Left for later".

### Reuse, do not duplicate

- Console colour: `style.systemColor(game.systemId)` (ThemeSpec `systemColors`).
- The tile's look: its own composable (`TileFace`, GameTile.kt:90), via a GraphicsLayer snapshot, instead of rebuilding placeholders. Art is read through `LocalImageSource` / `rememberArt` (Common.kt:96).
- The standard ease and the critically damped `smooth()` (HeroHome.kt:2241) for Compose-side fades only.
- The Select menu's dim idea (DESIGN.md "Menu look") for light and dark dims.
- `UiEvent` and `feedback.emit` for sounds, so haptics and the menu-sound switch apply.

---

## 5. Design values

Existing means a named token or an approved DESIGN.md row. **Every New row goes into a "Launch sequence (2026-12-16)" Proposed table in DESIGN.md. Nothing is approved.**

### Existing (reused)

| Value | Source |
|---|---|
| Cartridge, disc and glow colour | `systemColors` for the game's system |
| Card size | `shape.tileWidth/Height` (196 dp) for tiles, or the hero card's own bounds |
| Poppins | the theme's type |
| Standard ease | Compose FastOutSlowIn, already used by Settings motion |
| Bump sound | the existing `bump` event |
| Hold limit 4 s | `LAUNCH_FEEDBACK_MS` |
| 14 dp plate corner | the radius scale's "menu rows 14" |

### New: world and camera (Proposed)

| Value | Proposal | Why |
|---|---|---|
| Hinge gap `launch.hingeGapDp` | 72 dp | A guess at the physical bezel. The user should judge the feel. |
| Bottom screen placement | centred under the top | assumed from the device |
| Eye distance | 1,400 dp | about 39° over the combined canvas, mild perspective |
| Near / far | 100 / 4,000 | |

### New: timing (Proposed, ms)

| Group | Value |
|---|---|
| On | fly 0–420, unbox 420–840, drop 840–1240, seat 1240–1400 (click 1340), glow 1400–1800, fade 1700–2000 |
| Short | swap 0–110, flight 110–590, seat 590–690 (click 650), glow 690–870, fade 840–1000 |
| Reverse speed | 1.5× |
| B cancel until | 1300 (On), 600 (Short) |
| Black hold release | Home stopped, or 4 s from A |
| Overlay fade-out | 300 ms (200 ms after a late failure) |
| Pre-roll limit | 350 ms |
| Sound lead | 30 ms |
| Result wait cap | 1.5 s |

### New: motion shape (Proposed)

| Value | Proposal |
|---|---|
| Card lift in z | +180 dp |
| Card size in the middle | 1.30× |
| Card centre | (416.5, 190) |
| Card tilt | ±8°, settles to 0 |
| Cartridge z in the unbox | +240 dp |
| Slide-out gap | 14 dp |
| Tip nose-down during the drop | 10° |
| Disc tilt at the slot | 65° |
| Insert depth | 62% of the cartridge's length |
| Click push and rebound | 2.5 dp past, 1.5 dp back |
| Drop curve | ease-in (0.4,0,1,1) then ease-out |

### New: dim, glow, fade

| Value | Proposal |
|---|---|
| Dim | black, 60% in light, 70% in dark |
| Glow colour | console colour mixed 35% to white |
| Glow peak | 55% opaque, additive |
| Glow radius | 0 to 1,100 dp, soft edge 45% |
| Fade | black over 300 ms (On) and 160 ms (Short) |
| LED pulse | 60 ms up, 100 ms to 80% rest |

### New: lighting and material (Proposed)

| Value | Proposal |
|---|---|
| Key light | direction (-0.35, -0.55, 0.76), white at 0.90 |
| Sky and ground ambient | sky 0.55, ground 0.30 tinted #8A89A6 |
| Plastic highlight | power 40, strength 0.45 |
| Label lamination | power 90, strength 0.60 |
| Rim light | strength 0.25, power 3 |
| Contacts | gold #D9B24A |
| Shell colour | console colour lightened 8% |
| Grip ribs | 18% darker |
| Label bezel | 40% darker |
| Shadow | soft blob on the screen plane, offset along the light, blur 8 + 0.12·z dp, opacity 35% (light) and 50% (dark) |
| Slot-lip occlusion | 14 dp gradient to 55% dark |
| Anti-aliasing | 4× MSAA |

### New: shapes per family (Proposed; the user reviews them in the workbench)

All are original designs. They carry no text, logos or maker marks. The label is only the game's art.

| Family | Systems (a data map the user can change) | Rest size (dp, w × h × thickness) | Shape |
|---|---|---|---|
| card | DS, 3DS | 106 × 112 × 8 | small card with one notched corner, grip ribs on the back, a recessed contact strip along the bottom |
| handheld (tall and wide) | GB, GBC (tall, 98 × 110 × 14); GBA (wide, 132 × 80 × 14) | | chamfered shoulders, label recess, ribbed top |
| cart | NES, SNES, N64, Genesis | 132 × 112 × 22 | chunky slab, stepped shoulders, label recess, grip grooves |
| disc | PS1, PS2, GC, Wii, Wii U, Xbox 360 | 150 across × 4 | hole radius 8, a console-colour hub ring to radius 24, the label art as a ring to radius 72, a silver rim band |
| umd | PSP | 116 × 118 × 9 | one cut corner, a round window showing a small disc whose face is the label |
| generic | Switch, Steam, anything unknown | 96 × 108 × 12 | slim card with a bottom notch |

Slot plates sit near the bottom of the bottom screen (mouth 90 dp above its bottom edge, centred). The plate colour is graphite #2B2A36 with a #4A4960 lip highlight and a #0A0A0F interior. The LED strip is the console colour.
- card: narrow horizontal slot.
- handheld: wider slot with side rails.
- cart: wide top-loading mouth with a back flap.
- disc: a slot-loading slit with a light strip under it.
- umd: a small square door slot.
- generic: a rounded slit.

### New: sounds (Proposed; each is a `SynthSpec` the current `Synth` can render)

| Event | Spec |
|---|---|
| whoosh | sine, [220], noteMs 380, attack 90, decay 220, sweep +9, lowpass 2600, noise 0.85, volume 0.30 |
| seat (click) | square, [180,140], noteMs 14, attack 1, decay 70, sweep -5, lowpass 4200, noise 0.35, volume 0.55 |
| hum | triangle, [98], noteMs 450, attack 120, decay 260, sweep +19, lowpass 1800, noise 0.06, volume 0.40 |
| haptics | whoosh off, seat medium, hum off |

The hum is shared by On and Short. The launch chime and the error sound are replaced in animated mode. Bump plays for failure and "back" for cancel.

### New: setting text (Proposed)

| Option | Text |
|---|---|
| On | "Cartridge flies to the middle, drops into the slot, then a glow. About 2 seconds" |
| Short | "Straight to the slot, then the glow. About 1 second" |
| Off | "Instant, as before" |

Row value: "On", "Short", "Off" (shown in the Clock row's value only when not On). Icons: gamepad (On), play (Short), moon (Off), reusing existing icons. The note under the control: "Separate from Motion."

### Amended row in DESIGN.md

The 2026-12-15 "Launching" row (DESIGN.md:354) says the card dims and shows "Launching…". Amend it: with the animation On or Short the tile lifts into the sequence and the veil is not shown. Off keeps the veil.

---

## 6. Acceptance checks

### Design [R1 unless marked]

1. Every value in section 5 that is New appears in DESIGN.md's Proposed table with the value and a reason. None is marked approved. The 2026-12-15 "Launching" row is amended.
2. The workbench preview runs On and Short for all six families (seven meshes) with a sample art and without art, in light and dark, on both mock screens at 833×468 and 538×468.
3. In the preview, at t = 0 the card sits exactly over the clicked tile, with no jump when the DOM tile hides.
4. The hinge: a frame near t = 970 (On; as built, on both screens from 940 to 1000 ms, see section 10) shows the cartridge partly on the top screen and partly on the bottom, in one continuous perspective.
5. The label shows the art cropped to each family's label shape. The disc's label is a ring with the hole. The UMD's art shows through its round window.
6. Cartridges and discs carry no text, logos or maker marks.
7. The slot is drawn per family, and the cartridge disappears behind its front lip as it seats.
8. The glow starts at the slot and covers both screens before the fade. It never exceeds 55% opacity.
9. Contrast: the dim and the shadows give the flying objects a clear edge on white and on black backgrounds. [R2, checked by the reviewer on the shots]

### Behaviour [R2 unless marked]

10. Off: pressing A on a tile behaves exactly as before the change: the veil, the launch chime, and the error sound on failure. No GL view is created in either window. [R2]
11. On and Short play the timelines in 3.3 and 3.4 within ±1 frame of the table at the click and the end.
12. The seat click and the game start happen at the same moment in the shared clock: `startActivity` is called after `commitSeat`, and the glow does not start before the result is known.
13. Pressing B at t = 1000 (On) reverses the sequence, plays "back", does not call `startActivity`, and returns focus and the tile as they were. B after the click does nothing.
14. A launch failure (every `LaunchResult` kind) reverses, plays bump once, shows the existing message and ends with the tile visible and focused. The error sound is not also played.
15. Pressing A twice, or any other button, during the sequence starts nothing and moves nothing, with no sound.
16. D-pad, Start, Select, L1, R1, X and Y are all ignored during the sequence, and focus is still on the launching tile afterwards.
17. Touches on the bottom screen during the sequence do nothing. After it, taps work.
18. HomeActivity stopping before the click abandons the sequence and no game starts. After the click nothing is undone.
19. If the emulator never shows, the overlay fades out at 4 s from A and Home is usable.
20. Returning from a game shows Home normally. The tile is visible and the overlay is gone.
21. With no bottom screen (companion null), the single-screen variant runs with the slot at the top screen's bottom.
22. If the top surface produces no first frame within 350 ms, the game launches at once with the old veil, and the tile was never hidden.
23. Launching from the bottom screen's Play button runs the sequence with the card starting at the middle.
24. Motion Off, Calm and Normal make no difference to the sequence.
25. Setting default is On. With Android's "remove animations" and no choice made, the effective mode is Off. An explicit On or Short wins.
26. The setting persists across restarts and is read once per launch.
27. Menu sounds off silences the whoosh, click and hum. A custom file imported for one of the three events plays instead.
28. A theme file imported before this change (no `launch` group, no new sounds) loads, and the three sounds still play from the defaults.
29. Brightness-reversal rule in 3.7 holds for On and Short, for all families, light and dark. [R1, unit test]

### Backend and code

30. `EmulatorLauncher.launch` returns the same results as before for every existing test. `prepare` plus `start` equals `launch`. `start(animated=true)` sets the zero-length custom animation. [R2]
31. `LaunchScene.evaluate` is allocation-free (it fills a passed-in state) and gives identical numbers on every call. [R1]
32. The Kotlin and JS scene functions agree within 1e-4 on at least 40 times × both modes × three families (a golden written by the JVM test, read by the Playwright test). [R1]
33. The `.glb` generator is deterministic: running it twice gives byte-identical files, and the committed files equal its output. [R1]
34. `GlbMesh` loads every committed file. Every file has the named primitives, unit-length normals, UVs in 0..1, valid indices, and fits the triangle budget. [R1]
35. Every system id in `emulators.json` maps to a family, and unknown ids map to generic. [R1]
36. `LaunchClock` is monotonic forward, runs backward at 1.5×, clamps at 0 and at the end, and the two windows' times differ only by their own sampling. [R1]
37. The sequence state machine handles every path (preflight fail, start fail, cancel before and after the click, abandon, restart, double A, release) with no illegal state. [R2]
38. No exception from the renderer reaches the user. A thrown error marks the renderer unavailable and the Off path runs. [R2]
39. Secrets: nothing in the sequence touches the RetroAchievements or SteamGridDB keys, logs a game path, or makes a network call. [R2]
40. `canFocus` is never set to true anywhere in the change. [R2]
41. No model names appear in code, commits or docs.

### Performance [R2, measured with JankStats and the workbench's frame log; device values are for the user's check]

42. Per window and frame: at most 8 draw calls, 12,000 triangles, 2 ms render-thread CPU, 3 ms GPU on the Thor. Textures at most 3 MB per window. No allocations per frame in the render loop.
43. First 3D frame within 100 ms of A with the parked view, never later than the 350 ms watchdog.
44. At most 2 frames above 20 ms and none above 50 ms across the 2 s sequence.
45. Memory: textures and bitmaps are freed within 1 s of the overlay's release. Nothing is held while Off. The parked view is destroyed when Home stops.
46. Cold start with Launch animation On is within 30 ms of Off. APK growth is under 300 KB.

### Tests and screenshots

47. JVM tests exist for the items marked "unit test" and for every check above that names a state or number. The existing suites still pass, with these updated: `SettingsModelTest` (wiis rows stay 8), `ThemeSpecTest` (ten sound events and haptics keys), the sound parity test (extended to three events), and `TesterGapsTest`/`HardeningTest` loops over `SOUND_EVENTS`.
48. Robolectric tests cover: Off composes no GL view, On composes one parked 1×1 view per window, the view is non-focusable and hidden from accessibility, touches are swallowed only while active, and the input lock and B behaviour at the root key handler.
49. The workbench captures with Playwright (frames in `app/build/screenshots/launch-*`, or the workbench's own folder):
    - cart family, On: t = 0, 210, 420, 630, 840, 1040, 1240, 1340, 1600, 1900, 2000, in light and dark
    - the other five families: t = 630, 1040, 1340, 1600
    - Short for the cart family at 5 times
    - one failure frame sequence (reversing)
    - No console or page errors.
50. Existing Compose screenshots are unchanged: the Home states look the same with Off, and with On when idle (the parked view draws nothing).

### Workbench and docs

51. The workbench shows the new group with Approve buttons, the setting in its Settings mirror, the three sounds in the sound list, and the preview scrubber and play/pause.
52. The workbench loads with no external script (no CDN) and the meshes and shaders match the files in `assets/launch/` (the embed script verifies the hash).
53. DESIGN.md, SETTINGS.md and BLUEPRINT.md are updated as in section 4. Counts (143 details, "the seven events") are corrected.
54. The report to the lead lists exactly what could not be tested without a device (section 7, risk 1).

---

## 7. Risks

1. **No agent can run Android GL on a device.** The GL glue (about 700 lines) is checked only by review and by the shared shaders, scene and meshes, which are tested in the browser and on the JVM.
   - Mitigations: keep the glue thin; compile and run the same GLSL in the headless browser; log shader compile errors into the Report line; fall back to Off on any failure.
   - The user must judge the first on-device run. Give them a short list: On, Short, a failing launch, B mid-flight, no bottom screen.
2. **SurfaceView z-order and translucency in a Presentation window** (the "window" bottom method). If the overlay shows as opaque or behind the UI on the Thor, the fix is `TextureView` for that window. That is a contained change in `LaunchGlView`.
3. **The first-frame seam.** Hiding the tile and showing the card must happen on the same frame. The tile hides only after the first 3D frame is reported, and the 350 ms watchdog protects the rest.
4. **The hinge gap is a guess.** The real bezel and the different pixel density of the two screens mean the cartridge may look slow or fast through the gap. It is a single token the user can change.
5. **Emulator window animation.** The zero-length custom animation may be ignored by the system. If so, the emulator's own transition plays over the black. It is harmless, and the user should check it.
6. **Branch conflicts.** `HomeViewModel.kt`, `SoundEngine.kt` and `Synth.kt` change a lot on the in-flight branch. Build on top of it. Keep the Off path byte-for-byte as it is.
7. **Theme and sound growth.** Adding events changes every list that loops over `SOUND_EVENTS` (tests, the sounds page, the haptics map, the workbench). Old themes must still work. The `SoundEngine` fallback covers sound. Add the same check for haptics.
8. **Art and snapshot cost.** A snapshot and a 512 px label per launch are small, but a missing or huge art must never block A. Decode off the main thread, cap sizes, and fall back to the placeholder label.
9. **A parked GL context costs memory and a layer.** It is 1×1 and destroyed when Home stops. Check the memory number in check 45.
10. **Cancel and commit race.** One atomic step in the state machine. Test it with a stress loop.
11. **Mirrored code drifts** (Kotlin scene vs JS scene, Kotlin vs workbench shaders). The golden-numbers check (32) and the embed hash (52) guard it.
12. **Android apps are not part of this.** If the user wants apps to play it too, the sequence needs a different origin (the app icon) and a generic cartridge, and it would add 2 s to every app launch.

---

## 8. Questions for the user

The questions below were asked and answered (section 9). Each had a recommended answer.

1. **Build in two rounds?** First the workbench preview, the shapes and all values for you to review, then the Android renderer after you approve the look.
   - Recommended: yes. There are about 60 visual values, and the real renderer is the expensive part to redo.
2. **OK to write the renderer by hand** (OpenGL ES, about 700 lines of our own code) instead of shipping a packaged engine?
   - Recommended: yes. It adds no APK size (Filament would add about +1.2 MB arm64-only, or +4.9 MB with all ABIs, on a 3.8 MB app), and the workbench shows exactly what the app draws.
   - The cost is that the engine-quality shading (clearcoat, image-based lighting) is out of reach. The look is stylised lit plastic.
3. **Do Android apps (browser, Play Store and so on) get the sequence too, with a generic cartridge showing their icon?**
   - Recommended: no, games only, for now. Apps are opened often, and 2 s each would be a tax. Switch, Steam and any unknown system use the generic cartridge.
4. **Should B cancel the launch while the cartridge is still flying** (before it clicks in), with every other button ignored?
   - Recommended: yes. After the click it cannot be cancelled.
5. **Where does the setting live?** I assumed a choice row right under Motion in Wii-S › Clock, hints & motion, so the Wii-S card keeps its 8 rows.
   - Recommended: keep it there. The alternative is a ninth row "Launch animation" in the Wii-S card.

Assumptions made without asking (all Proposed): Switch and Steam use the generic family; bump (not the error sound) plays on a failed launch; the launch chime is replaced by the hum; the bottom screen is centred under the top.

Relevant paths (from the repository root):
- app/src/main/kotlin/app/wiis/launcher/home/HomeViewModel.kt
- app/src/main/kotlin/app/wiis/launcher/home/HeroHome.kt
- emulator/src/main/kotlin/app/wiis/emulator/EmulatorLauncher.kt
- app/src/main/kotlin/app/wiis/launcher/AppGraph.kt
- app/src/main/kotlin/app/wiis/launcher/sound/SoundEngine.kt
- core/designsystem/src/main/kotlin/app/wiis/designsystem/ThemeSpec.kt
- core/designsystem/src/main/kotlin/app/wiis/designsystem/Synth.kt
- design/workbench.html
- docs/DESIGN.md
---

## 9. User answers (2026-12-16)

1. Two rounds: yes. This round is R1 only.
2. Own renderer (hand-written OpenGL ES 3.0, shared GLSL with a WebGL2 workbench preview). No Filament, no CDN.
3. Games only. Switch, Steam and unknown systems use the generic cartridge.
4. B cancels before the click; every other button ignored.
5. The setting is a choice under Motion in Wii-S > Clock, hints & motion (Wii-S card keeps 8 rows).

## 10. As built in round 1
Where the workbench preview differs from the plan above. Each value is a Proposed row in docs/DESIGN.md (Launch sequence, 2026-12-16).

- Short timing: glow 690-950 (260 ms) and fade 800-1100 at 300 ms, retimed for the ramp floors ("Short fade, glow, dim", "Ramp floors").
- Glow radius 1300 dp, a falloff and a bright front ("glowRadiusDp", "glowFalloff", "glowFront").
- Cartridge show scale 1.45, a three-quarter turn of 34 degrees and a 12 degree pitch ("cartShowScale", "unboxTurnDeg", "viewPitchDeg"); the drop is at least 40 dp ("dropMinDp").
- Drop-in, slide-out, card fade, slot-in, dim and drift timings ("dropInMs", "slideOutMs", "cardFadeAtMs", "slotInAtMs", "cardDriftZ").
- Card: 1.30 times the tile as it looks on screen, perspective included, held on the top screen with a 16 dp margin ("cardScale", "cardMarginDp", "cardMinDp").
- Hinge (check 4): the cartridge is on both screens from 940 to 1000 ms, frame at 970 (plan: about 1070).
- Dim floor 350 ms, dim levels at most 70 percent, ramp floors, and one number rule with ranges for every launch number ("Ramp floors", "Number rule", "Number ranges", "Camera limits").
- Workbench-only preview rules: the card picture, keys locked at keydown, a lost view in a reverse ("Card picture", "Keys during a launch", "Reverse and lost view"); `holdMs` and `releaseFadeMs` are wired, `resultWaitMs` and `msaa` are round 2 only.
- Fixed look values (glass, dark and rim colours, shines, LED shading, shadow ramp) are listed as fixed Proposed rows rather than tokens.

## 11. As built in round 2
The Android renderer and everything around it. Code is in `app/.../launch` (plus small changes in `emulator`, `core/designsystem` and the Home and Settings code). No new visual values; every number comes from the approved rows.

- **Renderer.** `LaunchRenderer` (OpenGL ES 3.0, GLSurfaceView) draws the plan from `LaunchFrame` (at most 8 draw calls) using the shared shaders, meshes and `launch.json`. One view per window (`LaunchStage`), parked at 1 dp and non-focusable until a run starts; touches are swallowed while it plays. 4x MSAA when the EGL config allows, else none. Any GL failure reports Unavailable and later launches use the plain path.
- **State machine.** `LaunchSequence` holds an immutable `LaunchRun` in a StateFlow. Cancel and the click are one atomic step, so exactly one wins. `LaunchDirector` drives it on an injected clock (tests use virtual time).
- **Click moment.** `EmulatorLauncher.prepare` checks everything; `start(ready, displayId, animated)` runs at the click. Animated starts use `makeCustomAnimation(0, 0)`. A failure before the click reverses at 1.5x; after it the result wait holds the glow for at most 1.5 s, then the black hold (4 s from A) ends it.
- **Tile picture.** A graphics layer is recorded only for the focused tile (`launchFace`), taken 100 ms after focus and again when art arrives; 512 px at most. The pre-roll waits up to the pre-roll limit (350 ms, approved) for it, then uses a console-coloured stand-in; once the picture has come in (or been given up on at that limit) the first frame has 100 ms more before the run is dropped (a picture already in hand at A has no grace). The real tile is hidden with `WiisTile(hidden = true)` (alpha 0 on the outer box, still composed and focused). The card is the face only: plate, corner tab, badge and title, and no focus ring (the first approval said ring; the user dropped it, 2026-12-20).
- **Input.** The Home root locks keys during a run, swallows the key-up of keys pressed during it, and B, Back or Escape (key down, not repeated) cancels. Games only (apps launch plainly). The bottom Play button runs the same sequence.
- **Setting.** Settings › Clock, hints & motion › Launch animation (On, Short, Off; default On; prefs key `launch_anim`). Android's "remove animations" forces Off. The report shows the setting and the renderer line.
- **Sounds.** Whoosh, seat and hum fire 30 ms early, obey Menu sounds, and can be replaced by a file. The launch chime and error sound are skipped when animated (the sequence has its own).
- **Fallbacks (3.8).** Off, no renderer, no stage on a screen (single-screen run), lost view (300 ms limit then release), screen off or Home stopped (ends the run), failure before first frame (plain message).
- **Not tested without a device.** Real GL on the Thor, the SurfaceView z-order over a Presentation window (a TextureView is the fallback if it is wrong), the hinge feel, the emulator's own window animation, and the JankStats and GPU timings in checks 42 to 46.
- **Workbench.** The Launch animation choice popup mirrors the app's cards (see "Choice popup cards" below); the rest is unchanged in round 2 (round 1 already mirrors the setting, the Clock row value and the sounds).

### Choice popup cards (2026-12-20)
- The option cards (Launch animation, Appearance, Motion, Bottom screen and every other card popup) show up to 4 lines of caption. Approved by the user.
- Icon or picture in a fixed 50 dp band at the top, title right under it, caption below at its own length: icons and titles line up on every card. Proposed.
- Every card is as tall as the tallest card's content (no fixed height), so cards stay even and grow with the font size; text is never clipped at 1.3x or 2x. Proposed (chosen by the user).
- An unfocused card dims its fill only; icon, title and caption stay at full strength (caption at least 4.5:1, asserted in a test). The check mark is a fixed 22 dp circle at any font size. Proposed (chosen by the user).
- The workbench draws the same: flow layout with the row stretching every card to the tallest, caption clamped to 4 lines, fill-only dim.

### Fix round 2 (launch)
- A renderer lost mid-run falls back to the plain launch only in the pre-roll or in play before the click. After B, after a refusal turning back, or while fading after a preflight timeout the overlay just ends (B stays cancelled, a refusal is not launched again).
- A new launch is refused until the previous start has been reported; the screen and keys are not held for it.
- A failure message waiting for the card to be home is shown once if the run ends first.
- Picture wait is the pre-roll limit (350 ms). New Proposed rows: tile picture delay (100 ms), lost view limit (300 ms), first frame grace (100 ms).
- The per-frame palette is parsed once per run (allocation-free colour code, covered by the allocation test). "Starting {title}" is announced once, politely, to the screen reader (section 3.7). A run that has reached black checks for its end every 50 ms, not every frame.
- Dead code removed (`locksInput`, the draw call's palette flag, `hasFace` moved to the test); `LaunchDirector.cancel` takes a plain `(UiEvent) -> Unit`; `LAUNCH_SOUND_EVENTS` sits beside `SOUND_EVENTS`.

### Fix round 3 (launch)
- **Busy.** `LaunchDirector.busy` is true while a sequence runs or the game's start is unreported. `launchGame` and the emulator picker do nothing while busy, so a second A never starts the emulator twice; a `begin` that returns false now only ever means "no animation", never "busy". A start unreported 15 s after the click stops counting (Proposed, `START_TIMEOUT_MS`); a late report only clears its own start.
- **Choice popups.** Cards share the popup's width evenly (the popup is at most the screen less 64 dp wide), so no card is squeezed on a narrow screen. At a large font the popup stops 8 dp above the hint bar (the settings screen reports where the bar starts); a taller card row scrolls, and Up and Down scroll it. The check is a 14 dp mark with a 2.6 stroke in the 22 dp circle.
- **EGL probe.** `LaunchStage` asks EGL on the main thread (a config, then a context made and destroyed) before it makes a view; on failure it reports Unavailable and the Off path is taken. The probe never terminates the shared display.
- **Play art.** The art read for a launch from the Play button is awaited from its own job (`awaitBlocking`), so the 350 ms limit ends the wait even when the read does not return.
- **Art summary (not launch).** `ArtRepository.summarize` looks at the index once. It was needed to stop a cross-test crash (an index replaced between two looks: the key was there, then gone, and `getValue` threw); `ArtSummaryRaceTest` covers it.
- **Smaller.** The frame `dark` flag is written in a `SideEffect`, not during composition; the unused `surfaceUp` is gone; `settleIo` lives in `LaunchTestSupport`; the announcement uses one context. The screen reader is still told with an announcement event (once, from the top window), not a live region: a live region would need a node in the tree for a run that has no visible text. The lint warnings are fixed or suppressed with a reason (`ViewConstructor`: only the stage builds the view; `ClickableViewAccessibility`: the touch listener only swallows, there is no click).
- Workbench: the shorter Launch cards no longer show a double border.

### Fix round 4 (launch)
- **Late reports.** A start that timed out (15 s) and is reported late is dropped when a newer launch has begun (the director and the plain path share one flight number); it never replaces the newer session.
- **Plain launches** (animation Off, no renderer, a fallback) are in flight until reported, with the same 15 s watchdog: a second A after 4 s does nothing.
- **Play art.** Any failure of the read (an out-of-memory decode too) gives the stand-in card; the read is interrupted when the wait is given up (`awaitBlocking` runs it in `runInterruptible`); the card's bitmap is made off the main thread.
- **EGL.** Turning Launch animation Off forgets a failed probe, so On asks the device again.
- **Choice popups.** The hint bar's place is measured in the Settings screen's own space (right under a header too). With too little room the bar wins: the 140 dp floor applies only when there is room above the bar. The scrolling row has 16 dp above and below the cards so the focus ring is never cut; the scroll step is 60 dp; a scrolling row fades 28 dp at each edge with more beyond it; on a card narrower than 144 dp the picture or icon shrinks so the check clears it; above 1x the caption has no line limit (approved 2026-12-21).
- **Workbench.** The flying card is the tile without its ring (no `cardPad`); the choice popup has top-aligned content, 16 px of room for the ring, a row that scrolls at 2x (Up and Down scroll it, edge fades), narrow-card shrink, and a font size and narrow-screen switch in the toggles.
- **Device report (2026-12-21).** On the Thor the top screen dimmed with only the shadows drawn, and the bottom screen stayed dim. Changes: a window with no run clears itself on every frame it is asked for, and a new surface clears at once (before, a surface made after the emulator was never cleared, so the old dim could be swapped in again); a failing renderer clears its window; a driver error after a lit, card or cartridge draw, or a card that is not on the screen for its first 3 opaque frames (its middle pixel does not change when it is drawn), ends the renderer so the run goes the plain way instead of leaving a dim screen. Settings › Report has a "GL" block: GL_RENDERER, GL_VERSION, the EGL config (r g b a depth samples), each shader's result, the last renderer error and the frames each window drew in its last run. `scripts/check-launch-shaders.js` compiles and links the three programs under Chromium's ANGLE (a strict ESSL 3.00 translator) and checks every uniform the renderer sets is active: it passes, so the shaders themselves are not the fault. The root cause of the missing cartridge is not proven without the device: the Report block and the self-checks are there to name it on the next test.
- **Device report 2 (0.8.3-preview2, Adreno 740, OpenGL ES 3.2): root cause found.** The renderer's own "depth test on" flag started each frame as off while the driver kept the test ON from the previous frame's card and cartridge. The dim and the shadows are full-window quads at clip depth 0 (window depth 0.5), in front of every mesh (the z = 0 plane is at about 0.95 with the approved eye, near and far), so with the test on they wrote their depth and the card and cartridge drawn after them were rejected: only the dim and the shadows showed (the workbench always disables the test at the start of the effects, which is why it never showed). Fix: `DepthState` turns the test off at the start and end of every frame (`DepthStateTest`). The top window's 85 frames were a normal run (about 1.4 s at 60 frames per second, until the emulator took the screen at the click), not a stop. The Report's GL block now also gives per side the surface size and viewport, the display's rotation and density, the world rectangle, the last phase and why drawing stopped, the cartridge's and card's middle in pixels at a few moments, the EGL probe's time on the main thread, and a draw check. (Round 5 had a pixel readback of the card's middle; it never ran in Short mode, so round 6 replaced it with occlusion queries, below.) MSAA 4 is unchanged (not implicated).
- **Device report 3 (0.8.3-preview3): the bottom screen stayed on the last frame.** The 3D now drew, but a surface on top keeps showing its last buffer until it is hidden, and a 1x1 parked view kept it. `LaunchGlView.setShown` takes the view out of the window (`GONE`, after one more clearing frame is requested) once the run and the 120 ms park are over, on both sides, and shows it when a run begins. It starts hidden. The Report says `GL view now: visible/hidden` per window. Tested for every end path in `LaunchViewHiddenTest`.
- **Fix round 5.** (1) A window that stops (Home stopped mid-run) hides its view and stops swallowing touches from its own lifecycle observer (recomposition is paused then); on resume it follows the sequence again. (2) The card pixel check counts a frame only when the corner control reads as dimmed (the dim is at least 0.2) and there is room above the dim; a card counts as drawn when it adds at least a tenth of what the dim left at its middle (a see-through face passes, a rejected card adds nothing), for any card alpha of 0.5 or more, so it also runs in Short mode. (3) The stage registry counts stages per side. (4) Hiding the view no longer overwrites the Report's stop reason. (5) Warm-up: on resume the view stays in the window at 1 dp, drawing only a cleared frame, until its programs are built (at most 1.5 s with a surface, 0.3 s without), then is hidden; the context outlives the hidden surface. (6) The choice popup's row room is 20 dp (was 16): the ring's top was cut by 1 dp in the bob.
- **Fix round 6.** (1) The card check is now an occlusion query (`GL_ANY_SAMPLES_PASSED`, ES 3.0 core) around the card's and the cartridge's draws, with one around the dim (which covers the window, so it always has samples) as the control. Results are read a frame or two later and never waited for; 3 frames in a row with no samples on a judged draw end the renderer (the launch goes the plain way). It reads no pixels, so a see-through picture cannot fail it, and it works in Short mode (the card is opaque for under 6 ms there, but the cartridge is judged for the whole fly-in). The cartridge is judged only once it is a whole cartridge's height clear of the slot's clip line, where hiding it is on purpose. (2) The 3D view keeps rendering at ON_PAUSE and stops (and is hidden) at ON_STOP: a window the emulator is opening over keeps drawing the glow, the fade and the black hold until it is covered. User-facing limit, accepted by the user 2026-12-22: an emulator that shows its window at once covers the glow and fade, and the game still starts at the click (no delay added). (3) A parked window with a run up clears its frame. (4) The Report lists counts of skipped files, not their paths.
- **Fix round 7.** The cartridge begins wholly behind the card, and the card writes depth, so a correct driver gives the cartridge no samples: judging it then dropped healthy launches. The cartridge is now judged only in frames that have no card draw at all (nothing can cover it), and only once it is a whole cartridge's height clear of the slot's clip line. In On mode the depth bug (every mesh rejected) is caught by the card's query, which is judged at the start; in Short mode, where the card lasts a frame or two, by the cartridge's. A verdict now takes only that launch plain (`LaunchRendererStatus.Rejected`: the run is dropped, the renderer stays and tries again next launch); a second verdict in a row makes the renderer Unavailable for the process. A pass resets the count.
- **Fix round 8.** (1) Verdicts are counted per run: a run that passed a judged draw and was given no verdict resets the count; a pass inside a run that later gets a verdict does not. So a driver that draws only the card gets a verdict on every launch and the second in a row switches the renderer off. (2) The cartridge is judged when no card is in the frame, or when its bounds on the screen (its mesh box projected through the frame's matrices) do not touch the card's (plus a small gap), and some part of it is surely above the slot's clip line (see round 9); so a cartridge-only failure is also found in On mode. (3) The card is judged whenever it is in the plan, whatever its opacity (a query counts samples, not colour), and the miss count carries across launches until a draw passes. (4) Up to 4 batches of queries are in flight at once, so a driver that answers up to 3 frames late loses no judged frame. In the tests (every mode, shape, tile, rate and query lag of 0 to 3) a broken driver is given a verdict on its first launch; no healthy launch is ever given a verdict (tested over every mode, shape, tile, rate, query lag, world and B at every 10 ms).
- **Fix round 9.** (1) The cartridge is judged once the largest ball inside its box reaches above the slot's clip line by 1 dp (it was: its centre a whole cartridge's height above the line, which one-screen launches never reach). A query counts any sample, so a half-hidden cartridge passes on a healthy driver; the box is closed, so some of its surface is above the line. (2) One verdict count for the launch lives in `LaunchSequence` (`verdictOn`, `passedOn`): a run counts once however many windows give it a verdict, and a run that passed and had no verdict in any window resets the count. (3) The Report line for a first verdict no longer says the launch went plain (the verdict can arrive after B or after the click): it says a draw check failed once, the animation stays on, and it is checked again next launch. (4) Workbench: the choice popup's first look uses layout sizes (offsets) with the app's 20 px of room, and is placed again after 0.8 s (the scale-in and font layout) unless a key has scrolled it.
- **Fix round 10.** (1) The card is judged only while some spot of it on the screen lies outside the slot plate's outline, its own triangles (a box round the plate also takes in the open space between its raised parts, and left the card of a handheld game from the bottom-middle tile unjudged; the plate writes depth, so a card wholly behind it has no samples on a healthy driver: the tester's one-screen Short launch from the bottom-middle pinned tile, turned back after a failed start, was switched off on a working driver). (2) Misses are joined only across judged frames: a frame with no judged draw of that kind breaks the run, so two separate exposures are not added together (the miss count still carries across launches). (3) Turning Launch animation Off clears the shared verdict count too, so the next On starts afresh. (4) Workbench: a choice card taller than the row always opens at its end (the same answer on every placement, so a later one never moves it); the placement is repeated on the next frames and at 0.8 s unless the user has scrolled (keys, wheel or touch); a redraw and the Settings reveal keep the scroll; a row taken off the page no longer records its scroll as 0. `scripts/check-choice-wheel.js` checks a wheel scroll is kept. This round's fixes were finished by the lead while the helpers were at their usage limit; the tester, breaker and reviewer check them as usual.
- **Fix round 11.** Workbench and its scripts only: a choice popup opened while the one before it is still closing is placed afresh (`scripts/breaker-r10-choice-reopen.js`), and `scripts/check-choice-wheel.js` tries its wheel step again until it lands on the popup.
