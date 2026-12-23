// Builds the launch sequence's meshes: original cartridge, card, disc, UMD-style and generic shapes
// and their slot plates, as small binary glTF 2.0 (.glb) files in core/designsystem/src/main/assets/launch/.
// Deterministic: running it twice gives byte-identical files. Nothing is downloaded and the shapes carry
// no text, logos or maker marks.
//
// Usage: node design/tools/launch-meshes.mjs [outDir]            (writes the files)
//        node design/tools/launch-meshes.mjs --check [outDir]    (fails if the files differ from what this script makes)
//
// Units are dp. The model is centred on the origin: x right, y down, z toward the viewer, so the
// label side faces +z. A label primitive carries UVs that cover exactly 0..1 over the label area
// (u to the right, v down), so the game's art maps straight on.
import { writeFileSync, readFileSync, existsSync, mkdirSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
export const DEFAULT_OUT = resolve(here, "../../core/designsystem/src/main/assets/launch");
export const MATERIALS = ["plastic", "label", "metal", "glass", "dark", "led", "rim", "hub", "grip", "bezel"];

// ---------------------------------------------------------------- geometry helpers
const r4 = (v) => Math.round(v * 1e4) / 1e4;
const sub = (a, b) => [a[0] - b[0], a[1] - b[1]];
const len = (a) => Math.hypot(a[0], a[1]);
const norm2 = (a) => { const l = len(a) || 1; return [a[0] / l, a[1] / l]; };
const area = (loop) => { let s = 0; for (let i = 0; i < loop.length; i++) { const a = loop[i], b = loop[(i + 1) % loop.length]; s += a[0] * b[1] - b[0] * a[1]; } return s / 2; };
const ccw = (loop) => (area(loop) > 0 ? loop.slice() : loop.slice().reverse());

/** Rounded corners: each point is [x, y, radius]; arcs get `seg` steps. Returns [x, y] points. */
function fillet(points, seg = 3) {
  const out = [];
  const n = points.length;
  for (let i = 0; i < n; i++) {
    const p = points[i], a = points[(i + n - 1) % n], b = points[(i + 1) % n];
    const r = p[2] || 0;
    if (r <= 0) { out.push([p[0], p[1]]); continue; }
    const d1 = norm2(sub(a, p)), d2 = norm2(sub(b, p));
    const cosA = Math.max(-1, Math.min(1, d1[0] * d2[0] + d1[1] * d2[1]));
    const phi = Math.acos(cosA); // interior angle
    const t = Math.min(r / Math.tan(phi / 2), len(sub(a, p)) / 2, len(sub(b, p)) / 2);
    const rr = t * Math.tan(phi / 2);
    const t1 = [p[0] + d1[0] * t, p[1] + d1[1] * t], t2 = [p[0] + d2[0] * t, p[1] + d2[1] * t];
    const bis = norm2([d1[0] + d2[0], d1[1] + d2[1]]);
    const c = [p[0] + bis[0] * rr / Math.sin(phi / 2), p[1] + bis[1] * rr / Math.sin(phi / 2)];
    const s0 = Math.atan2(t1[1] - c[1], t1[0] - c[0]);
    let s1 = Math.atan2(t2[1] - c[1], t2[0] - c[0]);
    let da = s1 - s0;
    while (da > Math.PI) da -= 2 * Math.PI;
    while (da < -Math.PI) da += 2 * Math.PI;
    for (let k = 0; k <= seg; k++) { const an = s0 + da * k / seg; out.push([c[0] + rr * Math.cos(an), c[1] + rr * Math.sin(an)]); }
  }
  return out;
}
const rrect = (cx, cy, w, h, r, seg = 3) => fillet([[cx - w / 2, cy - h / 2, r], [cx + w / 2, cy - h / 2, r], [cx + w / 2, cy + h / 2, r], [cx - w / 2, cy + h / 2, r]], seg);
const circle = (cx, cy, r, n = 32) => Array.from({ length: n }, (_, i) => [cx + r * Math.cos(2 * Math.PI * i / n), cy + r * Math.sin(2 * Math.PI * i / n)]);

/** The loop moved inward by d (outward for negative d), with mitred corners. The loop must be counter-clockwise (see ccw()). */
function offset(loop, d) {
  const n = loop.length;
  const out = [];
  for (let i = 0; i < n; i++) {
    const a = loop[(i + n - 1) % n], p = loop[i], b = loop[(i + 1) % n];
    const e1 = norm2(sub(p, a)), e2 = norm2(sub(b, p));
    const n1 = [-e1[1], e1[0]], n2 = [-e2[1], e2[0]]; // inward for a counter-clockwise loop
    const k = 1 + n1[0] * n2[0] + n1[1] * n2[1];
    const m = [(n1[0] + n2[0]) / Math.max(k, 0.3), (n1[1] + n2[1]) / Math.max(k, 0.3)];
    out.push([p[0] + m[0] * d, p[1] + m[1] * d]);
  }
  return out;
}

/** Ear clipping for a simple counter-clockwise polygon. Returns index triples. */
function triangulate(loop) {
  const n = loop.length;
  const idx = Array.from({ length: n }, (_, i) => i);
  const tris = [];
  const cross = (a, b, c) => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
  const inside = (p, a, b, c) => cross(a, b, p) >= -1e-9 && cross(b, c, p) >= -1e-9 && cross(c, a, p) >= -1e-9;
  let guard = 0;
  while (idx.length > 3 && guard++ < 10000) {
    let clipped = false;
    for (let i = 0; i < idx.length; i++) {
      const ia = idx[(i + idx.length - 1) % idx.length], ib = idx[i], ic = idx[(i + 1) % idx.length];
      const a = loop[ia], b = loop[ib], c = loop[ic];
      if (cross(a, b, c) <= 1e-9) continue;
      let ok = true;
      for (const j of idx) { if (j === ia || j === ib || j === ic) continue; if (inside(loop[j], a, b, c)) { ok = false; break; } }
      if (!ok) continue;
      tris.push([ia, ib, ic]); idx.splice(i, 1); clipped = true; break;
    }
    if (!clipped) { tris.push([idx[0], idx[1], idx[2]]); idx.splice(1, 1); }
  }
  if (idx.length === 3) tris.push([idx[0], idx[1], idx[2]]);
  return tris;
}

class Prim {
  constructor(material) { this.material = material; this.pos = []; this.nor = []; this.uv = []; this.idx = []; }
  vert(p, n, uv = [0, 0]) {
    const l = Math.hypot(n[0], n[1], n[2]) || 1;
    this.pos.push(r4(p[0]), r4(p[1]), r4(p[2]));
    this.nor.push(r4(n[0] / l), r4(n[1] / l), r4(n[2] / l));
    this.uv.push(r4(uv[0]), r4(uv[1]));
    return this.pos.length / 3 - 1;
  }
  tri(a, b, c) { this.idx.push(a, b, c); }
  quad(a, b, c, d) { this.idx.push(a, b, c, a, c, d); }
  get count() { return this.pos.length / 3; }
}

/** A flat face of a counter-clockwise loop at height z, facing +z (up) or -z. uvOf maps [x, y] to a texture coordinate. */
function face(prim, loop, z, up, uvOf = () => [0, 0]) {
  const base = prim.count;
  for (const p of loop) prim.vert([p[0], p[1], z], [0, 0, up ? 1 : -1], uvOf(p));
  for (const [a, b, c] of triangulate(loop)) { if (up) prim.tri(base + a, base + b, base + c); else prim.tri(base + a, base + c, base + b); }
}

/** Per-edge outward normals at each loop vertex, smooth where the turn is gentle. Returns [{p, n}] (previous edge and next edge sides). */
function edgeNormals(loop, smoothCos = Math.cos(40 * Math.PI / 180)) {
  const n = loop.length;
  return loop.map((p, i) => {
    const a = loop[(i + n - 1) % n], b = loop[(i + 1) % n];
    const e1 = norm2(sub(p, a)), e2 = norm2(sub(b, p));
    const n1 = [e1[1], -e1[0]], n2 = [e2[1], -e2[0]];
    if (n1[0] * n2[0] + n1[1] * n2[1] > smoothCos) { const m = norm2([n1[0] + n2[0], n1[1] + n2[1]]); return { prev: m, next: m }; }
    return { prev: n1, next: n2 };
  });
}

/** A band around a loop from z0 to z1, normals pointing outward (tilted by tiltZ, a z component to add). */
function wall(prim, loop, z0, z1, tiltZ = 0) {
  const en = edgeNormals(loop);
  const n = loop.length;
  for (let i = 0; i < n; i++) {
    const j = (i + 1) % n;
    const ni = en[i].next, nj = en[j].prev;
    const a = prim.vert([loop[i][0], loop[i][1], z0], [ni[0], ni[1], tiltZ]);
    const b = prim.vert([loop[j][0], loop[j][1], z0], [nj[0], nj[1], tiltZ]);
    const c = prim.vert([loop[j][0], loop[j][1], z1], [nj[0], nj[1], tiltZ]);
    const d = prim.vert([loop[i][0], loop[i][1], z1], [ni[0], ni[1], tiltZ]);
    prim.quad(a, b, c, d);
  }
}

/** A slab of a loop between zBack and zFront with a chamfered front edge of size b; the back is flat. Returns the inset front loop. */
function slab(prim, loopIn, zBack, zFront, b, { back = true } = {}) {
  const loop = ccw(loopIn);
  wall(prim, loop, zBack, zFront - b);
  let inner = loop;
  if (b > 0) {
    inner = offset(loop, b);
    // The chamfer: from the outline at zFront - b to the inset loop at zFront.
    const en = edgeNormals(loop);
    const n = loop.length;
    for (let i = 0; i < n; i++) {
      const j = (i + 1) % n;
      const ni = en[i].next, nj = en[j].prev;
      const a = prim.vert([loop[i][0], loop[i][1], zFront - b], [ni[0], ni[1], 1]);
      const bb = prim.vert([loop[j][0], loop[j][1], zFront - b], [nj[0], nj[1], 1]);
      const c = prim.vert([inner[j][0], inner[j][1], zFront], [nj[0], nj[1], 1]);
      const d = prim.vert([inner[i][0], inner[i][1], zFront], [ni[0], ni[1], 1]);
      prim.quad(a, bb, c, d);
    }
  }
  face(prim, inner, zFront, true);
  if (back) face(prim, loop, zBack, false);
  return inner;
}

/** A flat box (x0..x1, y0..y1) from z0 to z1. */
function box(prim, x0, y0, x1, y1, z0, z1) {
  const loop = [[x0, y0], [x1, y0], [x1, y1], [x0, y1]];
  const l = ccw(loop);
  wall(prim, l, z0, z1);
  face(prim, l, z1, true);
}

/** Planar UVs over a bounding box: u to the right, v down. */
const uvBox = (x0, y0, x1, y1) => (p) => [(p[0] - x0) / (x1 - x0), (p[1] - y0) / (y1 - y0)];

/** A ring from radius r0 to r1 at height z, facing up or down. */
function ring(prim, r0, r1, z, up, segs, uvOf = () => [0, 0]) {
  const base = prim.count;
  for (let i = 0; i <= segs; i++) {
    const a = 2 * Math.PI * i / segs, c = Math.cos(a), s = Math.sin(a);
    prim.vert([r0 * c, r0 * s, z], [0, 0, up ? 1 : -1], uvOf([r0 * c, r0 * s]));
    prim.vert([r1 * c, r1 * s, z], [0, 0, up ? 1 : -1], uvOf([r1 * c, r1 * s]));
  }
  for (let i = 0; i < segs; i++) { const a = base + i * 2; if (up) prim.quad(a, a + 1, a + 3, a + 2); else prim.quad(a, a + 2, a + 3, a + 1); }
}
/** A cylinder band of radius r from z0 to z1; outward or inward normals. */
function band(prim, r, z0, z1, segs, outward = true) {
  const base = prim.count;
  for (let i = 0; i <= segs; i++) {
    const a = 2 * Math.PI * i / segs, c = Math.cos(a), s = Math.sin(a), k = outward ? 1 : -1;
    prim.vert([r * c, r * s, z0], [k * c, k * s, 0]);
    prim.vert([r * c, r * s, z1], [k * c, k * s, 0]);
  }
  for (let i = 0; i < segs; i++) { const a = base + i * 2; if (outward) prim.quad(a, a + 2, a + 3, a + 1); else prim.quad(a, a + 1, a + 3, a + 2); }
}

// ---------------------------------------------------------------- the meshes
/** A cartridge-style body: outline, label rectangle, contact strip, and grip detail supplied by the caller. */
function cartBody(name, w, h, t, outline, label, { contacts, grips = () => {}, bezelPad = 3, chamfer = 1.6, labelRadius = 4 }) {
  const P = { plastic: new Prim("plastic"), label: new Prim("label"), metal: new Prim("metal"), dark: new Prim("dark"), grip: new Prim("grip"), bezel: new Prim("bezel") };
  const zf = t / 2;
  slab(P.plastic, outline, -zf, zf, chamfer);
  // Label: a darker bezel and the label itself standing a little proud, UVs 0..1 over the label.
  const [lx, ly, lw, lh] = label;
  face(P.bezel, rrect(lx, ly, lw + bezelPad * 2, lh + bezelPad * 2, labelRadius + 2), zf + 0.5, true);
  wall(P.bezel, ccw(rrect(lx, ly, lw + bezelPad * 2, lh + bezelPad * 2, labelRadius + 2)), zf - 0.2, zf + 0.5);
  face(P.label, ccw(rrect(lx, ly, lw, lh, labelRadius)), zf + 0.62, true, uvBox(lx - lw / 2, ly - lh / 2, lx + lw / 2, ly + lh / 2));
  if (contacts) {
    const [cx, cy, cw, ch, n] = contacts;
    box(P.dark, cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2, zf - 0.2, zf + 0.4);
    const pitch = cw / n;
    for (let i = 0; i < n; i++) box(P.metal, cx - cw / 2 + pitch * (i + 0.2), cy - ch / 2 + 0.8, cx - cw / 2 + pitch * (i + 0.8), cy + ch / 2 - 0.8, zf + 0.3, zf + 0.7);
  }
  grips(P, zf, t);
  return { name, size: [w, h, t], labelAspect: lw / lh, prims: Object.values(P).filter((p) => p.count) };
}

function meshCard() {
  const w = 106, h = 112, t = 8;
  const outline = fillet([[-w / 2, -h / 2, 8], [w / 2 - 15, -h / 2, 0], [w / 2, -h / 2 + 15, 0], [w / 2, h / 2, 6], [-w / 2, h / 2, 6]], 3);
  return cartBody("card", w, h, t, outline, [0, -14, 78, 60], {
    contacts: [0, 40, 64, 8, 9], bezelPad: 3, chamfer: 1.2, labelRadius: 4,
    grips: (P, zf) => { for (let i = 0; i < 4; i++) box(P.grip, -34 + i * 9, -49, -28 + i * 9, -43, -zf - 0.4, -zf + 0.1); },
  });
}
function meshHandheld(wide) {
  const w = wide ? 132 : 98, h = wide ? 80 : 110, t = 14;
  const s = 12;
  const outline = fillet([[-w / 2, -h / 2 + s, 3], [-w / 2 + s, -h / 2, 3], [w / 2 - s, -h / 2, 3], [w / 2, -h / 2 + s, 3], [w / 2, h / 2, 5], [-w / 2, h / 2, 5]], 2);
  const label = wide ? [0, -4, 102, 42] : [0, -8, 70, 52];
  return cartBody(wide ? "handheld_wide" : "handheld_tall", w, h, t, outline, label, {
    contacts: [0, h / 2 - 9, wide ? 74 : 56, 7, 10], chamfer: 2, bezelPad: 3,
    grips: (P, zf) => {
      const y = -h / 2 + 6;
      const n = wide ? 8 : 6, span = (wide ? 92 : 60);
      for (let i = 0; i < n; i++) box(P.grip, -span / 2 + (span / n) * i + 1, y - 2.5, -span / 2 + (span / n) * (i + 1) - 1, y + 2.5, zf - 0.2, zf + 0.35);
    },
  });
}
function meshCart() {
  const w = 132, h = 112, t = 22;
  const d = 9, e = 8; // stepped shoulders
  const outline = fillet([
    [-w / 2, -h / 2, 5], [w / 2, -h / 2, 5], [w / 2, -h / 2 + 22, 0], [w / 2 - d, -h / 2 + 22, 0], [w / 2 - d, h / 2 - e - 6, 0],
    [w / 2 - d - e, h / 2 - e - 6, 0], [w / 2 - d - e, h / 2, 3], [-w / 2 + d + e, h / 2, 3], [-w / 2 + d + e, h / 2 - e - 6, 0],
    [-w / 2 + d, h / 2 - e - 6, 0], [-w / 2 + d, -h / 2 + 22, 0], [-w / 2, -h / 2 + 22, 0],
  ], 2);
  return cartBody("cart", w, h, t, outline, [0, -8, 96, 58], {
    contacts: [0, h / 2 - 9, 60, 7, 10], chamfer: 2.4, bezelPad: 4, labelRadius: 5,
    grips: (P, zf) => { for (let i = 0; i < 5; i++) box(P.grip, -w / 2 + 6, -h / 2 + 4 + i * 4, w / 2 - 6, -h / 2 + 5.8 + i * 4, zf - 0.2, zf + 0.35); },
  });
}
function meshGeneric() {
  const w = 96, h = 108, t = 12;
  const outline = fillet([[-w / 2, -h / 2, 9], [w / 2, -h / 2, 9], [w / 2, h / 2, 4], [12, h / 2, 0], [12, h / 2 - 8, 0], [-12, h / 2 - 8, 0], [-12, h / 2, 0], [-w / 2, h / 2, 4]], 3);
  return cartBody("generic", w, h, t, outline, [0, -10, 70, 66], {
    contacts: [-31, h / 2 - 12, 26, 6, 5], chamfer: 1.8, bezelPad: 3, labelRadius: 7,
    grips: (P, zf) => { for (let i = 0; i < 3; i++) box(P.grip, 26, h / 2 - 15 + i * 3.4, 40, h / 2 - 13.4 + i * 3.4, zf - 0.2, zf + 0.3); },
  });
}
function meshUmd() {
  const w = 116, h = 118, t = 9;
  const outline = fillet([[-w / 2 + 22, -h / 2, 0], [w / 2, -h / 2, 8], [w / 2, h / 2, 8], [-w / 2, h / 2, 8], [-w / 2, -h / 2 + 22, 0]], 3);
  const P = { plastic: new Prim("plastic"), label: new Prim("label"), glass: new Prim("glass"), rim: new Prim("rim"), grip: new Prim("grip"), metal: new Prim("metal"), dark: new Prim("dark") };
  const zf = t / 2;
  slab(P.plastic, outline, -zf, zf, 1.6);
  const cy = -6, rr = 40;
  // A round window with the disc inside: the label is the small disc, framed by a glass ring and a rim.
  ring(P.rim, rr, rr + 4, zf + 0.5, true, 32);
  band(P.rim, rr + 4, zf, zf + 0.5, 32);
  ring(P.glass, rr - 4, rr, zf + 0.55, true, 32);
  const segs = 32, base = P.label.count;
  P.label.vert([0, cy, zf + 0.4], [0, 0, 1], [0.5, 0.5]);
  const lr = rr - 4;
  for (let i = 0; i <= segs; i++) { const a = 2 * Math.PI * i / segs; P.label.vert([lr * Math.cos(a), cy + lr * Math.sin(a), zf + 0.4], [0, 0, 1], [0.5 + 0.5 * Math.cos(a), 0.5 + 0.5 * Math.sin(a)]); }
  for (let i = 0; i < segs; i++) P.label.tri(base, base + 1 + i, base + 2 + i);
  // The hub of the little disc and the shutter edge.
  ring(P.metal, 0, 6, zf + 0.45, true, 16);
  box(P.dark, -34, h / 2 - 14, 34, h / 2 - 6, zf - 0.2, zf + 0.3);
  for (let i = 0; i < 4; i++) box(P.grip, -w / 2 + 8, 12 + i * 6, -w / 2 + 22, 14.2 + i * 6, zf - 0.2, zf + 0.35);
  return { name: "umd", size: [w, h, t], labelAspect: 1, prims: Object.values(P).filter((p) => p.count) };
}
function meshDisc() {
  const R = 75, hole = 8, hub = 24, labelR = 72, t = 4, zf = t / 2, segs = 48;
  const P = { rim: new Prim("rim"), label: new Prim("label"), hub: new Prim("hub"), metal: new Prim("metal"), dark: new Prim("dark") };
  // Silver rim band and back; the front is a thin rim ring, the label ring, the hub ring and the hole.
  band(P.rim, R, -zf, zf, segs);
  ring(P.rim, labelR, R, zf, true, segs);
  ring(P.label, hub, labelR, zf + 0.1, true, segs, (p) => [0.5 + p[0] / (2 * labelR), 0.5 + p[1] / (2 * labelR)]);
  ring(P.hub, hole, hub, zf + 0.2, true, 32);
  band(P.dark, hole, -zf, zf + 0.2, 24, false);
  ring(P.metal, hole, R, -zf, false, segs);
  return { name: "disc", size: [R * 2, R * 2, t], labelAspect: 1, prims: Object.values(P).filter((p) => p.count) };
}

// ---------------------------------------------------------------- slot plates
// Origin at the centre of the slot's mouth (the lip line); +y runs down the bottom screen, so the front
// plate is below the origin and the dark mouth above it. Only plastic (the plate), rim (the lip), dark
// (the opening) and led (the light strip) are used: the renderer colours them from the theme.
const SLOT_DEPTH = 90, LIP_Z = 32;
function slotBase(name, plateW, mouthW, mouthH, extras) {
  const P = { plastic: new Prim("plastic"), rim: new Prim("rim"), dark: new Prim("dark"), led: new Prim("led") };
  // The front plate: from the mouth line down to the screen's bottom edge, with a sloped lip.
  const plate = rrectPts(plateW, SLOT_DEPTH);
  slab(P.plastic, plate, 0, LIP_Z, 9);
  // The lip highlight: a thin bevelled strip along the top of the plate.
  box(P.rim, -plateW / 2 + 8, 0.3, plateW / 2 - 8, 3.2, 0, LIP_Z - 8);
  // The opening above the lip, flat on the glass.
  face(P.dark, ccw(rrect(0, -mouthH / 2, mouthW, mouthH, Math.min(6, mouthH / 2 - 0.5))), 0.4, true);
  extras(P);
  return { name, size: [plateW, SLOT_DEPTH + mouthH, LIP_Z], labelAspect: 1, prims: Object.values(P).filter((p) => p.count) };
}
function rrectPts(w, h) { return fillet([[-w / 2, 0, 0], [w / 2, 0, 0], [w / 2, h, 8], [-w / 2, h, 8]], 3); }
const strip = (P, w, y, h = 3.2) => box(P.led, -w / 2, y, w / 2, y + h, LIP_Z, LIP_Z + 0.5);

function slotCard() { return slotBase("slot_card", 172, 120, 12, (P) => strip(P, 90, 22)); }
function slotHandheld() {
  return slotBase("slot_handheld", 196, 128, 16, (P) => {
    strip(P, 100, 22);
    for (const s of [-1, 1]) { box(P.plastic, s * 69 - 5, -46, s * 69 + 5, 0, 0, 10); box(P.rim, s * 69 - 5, -46, s * 69 - 3.4, 0, 0, 10.4); }
  });
}
function slotCart() {
  return slotBase("slot_cart", 214, 150, 20, (P) => {
    strip(P, 120, 22);
    box(P.plastic, -75, -34, 75, -20, 0, 8); // the back flap
    box(P.rim, -75, -21.4, 75, -20, 0, 8.4);
  });
}
function slotDisc() {
  return slotBase("slot_disc", 222, 190, 9, (P) => { strip(P, 170, 22, 2.4); strip(P, 170, 34, 2.4); });
}
function slotUmd() {
  return slotBase("slot_umd", 168, 118, 14, (P) => {
    strip(P, 76, 22);
    // A small square door outlined on the plate.
    box(P.rim, -34, 40, 34, 41.6, LIP_Z, LIP_Z + 0.4); box(P.rim, -34, 64, 34, 65.6, LIP_Z, LIP_Z + 0.4);
    box(P.rim, -34, 40, -32.4, 65.6, LIP_Z, LIP_Z + 0.4); box(P.rim, 32.4, 40, 34, 65.6, LIP_Z, LIP_Z + 0.4);
  });
}
function slotGeneric() { return slotBase("slot_generic", 156, 104, 12, (P) => strip(P, 60, 22)); }

export function buildAll() {
  return [meshCard(), meshHandheld(false), meshHandheld(true), meshCart(), meshDisc(), meshUmd(), meshGeneric(),
    slotCard(), slotHandheld(), slotCart(), slotDisc(), slotUmd(), slotGeneric()];
}

// ---------------------------------------------------------------- glb writer
function glb(mesh) {
  const materials = [];
  const matIndex = (m) => { let i = materials.indexOf(m); if (i < 0) { i = materials.length; materials.push(m); } return i; };
  const chunks = [];
  let offset = 0;
  const bufferViews = [], accessors = [], primitives = [];
  const push = (bytes, target) => {
    const pad = (4 - (offset % 4)) % 4;
    if (pad) { chunks.push(new Uint8Array(pad)); offset += pad; }
    bufferViews.push({ buffer: 0, byteOffset: offset, byteLength: bytes.byteLength, target });
    chunks.push(bytes); offset += bytes.byteLength;
    return bufferViews.length - 1;
  };
  for (const p of mesh.prims) {
    const pos = new Float32Array(p.pos), nor = new Float32Array(p.nor), uv = new Float32Array(p.uv);
    const idx = p.count < 65536 ? new Uint16Array(p.idx) : new Uint32Array(p.idx);
    const min = [Infinity, Infinity, Infinity], max = [-Infinity, -Infinity, -Infinity];
    for (let i = 0; i < pos.length; i += 3) for (let c = 0; c < 3; c++) { min[c] = Math.min(min[c], pos[i + c]); max[c] = Math.max(max[c], pos[i + c]); }
    const a = accessors.length;
    accessors.push({ bufferView: push(new Uint8Array(pos.buffer), 34962), componentType: 5126, count: p.count, type: "VEC3", min, max });
    accessors.push({ bufferView: push(new Uint8Array(nor.buffer), 34962), componentType: 5126, count: p.count, type: "VEC3" });
    accessors.push({ bufferView: push(new Uint8Array(uv.buffer), 34962), componentType: 5126, count: p.count, type: "VEC2" });
    accessors.push({ bufferView: push(new Uint8Array(idx.buffer), 34963), componentType: idx instanceof Uint16Array ? 5123 : 5125, count: p.idx.length, type: "SCALAR" });
    primitives.push({ attributes: { POSITION: a, NORMAL: a + 1, TEXCOORD_0: a + 2 }, indices: a + 3, material: matIndex(p.material), mode: 4 });
  }
  const json = {
    asset: { version: "2.0", generator: "wiis design/tools/launch-meshes.mjs" },
    scene: 0, scenes: [{ nodes: [0] }], nodes: [{ mesh: 0, name: mesh.name }],
    meshes: [{ name: mesh.name, primitives, extras: { labelAspect: r4(mesh.labelAspect), size: mesh.size, units: "dp" } }],
    materials: materials.map((name) => ({ name })),
    accessors, bufferViews, buffers: [{ byteLength: 0 }],
  };
  const binLen = offset + ((4 - (offset % 4)) % 4);
  json.buffers[0].byteLength = binLen;
  let jsonBytes = Buffer.from(JSON.stringify(json), "utf8");
  jsonBytes = Buffer.concat([jsonBytes, Buffer.alloc((4 - (jsonBytes.length % 4)) % 4, 0x20)]);
  const bin = Buffer.alloc(binLen);
  let o = 0; for (const c of chunks) { bin.set(c, o); o += c.byteLength; }
  const header = Buffer.alloc(12); header.writeUInt32LE(0x46546C67, 0); header.writeUInt32LE(2, 4); header.writeUInt32LE(12 + 8 + jsonBytes.length + 8 + bin.length, 8);
  const jh = Buffer.alloc(8); jh.writeUInt32LE(jsonBytes.length, 0); jh.writeUInt32LE(0x4E4F534A, 4);
  const bh = Buffer.alloc(8); bh.writeUInt32LE(bin.length, 0); bh.writeUInt32LE(0x004E4942, 4);
  return Buffer.concat([header, jh, jsonBytes, bh, bin]);
}

export function build() { return buildAll().map((m) => ({ file: `${m.name}.glb`, bytes: glb(m), mesh: m })); }

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const args = process.argv.slice(2);
  const check = args.includes("--check");
  const out = resolve(args.find((a) => !a.startsWith("--")) || DEFAULT_OUT);
  const files = build();
  let bad = 0, total = 0;
  for (const f of files) {
    total += f.bytes.length;
    const path = join(out, f.file);
    if (check) {
      if (!existsSync(path) || !readFileSync(path).equals(f.bytes)) { console.error(`DIFFERS ${f.file}`); bad++; }
    } else {
      mkdirSync(out, { recursive: true });
      writeFileSync(path, f.bytes);
    }
    const tris = f.mesh.prims.reduce((n, p) => n + p.idx.length / 3, 0);
    console.log(`${f.file}\t${f.bytes.length} bytes\t${tris} triangles`);
  }
  console.log(`total ${total} bytes`);
  if (bad) process.exit(1);
}
