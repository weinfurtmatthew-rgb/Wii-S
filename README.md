# Wii-s

A dual-screen game launcher for the **AYN Thor**: Android 13, built with Kotlin and Jetpack Compose. Its look mixes retro warmth with modern polish.

- **Plan:** [`docs/BLUEPRINT.md`](docs/BLUEPRINT.md) covers the architecture, roadmap and decision log.
- **Current iteration:** 4, Draft 4: a light look (from Cocoon and iiSU) with glossy cards, a navy dark mode, solid colour console tiles and corner tabs, and bottom-screen pages for details, play stats and RetroAchievements. Every visual and sound detail is a theme token you approve in the Design Workbench ([`design/workbench.html`](design/workbench.html), process in [`docs/DESIGN.md`](docs/DESIGN.md)).
- **Box art sources:** [`docs/SCRAPING.md`](docs/SCRAPING.md). **Hardware spike:** [`docs/SPIKE.md`](docs/SPIKE.md).

## Download

Every push builds an APK in GitHub Actions (**Actions → Android → latest run → `wii-s-apk`**).
Pushing a `v*` tag publishes a GitHub Release with the APK attached.

## Setup

1. **JDK 17 or newer** (21 is what development uses; CI uses 17).
2. **Android SDK** with the pieces the build needs:
   ```sh
   sdkmanager "platforms;android-36" "build-tools;35.0.0" "platform-tools"
   ```
3. **`local.properties`** in the repo root (not committed) pointing at it: `sdk.dir=/path/to/android-sdk`.
4. Optional, behind a Maven mirror: `-ProbolectricRepo=<mirror url>` makes Robolectric download its Android image from there. `-PwiisFonts=<folder of TTFs>` lets screenshot tests use the theme's fonts instead of the system font.
5. Run the tests and lint the way CI does:
   ```sh
   ./gradlew testDebugUnitTest :app:lintDebug :emulator:lintDebug :core:designsystem:lintDebug :core:system:lintDebug
   ```
   On a small machine add `-Dorg.gradle.jvmargs=-Xmx2g --max-workers=2`.

The full build, test and release-APK steps are in [`.github/workflows/android.yml`](.github/workflows/android.yml).

## Build

JDK 17+ and an Android SDK with platform 36.

```sh
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # registry, detection, intents, theme, synth parity, art naming, home model, dock, blur, stats, RetroAchievements
./gradlew :app:testDebugUnitTest -Pscreenshots -PwiisFonts=<folder of TTFs>   # renders the top screen to app/build/screenshots/
```

Screenshot tests are opt-in (CI skips them). They download Robolectric's Android 13 image on first run; behind a Maven mirror add `-ProbolectricRepo=<mirror url>`. Without `-PwiisFonts` they use the system font instead of the theme's Google Fonts.

## Modules

| Module | Purpose |
|---|---|
| `:app` | Top-screen `HomeActivity`, bottom-screen `CompanionActivity`, spike screen, app graph |
| `:core:designsystem` | Theme schema (`ThemeSpec`, `assets/theme/default.json`), sound synthesiser, themed `WiisTile`, glass, console line drawings, backgrounds |
| `:core:system` | Installed apps through `LauncherApps`, battery and Wi-Fi status, display probe |
| `:emulator` | Emulator registry (`assets/emulators.json`), ROM scanner, launcher, diagnostics, box art (`art/`) |
| `design/` | Design Workbench page (source of the published artifact) |
| `:benchmark` | Startup and scroll Macrobenchmarks |
| `build-logic` | Gradle convention plugins |

Wii-s is an independent project. It is not affiliated with or endorsed by Nintendo or AYN.
