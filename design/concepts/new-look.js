// The new look, step 1: today beside new, from the workbench. Usage: node design/concepts/new-look.js [out dir]
// Sheets go to dist/new-look/ of the main checkout (or the folder given). ONLY=id,id draws just those.
// Poppins is read from /opt/wiis-fonts where it exists.
const { chromium } = require('playwright'); const fs = require('fs'); const path = require('path');
const bench = path.resolve(__dirname, '../workbench.html');
const root = path.resolve(__dirname, '../..').split(`${path.sep}.claude${path.sep}`)[0];
const out = path.resolve(process.argv[2] || path.join(root, 'dist/new-look'));
const fontDir = '/opt/wiis-fonts';
const faces = fs.existsSync(fontDir) ? [300, 400, 500, 600, 700, 800].map((w) => `@font-face{font-family:'Poppins';font-weight:${w};src:url(data:font/ttf;base64,${fs.readFileSync(`${fontDir}/Poppins-${w}.ttf`).toString('base64')})}`).join('') : '';
const NEW = { tiles: 'solid', bar: 'two', logo: 'Wii-s', cards: 'navy', dots: false };

// Each picture: id, title, how to get there from a fresh Home, extra switches for "new", bottom screen, bottom page.
const toDs = () => { press('down'); press('down'); };
const SHOTS = [
  ['home-card', 'Home, the card focused', null],
  ['home-console', 'Home, a console focused', () => { press('right'); }],
  ['home-dots', 'Home: new look on the dotted background', () => { press('right'); }, { dots: true }],
  ['below', 'The page below Home', () => { for (let i = 0; i < 4; i++) press('down'); }],
  ['collections', 'Collections', () => { switchSection('collections'); }],
  ['grid', 'A game grid', () => { press('right'); press('right'); press('A'); }],
  ['apps', 'Apps', () => { switchSection('apps'); }],
  ['menu', 'The Select menu', () => { press('Select'); }],
  ['settings', 'Settings', () => { openSettings(); }],
  ['detail', 'Settings, one pane', () => { openSettings(); press('A'); }],
  ['popup', 'Settings, a choice popup', () => { openSettings(); press('A'); ['screen', 'sound', 'controllers', 'time'].flatMap((id) => stDetail(id)?.controls || []).find((c) => c && c.kind === 'choice').open(); }],
  ['quickpanel', 'Quick panel', () => { openQuick(); }],
  ['bottom-details', 'Bottom screen, Details', toDs, null, true, 0],
  ['bottom-stats', 'Bottom screen, Stats', toDs, null, true, 1],
  ['bottom-achievements', 'Bottom screen, Achievements', toDs, null, true, 2],
  ['bottom-quick', 'Bottom screen, Quick', toDs, null, true, 3],
];

