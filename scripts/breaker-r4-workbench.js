// Breaker launch round 2, fourth pass: the workbench's choice popups (every card popup opened, keys hammered, B mid-open) with console and page errors watched.
// Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/breaker-r4-workbench.js $PWD/design/workbench.html . Exits 1 on a page error or a card outside its popup.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1700, height: 1000 } });
  const errs = [];
  p.on('console', m => { if (m.type() === 'error' || (m.type() === 'warning' && !/GL Driver Message|GPU stall/.test(m.text()))) errs.push(m.text()); });
  p.on('pageerror', e => errs.push('pageerror: ' + e.message));
  await p.goto('file://' + process.argv[2]); await p.waitForTimeout(1200);
  const fails = [];
  const check = (name, ok, info) => { if (!ok) fails.push(name); console.log(ok ? 'ok  ' : 'FAIL', name, ok ? '' : JSON.stringify(info)); };
  for (const [row, label] of [['clock', 'Clock, hints and motion'], ['theme', 'Theme']]) {
    await p.evaluate((row) => { mock.settings = { card: 'wiis', row, pane: 'detail' }; renderAll(); }, row);
    await p.waitForTimeout(300);
    // every choice control of the page, opened one after another
    const n = await p.evaluate(() => stDetail(mock.settings.row).controls.filter(c => c.kind === "choice" && c.open && c.open.spec).length);
    for (let i = 0; i < n; i++) {
      await p.evaluate((i) => { mock.settings = Object.assign(mock.settings, { popup: null }); const c = stDetail(mock.settings.row).controls.filter(c => c.kind === "choice" && c.open && c.open.spec)[i]; c.open(); renderAll(); }, i);
      await p.waitForTimeout(350);
      const geo = await p.evaluate(() => { const pop = document.querySelector('.m-popup'); if (!pop) return null; const r = pop.getBoundingClientRect(); const cs = [...pop.querySelectorAll('.ch-card')].map(e => e.getBoundingClientRect()); return { title: pop.innerText.split('\n')[0], pop: [r.left, r.top, r.right, r.bottom], cards: cs.map(c => [c.left, c.top, c.right, c.bottom]) }; });
      check(`${label} #${i}: popup opens`, !!geo, {});
      if (geo && geo.cards.length) check(`${label} #${i} ${geo.title}: every card is inside its popup`, geo.cards.every(c => c[0] >= geo.pop[0] && c[2] <= geo.pop[2] && c[1] >= geo.pop[1] && c[3] <= geo.pop[3]), geo);
      for (const k of ['ArrowRight', 'ArrowRight', 'ArrowLeft', 'ArrowDown', 'ArrowUp', 'Enter', 'Escape', 'Escape', 'ArrowRight']) await p.keyboard.press(k, { delay: 0 });
      await p.waitForTimeout(200);
    }
  }
  check('no console or page errors', errs.length === 0, errs.slice(0, 5));
  await b.close(); process.exit(fails.length ? 1 : 0);
})();
