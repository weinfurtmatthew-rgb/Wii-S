// Breaker, round 2, fourth pass: the workbench's Jump back card and cover names with a long title, console and page errors watched.
// The app cuts a Jump back name after a whole word ("…"); the workbench card uses CSS ellipsis, which cuts inside a word.
// Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/breaker-r2-break4-workbench.js $PWD/design/workbench.html
// Exits 1 on a page error or console error, or when the card's name is cut inside a word.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1400, height: 1000 } });
  const errs = [];
  p.on('console', m => { if (m.type() === 'error' || (m.type() === 'warning' && !/GL Driver Message|GPU stall/.test(m.text()))) errs.push(m.text()); });
  p.on('pageerror', e => errs.push('pageerror: ' + e.message));
  await p.goto('file://' + process.argv[2]); await p.waitForTimeout(1200);
  const res = await p.evaluate(() => {
    const g0 = lastPlayed();
    const title = 'Castlevania Dawn of Sorrow Deluxe Collector Edition';
    window.lastPlayed = () => Object.assign({}, g0, { title });
    const host = document.createElement('div');
    host.style.cssText = 'position:fixed;left:0;top:0;width:360px;height:204px;z-index:99999;background:#888';
    host.innerHTML = heroHtml(0, 360, 204);
    document.body.appendChild(host);
    // The card writes the cut name itself and keeps the whole one in its title attribute.
    const el = host.querySelector('[data-hero-name]');
    if (!el || el.getAttribute('title') !== title) return { found: false };
    return { found: true, shown: el.textContent, overflow: el.scrollWidth - el.clientWidth };
  });
  const fails = [];
  const check = (name, ok, info) => { if (!ok) fails.push(name); console.log(ok ? 'ok  ' : 'FAIL', name, ok ? '' : JSON.stringify(info)); };
  check('the Jump back name is found in the card', res.found, res);
  if (res.found) {
    console.log('workbench shows at 1x in a 360 px card:', JSON.stringify(res.shown));
    const title = 'Castlevania Dawn of Sorrow Deluxe Collector Edition', kept = res.shown.replace(/…$/, '');
    check('the name is cut after a whole word, as in the app', res.shown === title || (res.shown.endsWith('…') && title.startsWith(kept) && title[kept.length] === ' '), res);
    check('nothing more is cut off by the box', res.overflow <= 0, res);
  }
  console.log(errs.length ? errs.join('\n') : 'NO CONSOLE OR PAGE ERRORS');
  if (errs.length) fails.push('console or page errors');
  await b.close();
  process.exit(fails.length ? 1 : 0);
})().catch(e => { console.error('FAILED', e); process.exit(1); });
