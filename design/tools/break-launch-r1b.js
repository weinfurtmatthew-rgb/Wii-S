// Breaker proofs for launch round 1, second round, run against design/workbench.html in a real browser.
//
//   node design/tools/break-launch-r1b.js [--workbench <file>] [--only M3,M5]
//
// Each check prints "held" when the attack failed and "BREAK Mn" when it reproduced. The script exits 1 when any break
// reproduces, so it is red on the code as built and goes green when the breaks are fixed.
// Playwright comes from the machine (require("playwright")). Network: the workbench itself asks fonts.googleapis.com and
// fonts.gstatic.com for its fonts; M3, M4 and M5 answer those requests themselves, so no check depends on them.
const { chromium } = require("playwright");
const fs = require("fs");
const os = require("os");
const path = require("path");

const args = process.argv.slice(2);
const wbArg = args.indexOf("--workbench");
const workbench = wbArg >= 0 ? path.resolve(args[wbArg + 1]) : path.resolve(__dirname, "../workbench.html");
const onlyArg = args.indexOf("--only");
const only = onlyArg >= 0 ? new Set(args[onlyArg + 1].split(",")) : null;
const out = fs.mkdtempSync(path.join(os.tmpdir(), "break-launch-r1b-"));
let breaks = 0;
const verdict = (id, broken, text) => { if (broken) breaks++; console.log((broken ? "BREAK " : "held  ") + id + ": " + text); };
const want = (id) => !only || only.has(id);

async function fresh(browser, { init, route, extraArgs } = {}) {
  const page = await browser.newPage({ viewport: { width: 1500, height: 1300 }, deviceScaleFactor: 1 });
  const errors = [];
  page.on("pageerror", (e) => errors.push("page: " + e.message));
  page.on("console", (m) => { if (m.type() === "error") errors.push("console: " + m.text().slice(0, 160)); });
  if (init) await page.addInitScript(init);
  if (route) await route(page);
  await page.goto("file://" + workbench);
  await page.waitForTimeout(1500);
  await page.evaluate(() => { document.getElementById("previewSound").checked = false; change("motion.idleBob", false); });
  return { page, errors };
}
const sleep = (page, ms) => page.waitForTimeout(ms);
const focusKey = (page, k) => page.evaluate((k) => { const i = focusables.findIndex((e) => e.dataset.game === k || e.dataset.hero === k); setFocus(i, false, true); }, k);

/** Mean and share of pixels that differ inside the focused tile between the screen before A and the screen at t = 0 after A. */
async function jump(page, name, { pressNow } = {}) {
  const rect = await page.evaluate(() => { const el = focusables[focusIdx], r = (el.querySelector(".tile-surface") || el).getBoundingClientRect(), s = document.getElementById("topScreen").getBoundingClientRect(); return { x: r.left - s.left, y: r.top - s.top, w: r.width, h: r.height }; });
  const top = await page.$("#topScreen");
  await page.evaluate(() => { window.__t = 1000; LaunchPreview.testClock(() => window.__t); });
  await top.screenshot({ path: path.join(out, name + "-before.png") });
  await page.evaluate(() => { press("A"); window.__t = 1000; LaunchPreview.step(); });
  await sleep(page, 100);
  await top.screenshot({ path: path.join(out, name + "-after.png") });
  const b64 = (n) => "data:image/png;base64," + fs.readFileSync(path.join(out, n)).toString("base64");
  const d = await page.evaluate(async ({ a, b, rect }) => {
    const load = (u) => new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.src = u; });
    const cv = (i) => { const c = document.createElement("canvas"); c.width = i.width; c.height = i.height; const x = c.getContext("2d"); x.drawImage(i, 0, 0); return x.getImageData(0, 0, i.width, i.height); };
    const [ia, ib] = [cv(await load(a)), cv(await load(b))]; let s = 0, n = 0, bad = 0;
    for (let y = Math.round(rect.y + 6); y < rect.y + rect.h - 6; y++) for (let x = Math.round(rect.x + 6); x < rect.x + rect.w - 6; x++) {
      const k = (y * ia.width + x) * 4; const dd = (Math.abs(ia.data[k] - ib.data[k]) + Math.abs(ia.data[k + 1] - ib.data[k + 1]) + Math.abs(ia.data[k + 2] - ib.data[k + 2])) / 3; s += dd; n++; if (dd > 24) bad++;
    }
    return { mean: +(s / n).toFixed(2), badPct: +(bad / n * 100).toFixed(1) };
  }, { a: b64(name + "-before.png"), b: b64(name + "-after.png"), rect });
  await page.evaluate(() => { LaunchPreview.stop(); LaunchPreview.testClock(null); });
  return d;
}

