// Tester round 9: the workbench choice popup at 2x with preview motion on. A card taller than its row must open scrolled to the card's
// end (as the app and DESIGN.md do), on every open, without reloading. Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/tester-r9-workbench.js
// Exits 1 when a check fails. Console and page errors are watched.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch(); const errs = []; let failed = 0;
  for (const [narrow, seq] of [[false, ['Launch animation', 'Launch animation', 'Launch animation']], [true, ['Launch animation', 'Launch animation', 'Launch animation']], [true, ['Motion', 'Launch animation']], [false, ['Motion', 'Launch animation']]]) {
    const p = await b.newPage({ viewport: { width: 1700, height: 1200 } });
    p.on('pageerror', e => errs.push(e.message)); p.on('console', m => { if (m.type() === 'error') errs.push(m.text()); });
    await p.goto('file://' + path.resolve(__dirname, '../design/workbench.html')); await p.waitForTimeout(1200);
    await p.selectOption('#popFont', '2'); await p.setChecked('#popNarrow', narrow);
    await p.evaluate(() => { mock.settings = { card: 'wiis', row: 'clock', pane: 'detail' }; renderAll(); }); await p.waitForTimeout(400);
    let n = 0;
    for (const label of seq) {
      await p.locator('#topScreen').getByText(label, { exact: true }).first().click(); await p.waitForTimeout(1500);
      const m = await p.evaluate(() => { const row = document.querySelector('#topScreen .ch-row'); if (!row) return null; return { at: Math.round(row.scrollTop), max: row.scrollHeight - row.clientHeight }; });
      const ok = !!m && m.at >= m.max - 1; if (!ok) failed++;
      console.log(ok ? 'ok  ' : 'FAIL', `2x ${narrow ? 'narrow' : 'wide'} open ${++n} (${label}): scrollTop ${m && m.at} of ${m && m.max}`);
      await p.keyboard.press('Backspace'); await p.waitForTimeout(1500);
    }
    await p.close();
  }
  console.log('ERRORS', JSON.stringify(errs)); await b.close(); process.exitCode = failed || errs.length ? 1 : 0;
})();
