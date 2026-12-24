// A mouse-wheel scroll of a choice popup's cards while it opens is kept. Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/check-choice-wheel.js <path to design/workbench.html>
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const page = await b.newPage({ viewport: { width: 1500, height: 1000 } });
  const errs = []; page.on('pageerror', e => errs.push(String(e)));
  await page.goto('file://' + process.argv[2]); await page.waitForTimeout(800);
  let fails = 0;
  // Launch animation at 2x: its cards stand in a row a little taller than the popup (a much taller row is shown as the plain list).
  await page.selectOption('#popFont', '2');
  await page.evaluate(() => { mock.settings = { card: 'wiis', row: 'clock', pane: 'detail' }; renderAll(); });
  await page.waitForTimeout(1200);
  for (const at of [50, 300, 650]) {
    await page.evaluate(() => { mock.chScroll = undefined; });
    await page.locator('#topScreen').getByText('Launch animation', { exact: true }).first().click();
    await page.waitForTimeout(at);
    // While the popup is still scaling in, the wheel can land beside it or on a row about to be drawn again: tried again until one step lands.
    const look = () => page.evaluate(() => { const r = [...document.querySelectorAll('#topScreen .ch-row')].pop(); const b = r.getBoundingClientRect(); return { x: b.x + b.width / 2, y: b.y + b.height / 2, top: r.scrollTop }; });
    const box = await look(); let after = box.top, tries = 0;
    while (after >= box.top && tries++ < 10) {
      const c = await look(); await page.mouse.move(c.x, c.y); await page.mouse.wheel(0, -400); await page.waitForTimeout(120); after = (await look()).top;
    }
    await page.waitForTimeout(1000);
    const later = await page.evaluate(() => [...document.querySelectorAll('#topScreen .ch-row')].pop().scrollTop);
    const ok = box.top > 0 && after < box.top && later === after; if (!ok) fails++;
    console.log(ok ? 'ok  ' : 'FAIL', 'wheel at', at, 'ms: from', box.top, 'to', after, 'then', later);
    await page.evaluate(() => popPress('B')); await page.waitForTimeout(900);
  }
  console.log('errors', errs); await b.close(); process.exit(fails || errs.length ? 1 : 0);
})();
