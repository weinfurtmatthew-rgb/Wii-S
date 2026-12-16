// Breaker proofs for launch round 1, run against design/workbench.html in a real browser.
//
//   node design/tools/break-launch-r1.js [--workbench <file>]
//
// Each check prints "held" when the attack failed and "BREAK Jn" when it reproduced. The script exits 1 when any
// break reproduces, so it is red on the code as built and goes green when the breaks are fixed.
// Playwright comes from the machine (require("playwright")); nothing is installed. No network is used.
const { chromium } = require("playwright");
const path = require("path");

const args = process.argv.slice(2);
const wbArg = args.indexOf("--workbench");
const workbench = wbArg >= 0 ? path.resolve(args[wbArg + 1]) : path.resolve(__dirname, "../workbench.html");
let breaks = 0;
const verdict = (id, broken, text) => { if (broken) breaks++; console.log((broken ? "BREAK " : "held  ") + id + ": " + text); };

async function fresh(browser, init) {
  const page = await browser.newPage({ viewport: { width: 1500, height: 1300 } });
  const errors = [];
  page.on("pageerror", (e) => errors.push("page: " + e.message));
  page.on("console", (m) => { if (m.type() === "error") errors.push("console: " + m.text()); });
  if (init) await page.addInitScript(init);
  await page.goto("file://" + workbench);
  await page.waitForTimeout(1200);
  await page.evaluate(() => { document.getElementById("previewSound").checked = false; });
  return { page, errors };
}