(async () => {
  fs.mkdirSync(out, { recursive: true });
  const b = await chromium.launch(); const errors = [];
  const data = (png) => 'data:image/png;base64,' + png.toString('base64');
  /** One screen's picture: a state, in one mode, today (look = null) or with the new look's switches. */
  async function shot([, , go, extra, bottom, page], dark, look) {
    const p = await b.newPage({ viewport: { width: 1800, height: 1300 }, deviceScaleFactor: 2 });
    p.on('pageerror', (e) => errors.push(e.message));
    p.on('console', (m) => { if (m.type() === 'error' && !/ERR_FAILED|Failed to load resource/.test(m.text())) errors.push(m.text()); });
    await p.route(/fonts\.(googleapis|gstatic)\.com/, (r) => r.abort());
    await p.clock.setFixedTime(new Date('2026-12-25T21:27:00'));
    await p.goto('file://' + bench);
    await p.addStyleTag({ content: faces + '*{transition:none!important;animation:none!important;caret-color:transparent!important}.toast{display:none!important}.main{display:block!important}.stage{position:static!important}.bar{position:static!important}' });
    await p.evaluate(async ({ dark, look }) => {
      document.querySelector('#previewSound').checked = false; document.querySelector('#previewMotion').checked = false;
      document.querySelector('#previewDark').checked = dark;
      if (look) { theme = upgraded(deepMerge(clone(PROPOSAL), { gloss: look })); ensureFonts(); }
      await document.fonts.ready; renderAll();
    }, { dark, look: look && { ...look, ...extra } });
    if (go) await p.evaluate(`(${go})()`);
    await p.waitForTimeout(300);
    if (page != null) await p.evaluate((n) => { mock.bottomPage = n; renderBottom(); }, page);
    await p.evaluate(() => renderAll());
    await p.waitForTimeout(700);
    const png = await p.locator(bottom ? '#bottomScreen' : '#topScreen').screenshot();
    await p.close(); return data(png);
  }
  /** Lays pictures out in rows with captions and saves one PNG. */
  async function sheet(file, title, rows, width) {
    const p = await b.newPage({ viewport: { width: width + 48, height: 400 }, deviceScaleFactor: 2 });
    await p.setContent(`<style>${faces}body{margin:0;padding:24px;background:#6F6D7C;color:#fff;font:500 14px Poppins,sans-serif;width:${width}px}h1{font-size:21px;margin:0 0 14px}.row{display:flex;gap:20px;margin-bottom:18px;align-items:flex-start}figure{margin:0}figcaption{margin-bottom:6px}img{display:block;border-radius:10px}</style><h1>${title}</h1>${rows.map((r) => `<div class="row">${r.map(([cap, src, w]) => `<figure style="width:${w}px"><figcaption>${cap}</figcaption><img src="${src}" width="${w}"></figure>`).join('')}</div>`).join('')}`);
    await p.screenshot({ path: path.join(out, file), fullPage: true }); await p.close(); console.log(path.join(out, file));
  }
  /** A cut-out of a screen picture, in the screen's dp. */
  async function crop(src, [x, y, w, h]) {
    const p = await b.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 4 });
    await p.setContent(`<body style="margin:0;overflow:hidden"><img src="${src}" width="833" style="display:block;margin:${-y}px 0 0 ${-x}px">`);
    const png = await p.screenshot(); await p.close(); return data(png);
  }
  const only = process.env.ONLY ? process.env.ONLY.split(',') : null;
  const want = (id) => !only || only.includes(id);

  for (const s of SHOTS) {
    const [id, title, , , bottom] = s; if (!want(id)) continue;
    const w = bottom ? 538 : 833, rows = [];
    for (const dark of [false, true]) {
      const m = dark ? 'Dark' : 'Light';
      rows.push([[`${m}: today`, await shot(s, dark, null), w], [`${m}: new`, await shot(s, dark, NEW), w]]);
    }
    await sheet(`${id}.png`, title, rows, w * 2 + 20);
  }

  // One close-up per question: each row is a list of [caption, switches]; zoom is screen dp to sheet px.
  const home = SHOTS[0], console_ = SHOTS[1];
  const QUESTIONS = [
    { id: 'q1-console-tiles', title: 'Q1. Console tiles on Home', from: console_, area: [424, 66, 385, 232], zoom: 1.5, modes: [false, true], rows: [
      [['a) Solid colour, white drawing (recommended)', {}], ['b) Today’s pale tiles, with the gloss', { tiles: 'pale' }]],
      [['a, other way) true colours, dark drawing where white is faint', { drawing: 'dark' }]]] },
    { id: 'q2-bottom-bar', title: 'Q2. The bottom bar', from: home, area: [0, 400, 833, 68], zoom: 1.4, modes: [false, true], rows: [
      [['a) Two pills (recommended)', {}]], [['b) One long bar', { bar: 'one' }]], [['c) Hints with no pill', { bar: 'none' }]]] },
    { id: 'q3-logo', title: 'Q3. The logo', from: home, area: [12, 6, 140, 56], zoom: 3, modes: [false, true], rows: [
      [['a) Wii-s (recommended)', {}], ['b) Wii-S', { logo: 'Wii-S' }]]] },
    { id: 'q4-dark-cards', title: 'Q4. Cards in dark mode', from: console_, area: [0, 0, 833, 468], zoom: 0.8, modes: [true], rows: [
      [['a) Navy (recommended)', {}], ['b) Dark grey, with the gloss', { cards: 'grey' }]],
      [['a) on the dotted background', { dots: true }], ['b) on the dotted background', { cards: 'grey', dots: true }]]] },
  ];
  for (const q of QUESTIONS) {
    if (!want(q.id)) continue;
    const rows = [], wide = Math.round(q.area[2] * q.zoom);
    for (const dark of q.modes) for (const set of q.rows) {
      const row = [];
      for (const [cap, o] of set) row.push([`${dark ? 'Dark' : 'Light'}: ${cap}`, await crop(await shot(q.from, dark, { ...NEW, ...o }), q.area), wide]);
      rows.push(row);
    }
    await sheet(`${q.id}.png`, q.title, rows, Math.max(...rows.map((r) => r.length * (wide + 20) - 20)));
  }
  await b.close();
  if (errors.length) { console.error('Page errors:\n' + [...new Set(errors)].join('\n')); process.exit(1); }
})();
