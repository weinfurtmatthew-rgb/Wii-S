# Plan: replace the Home → Settings flip, and make Settings feel hand-made

Written by the decoder on 2026-12-16; the user's answers are at the end. Every agent works from this file.

## 1. The request

The user said, verbatim: "Let's look at settings again, it feels too ai generated. Instead of flipping, find a better animation that's still within the motion and design docs."

Earlier answers that still hold:
- Popups balloon out of the status pill.
- Pages inside Settings slide.
- The Motion setting has three levels: Off, Calm and Normal.
- The bottom screen shows hints only while Settings is open. This plan's item H revises it, and the user chose that.

## 2. The user's decisions (2026-12-16)

| Question | Answer |
|---|---|
| Q1. Which transition replaces the flip? | **Option 3: grow out of the status pill** |
| Q2. How far should the "less AI" pass go? | **Everything (tier 3): items A, B (B1), C, D, E, F and H, plus the big-value pane layout** |
| Q3. Where does the colour come from? | **A colour per card** |
| Card colours | **The builder proposes three from the existing `systemColors` palette.** They go in DESIGN.md as Proposed. |
| Q4. The drawings | **Colour them in the card's colour.** The tier-3 option text said "coloured drawings". |
| Q5. The bottom screen | **Shorten the card and show the card's drawing, colour and title large.** Back and Done stay. |

## 3. The transition: grow out of the status pill

**What happens**
- Settings is revealed through a rounded rectangle that grows from the status pill's bounds to the full top screen.
- The contents are revealed, not scaled. Settings is laid out at full size and clipped to the growing rounded rectangle, whose corner radius eases from the pill's radius to 0 (or to the screen's own corner radius).
- Home stays where it is, dimmed to 25% under the reveal, using the quick panel's existing dim.
- Closing shrinks the shape back into the pill, and Home un-dims.

**Origin**
- The origin is always the pill: on Home that is Home's pill.
- Inside Settings the header has its own pill at the same place, so nothing jumps when the reveal ends.
- If the two pills are not at the same position, that is a finding. They must line up, or the reveal must end on Settings' pill.

**Timing by Motion level**
- **Normal:** `smooth()` (HeroHome.kt:2241, a critically damped spring with no overshoot), 380 ms (`motion.pageSlideMs`).
- **Calm:** a 220 ms fade.
- **Off:** instant.

**Rules shared with the other options**
- These open Settings: tapping Start; Select menu → "Wii-S settings"; the quick panel's "All settings" and its rows; the bottom Quick page's "All settings".
- Each of these reverses the transition: B on the landing page, Start, and the bottom screen's Back and Done.
- Start or B pressed mid-motion reverses at once from the current position by retargeting an `Animatable`. It never restarts and never queues. Changing Motion mid-reveal: Off takes effect at once (the reveal snaps to where it is heading); Calm and Normal changes wait until the reveal is settled (fully open or closed), and reversing mid-motion keeps the level being drawn.
- The page that is leaving takes no focus, keys or taps. Use `canFocus = false` only, never `true`.
- The pill, the backdrop and the dots never jump. Light and dark behave the same.
- Settings opens at its last route: the landing page, a card page or a level-3 page.

**Quick panel → All settings**
- The pill stays still, so the panel may deflate into the pill while Settings grows out of it.
- The two must not fight: no double dim, and no flash.
- If they can't be made to look right together, snap the panel closed and say so in the report.

**Remove**
- `CardFlip` (SettingsMotion.kt:228-265), `CARD_CAMERA_DP` and `CARD_SHRINK`, and their use at HeroHome.kt:521-523 and ~635-642.
- Keep `lastRoute` (HeroHome.kt:365-367), the focus restore (368-380) and the `inSettings` key handling (467).
- In the workbench, remove the `.cf` CSS, `renderTop`'s `CARD` state (about 3103-3121) and `MOTION_MS.card` (3092). Replace them with the reveal.

**Focus**
- On close, focus returns to the element that opened Settings (`restoreFocusedChild`).
- Check that focus does not land while the shape is still shrinking.
- On open, focus goes to the first card or the remembered row.

## 4. Making Settings feel hand-made (all chosen)

### A. Colour per card
- **Evidence:** top-1 has a tinted backdrop and tiles, but settings-01 and -02 are neutral grey. The cause is SettingsScreen.kt:300-301, which uses `BgSubject.Plain`, so `DotsBackground` pools ink (Backdrop.kt:130).
- **After:**
  - My Thor, Wii-S and Accounts & help each own one colour from `systemColors`. The builder proposes them, giving the reason for each.
  - The backdrop glow follows the focused card on the landing page, as Home does with tiles. Inside a card it keeps that card's colour.
  - Add `BgSubject.OfColour` (new, small).
  - The card's colour tints its drawing accent (LandingCard already passes `style.accent`, SettingsScreen.kt:506), the open-row marker, and the "on" state of its switches.
