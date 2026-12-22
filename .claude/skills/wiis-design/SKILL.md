---
name: wiis-design
description: Front-end design for Wii-S, the dual-screen AYN Thor launcher. Design new screens and mock-ups, review or critique how something looks, and write its Compose or workbench UI code. Use it for any change a person would see, hear or feel in Wii-S - a screen, tile, card, popup, row, icon, colour, font, spacing, wording, focus ring, animation or sound - on the top screen, bottom screen, TV or workbench, and whenever something should look more polished, production ready or less AI-made, even when the request never says "design" ("this looks off", "looks ai generated", "make the outline thicker", "add a button for X").
---

# Wii-S design

The owner decides every visual detail, however small. Your job is to make each decision easy: do the work, show it, recommend one option, and let them choose. A value you slip in without saying so is the worst mistake here, worse than an ugly mock-up.

## Where the truth lives

Values change, so look them up each time instead of trusting memory or a number repeated elsewhere.

| Need | Look in |
|---|---|
| Whether a value is approved, and why it is what it is | `docs/DESIGN.md`. It is long: grep it for the thing you are changing. Later rows supersede earlier ones |
| The value itself | `core/designsystem/src/main/assets/theme/default.json`, read through `ThemeSpec.kt` |
| How Settings behaves | `docs/SETTINGS.md` |
| What the product is meant to be | `docs/BLUEPRINT.md` |
| How it looks and moves | `design/workbench.html` |
| How console interfaces stay polished, in the hand and on a TV | `references/console-polish.md` (in this skill) |
| How a change gets built and shipped | `docs/WORKFLOW.md`. This skill does not replace that loop |

What the status words mean:
- **Approved**: change it only when the owner asks. If you think it is wrong, say so as feedback.
- **Your answer**: the owner chose the direction. Treat it as approved, but details around it may still be Proposed.
- **Proposed** or **Draft**: in use, not settled. Match it for consistency, and say that it is still open.

Only the owner's own words turn a value into Approved. An agent's report, a passing test or a finished build does not.

## The two screens

- **Top**: 833 x 468 dp, used with a controller. Everything reachable must take focus, and focus must always be visible.
- **Bottom**: 538 x 468 dp, touch only. Targets are at least 44 dp. Its window never takes focus or Android's keyboard, so never design a text field there that relies on them, and never set `canFocus = true`.

For every design, say what each screen shows, including when it is simply unchanged.

## The style

The owner wants a warm, chunky, playful console feel: glass panels over game art, colourful tiles, original line drawings. They rejected an earlier Settings pass because it felt "too ai generated". What fixed it, and what to carry forward:

- **Fewer words.** Cut headings and sentences that repeat the title. Lead with one big value, then the controls.
- **Colour that means something.** A console's colour, or a Settings card's own colour. No decoration for its own sake.
- **Motion with an origin.** Things grow from what opened them (Settings and popups come out of the status pill) and pages slide the way you are going. No spins or flips.
- **One focus style.** One ring at a time: a card's coloured edge steps aside while the card is focused.
- **Shared shapes.** Take corners from the radius scale in DESIGN.md ("One radius scale").
- **Whole things only.** Show a row or value whole or not at all. Never cut it off or end it in "...".
- **Original art.** No console makers' logos.

Wording is plain, short and in sentence case. It says what happens ("Holding goes Home"), and uses "..." plus the hand-off arrow only when a button leaves Wii-S. Reuse the words Wii-S already uses.

## Production ready, not AI-made

The owner's bar: every screen should look like it shipped on a real console. Generated interfaces give themselves away through sameness and filler, so hunt for these before showing anything.

| Gives it away | Do this instead |
|---|---|
| Purple-to-blue or neon gradients, glowing edges, hex grids, "gamer" styling | Game art, console colours and the theme's calm surfaces |
| Rows of identical rounded cards, each with an icon, a heading and a sentence | Let importance set the size: one clear lead, then quieter things |
| Web habits: top navigation bar, page scrollbar, hover effects, search box in the header | A fixed screen, a visible focus ring and button hints |
| Slogans and filler ("Elevate your play") | Labels that say what happens |
| Invented ratings, sizes, studios or controls that do nothing | Only what Wii-S really knows and can do |
| Emoji or mismatched stock icons | Wii-S's own line icons, with one stroke weight |
| Everything centred, evenly spaced and equally loud | Alignment to shared edges, and spacing that groups what belongs together |
| Only the perfect case drawn | Long names, missing art, empty lists, large text and errors, all designed |

