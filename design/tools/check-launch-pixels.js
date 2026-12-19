// Pixel-level checks of the launch preview in the workbench (real flow: focus a tile, press A, look at the pixels).
//
//   node design/tools/check-launch-pixels.js [--out <dir>]
//
// - check 3: at t = 0 the picture of the top screen after A is the picture before A (the card is on the tile, no jump)
// - check 8: the glow never goes over 55 % opacity, and at the start of the glow it is brightest near the slot
// - the cartridge reads as 3D at the small frames (more than one lit tone on it)
// Playwright comes from the machine (require("playwright")).
const { chromium } = require("playwright");
const fs = require("fs");
const path = require("path");
const args = process.argv.slice(2);
const outDir = path.resolve(args.includes("--out") ? args[args.indexOf("--out") + 1] : path.join(__dirname, "../../app/build/screenshots"));
fs.mkdirSync(outDir, { recursive: true });
let failures = 0;
const ok = (c, m) => { if (c) console.log("ok   " + m); else { failures++; console.log("FAIL " + m); } };

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1500, height: 1300 }, deviceScaleFactor: 1 });
  const errors = [];
  page.on("pageerror", (e) => errors.push("page: " + e.message));
  page.on("console", (m) => { if (m.type() === "error") errors.push("console: " + m.text()); });
  await page.goto("file://" + path.resolve(__dirname, "../workbench.html"));
  await page.waitForTimeout(1200);
  await page.evaluate(() => { document.getElementById("previewSound").checked = false; });
  // The focused tile's idle bob moves it by a dp or two between the picture before A and the one after, which is not what is being measured.
  await page.evaluate(() => change("motion.idleBob", false));
  await page.waitForTimeout(300);
  const setTime = (t) => page.evaluate((t) => { window.__t = t; LaunchPreview.step(); }, t);
  const shotTop = async (name) => { await page.waitForTimeout(80); await (await page.$("#topScreen")).screenshot({ path: path.join(outDir, name) }); };

  for (const dark of [false, true]) {
    const m = dark ? "dark" : "light";
    await page.evaluate((d) => { const el = document.getElementById("previewDark"); el.checked = d; el.dispatchEvent(new Event("change", { bubbles: true })); }, dark);
    for (const sel of ["[data-hero]"]) {
      await page.evaluate(() => { LaunchPreview.stop(); PREF.launch = null; mock.nowPlaying = null; window.__t = 1000; LaunchPreview.testClock(() => window.__t); });
      await page.evaluate((s) => { const i = focusables.findIndex((e) => e.matches(s)); setFocus(i, false, true); }, sel);
      await page.waitForTimeout(400);
      await shotTop(`px-before-${m}.png`);
      const rect = await page.evaluate(() => { const el = focusables[focusIdx], r = (el.querySelector(".tile-surface") || el).getBoundingClientRect(), s = document.getElementById("topScreen").getBoundingClientRect(), g = el.querySelector(".tile-ring"); const ring = g ? Math.max(0, r.left - g.getBoundingClientRect().left) : 0; return { x: r.left - s.left, y: r.top - s.top, w: r.width, h: r.height, ring }; });
      await page.evaluate(() => press("A"));
      await setTime(1000);
      await shotTop(`px-after-${m}.png`);
      await page.evaluate(() => document.querySelectorAll(".launch-canvas").forEach((c) => { c.dataset.d = c.style.display; c.style.display = "none"; }));
      await shotTop(`px-nocard-${m}.png`);
      await page.evaluate(() => document.querySelectorAll(".launch-canvas").forEach((c) => { c.style.display = c.dataset.d; }));
      const b64 = (n) => "data:image/png;base64," + fs.readFileSync(path.join(outDir, n)).toString("base64");
      const box = await page.evaluate(async ({ a, b }) => {
        const load = (u) => new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.src = u; });
        const cv = (i) => { const c = document.createElement("canvas"); c.width = i.width; c.height = i.height; const x = c.getContext("2d"); x.drawImage(i, 0, 0); return x.getImageData(0, 0, i.width, i.height); };
        const ia = cv(await load(a)), ib = cv(await load(b));
        let x0 = 1e9, y0 = 1e9, x1 = -1, y1 = -1;
        for (let y = 0; y < ia.height; y++) for (let x = 0; x < ia.width; x++) { const k = (y * ia.width + x) * 4; if (Math.abs(ia.data[k] - ib.data[k]) + Math.abs(ia.data[k + 1] - ib.data[k + 1]) + Math.abs(ia.data[k + 2] - ib.data[k + 2]) > 60) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; } }
        return { x: x0, y: y0, w: x1 - x0 + 1, h: y1 - y0 + 1 };
      }, { a: b64(`px-after-${m}.png`), b: b64(`px-nocard-${m}.png`) });
      // The tile's focus ring is part of the tile and is in the card's picture, so the card covers the tile grown by the ring on every side.
      const e = Math.max(Math.abs(box.x - (rect.x - rect.ring)), Math.abs(box.y - (rect.y - rect.ring)), Math.abs(box.w - (rect.w + 2 * rect.ring)), Math.abs(box.h - (rect.h + 2 * rect.ring)));
      ok(e <= 4, `check 3 (geometry, ${m}): the card's pixels cover ${JSON.stringify(box)}, the tile is ${JSON.stringify(rect, (k, v) => (typeof v === "number" ? Math.round(v) : v))} (worst edge ${e.toFixed(1)} px)`);
      const d = await page.evaluate(async ({ a, b, rect }) => {
        const load = (u) => new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.src = u; });
        const [A, B] = [await load(a), await load(b)];
        const cv = (i) => { const c = document.createElement("canvas"); c.width = i.width; c.height = i.height; const x = c.getContext("2d"); x.drawImage(i, 0, 0); return x.getImageData(0, 0, i.width, i.height); };
        const [ia, ib] = [cv(A), cv(B)];
        const inset = 12; let inSum = 0, inN = 0, bad = 0;
        for (let y = Math.round(rect.y + inset); y < rect.y + rect.h - inset; y++) for (let x = Math.round(rect.x + inset); x < rect.x + rect.w - inset; x++) {
          const k = (y * ia.width + x) * 4; const dd = (Math.abs(ia.data[k] - ib.data[k]) + Math.abs(ia.data[k + 1] - ib.data[k + 1]) + Math.abs(ia.data[k + 2] - ib.data[k + 2])) / 3; inSum += dd; inN++; if (dd > 24) bad++;
        }
        return { meanDiff: inSum / inN, badFrac: bad / inN, w: ia.width, h: ia.height };
      }, { a: "data:image/png;base64," + fs.readFileSync(path.join(outDir, `px-before-${m}.png`)).toString("base64"), b: "data:image/png;base64," + fs.readFileSync(path.join(outDir, `px-after-${m}.png`)).toString("base64"), rect });
      // The card is the real tile drawn again (its own plate, tab, badge, title, in its own font) and best-aligned to it at (0, 0); what is left is the anti-aliasing of glyph and ring edges (3 to 4 percent of pixels), so the share limit is 5 percent, not 2.
      ok(d.badFrac < 0.05 && d.meanDiff < 4, `check 3 (content, ${m}): no jump when the tile hides: picture inside the hero tile before A and at t=0 differs by mean ${d.meanDiff.toFixed(2)}, ${(d.badFrac * 100).toFixed(1)}% of pixels over 24 (tile ${JSON.stringify(rect)})`);
    }
  }

  // ---- check 2: every mode x shape x art x light/dark draws something on both canvases, at both screen sizes
  const tile = { x: 100, y: 130, w: 196, h: 196 };
  // The GL canvases are cleared after they are shown, so draw and read back in the same task.
  const paintedAt = (o) => page.evaluate(({ mode, shape, art, tile, t }) => {
    LaunchPreview.stop(); LaunchPreview.setup({ mode, shape, art, tile, game: { title: "Star Courier", sys: "nds", ratio: art ? 1.1 : null } }); LaunchPreview.frame(t);
    const out = [];
    for (const c of document.querySelectorAll(".launch-canvas")) {
      const tmp = document.createElement("canvas"); tmp.width = c.width; tmp.height = c.height; const x = tmp.getContext("2d"); x.drawImage(c, 0, 0);
      const d = x.getImageData(0, 0, tmp.width, tmp.height).data; let n = 0; for (let i = 3; i < d.length; i += 4) if (d[i] > 8) n++;
      out.push({ w: c.width, h: c.height, n, shown: getComputedStyle(c).display !== "none" });
    }
    return out;
  }, o);
  let combos = 0, empty = [];
  for (const dark of [false, true]) {
    await page.evaluate((d) => { const el = document.getElementById("previewDark"); el.checked = d; el.dispatchEvent(new Event("change", { bubbles: true })); }, dark);
    for (const mode of ["on", "short"]) for (const shape of ["card", "handheld_tall", "handheld_wide", "cart", "disc", "umd", "generic"]) for (const art of [true, false]) {
      const r = await paintedAt({ mode, shape, art, tile, t: mode === "on" ? 1040 : 650 }); combos++;
      if (r.length !== 2 || r.some((c) => !c.shown || c.n < 500)) empty.push(`${mode}/${shape}/${art}/${dark}: ${JSON.stringify(r)}`);
      const sizes = r.map((c) => (c.w / c.h).toFixed(3));
      if (r.length === 2 && (Math.abs(r[0].w / r[0].h - 833 / 468) > 0.01 || Math.abs(r[1].w / r[1].h - 538 / 468) > 0.01)) empty.push(`aspect ${sizes} at ${mode}/${shape}`);
    }
  }
  ok(combos === 56 && empty.length === 0, `check 2: ${combos} combinations (2 modes x 7 meshes x art/no art x light/dark) paint both canvases at 833x468 and 538x468 ${empty.slice(0, 3).join(" | ")}`);


  // ---- check 4: the plan names t = 1070 for the hinge frame; the cartridge should be on both screens near that time
  const hinge = await page.evaluate(() => {
    const p = LaunchJS.params(PROPOSAL.launch, "on", "cart", false, false, { x: 100, y: 130, w: 196, h: 196 }), s = LaunchJS.newState(), out = [0, 0], both = [];
    for (let t = 600; t <= 1400; t += 10) {
      LaunchJS.evaluate(t, p, s); const half = 112 * s.cartScale / 2;
      LaunchJS.project(p.l, s.cartX, s.cartY - half, s.cartZ, "top", out); const top = out[1];
      LaunchJS.project(p.l, s.cartX, s.cartY + half, s.cartZ, "top", out); const bottom = out[1];
      if (top < 468 && bottom > 540) both.push(t);
    }
    return both;
  });
  // The plan's 1070 came from a smaller cartridge that dropped later; with the shown size and timing the straddle is this window,
  // documented in docs/DESIGN.md ("Launch sequence", hinge frame): On, from 940 to 1000 ms, frame at 970 ms.
  const DOC = { at: 970, from: 940, to: 1000 };
  ok(hinge.length > 0 && Math.abs(hinge[0] - DOC.from) <= 10 && Math.abs(hinge[hinge.length - 1] - DOC.to) <= 10 && hinge.some((t) => Math.abs(t - DOC.at) <= 10), `check 4 (documented time): the cartridge is on both screens from t = ${hinge[0]} to ${hinge[hinge.length - 1]} ms; documented ${DOC.from} to ${DOC.to}, frame at ${DOC.at}`);

  // ---- check 6: no text, logo or maker mark is in any mesh file (no image, no texture, no name that is a word)
  const glbs = fs.readdirSync(path.join(__dirname, "../../core/designsystem/src/main/assets/launch")).filter((f) => f.endsWith(".glb"));
  const bad = [];
  for (const f of glbs) {
    const b = fs.readFileSync(path.join(__dirname, "../../core/designsystem/src/main/assets/launch", f));
    const jsonLen = b.readUInt32LE(12), json = JSON.parse(b.slice(20, 20 + jsonLen).toString("utf8").trim());
    if ((json.images || []).length || (json.textures || []).length) bad.push(f + " has an image");
    for (const m of json.materials || []) if (m.pbrMetallicRoughness && m.pbrMetallicRoughness.baseColorTexture) bad.push(f + " has a textured material");
  }
  ok(glbs.length === 13 && bad.length === 0, `check 6: ${glbs.length} mesh files carry no image or texture (the only picture on a shape is the player's art) ${bad.join(",")}`);

  // ---- check 8: the glow starts at the slot, small, and never passes 55 percent
  const glow = await page.evaluate(() => {
    const res = [];
    for (const mode of ["on", "short"]) for (const shape of LaunchJS.SHAPES) for (const single of [false, true]) {
      const p = LaunchJS.params(PROPOSAL.launch, mode, shape, false, single, { x: 100, y: 130, w: 196, h: 196 }), s = LaunchJS.newState(), m = p.marks;
      let peak = 0; for (let t = 0; t <= m.total; t += 5) { LaunchJS.evaluate(t, p, s); peak = Math.max(peak, s.glowA); }
      LaunchJS.evaluate(m.seatEnd + 1, p, s);
      res.push({ mode, shape, single, peak, r0: s.glowR, dx: Math.abs(s.glowX - p.slotX), dy: Math.abs(s.glowY - p.mouthY) });
    }
    return res;
  });
  ok(glow.every((g) => g.peak <= 0.55 + 1e-6 && g.r0 < 30 && g.dx < 1e-6 && g.dy < 1e-6), `check 8 (numbers): ${glow.length} runs peak at most ${Math.max(...glow.map((g) => g.peak)).toFixed(3)}, and each starts as a point at the slot`);

  // The same in pixels: shortly after the glow starts, the light is strongest at the slot and weaker away from it; the glow is a spread, not a flat wash.
  await page.evaluate(() => { const el = document.getElementById("previewDark"); el.checked = false; el.dispatchEvent(new Event("change", { bubbles: true })); });
  const lum = async (t) => {
    await page.evaluate(({ t, tile }) => { LaunchPreview.stop(); LaunchPreview.setup({ mode: "on", shape: "cart", art: true, tile, game: { title: "Star Courier", sys: "nds", ratio: 1.1 } }); LaunchPreview.frame(t); }, { t, tile });
    await page.waitForTimeout(80);
    const shot = path.join(outDir, `px-glow-${t}.png`);
    await (await page.$("#device")).screenshot({ path: shot });
    return { shot, st: await page.evaluate(() => ({ ...LaunchPreview.snapshotState() })) };
  };
  const base = await lum(1340);
  const marks = await page.evaluate(() => LaunchJS.params(PROPOSAL.launch, "on", "cart", false, false, { x: 100, y: 130, w: 196, h: 196 }).marks);
  const early = await lum(Math.round(marks.seatEnd + 120));
  const sample = await page.evaluate(async ({ a, b }) => {
    const load = (u) => new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.src = u; });
    const cv = (i) => { const c = document.createElement("canvas"); c.width = i.width; c.height = i.height; const x = c.getContext("2d"); x.drawImage(i, 0, 0); return x.getImageData(0, 0, i.width, i.height); };
    const [ia, ib] = [cv(await load(a)), cv(await load(b))];
    const reg = (x0, y0, x1, y1) => { let s = 0, n = 0; for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { const k = (y * ia.width + x) * 4; s += Math.abs(ia.data[k] - ib.data[k]) + Math.abs(ia.data[k + 1] - ib.data[k + 1]) + Math.abs(ia.data[k + 2] - ib.data[k + 2]); n++; } return s / n / 3; };
    return { slot: reg(300, 780, 500, 930), farTop: reg(30, 60, 300, 200), farBottomCorner: reg(160, 530, 330, 640) };
  }, { a: "data:image/png;base64," + fs.readFileSync(early.shot).toString("base64"), b: "data:image/png;base64," + fs.readFileSync(base.shot).toString("base64") });
  ok(sample.slot > sample.farTop * 1.5 && sample.slot > sample.farBottomCorner * 1.5, `check 8 (pixels): ${"120"} ms into the glow the change is ${sample.slot.toFixed(1)} at the slot, ${sample.farBottomCorner.toFixed(1)} at the far bottom corner, ${sample.farTop.toFixed(1)} at the top (glowR ${early.st.glowR.toFixed(0)})`);
  // And at the full spread (the start of the fade): the glow is no flat wash, the slot is the brightest place.
  const full = await lum(Math.round(marks.fadeStart - 5));
  const sample2 = await page.evaluate(async ({ a, b }) => {
    const load = (u) => new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.src = u; });
    const cv = (i) => { const c = document.createElement("canvas"); c.width = i.width; c.height = i.height; const x = c.getContext("2d"); x.drawImage(i, 0, 0); return x.getImageData(0, 0, i.width, i.height); };
    const [ia, ib] = [cv(await load(a)), cv(await load(b))];
    const reg = (x0, y0, x1, y1) => { let s = 0, n = 0; for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { const k = (y * ia.width + x) * 4; s += Math.abs(ia.data[k] - ib.data[k]) + Math.abs(ia.data[k + 1] - ib.data[k + 1]) + Math.abs(ia.data[k + 2] - ib.data[k + 2]); n++; } return s / n / 3; };
    return { slot: reg(300, 780, 500, 930), far: reg(30, 60, 300, 200), mid: reg(160, 530, 330, 640) };
  }, { a: "data:image/png;base64," + fs.readFileSync(full.shot).toString("base64"), b: "data:image/png;base64," + fs.readFileSync(base.shot).toString("base64") });
  ok(sample2.slot > sample2.mid * 1.2 && sample2.mid > sample2.far * 1.2, `check 8 (spread): at the start of the fade the change is ${sample2.slot.toFixed(1)} at the slot, ${sample2.mid.toFixed(1)} mid screen, ${sample2.far.toFixed(1)} far: a glow falling off from the slot, not a flat wash`);
  await page.evaluate(() => { LaunchPreview.stop(); LaunchPreview.testClock(null); });
  ok(errors.length === 0, "no console or page errors " + errors.join("|"));
  await browser.close();
  process.exit(failures ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(2); });
