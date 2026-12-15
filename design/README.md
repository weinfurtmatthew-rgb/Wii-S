# Design files

| Path | What it is |
|---|---|
| `screenshots/` | 2× PNGs of each 390 × 844 screen, numbered in flow order. `00-overview.png` shows them all. The `b`, `c` and `d` files show interaction states (Progress on 7 days; the New habit sheet with Once, Every few days and Count). `12-design-language.png` is the style board. |
| `mockups/` | The same screens, clickable. Open `index.html` in any browser. Checkboxes, the water counter, the weigh-in stepper, date picking, ranges and the habit options all work. |
| `mockup-source/` | The original Claude Design canvas files (`.dc.html`) and the canvas layout (`canvas.json`). |
| `tokens.css`, `tokens.json` | Design tokens. Use these values only. |
| `sample-data.json` | Data in the backup format that recreates the screenshots when today is 2026-12-01. |

## Reading a `.dc.html` mockup

Each file is plain HTML with every style inline, so sizes, colors and spacing can be read straight off the markup. The template syntax:

- `{{name}}` is filled from the object returned by `renderVals()` in the `<script data-dc-script>` block at the bottom.
- `<sc-for list="{{items}}" as="item">` repeats its children for each item.
- `<sc-if value="{{flag}}">` shows its children only when the flag is true.
- `<dc-import name="Calendar">` draws another screen underneath a sheet.
- `onClick="{{handler}}"` binds a click to a function from `renderVals()`.

`renderVals()` holds the sample numbers and small display rules, such as how the day strip and calendar ribbons are computed. Treat it as a reference for behavior, not as code to copy: the real rules are in `docs/SPEC.md`.

`mockups/dc-runtime.js` is a tiny renderer that lets these files run in a normal browser. It's reference tooling only and isn't part of the app.
