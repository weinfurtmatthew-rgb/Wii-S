// Checks the launch sequence in the Design Workbench with a real browser, and captures its frames.
//
//   node design/tools/check-launch.js [--out <dir>] [--workbench <file>]
//
// - golden: the workbench's JavaScript scene equals the Kotlin scene's numbers in design/tools/launch-golden.json within 1e-4
// - embed: the meshes, shaders and preview code in the workbench are the files in assets/launch (embed-launch.mjs --check)
// - the preview: A on a game runs the sequence, B cancels before the click, other keys are ignored, Off takes the old path
// - the Settings mirror, the three sounds and the "Launch sequence" group with its Approve buttons
// - no external script, no console error, no page error
// - frames (check 49): the cart family On at 11 times in light and dark, the other shapes at 4 times, Short at 5 times,
//   and a failure run (the clock turned round), into the output folder as launch-*.png
// Playwright comes from the machine (require("playwright")); nothing is installed.
const { chromium } = require("playwright");
const fs = require("fs");
const path = require("path");
const { spawnSync } = require("child_process");

const args = process.argv.slice(2);
const arg = (name, fallback) => { const i = args.indexOf(name); return i >= 0 ? args[i + 1] : fallback; };
const root = path.resolve(__dirname, "../..");
const workbench = path.resolve(arg("--workbench", path.join(root, "design/workbench.html")));
const outDir = path.resolve(arg("--out", path.join(root, "app/build/screenshots")));
fs.mkdirSync(outDir, { recursive: true });

let failures = 0;
const ok = (cond, msg) => { if (cond) console.log("ok   " + msg); else { failures++; console.log("FAIL " + msg); } };