Then ask, looking at the picture: could this screen belong to any app? If so, it isn't finished. What makes it Wii-S should be obvious.

Read `references/console-polish.md` when you design or review a whole screen, anything for the TV, or anything about focus and input. It covers handheld against TV, input feel, look and layout, and lists where Wii-S deliberately differs from common console advice.

Before you show it, check:
1. It works in the hand and, if it can appear on a TV, from across a room inside the safe margin.
2. Everything on the top screen or a TV works by controller alone, everything on the bottom screen by single taps, and Back returns to the exact item left.
3. Every detail and control shown is real.
4. None of the giveaways above are left.

## Designing something new

1. **Find what exists.** Look for the closest screen and its DESIGN.md rows. Reusing a component beats inventing one.
2. **Settle the big questions first.** Ask only what changes the design: where it lives, what it shows, what the buttons do. Use the question tool with two to four concrete options, your recommendation first, each saying what the owner would see. Settle small values yourself as Proposed.
3. **Mock it up in the workbench**, so it uses the real theme and proportions. Where the look is open, show two or three options that really differ, not one idea in three shades.
4. **Send pictures, not descriptions.** The owner is often on a phone: send screenshots of the relevant states, light and dark, at `deviceScaleFactor: 2`. For motion, send a few frames or a short recording.
5. **List every new value** with its status in a table like DESIGN.md's (`Detail | Value | Status`), and call out any that change an approved one. Ask for approval in one question, not one per value.
6. **Record the answer** in DESIGN.md with the date, for exactly what the owner saw. Leave anything they were not shown as Proposed.

Cover the states people forget: empty, loading, error, no permission, very long names, missing art, one item, hundreds of items.

## Reviewing a design

Look at real pictures (`app/build/screenshots` or the workbench), never only at code. Check:

- **Values**: each matches the theme or DESIGN.md, or is listed there as Proposed.
- **Text**: nothing clipped, overlapping or crowded at 1x, 1.3x and 2x font. Whole rows only.
- **Contrast**: at least 4.5:1 for text and 3:1 for focus and controls, in light and dark, measured rather than judged by eye. If the owner has knowingly accepted less, that stands.
- **Focus**: visible, never lost, never two rings, and in a sensible order in every direction. Everything can be reached and scrolled into view.
- **Touch**: bottom-screen targets of at least 44 dp.
- **Motion**: right in Off, Calm and Normal, with no flicker, jump, wrong first frame or blocked input.
- **Match**: the app and the workbench agree, and so do both screens.
- **Polish**: none of the giveaways in "Production ready, not AI-made". These are findings, not matters of taste.

Report the most serious first. For each finding give where it is, what is wrong, which rule or DESIGN.md row it breaks, and the exact fix. Keep matters of taste in a separate list for the owner to decide, and say what works and should stay.

## Writing the code

- **Take values from the theme.** Read them from the style (`ThemeSpec`, `WiisStyle`). A new number gets a token or a named constant, plus a DESIGN.md row.
- **Reuse the parts.** Look here before writing a new one:

| Where | What is there |
|---|---|
| `core/designsystem` | `glass`, `WiisTile`, `Icons.kt`, `Illustrations.kt` |
| `launcher/ui` | `GameTile`, `HintBar`, `wholeCard`, art loading |
| `settings/controls` | `SettingButton`, `SettingSwitch`, `SettingSlider`, `SettingChoiceRow` |
| `settings/rows/DetailParts.kt` | `DetailPane`, `BigValue`, `Note`, `SubHeading`, `ChoiceControl` |
| `settings/SettingsMotion.kt` | Balloon, reveal and slide |

- **Respect the motion level.** Off changes instantly, Calm fades and does not overshoot, Normal is the full version.
- **Give icons and controls spoken labels**, and never let colour alone carry meaning.
- **Change the workbench too**, in the same piece of work. The owner reviews there, so a mismatch means they approve something they will not get.
- **Prove it with screenshots**: light and dark, 1x, 1.3x and 2x font, on each screen it touches. Open the pictures and look at them; a passing test does not show that something is ugly. Run the workbench in Playwright with no console errors.

The build commands are in `docs/WORKFLOW.md`.

## Finishing

Tell the owner in plain words what they will see, what is still Proposed, and anything you were unsure about. Keep it short and send the pictures.