(async () => {
  const browser = await chromium.launch();

  // J1: after the clock reaches the end (the black hold) the sequence is still on screen, but every key reaches the Home screen under it.
  {
    const { page, errors } = await fresh(browser);
    const r = await page.evaluate(() => {
      window.T = 1000; LaunchPreview.testClock(() => window.T);
      press("A"); window.T = 3100; LaunchPreview.step();
      const hold = LaunchPreview.state(), focus = focusIdx;
      press("right"); const moved = focusIdx !== focus;
      press("Start"); return { hold, moved, settings: !!mock.settings };
    });
    verdict("J1", r.hold.active && (r.moved || r.settings), `in the black hold (active=${r.hold.active}, running=${r.hold.running}) D-pad moved focus=${r.moved}, Start opened Settings=${r.settings}; the plan says every button is ignored during the sequence`);
    await page.close(); if (errors.length) console.log("  errors", errors);
  }

  // J2: a redraw during the black hold (a resize, or any re-render of the mock) paints frame 0, so the black screen turns transparent.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => {
      const px = () => { const c = document.getElementById("launchTop"), gl = c.getContext("webgl2"), a = new Uint8Array(4); gl.readPixels((c.width / 2) | 0, (c.height / 2) | 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, a); return Array.from(a); };
      window.T = 1000; LaunchPreview.testClock(() => window.T); press("A"); window.T = 3100; LaunchPreview.step();
      const black = px(); LaunchPreview.refresh(); return { black, after: px(), t: LaunchPreview.state().t };
    });
    verdict("J2", r.black[3] === 255 && r.after[3] !== 255, `centre pixel at the end ${JSON.stringify(r.black)}; after one redraw ${JSON.stringify(r.after)} (clock reads t=${r.t})`);
    await page.close();
  }

  // J3: Close preview then Play inside the 320 ms fade-out window: the old release timer ends the new sequence.
  {
    const { page } = await fresh(browser);
    await page.evaluate(() => { window.T = 1000; LaunchPreview.testClock(() => window.T); press("A"); window.T = 3100; LaunchPreview.step(); });
    await page.waitForTimeout(800); // the 700 ms hold is over; the fade-out's 320 ms release timer is pending
    const r = await page.evaluate(async () => {
      LaunchPreview.stop(); LaunchPreview.testClock(null);
      document.querySelector('[data-lt="play"]').click();
      const started = LaunchPreview.state();
      await new Promise((res) => setTimeout(res, 400));
      return { started, later: LaunchPreview.state() };
    });
    verdict("J3", r.started.running && !r.later.active, `a new 2000 ms sequence was running at 0 ms and was gone by 400 ms (active=${r.later.active})`);
    await page.close();
  }

  // J4: the fade-start slider's minimum (200 ms) ends the sequence before the click: the game never starts.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => {
      change("launch.on.fadeAtMs", 200);
      window.T = 1000; LaunchPreview.testClock(() => window.T); press("A");
      for (let t = 0; t <= 1000; t += 16) { window.T = 1000 + t; LaunchPreview.step(); }
      return { nowPlaying: !!mock.nowPlaying, running: LaunchPreview.state().running, total: LaunchJS.marks(theme.launch.on).total, click: LaunchJS.marks(theme.launch.on).click };
    });
    verdict("J4", !r.nowPlaying && !r.running, `sequence ended at ${r.total} ms, the click is at ${r.click} ms, Now Playing=${r.nowPlaying}`);
    await page.close();
  }

  // J5: the cancel-until slider's maximum (3000 ms) lets B turn the clock round after the click: the game is "started" and the tile comes back.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => {
      change("launch.on.cancelUntilMs", 3000);
      window.T = 5000; LaunchPreview.testClock(() => window.T); press("A");
      for (let t = 0; t <= 1500; t += 16) { window.T = 5000 + t; LaunchPreview.step(); }
      const clicked = !!mock.nowPlaying; press("B"); const reversing = LaunchPreview.state().reversing;
      for (let i = 0; i < 140; i++) { window.T += 16; LaunchPreview.step(); }
      return { clicked, reversing, active: LaunchPreview.state().active, nowPlaying: !!mock.nowPlaying };
    });
    verdict("J5", r.clicked && r.reversing && !r.active && r.nowPlaying, `B after the click reversed the sequence (reversing=${r.reversing}); it ended with Now Playing still set=${r.nowPlaying}, nothing clears it`);
    await page.close();
  }

  // J6: WebGL context lost: A hides the tile and draws nothing, for the whole sequence.
  {
    const { page, errors } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const vis = () => document.querySelector("[data-hero]").style.visibility || "visible";
      LaunchPreview.available();
      const gl = document.getElementById("launchTop").getContext("webgl2");
      gl.getExtension("WEBGL_lose_context").loseContext(); await new Promise((res) => setTimeout(res, 100));
      const began = LaunchPreview.active(); press("A");
      await new Promise((res) => setTimeout(res, 600));
      return { lost: gl.isContextLost(), began, active: LaunchPreview.active(), tile: vis() };
    });
    verdict("J6", r.lost && r.active && r.tile === "hidden", `with the context lost, A started a sequence (active=${r.active}) and the tile is ${r.tile} while nothing is drawn; the old path was not used`);
    await page.close(); if (errors.length) console.log("  errors", errors);
  }

  // J7: a system mapped to "" is generic in the launcher (LaunchFamily.fromKey) but the workbench treats it as unset and uses the default.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => LaunchJS.shapeForSystem({ systems: { nes: "" } }, "nes"));
    verdict("J7", r !== "generic", `workbench draws "${r}" for nes:"" ; the launcher's LaunchFamily.forSystem gives Generic`);
    await page.close();
  }

  // J10: single-screen variant: the cartridge leaves the card below the slot mouth, so the "drop" runs upward and the slot's lip hides half of it first.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => {
      const bad = [];
      for (const mode of ["on", "short"]) for (const shape of LaunchJS.SHAPES) {
        const p = LaunchJS.params(PROPOSAL.launch, mode, shape, false, true, { x: 100, y: 130, w: 196, h: 196 }), s = LaunchJS.newState();
        let prev = -Infinity;
        for (let t = p.marks.unboxEnd; t <= p.marks.dropEnd; t += 10) { LaunchJS.evaluate(t, p, s); if (s.cartY < prev - 1e-9) { bad.push(`${mode} ${shape}: starts at y=${Math.round(p.dropFromY)}, slot rest y=${Math.round(p.arriveY)}`); break; } prev = s.cartY; }
      }
      return bad;
    });
    verdict("J10", r.length > 0, `${r.length} of 14 single-screen drops move upward; first: ${r[0]}`);
    await page.close();
  }

  // J9: changing the shape (or timeline, screens) while a sequence plays silently stops it; the Pause button still says Pause.
  {
    const { page } = await fresh(browser);
    const r = await page.evaluate(() => {
      document.querySelector('[data-lt="play"]').click(); const before = LaunchPreview.state();
      const s = document.getElementById("launchShape"); s.value = "disc"; s.dispatchEvent(new Event("change", { bubbles: true }));
      return { before, after: LaunchPreview.state(), label: document.querySelector('[data-lt="pause"]').textContent };
    });
    verdict("J9", r.before.running && !r.after.running && r.label === "Pause", `running ${r.before.running} -> ${r.after.running} after a shape change; the button still reads "${r.label}"`);
    await page.close();
  }

  await browser.close();
  console.log(breaks ? `\n${breaks} break(s) reproduced` : "\nnothing reproduced");
  process.exit(breaks ? 1 : 0);
})();
