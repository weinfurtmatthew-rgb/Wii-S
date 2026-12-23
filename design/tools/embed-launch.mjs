// Puts the launch sequence's meshes, shaders and preview code into design/workbench.html, between the
// "launch:begin" and "launch:end" markers, so the workbench draws exactly what the launcher draws.
//   - the meshes and shaders are the files in core/designsystem/src/main/assets/launch/, byte for byte
//   - the preview code is design/tools/launch-preview.js
// A SHA-256 of all of it is written into the begin marker.
//
// Usage: node design/tools/embed-launch.mjs            (rewrites the block)
//        node design/tools/embed-launch.mjs --check    (exits 1 when the workbench's block differs from the files)
import { readFileSync, writeFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const assets = resolve(here, "../../core/designsystem/src/main/assets/launch");
const workbench = resolve(here, "../workbench.html");
const MESHES = ["card", "handheld_tall", "handheld_wide", "cart", "disc", "umd", "generic", "slot_card", "slot_handheld", "slot_cart", "slot_disc", "slot_umd", "slot_generic"];
const SHADERS = ["lit.vert", "lit.frag", "card.frag", "fx.vert", "fx.frag"];

export function buildBlock() {
  const shaders = Object.fromEntries(SHADERS.map((f) => [f, readFileSync(join(assets, f), "utf8")]));
  const meshes = Object.fromEntries(MESHES.map((m) => [m, readFileSync(join(assets, `${m}.glb`)).toString("base64")]));
  const js = readFileSync(join(here, "launch-preview.js"), "utf8");
  if (js.includes("</script")) throw new Error("launch-preview.js must not contain a closing script tag");
  const hash = createHash("sha256").update(JSON.stringify({ shaders, meshes })).update(js).digest("hex");
  const json = JSON.stringify({ hash, shaders, meshes }).replace(/</g, "\\u003c");
  return `<!-- launch:begin sha256=${hash} -->\n<script type="application/json" id="launchAssets">${json}</script>\n<script id="launchPreview">\n${js}</script>\n<!-- launch:end -->`;
}

function main() {
  const check = process.argv.includes("--check");
  const html = readFileSync(workbench, "utf8");
  const block = buildBlock();
  const re = /<!-- launch:begin[^\n]*-->[\s\S]*?<!-- launch:end -->/;
  if (check) {
    const m = html.match(re);
    if (!m) { console.error("The workbench has no launch block. Run: node design/tools/embed-launch.mjs"); process.exit(1); }
    if (m[0] !== block) { console.error("The workbench's launch block differs from core/designsystem/src/main/assets/launch and design/tools/launch-preview.js. Run: node design/tools/embed-launch.mjs"); process.exit(1); }
    console.log("launch block matches " + block.match(/sha256=(\w+)/)[1]);
    return;
  }
  let out;
  if (re.test(html)) out = html.replace(re, () => block);
  else {
    const anchor = "<script>\n\"use strict\";";
    const at = html.indexOf(anchor);
    if (at < 0) throw new Error("Cannot find the workbench's main script");
    out = html.slice(0, at) + block + "\n" + html.slice(at);
  }
  writeFileSync(workbench, out);
  console.log("wrote the launch block, sha256 " + block.match(/sha256=(\w+)/)[1]);
}
main();