(async () => {
  // ---- the meshes and shaders in the page are the files
  const embed = spawnSync(process.execPath, [path.join(root, "design/tools/embed-launch.mjs"), "--check"], { encoding: "utf8" });
  ok(embed.status === 0, "embed hash: " + (embed.stdout + embed.stderr).trim());
  const mesh = spawnSync(process.execPath, [path.join(root, "design/tools/launch-meshes.mjs"), "--check"], { encoding: "utf8" });
  ok(mesh.status === 0, "committed meshes equal the generator's output");

  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1500, height: 1300 }, deviceScaleFactor: 1 });
  const errors = [], scripts = [];
  page.on("pageerror", (e) => errors.push("page: " + e.message));
  page.on("console", (m) => { if (m.type() === "error") errors.push("console: " + m.text()); });
  page.on("request", (r) => { if (r.resourceType() === "script" && !/^(file|data|blob):/.test(r.url())) scripts.push(r.url()); });
  await page.goto("file://" + workbench);
  await page.waitForTimeout(1200);
  await page.evaluate(() => { document.getElementById("previewSound").checked = false; });

  // ---- no external script
  ok(scripts.length === 0, "no external script requested " + scripts.join(","));
  ok(await page.evaluate(() => document.querySelectorAll("script[src]").length === 0), "no <script src> in the page");
  ok(await page.evaluate(() => !!LaunchAssets && Object.keys(LaunchAssets.meshes).length === 13), "13 meshes parsed from the embedded block");

  // ---- check 32: the JavaScript scene equals the Kotlin scene
  const golden = JSON.parse(fs.readFileSync(path.join(root, "design/tools/launch-golden.json"), "utf8"));
  const diff = await page.evaluate((g) => {
    let worst = 0, where = "", n = 0;
    for (const c of g.cases) {
      const tile = c.tile ? { x: c.tile[0], y: c.tile[1], w: c.tile[2], h: c.tile[3] } : null;
      const p = LaunchJS.params(PROPOSAL.launch, c.mode, c.shape, c.dark, c.single, tile), s = LaunchJS.newState();
      c.times.forEach((t, i) => {
        LaunchJS.evaluate(t, p, s);
        g.fields.forEach((f, j) => { const d = Math.abs(s[f] - c.values[i][j]); n++; if (d > worst) { worst = d; where = `${c.mode} ${c.shape} t=${t} ${f}`; } });
      });
    }
    return { worst, where, n, cases: g.cases.length, times: g.cases[0].times.length };
  }, golden);
  ok(diff.worst <= 1e-4 && diff.cases >= 6 && diff.times >= 40, `scene golden: ${diff.n} numbers over ${diff.cases} cases x ${diff.times} times, worst difference ${diff.worst.toExponential(2)} (${diff.where})`);

  // ---- the group, its Approve buttons, the sounds and the Settings mirror
  const group = await page.evaluate(() => {
    const g = GROUPS.find((x) => x.id === "launch"), rows = document.querySelectorAll("#g-launch [data-row]");
    const approve = document.querySelectorAll("#g-launch [data-approve]");
    return { items: g.items.length, rows: rows.length, approve: approve.length, total: ALL_ITEMS.length, sounds: SOUND_EVENTS.length,
      soundRows: ["whoosh", "seat", "hum"].map((e) => !!document.getElementById(`row-sounds-events-${e}`)), hapticRows: ["whoosh", "seat", "hum"].map((e) => !!document.getElementById(`row-haptics-events-${e}`)) };
  });
  ok(group.items > 100 && group.rows === group.items && group.approve === group.items, `launch group: ${group.items} details, each with an Approve button (${group.total} details in all)`);
  ok(group.sounds === 10 && group.soundRows.every(Boolean) && group.hapticRows.every(Boolean), "the three launch sounds are in the sound and haptic lists");
  const approval = await page.evaluate(() => {
    const path = "launch.hingeGapDp", btn = document.querySelector(`[data-approve="${path}"]`);
    btn.click(); const a = isApproved(path);
    change(path, 80); const b = isApproved(path); change(path, 72);
    return [a, b];
  });
  ok(approval[0] === true && approval[1] === false, "Approve sticks, and changing the value un-approves it");
  ok(await page.evaluate(() => PROPOSAL.launch.on.flyMs === 420 && PROPOSAL.sounds.events.whoosh.noteMs === 380 && SOUND_EVENTS.every((e) => PROPOSAL.sounds.events[e] && PROPOSAL.haptics.events[e])), "the proposal has the new tokens and ten sounds");
  const synthSums = await page.evaluate(() => Object.fromEntries(["whoosh", "seat", "hum"].map((e) => { const o = synth(PROPOSAL.sounds.events[e]); let a = 0, b = 0; for (const v of o) { a += v; b += Math.abs(v); } return [e, [o.length, a, b]]; })));
  const expect = { whoosh: [26460, 17.935921, 975.926145], seat: [4322, 9.765450, 382.725833], hum: [31311, 2.773341, 3654.673098] };
  ok(Object.entries(expect).every(([e, v]) => synthSums[e][0] === v[0] && Math.abs(synthSums[e][1] - v[1]) < 2e-3 && Math.abs(synthSums[e][2] - v[2]) < 2e-3), "the workbench synth makes the launcher's samples for the three new sounds");

  const mirror = await page.evaluate(() => {
    const before = stValue("clock"); PREF.launch = "short"; const short = stValue("clock"); PREF.launch = "off"; const off = stValue("clock"); PREF.launch = null;
    const d = stDetail("clock");
    return { before, short, off, ctl: JSON.stringify(d.controls.map((c) => c.label || c.id || "")), note: (d.controls.find((c) => c.k === "launch") || {}).note, detailNote: d.note };
  });
  ok(!/Launch/.test(mirror.before) && /Launch Short/.test(mirror.short) && /Launch Off/.test(mirror.off), `Clock row value: "${mirror.before}" / "${mirror.short}" / "${mirror.off}"`);
  ok(/Launch animation/.test(mirror.ctl) && /Separate from Motion/.test(mirror.note || "") && !mirror.detailNote, "Settings mirror (the note directly under the Launch animation control) has the Launch animation choice with its note: " + mirror.ctl);

  // ---- A, B and the keys during the sequence (a clock driven by hand)
  const drive = (fn) => page.evaluate(fn);
  const setTime = (t) => page.evaluate((t) => { window.__t = t; LaunchPreview.step(); }, t);
  async function beginTest(selector) {
    await page.evaluate(() => { LaunchPreview.stop(); PREF.launch = null; mock.nowPlaying = null; mock.message = null; window.__t = 1000; LaunchPreview.testClock(() => window.__t); });
    await page.evaluate((sel) => { const i = focusables.findIndex((e) => e.matches(sel)); setFocus(i, false, true); }, selector);
    await page.waitForTimeout(250);
    // The tile's rectangle as the player sees it just before A (the focused tile is a little grown).
    await page.evaluate(() => {
      const el = focusables[focusIdx], scr = document.getElementById("topScreen").getBoundingClientRect(), sc = scr.width / 833, r = (el.querySelector(".tile-surface") || el).getBoundingClientRect();
      window.__tile = [(r.left - scr.left) / sc, (r.top - scr.top) / sc, r.width / sc, r.height / sc];
      press("A");
    });
    await setTime(1000);
  }
  await beginTest("[data-hero]");
  const t0 = await page.evaluate(() => { const s = LaunchPreview.snapshotState();
    return { tile: window.__tile, card: [s.cardX - s.cardW / 2, s.cardY - s.cardH / 2, s.cardW, s.cardH], z: s.cardZ, a: s.cardA, active: LaunchPreview.active() }; });
  ok(t0.active && t0.tile.every((v, i) => Math.abs(v - t0.card[i]) < 0.05) && t0.z === 0 && t0.a === 1, `check 3: at t = 0 the card is exactly over the tile ${t0.tile.map((v) => v.toFixed(1))} = ${t0.card.map((v) => v.toFixed(1))}`);
  await page.evaluate(() => { const f0 = focusIdx; press("right"); press("down"); press("Y"); press("Start"); press("A"); window.__keys = f0 === focusIdx; });
  ok(await page.evaluate(() => window.__keys && LaunchPreview.active() && !mock.nowPlaying), "check 15/16: other keys and a second A do nothing during the sequence");
  await setTime(1500);
  await page.evaluate(() => press("B"));
  ok(await page.evaluate(() => LaunchPreview.state().reversing), "check 13: B before the click turns the clock round");
  await setTime(1000 + 1500 + 1500);
  await setTime(1000 + 1500 + 3000);
  ok(await page.evaluate(() => !LaunchPreview.active() && !mock.nowPlaying && document.querySelector("[data-hero]").style.visibility !== "hidden"), "B cancel: the overlay is gone, the tile is back, no game started");
  await beginTest("[data-hero]");
  await setTime(2400);
  ok(await page.evaluate(() => !!mock.nowPlaying), "the game starts at the click (Now Playing on the bottom screen)");
  await page.evaluate(() => press("B"));
  ok(await page.evaluate(() => !LaunchPreview.state().reversing), "check 13: B after the click does nothing");
  await setTime(1000 + 2000 + 100);
  await setTime(1000 + 2000 + 1000);
  // The black holds until launch.holdMs after A (4 s), so about 2 s more after the 2 s sequence, then the overlay fades out.
  const lifted = await page.waitForFunction(() => !LaunchPreview.active(), null, { timeout: 4500 }).then(() => true, () => false);
  ok(lifted, "the overlay lifts after the black hold (holdMs from A)");
  // Off takes the old path.
  await page.evaluate(() => { LaunchPreview.stop(); mock.nowPlaying = null; PREF.launch = "off"; press("A"); });
  ok(await page.evaluate(() => !LaunchPreview.active() && !!mock.nowPlaying), "check 10: Off launches at once, as before");
  await page.evaluate(() => { PREF.launch = null; mock.nowPlaying = null; clearTimeout(activate.t); renderAll(); });

  // ---- check 4: the hinge, and the geometry numbers
  const hinge = await page.evaluate(() => {
    const p = LaunchJS.params(PROPOSAL.launch, "on", "cart", false, false, { x: 100, y: 130, w: 196, h: 196 }), s = LaunchJS.newState(), out = [0, 0], both = [];
    for (let t = 840; t <= 1240; t += 10) {
      LaunchJS.evaluate(t, p, s); const half = 112 * s.cartScale / 2;
      LaunchJS.project(p.l, s.cartX, s.cartY - half, s.cartZ, "top", out); const top = out[1];
      LaunchJS.project(p.l, s.cartX, s.cartY + half, s.cartZ, "top", out); const bottom = out[1];
      if (top < 468 && bottom > 540) both.push(t);
    }
    return both;
  });
  ok(hinge.length >= 3, `check 4: the cartridge is on both screens at once from t = ${hinge[0]} to ${hinge[hinge.length - 1]} ms`);

  // A card centre of 0 never gives a non-finite number, from a tile or from Play.
  ok(await page.evaluate(() => {
    for (const cx of [0, 0.0001]) for (const tile of [null, { x: 0, y: 0, w: 0, h: 100 }]) {
      const p = LaunchJS.params({ ...PROPOSAL.launch, cardCenterX: cx }, "on", "cart", false, false, tile), o = LaunchJS.newState();
      for (let t = 0; t <= 2000; t += 10) { LaunchJS.evaluate(t, p, o); for (const f of LaunchJS.FIELDS) if (!Number.isFinite(o[f])) return false; }
    }
    return true;
  }), "a card centre of 0 gives finite numbers from a tile and from Play");
  // ---- frames
  const shot = async (name) => { await page.waitForTimeout(60); await (await page.$("#device")).screenshot({ path: path.join(outDir, `launch-${name}.png`) }); };
  const setDark = (d) => page.evaluate((d) => { const el = document.getElementById("previewDark"); el.checked = d; el.dispatchEvent(new Event("change", { bubbles: true })); }, d);
  // Every frame starts from the real first tile on the top screen (the hero card, with its own picture), not a made-up rectangle.
  const focusHero = async () => { await page.evaluate(() => { const i = focusables.findIndex((e) => e.matches("[data-hero]")); setFocus(i, false, true); }); await page.waitForTimeout(500); };
  const frame = async (mode, shape, t, name) => {
    await page.evaluate(({ mode, shape, t }) => { LaunchPreview.stop(); LaunchPreview.setup({ mode, shape, art: true }); LaunchPreview.frame(t); }, { mode, shape, t });
    await shot(name);
  };
  await page.evaluate(() => { LaunchPreview.stop(); renderAll(); });
  await page.waitForTimeout(300);
  for (const dark of [false, true]) {
    await setDark(dark); const m = dark ? "dark" : "light";
    await focusHero();
    for (const t of [0, 210, 420, 630, 840, 1040, 1240, 1340, 1600, 1900, 2000]) await frame("on", "cart", t, `on-cart-${m}-${String(t).padStart(4, "0")}`);
    for (const shape of ["card", "handheld_tall", "handheld_wide", "disc", "umd", "generic"]) for (const t of [630, 1040, 1340, 1600]) await frame("on", shape, t, `on-${shape}-${m}-${String(t).padStart(4, "0")}`);
    for (const t of [0, 110, 350, 650, 900]) await frame("short", "cart", t, `short-cart-${m}-${String(t).padStart(4, "0")}`);
    await frame("on", "cart", hinge[Math.floor(hinge.length / 2)] || 960, `on-cart-${m}-hinge`);
    // The same shape without art, and with no bottom screen.
    await page.evaluate(() => { LaunchPreview.stop(); LaunchPreview.setup({ mode: "on", shape: "disc", art: false, game: { title: "Star Courier", sys: "nds", ratio: null } }); LaunchPreview.frame(1040); });
    await shot(`on-disc-noart-${m}-1040`);
    await page.evaluate(() => { LaunchPreview.stop(); LaunchPreview.setup({ mode: "on", shape: "cart", art: true, single: true }); LaunchPreview.frame(1340); });
    await shot(`on-cart-single-${m}-1340`);
    await page.evaluate(() => { LaunchPreview.stop(); LaunchPreview.setup({ mode: "on", shape: "cart", art: true, fromPlay: true, tile: null, game: { title: "Star Courier", sys: "nds", ratio: 1.1 } }); LaunchPreview.frame(300); });
    await shot(`on-cart-play-${m}-0300`);
    // A pressed on the real hero tile and on a recent tile, drawn at the clock's own times.
    for (const [name, sel] of [["hero", "[data-hero]"], ["recent", "[data-game]"]]) {
      await beginTest(sel);
      for (const t of [0, 210, 420, 630, 840, 940, 1040, 1240, 1340, 2000]) { await setTime(1000 + t); await shot(`A-${name}-${m}-${String(t).padStart(4, "0")}`); }
      await page.evaluate(() => { LaunchPreview.stop(); mock.nowPlaying = null; clearTimeout(activate.t); renderAll(); });
      await page.waitForTimeout(200);
    }
    await focusHero();
  }
  await setDark(false);

  // The failure run: a real sequence from A, failed at 1100 ms, drawn at the clock's own times.
  await beginTest("[data-hero]");
  await setTime(1000 + 1100);
  await page.evaluate(() => LaunchPreview.fail());
  ok(await page.evaluate(() => LaunchPreview.state().reversing), "check 14: a failed launch turns the clock round");
  let n = 0;
  for (const off of [1100, 1200, 1300, 1400, 1500, 1600, 1700, 1800]) {
    await setTime(1000 + off);
    await shot(`fail-${String(n++).padStart(2, "0")}-t${Math.round(await page.evaluate(() => LaunchPreview.state().t))}`);
  }
  await setTime(1000 + 2500);
  await page.waitForTimeout(100);
  const after = await page.evaluate(() => ({ active: LaunchPreview.active(), msg: mock.message, played: !!mock.nowPlaying, tile: document.querySelector("[data-hero]").style.visibility }));
  ok(!after.active && /Couldn't start/.test(after.msg || "") && !after.played && after.tile !== "hidden", "check 14: after the reverse the tile is back, no game started, and the message shows: " + after.msg);
  await shot("fail-end");
  await page.evaluate(() => { mock.message = null; LaunchPreview.testClock(null); renderAll(); });

  // ---- the workbench around it
  await page.evaluate(() => { document.getElementById("g-launch").open = true; });
  await page.waitForTimeout(500);
  const tools = await page.$("#launchTools"); await tools.scrollIntoViewIfNeeded(); await page.waitForTimeout(200);
  await tools.screenshot({ path: path.join(outDir, "launch-workbench-tools.png") });
  await page.evaluate(() => { openSettings(false, { card: "wiis", row: "clock", pane: "detail", ctl: "motion" }); });
  await page.waitForTimeout(500);
  await shot("settings-clock");
  await page.evaluate(() => { PREF.launch = "short"; renderAll(); });
  await page.waitForTimeout(300);
  await shot("settings-clock-short");
  await page.evaluate(() => { PREF.launch = null; closePopups(); mock.settings = null; renderAll(); });

  ok(errors.length === 0, "no console or page errors" + (errors.length ? ": " + errors.slice(0, 5).join(" | ") : ""));
  await browser.close();
  console.log(failures ? `\n${failures} check(s) failed` : "\nall launch checks passed; frames in " + outDir);
  process.exit(failures ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(2); });
