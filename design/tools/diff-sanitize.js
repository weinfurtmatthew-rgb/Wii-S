// Differential check for the launch limits: reads cases written by SanitizerDifferentialFuzzTest, runs the workbench's
// LaunchJS.sanitize / marks / canCancel over each, and writes the numbers back so the Kotlin test can compare them.
//
//   node design/tools/diff-sanitize.js <cases.json> <out.json>
//
// No browser and no network: the LaunchJS block is cut out of launch-preview.js and run on its own.
const fs = require("fs");
const path = require("path");
const [inFile, outFile] = process.argv.slice(2);
const html = fs.readFileSync(path.join(__dirname, "../workbench.html"), "utf8");
const proposal = JSON.parse(/<script type="application\/json" id="proposal">([\s\S]*?)<\/script>/.exec(html)[1]);
const src = fs.readFileSync(path.join(__dirname, "launch-preview.js"), "utf8");
const start = src.indexOf("const LaunchJS = (() => {"), end = src.indexOf("\n})();\n", start) + 6;
const LaunchJS = new Function("PROPOSAL", src.slice(start, end) + "\nreturn LaunchJS;")(proposal);
// The workbench's own merge (design/workbench.html deepMerge): a theme file is laid over the proposal.
function deepMerge(base, over) {
  if (Array.isArray(base) || typeof base !== "object" || base === null) return over === undefined ? base : over;
  const out = { ...base };
  if (over && typeof over === "object" && !Array.isArray(over)) for (const k of Object.keys(over)) out[k] = k in base ? deepMerge(base[k], over[k]) : over[k];
  return out;
}
const cases = JSON.parse(fs.readFileSync(inFile, "utf8"));
const out = cases.map((c) => {
  try {
    const k = LaunchJS.sanitize(deepMerge(proposal.launch, c.launch));
    const r = { eyeDp: k.eyeDp, near: k.near, far: k.far, reverseSpeed: k.reverseSpeed, glowPeak: k.glowPeak };
    for (const mode of ["on", "short"]) {
      const t = k[mode], m = LaunchJS.marks(t);
      for (const f of Object.keys(t)) r[mode + "." + f] = t[f];
      r[mode + ".click"] = m.click; r[mode + ".total"] = m.total;
      r[mode + ".cancelAtClickMinus1"] = LaunchJS.canCancel(k, mode, m.click - 1);
      r[mode + ".cancelAtClick"] = LaunchJS.canCancel(k, mode, m.click);
    }
    return { ok: true, r };
  } catch (e) { return { ok: false, error: String(e && e.message || e) }; }
});
fs.writeFileSync(outFile, JSON.stringify({ proposal: proposal.launch, out }));
