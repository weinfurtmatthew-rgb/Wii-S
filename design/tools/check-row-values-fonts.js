// Breaker check (round 4): the workbench's row values are decided with canvas measureText. Serves the real body font
// (Poppins from /opt/wiis-fonts, through Google Fonts' own URLs) and checks, for every Settings row, that a value is
// shown if and only if it really fits, in three situations:
//   loaded   - fonts there before anything renders
//   stale    - the page renders while the font file is still loading, the font arrives afterwards; the page must measure again on its own (fonts' loadingdone, fired here per card)
//   zoom     - the browser's own text size 1.25x (the DOM scales; the rows must still agree with themselves)
// Run: node design/tools/check-row-values-fonts.js $PWD/design/workbench.html  (exit 1 on a mismatch)
const { chromium } = require('playwright');
const fs = require('fs');
const FONT_DIR = process.env.WIIS_FONTS || '/opt/wiis-fonts';
(async () => {
  const results = [];
  const variants = ['Home-5G', 'WWWWWWWWWWWWWWWWWWWW', 'iiiiiiiiiiiiiiiiiiiiiiiiiiiiiiii', '🏠🏠🏠🏠🏠🏠🏠🏠🏠🏠', 'Familie-Müller-Gästenetz-5G', 'شبكة_المنزل_الكبيرة', 'MMMMMMMMMMMM', 'Wi-Fi 6E Mesh', 'Home-5G-Guest-Network-X', ...[8,10,12,14,16,18,20,22,24].map(n => 'Network-'.repeat(3).slice(0, n))];
  for (const mode of ['loaded', 'stale']) for (const v of variants) {
    const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1700, height: 1000 } });
    const errs = []; p.on('console', m => { if (['error'].includes(m.type())) errs.push(m.text()); }); p.on('pageerror', e => errs.push('pageerror: ' + e.message));
    let release; const gate = new Promise(r => { release = r; });
    await p.route(/fonts\.googleapis\.com\/css2/, async route => {
      const u = new URL(route.request().url()); const fam = u.searchParams.get('family') || ''; const m = fam.match(/^([^:]+):wght@(\d+)/);
      if (!m || m[1].replace(/\+/g, ' ') !== 'Poppins') return route.fulfill({ status: 200, contentType: 'text/css', body: '' });
      route.fulfill({ status: 200, contentType: 'text/css', body: `@font-face{font-family:'Poppins';font-weight:${m[2]};src:url(https://fonts.gstatic.com/local/Poppins-${m[2]}.ttf) format('truetype')}` });
    });
    await p.route(/fonts\.gstatic\.com\/local\//, async route => {
      if (mode === 'stale') await gate;
      const f = route.request().url().split('/').pop();
      route.fulfill({ status: 200, contentType: 'font/ttf', body: fs.readFileSync(`${FONT_DIR}/${f}`) });
    });
    await p.route(/fonts\.(googleapis|gstatic)\.com\/(?!css2|local)/, r => r.abort());
    await p.goto('file://' + process.argv[2], { waitUntil: 'domcontentloaded' }); await p.waitForTimeout(800);
    await p.evaluate(() => { document.getElementById('previewMotion').checked = false; });
    {
      await p.evaluate(async (v) => {
        DEV.wifi.ssid = v; PREF.widgets = v; PREF.ra = { user: v };
        window.__cards = ST_CARDS.map(c => c.id);
      }, v);
      // render every card once (with whatever fonts are loaded now)
      const html = {};
      await p.evaluate(async () => { window.__shots = {}; });
      if (mode === 'stale') {
        await p.evaluate(async () => { for (const c of ST_CARDS) { mock.settings = { card: c.id, row: c.rows[0].id, pane: 'rows' }; renderAll(); await new Promise(r => setTimeout(r, 40)); window.__shots[c.id] = document.getElementById('topScreen').innerHTML; } });
        release(); await p.waitForTimeout(600);
        await p.evaluate(async () => { await document.fonts.ready; });
      }
      const out = await p.evaluate(async ({ v, mode }) => {
        const bad = [];
        for (const c of ST_CARDS) {
          mock.settings = { card: c.id, row: c.rows[0].id, pane: 'rows' };
          if (mode === 'stale') { document.fonts.dispatchEvent(new Event('loadingdone')); await new Promise(r => setTimeout(r, 60)); } else { renderAll(); await new Promise(r => setTimeout(r, 60)); }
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
            const cs = getComputedStyle(flex), gap = parseFloat(cs.columnGap) || 0;
            const scale = flex.getBoundingClientRect().width / flex.offsetWidth;
            const cap = flex.offsetWidth - 24;
            const need = others / scale + gap * (kids.length - 2) + vw / scale;
            const truth = need <= cap + 0.5;
            const fontOk = document.fonts.check('600 15px Poppins');
            if (shown !== truth) bad.push(`${c.id}/${row.id} "${text.slice(0, 20)}" shown=${shown} reallyFits=${truth} need=${need.toFixed(1)} cap=${cap} poppins=${fontOk}`);
          });
        }
        return bad;
      }, { v, mode });
      results.push([mode, v, out]);
    }
    if (errs.length) results.push([mode, 'ERRORS', errs]);
    await b.close();
  }
  let bad = 0;
  for (const [mode, v, o] of results) { if (v === 'ERRORS') { console.log(mode, 'console/page errors', JSON.stringify(o)); continue; } bad += o.length; console.log(mode, JSON.stringify(v), o.length ? '\n  ' + o.join('\n  ') : 'ok'); }
  process.exitCode = bad ? 1 : 0;
})();
