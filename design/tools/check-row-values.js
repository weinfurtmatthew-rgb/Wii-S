// Breaker check: for every Settings row in the workbench, a value is shown if and only if it really fits (run: node design/tools/check-row-values.js $PWD/design/workbench.html; exits 1 on a mismatch).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1700, height: 1000 } });
  const errs = []; p.on('console', m => { if (['error','warning'].includes(m.type())) errs.push(m.text()); }); p.on('pageerror', e => errs.push('pageerror: '+e.message));
  await p.goto('file://' + process.argv[2]); await p.waitForTimeout(1500);
  await p.evaluate(() => { document.getElementById('previewMotion').checked = false; });
  const variants = ['Home-5G', 'WWWWWWWWWWWWWWWWWWWW', 'iiiiiiiiiiiiiiiiiiiiiiiiiiiiiiii', '🏠🏠🏠🏠🏠🏠🏠🏠🏠🏠', 'Familie-Müller-Gästenetz-5G', 'شبكة_المنزل_الكبيرة', 'MMMMMMMMMMMM', 'llllllllllllllllllll'];
  const res = [];
  for (const v of variants) {
    const out = await p.evaluate(async (v) => {
      DEV.wifi.ssid = v; PREF.widgets = v; PREF.ra = { user: v };
      const bad = [];
      for (const c of ST_CARDS) {
        mock.settings = { card: c.id, row: c.rows[0].id, pane: 'rows' }; renderAll();
        await new Promise(r => setTimeout(r, 60));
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
          const cap = flex.offsetWidth - 28;
          const need = others / scale + gap * (kids.length - 1) + vw / scale;
          const truth = need <= cap + 0.5;
          if (shown !== truth) bad.push(`${c.id}/${row.id} value "${text.slice(0,24)}" shown=${shown} reallyFits=${truth} need=${need.toFixed(0)} cap=${cap}`);
        });
      }
      return bad;
    }, v);
    res.push([v, out]);
  }
  let bad = 0; for (const [v, o] of res) { bad += o.length; console.log(JSON.stringify(v), o.length ? "\n  " + o.join("\n  ") : "ok"); }
  console.log('ERRORS', JSON.stringify(errs));
  await b.close(); process.exitCode = bad ? 1 : 0;
})();
