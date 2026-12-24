// Breaker round 10: a choice popup reopened while the one just closed is still deflating (preview motion on) keeps the old popup's scroll instead of
// opening at the end of its card. Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/breaker-r10-choice-reopen.js
// Exits 1 when a check fails (it did on 0ca29fa; fixed in fix round 11). The 1500 ms case is the control.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch(); const page = await b.newPage({ viewport: { width: 1700, height: 1200 } });
  const errs = []; let failed = 0;
  page.on('console', (m) => { if (m.type() === 'error') errs.push(m.text()); }); page.on('pageerror', (e) => errs.push(e.message));
  await page.goto('file://' + path.resolve(__dirname, '../design/workbench.html')); await page.waitForTimeout(1200);
  // At 1.3x (the most Wii-S grows its text to) every row of cards fits this screen, so the popup is held shorter to make one scroll.
  await page.selectOption('#popFont', '1.3');
  await page.addStyleTag({ content: '.m-popup.ch-pop { max-height: 260px !important; }' });
  await page.evaluate(() => { mock.settings = { card: 'wiis', row: 'clock', pane: 'detail' }; renderAll(); }); await page.waitForTimeout(600);
  const at = () => page.evaluate(() => { const r = [...document.querySelectorAll('#topScreen .ch-row')].pop(); return r ? { top: Math.round(r.scrollTop), end: r.scrollHeight - r.clientHeight } : null; });
  await page.locator('#topScreen').getByText('Launch animation', { exact: true }).first().click(); await page.waitForTimeout(1500);
  for (const gap of [1500, 40, 100]) {
    const box = await page.locator('#topScreen .ch-row').boundingBox();
    await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2); await page.mouse.wheel(0, -3000); await page.waitForTimeout(300);
    const wheeled = await at();
    await page.keyboard.press('Backspace'); await page.waitForTimeout(gap); await page.keyboard.press('Enter'); await page.waitForTimeout(1800);
    const now = await at();
    const ok = !!now && now.end > 0 && wheeled.top < now.end && now.top >= now.end - 1; if (!ok) failed++;
    console.log(ok ? 'ok  ' : 'FAIL', `wheeled to ${wheeled.top}, B, ${gap} ms later A: scrollTop ${now && now.top} of ${now && now.end}`);
  }
  console.log('ERRORS', JSON.stringify(errs)); await b.close(); process.exitCode = failed || errs.length ? 1 : 0;
})();