- **Must stay:**
  - The one 3 dp mint focus ring.
  - Hint badges and focused text keep their present colours.
  - Text contrast stays at least 4.5:1, and controls and focus at least 3:1, in light and dark.

### B. Landing cards (B1)
- **Evidence:** settings-01 shows three identical white boxes, each with a drawing, a bold title and two grey lines ending ", …". The radius is 24 where the radius scale says 18.
- **After:**
  - Keep the drawing and the title.
  - Replace the grey list with a strip of the card's real row icons (`TILE_ICON_PATHS`): 20 dp icons, 8 dp apart. Nothing is truncated.
  - Each card gets its colour edge at the tile-ring width, as Home's tiles have.
  - Fix the radius to follow the documented scale. If 24 is deliberate, say so and cite the DESIGN.md row.

### C. Detail panes
- **Evidence:** settings-10-thor-0, -11-wiis-0 and -12-help-2. Every pane repeats the same template: a title that repeats the row name, a grey sentence that restates it, a grey/black table and a black pill.
- **Cut every sentence that only restates the title.** For example:
  - "How much is left and how it's charging." (Battery)
  - "This Thor and this version of Wii-S." (About)
  - "Everything else is in Android's settings."
  - "Choose a network and type its password here; Android confirms it." (rows/Details.kt:86)
- **Keep a line only when it says something the user can't see**, such as a permission, a caveat, or where a key goes.
- **Big-value layout:**
  - Drop the duplicated heading, or make it the status line.
  - Lead status panes with one big value, the way Battery shows a big "76%" (settings-10-thor-5) and Storage shows its bars.
  - For Wi-Fi the big value is the network name with the signal bars. Demote the rest of the table.
  - Apply the same layout to Bluetooth, Screen, Sound, Storage, Controllers and Time, wherever a status leads.

### D. Drawings
- Colour the line art in the card's colour. Use the existing illustrations; don't redraw them.

### E. Copy and defects
- **settings-12-help-0-ra** shows "Not sign…" cut mid-word, which contradicts SETTINGS.md's 48 dp rule. Fix the wording ("Signed out") and the rule.
- **settings-20-wifi-networks** has a footnote that fades under the list. Shorten it.
- **Stale motion text** to update:
  - rows/Choices.kt:61, "Panels fold out and pages flip";
  - ThemeRepository.kt:17, "folds and flips";
  - workbench.html:3264.

  The Normal subtitle should describe what Normal now does: popups and Settings grow out of the status pill, and pages slide.

### F. Choice popup (settings-30)
- **Today:** four near-white cards, each with a 22 dp icon in the top-left and an empty middle.
- **After:**
  - Appearance shows real previews: a small light swatch and a small dark swatch, and "As the theme says" / Android showing both.
  - Motion shows a small preview of each level, a static drawing is fine.
  - Other choices keep plain cards, with the icon about 40 dp and centred.

### G. Not changing
- The focused-row fill stays grey. This is by design ("fills only for menu rows").

### H. Bottom screen while Settings is open
- **Evidence:** bottom-settings-1 and -3 show a mostly empty white card: an "On the top screen" label, then a sentence the badge row repeats.
- **After:**
  - Drop the label and the sentence.
  - Show the current card's drawing (coloured), its colour and its title large, and keep the badge row of button hints.
  - On the landing page, show the focused card's drawing and title.
  - Back and Done are unchanged (56 dp). The keyboard still takes over while typing.
  - Every touch target stays at least 44 dp.

## 5. Files

**Transition**
- `settings/SettingsMotion.kt`: remove CardFlip, add the reveal host.
  - Reuse `smooth()` (move it out of HeroHome.kt:2241 so it can be shared), `SettingsMotion.ease`, `CALM_SLIDE_DP` and `clipLoose`.
  - Reuse the pill-bounds plumbing already used by the balloon (`onGloballyPositioned` and the local that carries it).
- `home/HeroHome.kt`: the call sites listed in section 3.
- `rows/Choices.kt`, `theme/ThemeRepository.kt`: the text.
- Tests:
  - `SettingsMotionScreenshots.kt`, about lines 235-275: homeFlipsToSettings, settingsFlipsBackToHome, calmHomeFade and offHomeIsInstant become reveal tests.
  - `settings/SettingsMotionTest.kt`, lines 38-46.

**Feel**
- `settings/SettingsScreen.kt` (300-301, 480-516)
- `ui/Backdrop.kt`
- `settings/SettingsModel.kt` (colour per card)
- `rows/Details.kt`, `rows/DetailParts.kt`
- `settings/SettingsValues.kt`
- `rows/Choices.kt`, `SettingsPopups.kt`
- `settings/SettingsBottom.kt`
- `core/designsystem` Illustrations, if the accent plumbing needs it

**Workbench**
- `design/workbench.html` mirrors every change above, at the same durations.

**Docs**
- `docs/SETTINGS.md`: the Animations section, the bottom-screen section, the panes and the 48 dp rule.
- `docs/DESIGN.md`: mark the Home flip row Superseded and add a new "Settings feel (2026-12-16)" Proposed table.
- `docs/BLUEPRINT.md:638`.

