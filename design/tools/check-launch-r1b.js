// Tester checks for launch round 1 that no other script reaches: a WebGL context lost in the middle of a sequence.
//
//   node design/tools/check-launch-r1b.js [--workbench <file>]
// Playwright comes from the machine (require("playwright")); nothing is installed. Exits 1 when a check fails.
const { chromium } = require("playwright");
const path = require("path");
const args = process.argv.slice(2);
const wbArg = args.indexOf("--workbench");
const workbench = wbArg >= 0 ? path.resolve(args[wbArg + 1]) : path.resolve(__dirname, "../workbench.html");
let failed = 0;
const check = (ok, text) => { if (!ok) failed++; console.log((ok ? "ok   " : "FAIL ") + text); };

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1500, height: 1300 } });
  const errors = [];
  page.on("pageerror", (e) => errors.push("page: " + e.message));
  page.on("console", (m) => { if (m.type() === "error") errors.push("console: " + m.text()); });
  await page.goto("file://" + workbench);
  await page.waitForTimeout(1200);
  await page.evaluate(() => { document.getElementById("previewSound").checked = false; });
  // The context is lost while the cartridge is in flight: the sequence ends, the tile comes back, and nothing is left running.
  const r = await page.evaluate(async () => {
    LaunchPreview.available();
    window.T = 1000; LaunchPreview.testClock(() => window.T);
    press("A"); window.T = 1900; LaunchPreview.step();
    const before = { active: LaunchPreview.active(), tile: document.querySelector("[data-hero]").style.visibility || "visible" };
    document.getElementById("launchTop").getContext("webgl2").getExtension("WEBGL_lose_context").loseContext();
    await new Promise((res) => setTimeout(res, 400));
    const st = LaunchPreview.state();
    return { before, active: LaunchPreview.active(), running: st.running, tile: document.querySelector("[data-hero]").style.visibility || "visible", locked: LaunchPreview.locked() };
  });
  check(r.before.active && r.before.tile === "hidden", `before the loss the sequence is active and the tile hidden (${JSON.stringify(r.before)})`);
  check(!r.active && !r.locked && r.tile === "visible", `a context lost in flight ends the sequence, unlocks the keys and shows the tile (${JSON.stringify(r)})`);
  check(errors.length === 0, "no console or page errors" + (errors.length ? ": " + errors.join(" | ") : ""));
  await browser.close();
  process.exit(failed ? 1 : 0);
})();