(async () => {
  const browser = await chromium.launch({ args: ["--js-flags=--expose-gc"] });

  // M1: the sample game titles "Pixel Quest" and "Lumen Island": launchCover's ring uses a signed shift of an unsigned hash, so the radius is negative and arc() throws.
  if (want("M1")) {
    const { page } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const res = {};
      for (const key of ["gba:Pixel Quest", "n3ds:Lumen Island"]) {
        const i = focusables.findIndex((e) => e.dataset.game === key); setFocus(i, false, true);
        await new Promise((r) => setTimeout(r, 700));
        let thrown = null; try { press("A"); } catch (e) { thrown = e.message.slice(0, 90); }
        res[key] = { thrown, active: LaunchPreview.state().active, nowPlaying: !!mock.nowPlaying };
        LaunchPreview.stop(); mock.nowPlaying = null;
      }
      return res;
    });
    const bad = Object.entries(r).filter(([, v]) => v.thrown);
    verdict("M1", bad.length > 0, bad.length ? bad.map(([k, v]) => `A on ${k} threw "${v.thrown}" (sequence active=${v.active}, game started=${v.nowPlaying})`).join("; ") : "A on every sample game starts the sequence");
    await page.close();
  }

  // M2: the picture is keyed on innerHTML length, size, dark flag and a few theme groups. A system colour is not in the key, and a colour whose
  // strings have the same length leaves the old picture in use. The card at t = 0 is then the old colour over a tile of the new one.
  if (want("M2")) {
    const { page } = await fresh(browser);
    await focusKey(page, "gc:Coral Drift"); await sleep(page, 800);
    await page.evaluate(() => change("systemColors.gc", "#FF5C7C")); await sleep(page, 500);
    await focusKey(page, "gc:Coral Drift"); await sleep(page, 800);
    const first = await jump(page, "m2a");
    await page.evaluate(() => LaunchPreview.stop());
    // the same three channels in another order: every colour string in the tile keeps its length
    await page.evaluate(() => change("systemColors.gc", "#7CFF5C")); await sleep(page, 500);
    await focusKey(page, "gc:Coral Drift"); await sleep(page, 800);
    const second = await jump(page, "m2b");
    verdict("M2", second.mean > 15, `after the system colour changed from #FF5C7C to #7CFF5C (same string lengths) the card differs from the tile by mean ${second.mean} (${second.badPct}% of pixels); the first, unrelated change gave ${first.mean}`);
    await page.close();
  }

  // M3: A before the picture is ready (a fresh tile, with priming held back, as when A comes inside the 100 ms debounce): the drawn stand-in jumps.
  if (want("M3")) {
    const { page } = await fresh(browser);
    await page.evaluate(() => { window.__prime = LaunchPreview.prime; LaunchPreview.prime = () => {}; });
    await focusKey(page, "ps2:Night Market"); await sleep(page, 700);
    const standIn = await jump(page, "m3a");
    await page.evaluate(() => { LaunchPreview.prime = window.__prime; });
    await focusKey(page, "gba:Pixel Quest"); await sleep(page, 700);
    await page.evaluate(() => LaunchPreview.stop());
    await focusKey(page, "ps2:Kite Festival"); await sleep(page, 700);
    const snap = await jump(page, "m3b");
    verdict("M3", standIn.mean > 8, `card at t = 0 against the tile: picture ready ${snap.mean} (${snap.badPct}%), A before it is ready ${standIn.mean} (${standIn.badPct}%); plan check 3 asks for no jump`);
    await page.close();
  }

  // M4: the font fetch has no timeout and its pending promise is cached for good. One request that never answers means no tile that uses the font ever gets a picture.
  if (want("M4")) {
    const { page } = await fresh(browser, { route: async (p) => {
      await p.route(/fonts\.(googleapis|gstatic)\.com/, (route) => { if (route.request().resourceType() === "fetch") return; route.continue(); });
    } });
    const r = await page.evaluate(async () => {
      window.covers = 0; const orig = window.launchCover; window.launchCover = function (...a) { window.covers++; return orig.apply(this, a); };
      const keys = ["gc:Coral Drift", "ps2:Night Market", "n64:Tiny Kingdom"], res = [];
      for (const k of keys) {
        const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true);
        await new Promise((r) => setTimeout(r, 3500));
        window.covers = 0; LaunchPreview.setup({ el: focusables[focusIdx] }); res.push(window.covers === 1); LaunchPreview.stop();
      }
      return res;
    });
    verdict("M4", r.every((x) => !x), `with the font request never answered, a picture was ready after 3.5 s on ${r.filter(Boolean).length} of 3 tiles (every A uses the stand-in, for the rest of the session)`);
    await page.close();
  }

  // M5: a failed font request is cached as "" for good. Every font request fails while the page loads (the network is off), then the network comes back:
  // no tile asks again, so every card is set in the system font until the page is reloaded.
  if (want("M5")) {
    let requests = 0, online = false, afterOnline = 0;
    const { page } = await fresh(browser, { route: async (p) => {
      await p.route(/fonts\.googleapis\.com\/css2/, (route) => {
        if (route.request().resourceType() !== "fetch") return route.continue();
        if (!online) return route.abort();
        afterOnline++; route.continue();
      });
    } });
    await page.evaluate(async () => { for (const k of ["gc:Coral Drift", "ps2:Night Market"]) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await new Promise((r) => setTimeout(r, 700)); } });
    online = true;
    await page.evaluate(async () => { for (const k of ["n64:Tiny Kingdom", "gba:Pixel Quest", "nds:Garden Days", "gc:Coral Drift"]) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await new Promise((r) => setTimeout(r, 700)); } });
    verdict("M5", afterOnline === 0, `font requests after the network came back and four more tiles were focused: ${afterOnline} (a failed face is never asked for again)`);
    await page.close();
  }

  // M6: the font file is fetched from whatever url the stylesheet holds; no host check.
  if (want("M6")) {
    const hosts = new Set();
    const { page } = await fresh(browser, { route: async (p) => {
      p.on("request", (r) => hosts.add(new URL(r.url()).host));
      await p.route(/fonts\.googleapis\.com\/css2/, async (route) => {
        if (route.request().resourceType() !== "fetch") return route.continue();
        route.fulfill({ status: 200, contentType: "text/css", headers: { "access-control-allow-origin": "*" }, body: "/* latin */\n@font-face { font-family: 'Poppins'; font-weight: 600; src: url(https://not-a-font-host.example.test/f.woff2) format('woff2'); unicode-range: U+0000-00FF; }" });
      });
      await p.route(/not-a-font-host\.example\.test/, (route) => route.fulfill({ status: 200, headers: { "access-control-allow-origin": "*" }, body: "x" }));
    } });
    await focusKey(page, "gc:Coral Drift"); await sleep(page, 1500);
    verdict("M6", hosts.has("not-a-font-host.example.test"), `hosts asked: ${[...hosts].filter(Boolean).join(", ")}; the font url comes from the stylesheet and is fetched without checking it is fonts.gstatic.com`);
    await page.close();
  }

  // M7: every WebGL context restore builds a new ResizeObserver and never disconnects the old ones.
  if (want("M7")) {
    const { page } = await fresh(browser, { init: () => { window.__ro = 0; window.__roLive = new Set(); const O = window.ResizeObserver; window.ResizeObserver = class extends O { constructor(cb) { super(cb); window.__roLive.add(this); } disconnect() { window.__roLive.delete(this); return super.disconnect(); } observe(el) { window.__ro++; return super.observe(el); } }; } });
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(400);
      const g = findGame("gc:Coral Drift"); const base = window.__roLive.size; const rounds = [];
      for (let n = 0; n < 5; n++) {
        LaunchPreview.begin({ el: focusables[focusIdx], game: g, key: g.key, onClick: () => {}, onDone: () => {} }); await sleep(120);
        const ext = document.getElementById("launchTop").getContext("webgl2").getExtension("WEBGL_lose_context");
        ext.loseContext(); await sleep(100); ext.restoreContext(); await sleep(250); rounds.push(window.__roLive.size);
      }
      return { base, rounds, canvases: document.querySelectorAll(".launch-canvas").length };
    });
    verdict("M7", r.rounds[r.rounds.length - 1] > r.base + 1, `live ResizeObservers: ${r.base} before, ${r.rounds.join(", ")} after each lose/restore round`);
    await page.close();
  }

  // M8: B cancels (or a launch fails), then the context is lost during the reverse: the preview reports "lost", which the mock treats as "launch at once": the cancelled game starts, the failure message never shows.
  if (want("M8")) {
    const { page } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(500);
      const res = {};
      for (const how of ["cancel", "fail"]) {
        mock.nowPlaying = null; mock.message = null;
        press("A"); await sleep(300);
        if (how === "cancel") press("B"); else LaunchPreview.fail();
        await sleep(60);
        const reversing = LaunchPreview.state().reversing;
        const ext = document.getElementById("launchTop").getContext("webgl2").getExtension("WEBGL_lose_context");
        ext.loseContext(); await sleep(150);
        res[how] = { reversing, gameStarted: !!mock.nowPlaying, message: mock.message };
        ext.restoreContext(); await sleep(300);
        mock.nowPlaying = null; mock.message = null;
      }
      return res;
    });
    verdict("M8", r.cancel.gameStarted || r.fail.gameStarted, `context lost while reversing: after B the game started=${r.cancel.gameStarted} (reversing=${r.cancel.reversing}); after a failed launch the game started=${r.fail.gameStarted}, message=${r.fail.message}`);
    await page.close();
  }

  // M9: a key that goes down during the lock and comes up after it acts after the lock (press() checks the lock at keyup, not at keydown).
  if (want("M9")) {
    const { page } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(500);
      window.T = 1000; LaunchPreview.testClock(() => window.T); press("A");
      const key = (type, k) => document.body.dispatchEvent(new KeyboardEvent(type, { key: k, bubbles: true }));
      key("keydown", "s");
      const lockedAtDown = LaunchPreview.locked();
      window.T = 4000; LaunchPreview.step(); LaunchPreview.stop(); LaunchPreview.testClock(null);
      const lockedAtUp = LaunchPreview.locked();
      key("keyup", "s");
      return { lockedAtDown, lockedAtUp, opened: !!(mock.settings || mock.quick || mock.sheet) };
    });
    verdict("M9", r.lockedAtDown && !r.lockedAtUp && r.opened, `Start went down while locked (${r.lockedAtDown}) and up after the overlay left (locked=${r.lockedAtUp}); Settings or quick panel opened=${r.opened}`);
    await page.close();
  }

  // M10: Launch animation Off still takes a picture of every focused tile and asks Google for fonts (plan: with Off nothing is created or held).
  if (want("M10")) {
    const reqs = [];
    const { page } = await fresh(browser, { init: () => { window.__snaps = 0; const d = CanvasRenderingContext2D.prototype.drawImage; CanvasRenderingContext2D.prototype.drawImage = function (img, ...rest) { if (img instanceof HTMLImageElement && String(img.src).startsWith("data:image/svg+xml")) window.__snaps++; return d.call(this, img, ...rest); }; } });
    page.on("request", (r) => { if (r.resourceType() === "fetch") reqs.push(new URL(r.url()).host); });
    await page.evaluate(() => { PREF.launch = "off"; });
    const before = await page.evaluate(() => window.__snaps);
    await page.evaluate(async () => { for (const k of ["gc:Coral Drift", "ps2:Night Market", "n64:Tiny Kingdom", "gba:Pixel Quest"]) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await new Promise((r) => setTimeout(r, 400)); } });
    const made = (await page.evaluate(() => window.__snaps)) - before;
    verdict("M10", made > 0, `with Launch animation Off, ${made} tile pictures were taken while focusing 4 tiles (each one clones the tile, copies every computed style and may fetch fonts)`);
    await page.close();
  }

  // M11: the pictures stay after the overlay is gone (up to 12 of them, each a full canvas), and the card and label textures stay on the GPU until the next launch.
  if (want("M11")) {
    const { page } = await fresh(browser, { init: () => {
      window.__snapRefs = []; const d = CanvasRenderingContext2D.prototype.drawImage;
      CanvasRenderingContext2D.prototype.drawImage = function (img, ...rest) { if (img instanceof HTMLImageElement && String(img.src).startsWith("data:image/svg+xml")) window.__snapRefs.push(new WeakRef(this.canvas)); return d.call(this, img, ...rest); };
      window.__tex = new Map(); const c = WebGL2RenderingContext.prototype.createTexture, x = WebGL2RenderingContext.prototype.deleteTexture;
      WebGL2RenderingContext.prototype.createTexture = function () { const t = c.call(this); window.__tex.set(t, this.canvas.id); return t; };
      WebGL2RenderingContext.prototype.deleteTexture = function (t) { window.__tex.delete(t); return x.call(this, t); };
    } });
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const keys = [...focusables].filter((e) => e.dataset.game).map((e) => e.dataset.game).filter((k) => k !== "gba:Pixel Quest" && k !== "n3ds:Lumen Island");
      for (const k of keys) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await sleep(450); }
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(450);
      const g = findGame("gc:Coral Drift");
      LaunchPreview.begin({ el: focusables[focusIdx], game: g, key: g.key, onClick: () => {}, onDone: () => {} }); await sleep(200); LaunchPreview.stop(); await sleep(1500);
      const texturesAfterRelease = [...window.__tex.values()].filter((id) => id === "launchTop" || id === "launchBottom").length;
      return { tiles: keys.length, taken: window.__snapRefs.length, texturesAfterRelease };
    });
    // collect, then count what is still alive
    const cdp = await page.context().newCDPSession(page);
    await cdp.send("HeapProfiler.enable"); await cdp.send("HeapProfiler.collectGarbage"); await sleep(page, 300);
    const alive = await page.evaluate(() => window.__snapRefs.filter((w) => w.deref()).length);
    const sizes = await page.evaluate(() => window.__snapRefs.map((w) => w.deref()).filter(Boolean).map((c) => c.width * c.height * 4));
    const mb = (sizes.reduce((a, b) => a + b, 0) / 1048576).toFixed(1);
    verdict("M11", alive > 0 || r.texturesAfterRelease > 2, `after the overlay was released and the heap collected: ${alive} of ${r.taken} tile pictures still alive (${mb} MB of canvas), ${r.texturesAfterRelease - 2} card and label textures still held by the two preview contexts; plan check 45: freed within 1 s of the release`);
    await page.close();
  }

  // M12: B at the edges of the cancel window, and keys during a reverse and during the late-failure fade (these should hold).
  if (want("M12")) {
    const { page, errors } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(500);
      const g = findGame("gc:Coral Drift"), res = {};
      const marks = LaunchJS.params(theme.launch, "on", LaunchJS.shapeForSystem(theme.launch, g.sys), false, false, { x: 0, y: 0, w: 100, h: 100 }).marks;
      const begin = () => { window.T = 1000; LaunchPreview.stop(); LaunchPreview.testClock(() => window.T); window.clicked = 0; window.done = []; mock.nowPlaying = null; LaunchPreview.begin({ el: focusables[focusIdx], game: g, key: g.key, onClick: () => window.clicked++, onDone: (k) => window.done.push(k) }); };
      const limit = Math.min(marks.times.cancelUntilMs, marks.click);
      begin(); window.T = 1000 + limit - 1; press("B"); res.justInside = LaunchPreview.state().reversing;
      window.T = 1000 + limit + 400; LaunchPreview.step(); res.clickedAfterCancel = window.clicked;
      press("B"); res.secondB = LaunchPreview.state().reversing;
      window.T = 1000 + limit + 6000; LaunchPreview.step(); res.endedWith = window.done.join(",") || "nothing"; res.activeAfter = LaunchPreview.state().active;
      begin(); window.T = 1000 + limit; press("B"); res.atLimit = LaunchPreview.state().reversing;
      window.T = 1000 + marks.click; LaunchPreview.step(); res.clickedAtClick = window.clicked;
      begin(); window.T = 1000 + marks.seatEnd + 100; LaunchPreview.step(); const f = LaunchPreview.fail();
      const before = JSON.stringify(LaunchPreview.state()); press("B"); press("A"); press("Start"); press("right");
      res.lateFail = { failed: f, unchanged: before === JSON.stringify(LaunchPreview.state()), locked: LaunchPreview.locked(), nowPlaying: !!mock.nowPlaying };
      LaunchPreview.stop(); LaunchPreview.testClock(null);
      res.limit = limit; res.click = marks.click;
      return res;
    });
    const ok = r.justInside === true && r.clickedAfterCancel === 0 && r.secondB === true && r.endedWith === "back" && r.activeAfter === false && r.atLimit === false && r.clickedAtClick === 1 && r.lateFail.failed && r.lateFail.unchanged && r.lateFail.locked && !r.lateFail.nowPlaying;
    verdict("M12", !ok, `B 1 ms inside the window (limit ${r.limit}, click ${r.click}) reversed=${r.justInside}, no click ${r.clickedAfterCancel === 0}, second B left the reverse alone=${r.secondB}, ended with "${r.endedWith}"; B at the limit reversed=${r.atLimit}; click still fires=${r.clickedAtClick === 1}; late failure ignores keys=${r.lateFail.unchanged}`);
    if (errors.length) console.log("  errors", errors);
    await page.close();
  }

  // M14: Android's remove-animations (here prefers-reduced-motion) counts as Off until a choice is made; an explicit choice wins.
  if (want("M14")) {
    const page = await browser.newPage({ viewport: { width: 1500, height: 1300 }, reducedMotion: "reduce" });
    const errors = []; page.on("pageerror", (e) => errors.push(e.message));
    await page.goto("file://" + workbench); await sleep(page, 1500);
    const r = await page.evaluate(async () => {
      document.getElementById("previewSound").checked = false;
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await new Promise((r) => setTimeout(r, 400));
      const res = { chosenNone: LaunchPreview.effectiveMode() };
      press("A"); res.activeNoChoice = LaunchPreview.state().active; LaunchPreview.stop(); mock.nowPlaying = null;
      PREF.launch = "on"; res.chosenOn = LaunchPreview.effectiveMode(); press("A"); res.activeExplicitOn = LaunchPreview.state().active; LaunchPreview.stop();
      return res;
    });
    verdict("M14", !(r.chosenNone === "off" && !r.activeNoChoice && r.chosenOn === "on" && r.activeExplicitOn) || errors.length > 0, `reduced motion, no choice: mode=${r.chosenNone}, sequence ran=${r.activeNoChoice}; explicit On: mode=${r.chosenOn}, ran=${r.activeExplicitOn}`);
    await page.close();
  }

  // M15: the tokens "Black hold limit", "Overlay fades out over", "Give up on the 3D frame after" and "Wait for the launch result" are editable and Approve-able, but the preview never reads them.
  if (want("M15")) {
    const { page } = await fresh(browser);
    const r = await page.evaluate(async () => {
      change("launch.holdMs", 8000); change("launch.releaseFadeMs", 800);
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await new Promise((r) => setTimeout(r, 500));
      window.T = 1000; LaunchPreview.testClock(() => window.T); press("A");
      const total = LaunchJS.params(theme.launch, "on", "disc", false, false, { x: 0, y: 0, w: 100, h: 100 }).marks.total;
      window.T = 1000 + total + 1; LaunchPreview.step(); LaunchPreview.testClock(null);
      await new Promise((r) => setTimeout(r, 1500));
      return { stillActive: LaunchPreview.state().active, hold: theme.launch.holdMs };
    });
    verdict("M15", !r.stillActive, `with the black hold limit set to ${r.hold} ms the overlay was gone 1.5 s after the end of the fade (hard-coded 700 ms hold and 320 ms fade-out in launch-preview.js finish/fadeOut); still on screen=${r.stillActive}`);
    await page.close();
  }

  // M16: a tainted canvas (getImageData throws a SecurityError), an SVG that will not decode, and a throwing fetch: the stand-in is used, nothing escapes, A still starts the sequence (these should hold).
  if (want("M16")) {
    const { page, errors } = await fresh(browser);
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const res = {};
      window.addEventListener("unhandledrejection", (e) => (window.__unhandled = (window.__unhandled || 0) + 1));
      const gid = CanvasRenderingContext2D.prototype.getImageData; const dec = HTMLImageElement.prototype.decode;
      CanvasRenderingContext2D.prototype.getImageData = function (...a) { if (this.canvas.width > 150 && this.canvas.height > 150 && !window.__allowRead) throw new DOMException("tainted", "SecurityError"); return gid.apply(this, a); };
      const keys = ["ps2:Night Market", "n64:Tiny Kingdom"];
      for (const k of keys) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await sleep(500); }
      press("A"); res.taintedStarted = LaunchPreview.state().active; LaunchPreview.stop();
      CanvasRenderingContext2D.prototype.getImageData = gid;
      HTMLImageElement.prototype.decode = function () { return Promise.reject(new DOMException("bad image", "EncodingError")); };
      const i = focusables.findIndex((e) => e.dataset.game === "gc:Coral Drift"); setFocus(i, false, true); await sleep(500);
      press("A"); res.decodeStarted = LaunchPreview.state().active; LaunchPreview.stop(); HTMLImageElement.prototype.decode = dec;
      await sleep(300); res.unhandled = window.__unhandled || 0;
      return res;
    });
    verdict("M16", !(r.taintedStarted && r.decodeStarted && r.unhandled === 0 && errors.length === 0), `tainted canvas: sequence started=${r.taintedStarted}; decode fails: started=${r.decodeStarted}; unhandled rejections=${r.unhandled}; page errors=${errors.length}`);
    await page.close();
  }

  // M17: focus raced across every tile at 20 ms steps, then A pressed five times at once: one picture for the tile it stops on, one sequence, no errors (should hold).
  if (want("M17")) {
    const { page, errors } = await fresh(browser, { init: () => { window.__snaps = 0; const d = CanvasRenderingContext2D.prototype.drawImage; CanvasRenderingContext2D.prototype.drawImage = function (img, ...rest) { if (img instanceof HTMLImageElement && String(img.src).startsWith("data:image/svg+xml")) window.__snaps++; return d.call(this, img, ...rest); }; } });
    const r = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const keys = ["ps2:Night Market", "n64:Tiny Kingdom", "gc:Coral Drift", "nds:Garden Days", "gc:Lantern Keep", "ps2:Kite Festival"];
      const before = window.__snaps;
      for (let n = 0; n < 5; n++) for (const k of keys) { const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await sleep(20); }
      await sleep(900);
      const made = window.__snaps - before;
      let starts = 0; window.__starts = 0; for (let n = 0; n < 5; n++) { press("A"); }
      return { made, active: LaunchPreview.state().active, running: LaunchPreview.state().running };
    });
    verdict("M17", r.made > 2 || !r.active || errors.length > 0, `30 focus moves at 20 ms: ${r.made} pictures made; five A presses: sequence active=${r.active}; errors=${errors.length}`);
    await page.close();
  }

  // M13: no console or page errors across a normal run of A, B, fail and scrub on the first tiles.
  if (want("M13")) {
    const { page, errors } = await fresh(browser);
    await page.evaluate(async () => {
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      for (const k of ["gc:Coral Drift", "ps2:Night Market", "n64:Tiny Kingdom"]) {
        const i = focusables.findIndex((e) => e.dataset.game === k); setFocus(i, false, true); await sleep(450);
        press("A"); press("A"); press("A"); await sleep(250); press("B"); await sleep(800);
        press("A"); await sleep(300); LaunchPreview.fail(); await sleep(1200);
      }
    });
    verdict("M13", errors.length > 0, errors.length ? errors.slice(0, 3).join(" | ") : "no console or page errors");
    await page.close();
  }

  await browser.close();
  console.log(breaks ? `\n${breaks} break(s) reproduced` : "\nnothing reproduced");
  process.exit(breaks ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(2); });
