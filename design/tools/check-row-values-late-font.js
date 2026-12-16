// Breaker check (round 5): a FAIR test of a late font load. The page renders a Settings card while Poppins is still
// loading (the font request is held), the font then arrives for real (the browser fires its own fonts loadingdone),
// and from then on the script touches nothing: no renderAll, no event of its own, no new state. The rows on screen must
// then agree with themselves: a value is shown if and only if it really fits with the font that is now loaded.
// One fresh page per (value, card), because a font only loads late once.
// Run: node design/tools/check-row-values-late-font.js $PWD/design/workbench.html [no-handler]
//   no-handler: runs on a copy of the workbench without its fonts handler; it MUST then report mismatches (proves the check can fail).
const { chromium } = require('playwright');
const fs = require('fs');
const os = require('os');
const path = require('path');
const FONT_DIR = process.env.WIIS_FONTS || '/opt/wiis-fonts';
(async () => {
  let file = process.argv[2];
  const noHandler = process.argv[3] === 'no-handler';
  if (noHandler) {
    let src = fs.readFileSync(file, 'utf8');
    const before = src.length;
    src = src.replace(/^if \(document\.fonts\) \{ document\.fonts\.ready\.then.*$/m, '');
    if (src.length === before) { console.log('could not find the fonts handler line to remove'); process.exit(2); }
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'wb-nohandler-'));
    file = path.join(dir, 'workbench.html'); fs.writeFileSync(file, src);
  }
  const variants = ['Home-5G', 'WWWWWWWWWWWWWWWWWWWW', 'iiiiiiiiiiiiiiiiiiiiiiiiiiiiiiii', 'Familie-Müller-Gästenetz-5G', 'Wi-Fi 6E Mesh', 'Home-5G-Guest-Network-X', 'Network-Network-', 'Network-Network-Ne', 'Network-Network-Netw'];
  const b = await chromium.launch();
  const results = []; let sensitive = 0;
  for (const cardId of ['thor', 'wiis', 'help']) for (const v of variants) {
    const p = await b.newPage({ viewport: { width: 1700, height: 1000 } });
    const errs = []; p.on('console', m => { if (m.type() === 'error' && !/Failed to load resource|net::ERR/.test(m.text())) errs.push(m.text()); }); p.on('pageerror', e => errs.push('pageerror: ' + e.message));
    let release; const gate = new Promise(r => { release = r; });
    await p.route(/fonts\.googleapis\.com\/css2/, async route => {
      const u = new URL(route.request().url()); const fam = u.searchParams.get('family') || ''; const m = fam.match(/^([^:]+):wght@(\d+)/);
      if (!m || m[1].replace(/\+/g, ' ') !== 'Poppins') return route.fulfill({ status: 200, contentType: 'text/css', body: '' });
      route.fulfill({ status: 200, contentType: 'text/css', body: `@font-face{font-family:'Poppins';font-weight:${m[2]};src:url(https://fonts.gstatic.com/local/Poppins-${m[2]}.ttf) format('truetype')}` });
    });
    await p.route(/fonts\.gstatic\.com\/local\//, async route => { await gate; route.fulfill({ status: 200, contentType: 'font/ttf', body: fs.readFileSync(`${FONT_DIR}/${route.request().url().split('/').pop()}`) }); });
    await p.route(/fonts\.(googleapis|gstatic)\.com\/(?!css2|local)/, r => r.abort());
    await p.goto('file://' + file, { waitUntil: 'domcontentloaded' }); await p.waitForTimeout(500);
    await p.evaluate(({ v, cardId }) => {
      document.getElementById('previewMotion').checked = false;
      DEV.wifi.ssid = v; PREF.widgets = v; PREF.ra = { user: v };
      mock.settings = { card: cardId, row: stCard(cardId).rows[0].id, pane: 'rows' }; renderAll();
      window.__loadingdone = 0; document.fonts.addEventListener('loadingdone', () => window.__loadingdone++);
    }, { v, cardId });
    await p.waitForTimeout(150);
    release(); await p.waitForTimeout(900);
    // Nothing is rendered by the script from here on: only read.
    const out = await p.evaluate(({ cardId }) => {
      const bad = []; const c = stCard(cardId);
      const parts = [...document.querySelectorAll('#topScreen .st-part')];
      c.rows.forEach((row, i) => {
        const part = parts[i]; if (!part) return;
        const flex = [...part.querySelectorAll('div')].find(d => d.style.display === 'flex' && d.style.position === 'absolute'); if (!flex) return;
        const kids = [...flex.children]; const valueSpan = kids[kids.length - 1];
        const shown = valueSpan.textContent.length > 0;
        const text = String(stValue(row.id) || ''); if (!text) return;
        const probe = valueSpan.cloneNode(true); probe.textContent = text; probe.style.position = 'absolute'; probe.style.visibility = 'hidden'; probe.style.marginLeft = '0'; flex.appendChild(probe);
        const vw = probe.getBoundingClientRect().width; probe.remove();
        const others = kids.slice(0, -1).reduce((a, k) => a + k.getBoundingClientRect().width, 0);
        const gap = parseFloat(getComputedStyle(flex).columnGap) || 0;
        const scale = flex.getBoundingClientRect().width / flex.offsetWidth;
        const cap = flex.offsetWidth - 28;
        const need = others / scale + gap * (kids.length - 1) + vw / scale;
        if (shown !== (need <= cap + 0.5)) bad.push(`${c.id}/${row.id} "${text.slice(0, 20)}" shown=${shown} reallyFits=${need <= cap + 0.5} need=${need.toFixed(1)} cap=${cap}`);
      });
      return { bad, poppins: document.fonts.check('600 14px Poppins'), loadingdone: window.__loadingdone };
    }, { cardId });
    if (!out.poppins) results.push([cardId, v, ['the font never loaded; the test proved nothing']]);
    else results.push([cardId, v, out.bad]);
    if (errs.length) results.push([cardId, v, ['console/page errors: ' + JSON.stringify(errs)]]);
    await p.close();
  }
  await b.close();
  let bad = 0;
  for (const [c, v, o] of results) { bad += o.length; console.log(c, JSON.stringify(v), o.length ? '\n  ' + o.join('\n  ') : 'ok'); }
  if (noHandler) { console.log(bad ? `SENSITIVE: ${bad} mismatches without the handler (as it should)` : 'NOT SENSITIVE: no mismatch without the handler, the check cannot fail'); process.exitCode = bad ? 0 : 1; }
  else process.exitCode = bad ? 1 : 0;
})();
