// Breaker round 7: the workbench Games folder page. Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/breaker7-workbench.js $PWD/design/workbench.html
// Exits 1 when a check fails. Console and page errors are watched.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1700, height: 1000 } });
  const errs = []; // Headless Chromium's own GPU driver notices are not the page's.
  p.on('console', m => { if (['error', 'warning'].includes(m.type()) && !/GL Driver Message/.test(m.text())) errs.push(m.text()); }); p.on('pageerror', e => errs.push('pageerror: ' + e.message));
  await p.goto('file://' + process.argv[2]); await p.waitForTimeout(1200);
  await p.evaluate(() => { document.getElementById('previewMotion').checked = false; });
  const fails = [];
  const facts = () => p.evaluate(() => { const d = stDetail('games'); return { found: [d.lead.value, d.lead.caption].filter(Boolean).join(' · '), kept: PREF.kept, scan: mock.stScan, controls: d.controls.map(c => c.k || c.kind).join(',') }; });
  const open = () => p.evaluate(() => { PREF.kept = 3; PREF.found = 22; mock.stScan = null; mock.settings = { card: 'wiis', row: 'games', pane: 'detail' }; renderAll(); });
  const check = (name, ok, info) => { if (!ok) fails.push(name + ' ' + JSON.stringify(info)); console.log(ok ? 'ok  ' : 'FAIL', name, ok ? '' : JSON.stringify(info)); };

  // 1. A scan that clears the kept games: the kept games are gone from the library, so Found goes down by as many.
  await open();
  const before = await facts();
  await p.evaluate(() => { mock.settings.pane = 'detail'; const d = stDetail('games'); d.controls.find(c => c.k === 'rescan').run(); });
  await p.waitForTimeout(1500);
  const after = await facts();
  check('rescan that clears 3 kept games lowers Found from 22 to 19', /^19 games/.test(String(after.found)) && after.kept === 0, { before, after });

  // 2. Drop, then Found is 19 and the kept line and the button are gone.
  await open();
  await p.evaluate(() => { const d = stDetail('games'); const btn = d.controls.find(c => c.k === 'dropKept'); btn.run(); });
  await p.evaluate(() => { mock.settings.popup.run(); });
  const dropped = await facts();
  check('Drop lowers Found to 19 and hides the line and button', /^19 games/.test(String(dropped.found)) && dropped.kept === 0 && !/dropKept/.test(dropped.controls), dropped);

  // 3. Rescan, then Drop pressed inside the 1.2 s window: the late timer must not bring the count back or say "nothing new".
  await open();
  await p.evaluate(() => { const d = stDetail('games'); const r = d.controls.find(c => c.k === 'rescan'); r.run(); });
  await p.evaluate(() => { const d = stDetail('games'); const btn = d.controls.find(c => c.k === 'dropKept'); btn.run(); mock.settings.popup.run(); });
  await p.waitForTimeout(1600);
  const raced = await facts();
  check('rescan then Drop inside its window ends at 19 games', /^19 games/.test(String(raced.found)), raced);

  // 4. Two rescans in a row: the first timer must not blank the second's "Looking…".
  await open();
  await p.evaluate(() => { const r = () => { const d = stDetail('games'); const x = d.controls.find(c => c.k === 'rescan'); x.run(); }; r(); setTimeout(r, 900); });
  await p.waitForTimeout(1500);
  const mid = await facts();
  check('second rescan still says Looking… while it runs', /Looking/.test(String(mid.found)), mid);

  console.log('ERRORS', JSON.stringify(errs));
  await b.close(); process.exitCode = fails.length || errs.length ? 1 : 0;
})();
