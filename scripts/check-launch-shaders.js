// Compiles and links the launch sequence's three programs under a strict ESSL 3.00 translator (Chromium's ANGLE through WebGL2), the way the app's
// renderer builds them (same sources, same attribute locations), and checks that every uniform the Kotlin renderer sets exists as an active uniform
// of its program (a name the compiler dropped or that is misspelt is -1 on a device and is silently ignored).
// Run: NODE_PATH=/opt/node22/lib/node_modules node scripts/check-launch-shaders.js   Exits 1 on any failure.
const { chromium } = require("playwright");
const fs = require("fs");
const path = require("path");
const assets = path.join(__dirname, "../core/designsystem/src/main/assets/launch");
const kt = fs.readFileSync(path.join(__dirname, "../app/src/main/kotlin/app/wiis/launcher/launch/LaunchRenderer.kt"), "utf8");
const src = (n) => fs.readFileSync(path.join(assets, n), "utf8");
// The uniform names the renderer sets in a function (text from "private fun <name>(" to the next "private fun").
const names = (fn) => { const i = kt.indexOf(`private fun ${fn}(`); const j = kt.indexOf("\n    private fun ", i + 10); return [...kt.slice(i, j < 0 ? undefined : j).matchAll(/loc\("(\w+)"\)/g)].map((m) => m[1]); };
const draw = (() => { const i = kt.indexOf("private fun draw("); const j = kt.indexOf("private fun fxPass"); return [...kt.slice(i, j).matchAll(/loc\("(\w+)"\)/g)].map((m) => m[1]); })();
const wanted = {
  lit: [...names("common"), ...names("litDraw")],
  card: [...names("common"), ...names("cardDraw")],
  fx: [...names("fxPass"), ...draw],
};
(async () => {
  const b = await chromium.launch(); const p = await b.newPage();
  const res = await p.evaluate(({ s, wanted }) => {
    const gl = document.createElement("canvas").getContext("webgl2");
    if (!gl) return { error: "no webgl2" };
    const out = { gl: gl.getParameter(gl.VERSION), fails: [], programs: {} };
    const sh = (type, name, text) => { const o = gl.createShader(type); gl.shaderSource(o, text); gl.compileShader(o); const ok = gl.getShaderParameter(o, gl.COMPILE_STATUS), log = gl.getShaderInfoLog(o); if (!ok || log) out.fails.push(`${name}: ${log}`); return o; };
    const prog = (name, vs, fs) => {
      const v = sh(gl.VERTEX_SHADER, name + ".vert", s[vs]), f = sh(gl.FRAGMENT_SHADER, name + ".frag", s[fs]);
      const pr = gl.createProgram(); gl.attachShader(pr, v); gl.attachShader(pr, f);
      ["aPos", "aNormal", "aUV", "aMat"].forEach((n, i) => gl.bindAttribLocation(pr, i, n));
      gl.linkProgram(pr);
      if (!gl.getProgramParameter(pr, gl.LINK_STATUS)) out.fails.push(`${name} link: ${gl.getProgramInfoLog(pr)}`);
      const active = new Set(); for (let i = 0; i < gl.getProgramParameter(pr, gl.ACTIVE_UNIFORMS); i++) active.add(gl.getActiveUniform(pr, i).name.replace(/\[0\]$/, ""));
      out.programs[name] = [...active];
      for (const u of wanted[name]) if (!active.has(u)) out.fails.push(`${name}: the renderer sets ${u}, which the program does not have as an active uniform`);
    };
    prog("lit", "lit.vert", "lit.frag"); prog("card", "lit.vert", "card.frag"); prog("fx", "fx.vert", "fx.frag");
    return out;
  }, { s: Object.fromEntries(["lit.vert", "lit.frag", "card.frag", "fx.vert", "fx.frag"].map((n) => [n, src(n)])), wanted });
  await b.close();
  if (res.error) { console.log("FAIL", res.error); process.exit(1); }
  console.log("context:", res.gl);
  for (const [n, u] of Object.entries(res.programs)) console.log(`${n}: ${u.length} active uniforms (${u.join(", ")})`);
  if (res.fails.length) { res.fails.forEach((f) => console.log("FAIL", f)); process.exit(1); }
  console.log("ok   all three programs compile and link with no warnings, and every uniform the renderer sets is active");
})();