**Don't duplicate:** `smooth()`, `PAGE_GAP`, the dock rise values, `SettingsMotion.spec` and `ease`, `slideLayer`, and the `MotionLevel` plumbing.

## 6. Design values

**Existing**
- `motion.pageSlideMs` 380, `smooth()`
- Calm fades 220/160/120
- The balloon spring 0.6/200 and deflate 220
- The quick-panel dim 25%
- The mint ring 3 dp with a 1 dp gap
- The `systemColors` palette
- The row icon size 20 dp

**New (Proposed, into DESIGN.md)**
- Reveal: starts at the pill's bounds and radius, ends at the full screen, 380 ms on `smooth()`. Home dims to 25%.
- The three card colours.
- The card colour edge width.
- The icon strip: 20 dp icons, 8 dp apart.
- The big-value pane layout: size and weight of the big value.
- Choice previews: about 40 dp icons, swatch sizes.
- The bottom card layout: drawing size and title size.
- Any other value you have to invent.

## 7. Acceptance checks

1. `CardFlip`, `CARD_CAMERA_DP` and `CARD_SHRINK` are gone. A grep for "flip" in app/src/main and the docs finds no card flip described as current. Unrelated hits such as the page-slide direction class are fine.
2. Start on Home plays the reveal from the pill.
   - Off is instant, Calm is a fade, Normal is the reveal.
   - Frames at about 25%, 50% and 75% are captured for each level, light and dark.
3. B on the landing page, Start, and the bottom Back and Done each shrink it back into the pill. Closing from a deep page first steps back page by page, and only the final close animates.
4. Start or B during the open or the close reverses at once from the current position. Nothing restarts or queues.
5. During the motion the leaving page takes no focus, keys or taps. There is no `canFocus = true` anywhere in the tree.
6. After close, focus is back on the Home element that opened Settings. After open, focus is on the first card or the remembered row.
7. The pill never moves or jumps. The reveal's end matches Settings' header pill exactly. There is no colour jump, in light and dark.
8. Quick panel → All settings: the panel and the reveal don't fight (no double dim, no flash). Otherwise the panel snaps closed, and the report says which was done.
9. Tapping the pill mid-transition works only on the arriving page.
10. The bottom screen shows its new Settings card on open and Home's page on close, with no flash or half state.
11. Rotation or process death with Settings open restores the route at rest.
12. The Motion row, its subtitle and the workbench no longer mention folding or flipping. The Normal subtitle describes the reveal and the slides.
13. The duration unit test asserts the new numbers: Off 0, Calm 220, Normal 380.
14. The balloon, page slide, row cross-fade and pill tap behave exactly as before (settings-motion-01…14 and 31…35 mean the same).
15. SettingsMotionScreenshots is updated with these reveal tests: open early/mid/late, close mid, Calm, Off, and Start during open reverses. Image names stay consistent and at 2×.
16. The full check in docs/WORKFLOW.md passes: tests, lint on all four modules and the release build.
17. The workbench plays the same reveal at the same durations for Off, Calm and Normal. Playwright frames are taken, with no console or page errors.
18. SETTINGS.md and DESIGN.md describe the new behaviour. New values are only in the Proposed table, and the flip row is marked Superseded, not deleted. BLUEPRINT.md is updated.
19. No detail pane sentence restates its title. Nothing is cut mid-word anywhere in Settings, including "Not sign…". The Wi-Fi footnote is shorter.
20. For each card, the backdrop glow, drawing accent, open-row marker and switch-on colour follow the card's colour, in light and dark. The focus ring is still the one mint ring. Text contrast is at least 4.5:1, and focus and controls at least 3:1.
21. The landing cards show the icon strip, not the grey list. Each card has its colour edge, and the radius follows the scale.
22. Status panes lead with one big value. The Wi-Fi pane shows the network name and signal big.
23. The Appearance and Motion choices show previews. Other choices use a centred, larger icon.
24. The bottom Settings card shows the drawing, colour and title large, with no explanatory sentence. All touch targets are at least 44 dp. The keyboard behaviour is unchanged.
25. There are before/after screenshots of every changed screen, light and dark, top and bottom.
26. Every new or changed value is in the Proposed table.

## 8. Risks

- **Focus and popup logic.** The flip is tied into Home's focus, popup and Select-menu logic, and HeroHome blocks Home's keys by `popup`. Keep that behaviour exactly; acceptance checks 4 and 5 guard it.
- **Focus restore timing.** `LaunchedEffect(popup)` now fires when the close starts. Make sure focus doesn't land on a dimmed or half-covered Home.
- **The pill must stay put.** The two pills have to line up, or the reveal visibly jumps at the end.
- **Contrast.** Colour can break contrast in either theme, so measure it.
- **The workbench drifting from the app.** Update it in the same change.
- **"Feels AI-generated" is subjective.** Build exactly this list and nothing more.
