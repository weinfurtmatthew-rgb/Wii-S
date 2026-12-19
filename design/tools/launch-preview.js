"use strict";
// ======================================================================================
// Launch sequence preview. Inlined into design/workbench.html by design/tools/embed-launch.mjs.
//
// This is the launcher's own world, scene function, camera, meshes and GLSL, drawn with WebGL2:
//   scene   core/designsystem/.../launch/LaunchScene.kt  (mirrored below; check 32 compares the numbers)
//   camera  core/designsystem/.../launch/LaunchCamera.kt
//   clock   core/designsystem/.../launch/LaunchTimeline.kt (LaunchClock)
//   shaders core/designsystem/src/main/assets/launch/*.vert|frag   (embedded unchanged)
//   meshes  core/designsystem/src/main/assets/launch/*.glb         (embedded unchanged)
// Keep each pair in step: a change on one side is a change on the other.
// ======================================================================================
const LaunchJS = (() => {
  const DEG = Math.PI / 180;
  const TOP_W = 833, TOP_H = 468, BOTTOM_W = 538, BOTTOM_H = 468;
  const clamp01 = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const lerp = (a, b, t) => a + (b - a) * t;
  const smooth = (x) => { const c = clamp01(x); return c * c * (3 - 2 * c); };
  const outCubic = (x) => { const c = 1 - clamp01(x); return 1 - c * c * c; };
  function bezier(x1, y1, x2, y2, x) {
    const c = clamp01(x);
    if (c === 0 || c === 1) return c;
    const at = (a, b, t) => { const u = 1 - t; return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t; };
    let lo = 0, hi = 1;
    for (let i = 0; i < 40; i++) { const mid = (lo + hi) / 2; if (at(x1, x2, mid) < c) lo = mid; else hi = mid; }
    return at(y1, y2, (lo + hi) / 2);
  }
  const std = (x) => bezier(0.4, 0, 0.2, 1, x);
  const accel = (x) => bezier(0.4, 0, 1, 1, x);

  // The shapes; isDisc shapes stand at an angle in the slot.
  const SHAPES = ["card", "handheld_tall", "handheld_wide", "cart", "disc", "umd", "generic"];
  const SLOT_OF = { card: "card", handheld_tall: "handheld", handheld_wide: "handheld", cart: "cart", disc: "disc", umd: "umd", generic: "generic" };
  const SHAPE_NAMES = { card: "Small card (DS, 3DS)", handheld_tall: "Handheld, tall (GB, GBC)", handheld_wide: "Handheld, wide (GBA)", cart: "Home cart (NES, SNES, N64, Genesis)", disc: "Disc (PS1, PS2, GC, Wii, Wii U)", umd: "UMD-style (PSP)", generic: "Generic (Switch, Steam, others)" };
  const shapeSize = (k, shape) => {
    const s = k.sizes && k.sizes[shape];
    if (Array.isArray(s) && s.length >= 3 && s.every((v) => Number.isFinite(v) && v > 0)) return s;
    return PROPOSAL.launch.sizes[shape];
  };
  // The theme's map first (an empty entry means generic, as in LaunchFamily.forSystem), then the default map.
  const has = (o, key) => !!o && Object.prototype.hasOwnProperty.call(o, key);
  const shapeForSystem = (k, id) => { const s = has(k.systems, id) ? k.systems[id] : PROPOSAL.launch.systems[id]; return SHAPES.includes(s) ? s : "generic"; };

  // ---- limits (LaunchTokens.sanitized and LaunchTimes.sanitized): a theme can never end the sequence before the click,
  // make a ramp fast enough to flash, or brighten the glow past 55 percent.
  // One rule for every number (ThemeSpec.parse applies the same): a value that is not a plain number (null, quoted text, true,
  // a list) is as good as missing and takes its default (Short's own for the Short timeline); a decimal too small for a Float
  // is zero and one too big counts as missing; milliseconds are rounded; then each number is held to its range.
  const MAX_GLOW = 0.55, MIN_RAMP = 250, MIN_FLASH_RAMP = 300, MIN_DIM_RAMP = 350, MAX_DIM = 0.7, MIN_EYE = 300, MAX_EYE = 20000, Z_SHARE = 0.6, MIN_SIZE = 1, MAX_SIZE = 1000, MIN_ROOM = 40;
  const flt = (v, def, lo, hi) => { const x = typeof v === "number" ? Math.fround(v) : NaN; return Number.isFinite(x) ? Math.min(hi, Math.max(lo, x)) : def; };
  const whole = (v, def, lo, hi) => { const x = typeof v === "number" && Number.isFinite(v) ? Math.floor(v + 0.5) : NaN; return Number.isNaN(x) ? def : Math.min(hi, Math.max(lo, x)); };
  const TIME_KEYS = ["flyMs", "unboxMs", "slideOutMs", "cardFadeAtMs", "cardFadeMs", "dropMs", "dropInMs", "seatMs", "clickMs", "glowMs", "fadeAtMs", "fadeMs", "dimMs", "slotInAtMs", "slotInMs", "cancelUntilMs"];
  function sanitizeTimes(t, mode) {
    const D = PROPOSAL.launch[mode === "short" ? "short" : "on"], src = t || {}, o = { ...src };
    for (const key of TIME_KEYS) o[key] = whole(src[key], D[key], 0, 60000);
    const seat = o.seatMs, click = Math.min(o.clickMs, seat), clickAt = o.flyMs + o.unboxMs + o.dropMs + click;
    return { ...o, seatMs: seat, clickMs: click, glowMs: Math.max(MIN_RAMP, o.glowMs), fadeMs: Math.max(MIN_FLASH_RAMP, o.fadeMs),
      dimMs: Math.max(MIN_DIM_RAMP, o.dimMs), fadeAtMs: Math.max(clickAt, o.fadeAtMs), cancelUntilMs: Math.min(clickAt, o.cancelUntilMs) };
  }
  // [min, max] per float token and per whole-number token; the z tokens are held to a share of the eye distance below.
  const FLOAT_RANGES = { hingeGapDp: [0, 400], slotMouthDp: [0, 400], singleSlotDp: [0, 400], slotRiseDp: [0, 200], cardScale: [0.2, 4], cardMinDp: [0, 1000], cardMarginDp: [0, 100],
    cardCenterX: [0, 833], cardCenterY: [0, 468], cardTiltDeg: [-45, 45], cartShowScale: [0.2, 4], unboxTurnDeg: [-80, 80], viewPitchDeg: [-60, 60], dropMinDp: [0, 400],
    slideOutGapDp: [0, 200], dropTipDeg: [-45, 45], discTiltDeg: [0, 85], insertDepth: [0, 1], clickPushDp: [0, 20], clickReboundDp: [0, 20], dropSplit: [0.05, 0.95],
    shortStartScale: [0.2, 2], dimLight: [0, MAX_DIM], dimDark: [0, MAX_DIM], glowMix: [0, 1], glowRadiusDp: [50, 5000], glowSoft: [0, 1], glowFalloff: [0.1, 8], glowFront: [0, 1],
    glowFrontW: [0.01, 1], ledRest: [0, 1], keyX: [-1, 1], keyY: [-1, 1], keyZ: [0.2, 1], keyStrength: [0, 2], skyAmbient: [0, 1.5], groundAmbient: [0, 1.5], specPower: [1, 500],
    specStrength: [0, 2], labelPower: [1, 500], labelStrength: [0, 2], rimStrength: [0, 2], rimPower: [0.1, 20], shellLighten: [0, 1], gripDarken: [0, 1], bezelDarken: [0, 1],
    shadowLight: [0, 1], shadowDark: [0, 1], shadowBlurDp: [0, 100], shadowBlurPerZ: [0, 2], shadowReach: [0, 2], lipShadeDp: [0, 100], lipShade: [0, 1] };
  const Z_KEYS = ["cardLiftZ", "cardDriftZ", "cartShowZ", "shortLiftDp"];
  const WHOLE_RANGES = { prerollMs: [0, 2000], soundLeadMs: [0, 1000], resultWaitMs: [0, 10000], holdMs: [0, 60000], releaseFadeMs: [MIN_FLASH_RAMP, 5000], lateFailFadeMs: [0, 5000],
    ledUpMs: [0, 2000], ledDownMs: [0, 2000], msaa: [0, 8] };
  function sanitize(k) {
    const D = PROPOSAL.launch, o = { ...k };
    const eyeIn = typeof k.eyeDp === "number" ? Math.fround(k.eyeDp) : NaN;
    const eye = Number.isFinite(eyeIn) && eyeIn > 0 ? Math.min(MAX_EYE, Math.max(MIN_EYE, eyeIn)) : D.eyeDp;
    const nIn = typeof k.near === "number" ? Math.fround(k.near) : NaN;
    const near = Math.min(Number.isFinite(nIn) && nIn > 0 ? nIn : D.near, eye / 2);
    const fIn = typeof k.far === "number" ? Math.fround(k.far) : NaN;
    o.eyeDp = eye; o.near = near; o.far = Number.isFinite(fIn) && fIn > near ? fIn : near * 40;
    const rs = typeof k.reverseSpeed === "number" ? Math.fround(k.reverseSpeed) : NaN;
    o.reverseSpeed = Number.isFinite(rs) && rs > 0 ? Math.min(10, rs) : D.reverseSpeed;
    for (const key of Object.keys(FLOAT_RANGES)) o[key] = flt(k[key], D[key], FLOAT_RANGES[key][0], FLOAT_RANGES[key][1]);
    for (const key of Object.keys(WHOLE_RANGES)) o[key] = whole(k[key], D[key], WHOLE_RANGES[key][0], WHOLE_RANGES[key][1]);
    const zMax = eye * Z_SHARE;
    for (const key of Z_KEYS) o[key] = flt(k[key], D[key], -zMax, zMax);
    o.glowPeak = flt(k.glowPeak, MAX_GLOW, 0, MAX_GLOW);
    o.on = sanitizeTimes(k.on, "on"); o.short = sanitizeTimes(k.short, "short");
    if (k.sizes && typeof k.sizes === "object") {
      o.sizes = {};
      for (const key of Object.keys(k.sizes)) { const v = k.sizes[key]; if (Array.isArray(v) && v.length >= 3 && v.slice(0, 3).every((x) => typeof x === "number" && Number.isFinite(Math.fround(x)) && Math.fround(x) > 0)) o.sizes[key] = v.slice(0, 3).map((x) => Math.min(MAX_SIZE, Math.max(MIN_SIZE, Math.fround(x)))); }
    }
    return o;
  }

  function layout(k, single) {
    const bottom = single ? null : { x0: (TOP_W - BOTTOM_W) / 2, y0: TOP_H + k.hingeGapDp, x1: (TOP_W + BOTTOM_W) / 2, y1: TOP_H + k.hingeGapDp + BOTTOM_H };
    return {
      k, single, top: { x0: 0, y0: 0, x1: TOP_W, y1: TOP_H }, bottom,
      eyeX: TOP_W / 2, eyeY: (bottom ? bottom.y1 : TOP_H) / 2, eyeZ: k.eyeDp,
      slotX: TOP_W / 2, mouthY: bottom ? bottom.y1 - k.slotMouthDp : TOP_H - k.singleSlotDp,
    };
  }
  const rectOf = (l, win) => (win === "top" ? l.top : l.bottom || l.top);
  function project(l, x, y, z, win, out) {
    const s = l.eyeZ / (l.eyeZ - z), r = rectOf(l, win);
    out[0] = l.eyeX + (x - l.eyeX) * s - r.x0;
    out[1] = l.eyeY + (y - l.eyeY) * s - r.y0;
  }
  /** View-projection, column-major, world (y down) to clip space. */
  function viewProjection(l, win) {
    const r = rectOf(l, win), n = l.k.near, f = l.k.far, kk = n / l.eyeZ;
    const L = (r.x0 - l.eyeX) * kk, R = (r.x1 - l.eyeX) * kk, B = -(r.y1 - l.eyeY) * kk, T = -(r.y0 - l.eyeY) * kk;
    const p00 = 2 * n / (R - L), p02 = (R + L) / (R - L), p11 = 2 * n / (T - B), p12 = (T + B) / (T - B);
    const p22 = -(f + n) / (f - n), p23 = -2 * f * n / (f - n);
    const m = [
      [p00, 0, p02, -p00 * l.eyeX - p02 * l.eyeZ],
      [0, -p11, p12, p11 * l.eyeY - p12 * l.eyeZ],
      [0, 0, p22, -p22 * l.eyeZ + p23],
      [0, 0, -1, l.eyeZ],
    ];
    const out = new Float32Array(16);
    for (let c = 0; c < 4; c++) for (let r2 = 0; r2 < 4; r2++) out[c * 4 + r2] = m[r2][c];
    return out;
  }
  /** Column-major model matrix: translate * Rz * Ry * Rx * scale, plus the rotation alone for normals. */
  function model(cx, cy, cz, rx, ry, rz, sx, sy, sz) {
    const cxr = Math.cos(rx), sxr = Math.sin(rx), cyr = Math.cos(ry), syr = Math.sin(ry), czr = Math.cos(rz), szr = Math.sin(rz);
    const r00 = czr * cyr, r01 = czr * syr * sxr - szr * cxr, r02 = czr * syr * cxr + szr * sxr;
    const r10 = szr * cyr, r11 = szr * syr * sxr + czr * cxr, r12 = szr * syr * cxr - czr * sxr;
    const r20 = -syr, r21 = cyr * sxr, r22 = cyr * cxr;
    const m = new Float32Array([r00 * sx, r10 * sx, r20 * sx, 0, r01 * sy, r11 * sy, r21 * sy, 0, r02 * sz, r12 * sz, r22 * sz, 0, cx, cy, cz, 1]);
    const nm = new Float32Array([r00, r10, r20, r01, r11, r21, r02, r12, r22]);
    return { m, nm };
  }

  function marks(raw, mode) {
    const ts = sanitizeTimes(raw, mode);
    const flyEnd = ts.flyMs, unboxEnd = flyEnd + ts.unboxMs, dropEnd = unboxEnd + ts.dropMs, seatEnd = dropEnd + ts.seatMs;
    return { times: ts, flyEnd, unboxEnd, dropEnd, seatEnd, click: dropEnd + ts.clickMs, glowEnd: seatEnd + ts.glowMs, fadeStart: ts.fadeAtMs, total: ts.fadeAtMs + ts.fadeMs };
  }
  const timesOf = (k, mode) => (mode === "on" ? k.on : k.short);
  /** B cancels while the time is before the cancel limit and before the click (LaunchTimeline.canCancel). */
  function canCancel(k, mode, t) { const m = marks(timesOf(k, mode), mode); return t < Math.min(m.times.cancelUntilMs, m.click); }
  function cues(k, mode) {
    const m = marks(timesOf(k, mode), mode), out = [];
    if (m.times.unboxMs > 0) out.push({ event: "whoosh", atMs: 0 });
    out.push({ event: "whoosh", atMs: m.unboxEnd }, { event: "seat", atMs: m.click }, { event: "hum", atMs: m.seatEnd });
    return out;
  }

  /** What the scene needs, worked out once. tile is {x, y, w, h} in world dp, or null for a launch from the bottom screen's Play button. */
  function params(rawK, mode, shape, dark, single, tile, defaultW = 196, defaultH = 196) {
    const k = sanitize(rawK);
    const l = layout(k, single), mk = marks(timesOf(k, mode), mode), ts = mk.times;
    const size = shapeSize(k, shape), isDisc = shape === "disc";
    const p = { k, mode, shape, dark, single, tile, l, marks: mk, times: ts, isDisc, fromPlay: !tile };
    p.tileW = tile ? tile.w : defaultW; p.tileH = tile ? tile.h : defaultH;
    p.tileCx = tile ? tile.x + tile.w / 2 : k.cardCenterX; p.tileCy = tile ? tile.y + tile.h / 2 : k.cardCenterY;
    [p.cartW, p.cartH, p.cartT] = size;
    p.finalTilt = isDisc ? k.discTiltDeg * DEG : 0;
    p.extentY = p.cartH * Math.cos(p.finalTilt);
    p.slotX = l.slotX; p.mouthY = l.mouthY;
    p.arriveY = p.mouthY - p.extentY / 2;
    p.seatDepth = k.insertDepth * p.extentY;
    p.cardCx = k.cardCenterX; p.cardCy = k.cardCenterY;
    p.cardLiftPersp = l.eyeZ / (l.eyeZ - k.cardLiftZ);
    {
      const appCx = l.eyeX + (p.cardCx - l.eyeX) * p.cardLiftPersp, appCy = l.eyeY + (p.cardCy - l.eyeY) * p.cardLiftPersp;
      const roomW = 2 * Math.max(MIN_ROOM / 2, Math.min(appCx, TOP_W - appCx) - k.cardMarginDp), roomH = 2 * Math.max(MIN_ROOM / 2, Math.min(appCy, TOP_H - appCy) - k.cardMarginDp);
      const apparent = Math.min(Math.max(k.cardScale, k.cardMinDp / Math.min(p.tileW, p.tileH)), Math.min(roomW / p.tileW, roomH / p.tileH));
      p.cardEndScale = apparent / p.cardLiftPersp;
    }
    p.cartBackZ = k.cardLiftZ - (p.cartW / 2 * Math.sin(k.unboxTurnDeg * DEG) + p.cartT / 2) * k.cartShowScale - 4;
    const cardHEnd = p.tileH * p.cardEndScale, showScale = k.cartShowScale;
    // The cartridge always falls into the slot: it starts at least dropMinDp above where it arrives.
    const highest = p.arriveY - k.dropMinDp;
    p.unboxEndY = Math.min(p.cardCy + cardHEnd / 2 + p.cartH * showScale / 2 + k.slideOutGapDp, Math.max(highest, p.cardCy));
    if (ts.unboxMs > 0) { p.dropFromX = p.cardCx; p.dropFromY = p.unboxEndY; p.dropFromZ = k.cartShowZ; p.dropFromScale = showScale; }
    else { p.dropFromX = p.tileCx; p.dropFromY = Math.min(p.tileCy, highest); p.dropFromZ = k.shortLiftDp; p.dropFromScale = 1; }
    p.restZ = (tilt, scale) => 1 + scale * (p.cartT / 2 * Math.cos(tilt) + p.cartH / 2 * Math.sin(Math.abs(tilt)));
    p.dimLevel = dark ? k.dimDark : k.dimLight;
    return p;
  }

  const FIELDS = ["cardA", "cardX", "cardY", "cardZ", "cardW", "cardH", "cardRotY", "cartA", "cartX", "cartY", "cartZ", "cartScale", "cartRotX", "cartRotY",
    "slotA", "slotRise", "led", "dim", "glowX", "glowY", "glowR", "glowA", "fade",
    "shCardX", "shCardY", "shCardHW", "shCardHH", "shCardBlur", "shCardA", "shCartX", "shCartY", "shCartHW", "shCartHH", "shCartBlur", "shCartA"];
  const newState = () => Object.fromEntries(FIELDS.map((f) => [f, 0]));

  function evaluate(tMs, p, o) {
    const k = p.k, m = p.marks, ts = p.times;
    const t = Number.isNaN(tMs) ? 0 : Math.min(Math.max(tMs, 0), m.total);
    o.dim = ts.dimMs <= 0 ? 1 : smooth(t / ts.dimMs);
    const sp = ts.slotInMs <= 0 ? (t >= ts.slotInAtMs ? 1 : 0) : std((t - ts.slotInAtMs) / ts.slotInMs);
    o.slotA = sp; o.slotRise = (1 - sp) * k.slotRiseDp;

    const fly = m.flyEnd <= 0 ? 1 : std(t / m.flyEnd);
    const tileCx = p.tileCx, tileCy = p.tileCy, unboxing = ts.unboxMs > 0;
    if (unboxing) {
      const dir = Math.max(-1, Math.min(1, (tileCx - p.cardCx) / p.cardCx));
      const fadeP = t < m.flyEnd + ts.cardFadeAtMs ? 0 : std((t - m.flyEnd - ts.cardFadeAtMs) / Math.max(1, ts.cardFadeMs));
      const s = lerp(p.fromPlay ? 0.8 : 1, p.cardEndScale, fly);
      o.cardX = lerp(tileCx, p.cardCx, fly); o.cardY = lerp(tileCy, p.cardCy, fly);
      o.cardZ = lerp(0, k.cardLiftZ, fly) - k.cardDriftZ * fadeP;
      o.cardW = p.tileW * s; o.cardH = p.tileH * s;
      o.cardRotY = dir * k.cardTiltDeg * DEG * Math.sin(Math.PI * fly);
      o.cardA = (p.fromPlay ? fly : 1) * (1 - fadeP);
    } else {
      const swap = clamp01(t / Math.max(1, ts.flyMs));
      o.cardX = tileCx; o.cardY = tileCy; o.cardZ = 0; o.cardW = p.tileW; o.cardH = p.tileH; o.cardRotY = 0;
      o.cardA = p.fromPlay ? 0 : 1 - swap;
    }

    const finalZ = p.restZ(p.finalTilt, 1);
    if (unboxing && t < m.flyEnd) {
      o.cartA = 0; o.cartX = p.cardCx; o.cartY = p.cardCy; o.cartZ = p.cartBackZ; o.cartScale = 1; o.cartRotX = 0; o.cartRotY = 0;
    } else if (t < m.unboxEnd) {
      if (unboxing) {
        const u = outCubic((t - m.flyEnd) / Math.max(1, ts.slideOutMs));
        const liftFrom = m.flyEnd + 0.8 * ts.slideOutMs, lift = smooth((t - liftFrom) / Math.max(1, m.unboxEnd - liftFrom));
        o.cartA = 1; o.cartX = p.cardCx; o.cartY = lerp(p.cardCy, p.unboxEndY, u);
        o.cartZ = lerp(p.cartBackZ, k.cartShowZ, lift);
        o.cartScale = lerp(1, k.cartShowScale, u);
        // Three-quarter view: turned (a side and the thickness show), and nose-up once clear of the card.
        o.cartRotX = -k.viewPitchDeg * DEG * lift;
        o.cartRotY = k.unboxTurnDeg * DEG;
      } else {
        const swap = clamp01(t / Math.max(1, ts.flyMs));
        o.cartA = swap; o.cartX = tileCx; o.cartY = lerp(tileCy, p.dropFromY, smooth(swap)); o.cartZ = k.shortLiftDp * swap;
        o.cartScale = lerp(k.shortStartScale, 1, swap); o.cartRotX = -k.viewPitchDeg * DEG * smooth(swap); o.cartRotY = k.unboxTurnDeg * DEG * smooth(swap);
      }
    } else if (t < m.dropEnd) {
      const ms = t - m.unboxEnd, dropIn = Math.min(ts.dropInMs, ts.dropMs);
      const u = ms < dropIn ? k.dropSplit * accel(ms / Math.max(1, dropIn)) : k.dropSplit + (1 - k.dropSplit) * outCubic((ms - dropIn) / Math.max(1, ts.dropMs - dropIn));
      const tau = clamp01(ms / ts.dropMs), q = smooth((ms - dropIn) / Math.max(1, ts.dropMs - dropIn)), zq = smooth(u);
      o.cartA = 1; o.cartX = lerp(p.dropFromX, p.slotX, u); o.cartY = lerp(p.dropFromY, p.arriveY, u);
      o.cartScale = lerp(p.dropFromScale, 1, zq);
      const tilt = p.isDisc ? p.finalTilt * smooth((u - 0.4) / 0.6) : 0;
      // Eases from the three-quarter view to face-on as it reaches the slot.
      const face = smooth((u - 0.25) / 0.75);
      o.cartRotX = -(k.dropTipDeg * DEG * smooth(tau / 0.25) * (1 - q) + k.viewPitchDeg * DEG * (1 - face) + tilt); o.cartRotY = k.unboxTurnDeg * DEG * (1 - face);
      o.cartZ = lerp(p.dropFromZ, p.restZ(tilt, o.cartScale), zq);
    } else {
      const ms = t - m.dropEnd, push = k.clickPushDp;
      const depth = ms < ts.clickMs ? (p.seatDepth + push) * std(ms / Math.max(1, ts.clickMs))
        : p.seatDepth + push - k.clickReboundDp * outCubic((ms - ts.clickMs) / Math.max(1, ts.seatMs - ts.clickMs));
      o.cartA = 1; o.cartX = p.slotX; o.cartY = p.arriveY + depth; o.cartScale = 1; o.cartRotX = -p.finalTilt; o.cartRotY = 0; o.cartZ = finalZ;
    }

    const sinceClick = t - m.click;
    o.led = sinceClick < 0 ? 0 : sinceClick < k.ledUpMs ? sinceClick / k.ledUpMs : sinceClick < k.ledUpMs + k.ledDownMs ? lerp(1, k.ledRest, (sinceClick - k.ledUpMs) / k.ledDownMs) : k.ledRest;

    o.glowX = p.slotX; o.glowY = p.mouthY;
    if (t <= m.seatEnd) { o.glowR = 0; o.glowA = 0; } else {
      const g = clamp01((t - m.seatEnd) / Math.max(1, ts.glowMs));
      o.glowR = k.glowRadiusDp * outCubic(g); o.glowA = Math.min(k.glowPeak, MAX_GLOW) * g;
    }
    o.fade = clamp01((t - m.fadeStart) / Math.max(1, ts.fadeMs));

    // Soft shadows on the screen plane. They follow the object: centred under where it is drawn (its projection), sized as drawn,
    // and pushed away from the key light by its height.
    const ox = -k.keyX / k.keyZ * k.shadowReach, oy = -k.keyY / k.keyZ * k.shadowReach, level = p.dark ? k.shadowDark : k.shadowLight, l = p.l;
    const cs = l.eyeZ / (l.eyeZ - o.cardZ);
    o.shCardX = l.eyeX + (o.cardX - l.eyeX) * cs + ox * o.cardZ; o.shCardY = l.eyeY + (o.cardY - l.eyeY) * cs + oy * o.cardZ;
    o.shCardHW = o.cardW / 2 * Math.abs(Math.cos(o.cardRotY)) * cs; o.shCardHH = o.cardH / 2 * cs;
    o.shCardBlur = k.shadowBlurDp + k.shadowBlurPerZ * o.cardZ; o.shCardA = level * o.cardA * smooth(o.cardZ / 12);
    const ps = l.eyeZ / (l.eyeZ - o.cartZ);
    o.shCartX = l.eyeX + (o.cartX - l.eyeX) * ps + ox * o.cartZ; o.shCartY = l.eyeY + (o.cartY - l.eyeY) * ps + oy * o.cartZ;
    o.shCartHW = (p.cartW / 2 * Math.abs(Math.cos(o.cartRotY)) + p.cartT / 2 * Math.abs(Math.sin(o.cartRotY))) * o.cartScale * ps;
    o.shCartHH = (p.cartH / 2 * Math.abs(Math.cos(o.cartRotX)) + p.cartT / 2 * Math.abs(Math.sin(o.cartRotX))) * o.cartScale * ps;
    o.shCartBlur = k.shadowBlurDp + k.shadowBlurPerZ * o.cartZ; o.shCartA = level * o.cartA * smooth(o.cartZ / 12);
    return o;
  }

  /** Centre-crop of an art of aspect artAspect (w/h) to a label of aspect labelAspect: [offsetU, offsetV, scaleU, scaleV]. */
  function labelCrop(artAspect, labelAspect) {
    if (!(artAspect > 0) || !(labelAspect > 0)) return [0, 0, 1, 1];
    if (artAspect > labelAspect) { const s = labelAspect / artAspect; return [(1 - s) / 2, 0, s, 1]; }
    const s = artAspect / labelAspect; return [0, (1 - s) / 2, 1, s];
  }

  // ---- the clock: forward, reverse, hold, clamp (LaunchClock in LaunchTimeline.kt)
  function clock(startReal, total) { return mkClock(0, startReal, 1, 1, total); }
  function mkClock(anchorT, anchorReal, direction, speed, rawTotal) {
    const total = Number.isFinite(rawTotal) && rawTotal > 0 ? rawTotal : 0;
    const c = {
      reversing: direction < 0, total,
      timeAt: (now) => (Number.isNaN(now) ? Math.min(total, Math.max(0, anchorT)) : Math.min(total, Math.max(0, anchorT + direction * speed * Math.max(0, now - anchorReal)))),
      reversed: (now, sp) => (c.reversing ? c : mkClock(c.timeAt(now), now, -1, Number.isFinite(sp) && sp > 0 ? sp : 1.5, total)),
      held: (now) => mkClock(c.timeAt(now), now, 1, 0, total),
    };
    return c;
  }

  return { DEG, sanitize, sanitizeTimes, canCancel, SHAPES, SLOT_OF, SHAPE_NAMES, FIELDS, shapeSize, shapeForSystem, layout, project, viewProjection, model, marks, timesOf, cues, params, evaluate, newState, labelCrop, clock, bezier, std, accel, smooth, outCubic, TOP_W, TOP_H };
})();

// ======================================================================================
// The renderer: WebGL2 with the launcher's GLSL ES 3.00 source
// ======================================================================================
const LaunchAssets = (() => {
  const el = document.getElementById("launchAssets");
  if (!el) return null;
  const data = JSON.parse(el.textContent);
  const meshes = {};
  const b64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
  const MATERIALS = ["plastic", "label", "metal", "glass", "dark", "led", "rim", "hub", "grip", "bezel"];
  function parseGlb(bytes) {
    const dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    if (dv.getUint32(0, true) !== 0x46546C67) throw new Error("not a glb");
    let off = 12, json = null, bin = null;
    while (off + 8 <= bytes.byteLength) {
      const len = dv.getUint32(off, true), type = dv.getUint32(off + 4, true), start = off + 8;
      if (type === 0x4E4F534A) json = JSON.parse(new TextDecoder().decode(bytes.subarray(start, start + len)));
      else if (type === 0x004E4942) bin = bytes.slice(start, start + len).buffer;
      off = start + len;
    }
    const mesh = json.meshes[0], acc = (i) => json.accessors[i], view = (a) => json.bufferViews[acc(a).bufferView];
    const floats = (i, n) => new Float32Array(bin, view(i).byteOffset + (acc(i).byteOffset || 0), acc(i).count * n);
    const prims = mesh.primitives.map((p) => {
      const ia = acc(p.indices), io = view(p.indices).byteOffset + (ia.byteOffset || 0);
      return { material: json.materials[p.material].name, pos: floats(p.attributes.POSITION, 3), nor: floats(p.attributes.NORMAL, 3), uv: floats(p.attributes.TEXCOORD_0, 2),
        idx: ia.componentType === 5123 ? new Uint16Array(bin, io, ia.count) : new Uint32Array(bin, io, ia.count) };
    });
    const nv = prims.reduce((n, p) => n + p.pos.length / 3, 0), ni = prims.reduce((n, p) => n + p.idx.length, 0);
    const vertices = new Float32Array(nv * 9), indices = new Uint32Array(ni);
    let v = 0, i = 0;
    for (const p of prims) {
      const mat = Math.max(0, MATERIALS.indexOf(p.material)), cnt = p.pos.length / 3;
      for (let n = 0; n < cnt; n++) {
        const o = (v + n) * 9;
        vertices.set(p.pos.subarray(n * 3, n * 3 + 3), o); vertices.set(p.nor.subarray(n * 3, n * 3 + 3), o + 3); vertices.set(p.uv.subarray(n * 2, n * 2 + 2), o + 6); vertices[o + 8] = mat;
      }
      for (const x of p.idx) indices[i++] = x + v;
      v += cnt;
    }
    return { vertices, indices, labelAspect: (mesh.extras && mesh.extras.labelAspect) || 1, size: (mesh.extras && mesh.extras.size) || [1, 1, 1], prims };
  }
  for (const [name, b] of Object.entries(data.meshes)) meshes[name] = parseGlb(b64(b));
  return { shaders: data.shaders, meshes, hash: data.hash, MATERIALS };
})();

class LaunchGL {
  constructor(canvas) {
    const gl = canvas.getContext("webgl2", { antialias: true, alpha: true, premultipliedAlpha: true, preserveDrawingBuffer: false });
    if (!gl) throw new Error("WebGL2 is not available");
    this.gl = gl; this.canvas = canvas; this.log = []; this.lost = false;
    canvas.addEventListener("webglcontextlost", (e) => { e.preventDefault(); this.lost = true; if (this.onLost) this.onLost(); });
    canvas.addEventListener("webglcontextrestored", () => { if (this.onRestored) this.onRestored(); });
    const S = LaunchAssets.shaders;
    this.progs = {
      lit: this.program(S["lit.vert"], S["lit.frag"]), card: this.program(S["lit.vert"], S["card.frag"]), fx: this.program(S["fx.vert"], S["fx.frag"]),
    };
    this.cache = {}; this.tex = {};
    this.quadVao = this.makeQuad(); this.fxVao = this.makeFx();
    this.emptyTex = this.texture(null);
  }
  program(vs, fs) {
    const gl = this.gl, mk = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s)); return s; };
    const p = gl.createProgram();
    gl.attachShader(p, mk(gl.VERTEX_SHADER, vs)); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, fs));
    ["aPos", "aNormal", "aUV", "aMat"].forEach((n, i) => gl.bindAttribLocation(p, i, n));
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const u = {};
    for (let i = 0; i < gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i++) { const info = gl.getActiveUniform(p, i), name = info.name.replace(/\[0\]$/, ""); u[name] = gl.getUniformLocation(p, info.name); }
    return { p, u };
  }
  texture(source) {
    const gl = this.gl, t = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    if (source) { gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source); gl.generateMipmap(gl.TEXTURE_2D); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); }
    else { gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([128, 128, 128, 255])); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); }
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return t;
  }
  setTexture(name, canvas) { if (this.tex[name]) this.gl.deleteTexture(this.tex[name]); this.tex[name] = canvas ? this.texture(canvas) : null; }
  vao(layout) { const gl = this.gl, v = gl.createVertexArray(); gl.bindVertexArray(v); layout(); gl.bindVertexArray(null); return v; }
  makeQuad() {
    const gl = this.gl, vb = gl.createBuffer(), ib = gl.createBuffer();
    const data = new Float32Array([-0.5, -0.5, 0, 0, 0, 1, 0, 0, 0, 0.5, -0.5, 0, 0, 0, 1, 1, 0, 0, 0.5, 0.5, 0, 0, 0, 1, 1, 1, 0, -0.5, 0.5, 0, 0, 0, 1, 0, 1, 0]);
    return { vao: this.vao(() => { this.attribs(vb, data, ib, new Uint32Array([0, 1, 2, 0, 2, 3])); }), count: 6 };
  }
  makeFx() {
    const gl = this.gl, vb = gl.createBuffer();
    return this.vao(() => { gl.bindBuffer(gl.ARRAY_BUFFER, vb); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1]), gl.STATIC_DRAW); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 8, 0); });
  }
  attribs(vb, data, ib, indices) {
    const gl = this.gl;
    gl.bindBuffer(gl.ARRAY_BUFFER, vb); gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW);
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ib); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, indices, gl.STATIC_DRAW);
    [[0, 3, 0], [1, 3, 12], [2, 2, 24], [3, 1, 32]].forEach(([i, n, o]) => { gl.enableVertexAttribArray(i); gl.vertexAttribPointer(i, n, gl.FLOAT, false, 36, o); });
  }
  mesh(name) {
    if (this.cache[name]) return this.cache[name];
    const gl = this.gl, m = LaunchAssets.meshes[name], vb = gl.createBuffer(), ib = gl.createBuffer();
    return (this.cache[name] = { vao: this.vao(() => this.attribs(vb, m.vertices, ib, m.indices)), count: m.indices.length, labelAspect: m.labelAspect });
  }
  resize(w, h) { const c = this.canvas; if (c.width !== w || c.height !== h) { c.width = w; c.height = h; } }
  clear() { const gl = this.gl; gl.viewport(0, 0, this.canvas.width, this.canvas.height); gl.clearColor(0, 0, 0, 0); gl.clearDepth(1); gl.depthMask(true); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT); }
  use(prog) { this.gl.useProgram(prog.p); this.cur = prog; }
  set(name, ...v) {
    const gl = this.gl, loc = this.cur.u[name]; if (loc == null) return;
    const a = v[0];
    if (v.length === 1 && typeof a === "number") gl.uniform1f(loc, a);
    else if (v.length === 2) gl.uniform2f(loc, v[0], v[1]); else if (v.length === 3) gl.uniform3f(loc, v[0], v[1], v[2]); else if (v.length === 4) gl.uniform4f(loc, v[0], v[1], v[2], v[3]);
  }
  seti(name, v) { const loc = this.cur.u[name]; if (loc != null) this.gl.uniform1i(loc, v); }
}

// ---- colours and the palette
const lc = {
  rgb: (hex) => { const h = String(hex || "#000000").replace("#", "").slice(-6); return [0, 2, 4].map((i) => (parseInt(h.slice(i, i + 2), 16) || 0) / 255); },
  mix: (a, b, t) => a.map((v, i) => v + (b[i] - v) * t),
  scale: (a, s) => a.map((v) => v * s),
};
function launchPalette(k, systemHex, kind) {
  const sys = lc.rgb(systemHex);
  if (kind === "slot") {
    const pal = new Array(10).fill(null).map(() => [0.5, 0.5, 0.5]);
    pal[0] = lc.rgb(k.slotColor); pal[6] = lc.rgb(k.slotLip); pal[4] = lc.rgb(k.slotInterior); pal[5] = sys;
    return pal.flat();
  }
  const shell = lc.mix(sys, [1, 1, 1], k.shellLighten);
  return [
    shell,                                  // plastic
    lc.mix(sys, [1, 1, 1], 0.1),            // label (when there is no art)
    lc.rgb(k.contactColor),                 // metal
    [0.74, 0.86, 0.95],                     // glass
    [0.075, 0.07, 0.1],                     // dark
    sys,                                    // led
    [0.80, 0.81, 0.86],                     // rim
    sys,                                    // hub
    lc.scale(shell, 1 - k.gripDarken),      // grip
    lc.scale(shell, 1 - k.bezelDarken),     // bezel
  ].flat();
}

/** Draws one window of the scene. */
function launchDraw(g, win, p, s, ctx) {
  const gl = g.gl, k = p.k, l = p.l, VP = LaunchJS.viewProjection(l, win), rect = win === "top" ? l.top : l.bottom || l.top;
  const sysHex = ctx.systemColor;
  g.clear();
  gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
  const fx = () => { g.use(g.progs.fx); g.set("uRect", rect.x0, rect.y0, rect.x1 - rect.x0, rect.y1 - rect.y0); gl.bindVertexArray(g.fxVao); };
  // 1. Dim.
  gl.disable(gl.DEPTH_TEST);
  if (s.dim > 0) { fx(); g.seti("uPass", 0); g.set("uDim", s.dim * p.dimLevel); gl.drawArrays(gl.TRIANGLES, 0, 6); }
  // 2. Shadows on the screen plane.
  const shadow = (x, y, hw, hh, r, blur, a) => { if (a <= 0.001) return; fx(); g.seti("uPass", 1); g.set("uSh", x, y, hw, hh); g.set("uShP", r, Math.max(blur, 0.5), a); gl.drawArrays(gl.TRIANGLES, 0, 6); };
  shadow(s.shCardX, s.shCardY, s.shCardHW, s.shCardHH, ctx.cardRadius, s.shCardBlur, s.shCardA);
  shadow(s.shCartX, s.shCartY, s.shCartHW, s.shCartHH, p.isDisc ? Math.min(s.shCartHW, s.shCartHH) : 8, s.shCartBlur, s.shCartA);
  gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL);
  const setCommon = (prog) => {
    g.use(prog);
    gl.uniformMatrix4fv(prog.u.uVP, false, VP);
    g.set("uKeyDir", k.keyX, k.keyY, k.keyZ);
    g.set("uEye", l.eyeX, l.eyeY, l.eyeZ);
  };
  const lit = (name, pal, cx, cy, cz, rx, ry, rz, sx, sy, sz, alpha, opts = {}) => {
    const prog = g.progs.lit; setCommon(prog);
    const { m, nm } = LaunchJS.model(cx, cy, cz, rx, ry, rz, sx, sy, sz);
    gl.uniformMatrix4fv(prog.u.uModel, false, m); gl.uniformMatrix3fv(prog.u.uNormalMat, false, nm);
    gl.uniform3fv(prog.u.uPal, new Float32Array(pal));
    const amb = lc.rgb(k.ambientTint), mx = Math.max(...amb);
    g.set("uKeyStrength", k.keyStrength); g.set("uAmbTint", amb[0] / mx, amb[1] / mx, amb[2] / mx); g.set("uSky", k.skyAmbient); g.set("uGround", k.groundAmbient);
    g.set("uSpec", k.specPower, k.specStrength, k.labelPower, k.labelStrength); g.set("uRim", k.rimStrength, k.rimPower);
    g.set("uAlpha", alpha); g.set("uLed", opts.led || 0);
    g.set("uClipY", opts.clipY == null ? 1e9 : opts.clipY); g.set("uLip", k.lipShadeDp, k.lipShade);
    const tex = opts.label && g.tex[opts.label];
    g.set("uHasLabel", tex ? 1 : 0); g.set("uCrop", ...(opts.crop || [0, 0, 1, 1]));
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, tex || g.emptyTex); g.seti("uLabel", 0);
    const mesh = g.mesh(name); gl.bindVertexArray(mesh.vao); gl.drawElements(gl.TRIANGLES, mesh.count, gl.UNSIGNED_INT, 0);
  };
  // 3. The slot plate.
  if (s.slotA > 0.002) lit("slot_" + LaunchJS.SLOT_OF[p.shape], launchPalette(k, sysHex, "slot"), p.slotX, p.mouthY + s.slotRise, 0, 0, 0, 0, 1, 1, 1, s.slotA, { led: s.led });
  // 4. The card (the tile's snapshot).
  if (s.cardA > 0.002 && g.tex.card) {
    const prog = g.progs.card; setCommon(prog);
    // The snapshot includes the tile's focus ring, which lies [cardPad] dp outside the tile: the plane grows by that much at the card's scale.
    const kk = s.cardW / p.tileW, pad = (ctx.cardPad || 0) * kk, cw = s.cardW + 2 * pad, ch = s.cardH + 2 * pad;
    const { m, nm } = LaunchJS.model(s.cardX, s.cardY, s.cardZ, 0, s.cardRotY, 0, cw, ch, 1);
    gl.uniformMatrix4fv(prog.u.uModel, false, m); gl.uniformMatrix3fv(prog.u.uNormalMat, false, nm);
    g.set("uSize", cw, ch); g.set("uRadius", ctx.cardRadius * kk + pad); g.set("uAlpha", s.cardA);
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, g.tex.card); g.seti("uTex", 0);
    gl.bindVertexArray(g.quadVao.vao); gl.drawElements(gl.TRIANGLES, 6, gl.UNSIGNED_INT, 0);
  }
  // 5. The cartridge or disc, hidden by the slot's front below the mouth.
  if (s.cartA > 0.002) {
    const mesh = g.mesh(p.shape), sz = LaunchJS.shapeSize(k, p.shape), ms = LaunchAssets.meshes[p.shape].size;
    const crop = LaunchJS.labelCrop(ctx.artAspect, mesh.labelAspect);
    lit(p.shape, launchPalette(k, sysHex, "cart"), s.cartX, s.cartY, s.cartZ, s.cartRotX, s.cartRotY, 0,
      s.cartScale * sz[0] / ms[0], s.cartScale * sz[1] / ms[1], s.cartScale * sz[2] / ms[2], s.cartA, { label: "label", crop, clipY: p.mouthY + s.slotRise, led: s.led });
  }
  // 6. The glow and the fade to black.
  gl.disable(gl.DEPTH_TEST);
  if (s.glowA > 0 || s.fade > 0) {
    fx(); g.seti("uPass", 2);
    const sys = lc.rgb(sysHex), gc = lc.mix(sys, [1, 1, 1], k.glowMix);
    g.set("uGlowCol", gc[0], gc[1], gc[2]); g.set("uGlow", s.glowX, s.glowY, s.glowR, s.glowA); g.set("uGlowP", k.glowSoft, s.fade); g.set("uGlowShape", k.glowFalloff, k.glowFront, k.glowFrontW);
    gl.drawArrays(gl.TRIANGLES, 0, 6);
  }
  gl.bindVertexArray(null);
}

// ---- sample art for the mock (invented, like the mock's covers)
function launchCover(title, sysId, ratio, withArt, w, h, ring) {
  const c = document.createElement("canvas"); c.width = w; c.height = h;
  const x = c.getContext("2d"), color = theme.systemColors[sysId] || theme.colors.accent;
  const rgbs = (hex, t, to) => { const a = rgb(hex), b = rgb(to); return `rgb(${a.map((v, i) => Math.round(v + (b[i] - v) * t)).join(",")})`; };
  const seed = hash(title) >>> 0;
  if (withArt) {
    const g = x.createLinearGradient(0, 0, w * 0.45, h);
    g.addColorStop(0, rgbs(color, 0.25, "#ffffff")); g.addColorStop(1, rgbs(color, 0.35, "#000000"));
    x.fillStyle = g; x.fillRect(0, 0, w, h);
    const cx = (0.2 + ((seed % 60) / 100)) * w, cy = (0.2 + (((seed >>> 8) % 50) / 100)) * h, r = (0.25 + (((seed >>> 16) % 30) / 100)) * Math.min(w, h) * 0.6;
    x.fillStyle = rgbs(color, 0.5, "#FFD24A"); x.beginPath(); x.arc(cx, cy, r, 0, 7); x.fill();
    x.fillStyle = "rgba(255,255,255,.18)"; x.beginPath(); x.moveTo(0, h * 0.62); x.lineTo(w, h * 0.38); x.lineTo(w, h * 0.5); x.lineTo(0, h * 0.74); x.fill();
    x.fillStyle = "rgba(0,0,0,.35)"; x.fillRect(0, h * 0.8, w, h * 0.2);
    x.fillStyle = "#fff"; x.font = `700 ${Math.round(h * 0.085)}px system-ui, sans-serif`; x.textAlign = "center"; x.textBaseline = "middle"; x.fillText(title, w / 2, h * 0.9, w * 0.9);
  } else {
    const g = x.createLinearGradient(0, 0, w, h);
    g.addColorStop(0, rgbs(color, 0.65, theme.colors.tile)); g.addColorStop(1, rgbs(color, 0.45, "#000000"));
    x.fillStyle = g; x.fillRect(0, 0, w, h);
    if (ring) {
      // A disc's label is a ring around the hub and the hole: the title is laid along the ring, over the top, not across the middle.
      const size = Math.round(w * 0.075), r = w * 0.31;
      x.fillStyle = "#fff"; x.font = `700 ${size}px system-ui, sans-serif`; x.textAlign = "center"; x.textBaseline = "middle";
      const chars = [...title].slice(0, 22), widths = chars.map((ch) => x.measureText(ch).width + size * 0.06), span = widths.reduce((a, b) => a + b, 0) / r;
      let a = -Math.PI / 2 - span / 2;
      chars.forEach((ch, i) => { const half = widths[i] / r / 2; a += half; x.save(); x.translate(w / 2 + Math.cos(a) * r, h / 2 + Math.sin(a) * r); x.rotate(a + Math.PI / 2); x.fillText(ch, 0, 0); x.restore(); a += half; });
    } else {
      x.fillStyle = "#fff"; x.font = `700 ${Math.round(Math.min(w, h) * 0.11)}px system-ui, sans-serif`; x.textAlign = "center"; x.textBaseline = "middle"; x.fillText(title, w / 2, h / 2, w * 0.86);
    }
  }
  return c;
}

// ======================================================================================
// The preview: runs the sequence over the two mock screens
// ======================================================================================
const LaunchPreview = (() => {
  const S = { mode: "on", shape: "cart", art: true, single: false, fromPlay: false, tile: null, key: null, game: null, systemId: "nds", title: "Star Courier", artRatio: 1,
    running: false, clock: null, scrubT: 0, active: false, live: false, cuesDone: 0, reverseKind: null, onClick: null, onDone: null, clicked: false, ended: null, raf: 0, el: null,
    timers: [], snap: null, cardRadius: 18, pending: false, gen: 0, startedAt: 0, lateKind: null };
  let top = null, bottom = null, sheet = null, failure = null, size = { w: 0, h: 0 }, testNow = null, ro = null;
  // Every timer the preview starts is kept here, so stop() and begin() can clear them all.
  const later = (fn, ms) => { const id = setTimeout(() => { S.timers = S.timers.filter((x) => x !== id); fn(); }, ms); S.timers.push(id); return id; };
  const clearTimers = () => { S.timers.forEach(clearTimeout); S.timers = []; };
  const nowMs = () => (testNow ? testNow() : performance.now());
  const dark = () => (typeof isDark === "function" ? isDark() : false);

  /** The WebGL context was lost: a sequence in flight ends and the launch goes the old, instant way; the tile is shown again. */
  function contextLost() {
    // A reverse in progress (B, or a failed launch) ends as that, never as a launch; only a plain run ends as "lost".
    if (S.active && S.live) release(S.reverseKind || S.lateKind || "lost"); else if (S.active) stopNow();
  }
  /** After a restore the canvases are rebuilt on the next use. */
  function teardown() {
    if (S.active) return;
    for (const g of [top, bottom]) if (g && g.canvas.parentNode) g.canvas.parentNode.removeChild(g.canvas);
    if (ro) { ro.disconnect(); ro = null; }
    top = bottom = sheet = null;
  }
  function ensure() {
    if ((top && top.lost) || (bottom && bottom.lost)) return false;
    if (top || failure) return !failure;
    try {
      const mk = (id, wrapId) => {
        const c = document.createElement("canvas"); c.id = id; c.className = "launch-canvas"; c.setAttribute("aria-hidden", "true");
        document.getElementById(wrapId).appendChild(c); const g = new LaunchGL(c); g.onLost = contextLost; g.onRestored = teardown; return g;
      };
      top = mk("launchTop", "topWrap"); bottom = mk("launchBottom", "bottomWrap");
      if (ro) ro.disconnect();
      ro = new ResizeObserver(fit); ro.observe(document.getElementById("topWrap")); fit();
    } catch (e) { failure = String(e && e.message || e); console.warn("Launch preview unavailable: " + failure); return false; }
    return true;
  }
  function fit() {
    if (!top) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    for (const [g, id] of [[top, "topWrap"], [bottom, "bottomWrap"]]) { const r = document.getElementById(id).getBoundingClientRect(); g.resize(Math.max(2, Math.round(r.width * dpr)), Math.max(2, Math.round(r.height * dpr))); }
    size = { w: top.canvas.width, h: top.canvas.height };
    if (S.active) draw();
  }
  function params() {
    const k = theme.launch, tile = S.fromPlay ? null : S.tile;
    return LaunchJS.params(k, S.mode, S.shape, dark(), S.single, tile);
  }
  let P = null, ST = LaunchJS.newState();
  function prepare() {
    P = params();
    const sys = S.systemId, ratio = S.artRatio;
    // The card: a snapshot of the real tile (its plate, tab, badge and title), or a drawn stand-in when there is none.
    const tw = Math.max(2, Math.round((S.tile ? S.tile.w : 196) * 2)), th = Math.max(2, Math.round((S.tile ? S.tile.h : 196) * 2));
    const card = S.snap ? S.snap.canvas : launchCover(S.title, sys, ratio, S.art, tw, th);
    // Layout px of the mock to dp: the tile's rectangle (in dp) over the surface's own width.
    const toDp = S.snap && S.tile ? S.tile.w / S.snap.surfW : 1;
    S.cardPad = S.snap ? S.snap.pad * toDp : 0;
    S.cardRadiusDp = S.cardRadius * toDp;
    top.setTexture("card", card); bottom.setTexture("card", card);
    // The label: the game's art, or (no art) the same placeholder, in the shape of this shape's label (a disc's is a ring).
    const ml = LaunchAssets.meshes[S.shape].labelAspect, isDisc = S.shape === "disc";
    const lw = 512, lh = Math.round(512 / (S.art ? ratio : ml));
    const label = launchCover(S.title, sys, ratio, S.art, lw, Math.max(64, Math.min(1024, lh)), isDisc);
    top.setTexture("label", label); bottom.setTexture("label", label);
    S.artAspect = label.width / label.height;
  }
  function draw() {
    if (!top || !P || S.pending) return;
    const t = currentT();
    LaunchJS.evaluate(t, P, ST);
    const ctx = { systemColor: theme.systemColors[S.systemId] || theme.colors.accent, cardRadius: S.cardRadiusDp == null ? S.cardRadius : S.cardRadiusDp, cardPad: S.cardPad || 0, artAspect: S.artAspect || 1 };
    launchDraw(top, "top", P, ST, ctx); launchDraw(bottom, "bottom", P, ST, ctx);
    hideTile();
    const lab = document.getElementById("launchT"); if (lab) lab.textContent = `${Math.round(t)} ms · ${phaseName(t)}`;
    const sc = document.getElementById("launchScrub"); if (sc && document.activeElement !== sc) { sc.max = P.marks.total; sc.value = t; }
  }
  function phaseName(t) {
    const m = P.marks, ts = P.times;
    if (S.mode === "on") return t < m.flyEnd ? "Fly" : t < m.unboxEnd ? "Unbox" : t < m.dropEnd ? "Drop" : t < m.seatEnd ? "Seat" : t < m.fadeStart ? "Glow" : "Fade";
    return t < m.flyEnd ? "Swap" : t < m.dropEnd ? "Flight" : t < m.seatEnd ? "Seat" : t < m.fadeStart ? "Glow" : "Fade";
  }
  function currentT() { return S.running && S.clock ? S.clock.timeAt(nowMs()) : S.scrubT; }
  function tileEl() { return S.key ? document.querySelector(`[data-game="${CSS.escape(S.key)}"], [data-hero="${CSS.escape(S.key)}"]`) : null; }
  function hideTile() {
    const el = tileEl(); if (!el) return;
    const hide = ST.cardA > 0.002 || ST.cartA > 0.002;
    el.style.visibility = hide ? "hidden" : "";
    S.hidEl = el;
  }
  function showTile() { const el = S.hidEl || tileEl(); if (el) el.style.visibility = ""; document.querySelectorAll('[style*="visibility: hidden"][data-game], [style*="visibility: hidden"][data-hero]').forEach((e) => (e.style.visibility = "")); S.hidEl = null; }

  function sound(ev) { if (typeof playSound === "function") playSound(ev); }
  function fireCues(t, forward) {
    if (!forward) return;
    const cs = LaunchJS.cues(theme.launch, S.mode), lead = theme.launch.soundLeadMs;
    while (S.cuesDone < cs.length && t >= cs[S.cuesDone].atMs - lead) { sound(cs[S.cuesDone].event); S.cuesDone++; }
  }
  function tick() {
    S.raf = 0;
    if (!S.active || S.pending) return;
    const now = nowMs(), t = currentT();
    if (S.running) {
      const rev = S.clock.reversing;
      fireCues(t, !rev);
      if (!rev && !S.clicked && t >= P.marks.click) { S.clicked = true; if (S.onClick) S.onClick(); }
      if (rev ? t <= 0 : t >= P.marks.total) { draw(); return finish(rev); }
    }
    draw();
    if (S.running) S.raf = requestAnimationFrame(tick);
  }
  function finish(reversed) {
    S.running = false;
    if (reversed) { release(S.reverseKind); return; }
    // Black hold, then the overlay lifts. A redraw in the hold paints the last frame (black), never frame 0.
    // A launch from A holds black until holdMs after A (the real Home stopping ends it sooner); the controls' own run holds a moment.
    S.ended = nowMs(); S.scrubT = P.marks.total; S.clock = null;
    const hold = S.live ? Math.max(0, theme.launch.holdMs - (S.ended - S.startedAt)) : 700;
    later(() => { if (S.active && !S.running) fadeOut(); }, hold);
  }
  function fadeOut() {
    const c1 = top.canvas, c2 = bottom.canvas;
    const ms = theme.launch.releaseFadeMs;
    for (const c of [c1, c2]) { c.style.transition = `opacity ${ms}ms`; c.style.opacity = "0"; }
    const kind = S.lateKind; S.lateKind = null; later(() => release(kind), ms + 20);
  }
  function release(kind) {
    clearTimers();
    const done = S.onDone; S.onDone = null; S.onClick = null; S.reverseKind = null;
    S.active = false; S.live = false; S.running = false; S.clock = null; S.snap = null; S.pending = false; S.lateKind = null; S.gen++; showTile();
    // Nothing is held after the overlay (plan check 45: freed within 1 s): the textures at once, the tile's picture after 0.8 s (a second A on the same tile right away still has it).
    inflight.clear(); clearTimeout(freeT); freeT = setTimeout(() => snaps.clear(), 800);
    for (const g of [top, bottom]) if (g && !g.lost) { g.setTexture("card", null); g.setTexture("label", null); }
    for (const g of [top, bottom]) if (g) { g.canvas.style.display = "none"; g.canvas.style.opacity = ""; g.canvas.style.transition = ""; g.canvas.classList.remove("on"); }
    if (done) done(kind || null);
  }
  function show() {
    for (const g of [top, bottom]) { g.canvas.style.display = "block"; g.canvas.style.opacity = "1"; g.canvas.style.transition = ""; g.canvas.classList.add("on"); }
  }
  /** The tile's rectangle in the top screen's own dp. */
  function tileRect(el) {
    const scr = document.getElementById("topScreen").getBoundingClientRect(), sc = scr.width / 833;
    const r = (el.querySelector(".tile-surface") || el).getBoundingClientRect();
    return { x: (r.left - scr.left) / sc, y: (r.top - scr.top) / sc, w: r.width / sc, h: r.height / sc };
  }
  function mode() {
    // The setting: an explicit choice wins; until then Android's remove-animations counts as Off.
    const c = (typeof PREF !== "undefined" && PREF.launch) || null;
    if (c) return c;
    return window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "off" : "on";
  }
  // ---- the card is a picture of the real tile (the mock's own drawing), so nothing changes when the tile hides
  // Only the focused tile's picture is kept (one at a time), and it is freed when the overlay leaves.
  const snaps = new Map(), inflight = new Map();
  let primeT = 0, freeT = 0;
  const fnv = (str) => { let h = 2166136261; for (let i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); } return (h >>> 0).toString(36); };
  // A content hash of the tile as drawn (its markup, size, appearance) and of every theme value that can change its look. The launch group itself and the sounds do not.
  const sigOf = (el) => el.offsetWidth + "x" + el.offsetHeight + ":" + (dark() ? "d" : "l") + ":" + fnv(el.innerHTML) + ":" +
    fnv(JSON.stringify(theme, (k, v) => (k === "launch" || k === "sounds" || k === "haptics" ? undefined : v)));
  const snapKey = (el) => el.dataset.game || el.dataset.hero || "";
  // A picture drawn from SVG cannot use the page's web fonts, so the faces the tile uses are fetched (the same stylesheets the page loads)
  // and written into the picture as data. Only Google's stylesheet and fonts.gstatic.com are asked; each face has 1.5 s in all. A face that
  // is pending is shared, one that fails is asked for again a second later, one that worked is kept; until then the system font is used.
  const faceCache = new Map(), faceJobs = new Map(), faceFailed = new Map();
  const FONT_HOST = "fonts.gstatic.com", FONT_WAIT = 1500, FONT_RETRY = 1000;
  async function faceCss(family, weight) {
    const key = family + ":" + weight;
    if (faceCache.has(key)) return faceCache.get(key);
    if (faceJobs.has(key)) return faceJobs.get(key);
    if (faceFailed.has(key) && nowReal() - faceFailed.get(key) < FONT_RETRY) return "";
    const ctl = new AbortController(), timer = setTimeout(() => ctl.abort(), FONT_WAIT);
    const job = (async () => {
      try {
        const sheet = await (await fetch(`https://fonts.googleapis.com/css2?family=${encodeURIComponent(family).replace(/%20/g, "+")}:wght@${weight}&display=swap`, { signal: ctl.signal })).text();
        const blocks = [...sheet.matchAll(/(?:\/\*\s*([\w-]+)\s*\*\/\s*)?(@font-face\s*\{[^}]*\})/g)];
        const pick = blocks.find((b) => b[1] === "latin") || blocks[0]; if (!pick) throw new Error("no face");
        const url = /url\((['"]?)([^)'"]+)\1\)/.exec(pick[2]); if (!url) throw new Error("no url");
        const u = new URL(url[2]); if (u.protocol !== "https:" || u.hostname !== FONT_HOST) throw new Error("not a font host");
        const res = await fetch(u.href, { signal: ctl.signal }); if (!res.ok) throw new Error("font " + res.status);
        const bytes = new Uint8Array(await res.arrayBuffer()); let bin = "";
        for (let i = 0; i < bytes.length; i += 8192) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
        const css = pick[2].replace(url[0], `url(data:font/woff2;base64,${btoa(bin)})`);
        faceCache.set(key, css); faceFailed.delete(key); return css;
      } catch (e) { faceFailed.set(key, nowReal()); return ""; }
      finally { clearTimeout(timer); faceJobs.delete(key); }
    })();
    faceJobs.set(key, job); return job;
  }
  const nowReal = () => performance.now();
  async function snapshotEl(el) {
    const w = el.offsetWidth, h = el.offsetHeight; if (!w || !h) return null;
    const ring = el.querySelector(".tile-ring"), pad = ring ? Math.round(theme.shape.focusRingGap + theme.shape.focusRingWidth) : 0;
    const root = el.cloneNode(true);
    const faces = new Map();
    const walk = (a, b) => {
      const cs = getComputedStyle(a); for (const prop of cs) b.style.setProperty(prop, cs.getPropertyValue(prop));
      const fam = cs.fontFamily.split(",")[0].trim().replace(/^['"]|['"]$/g, "");
      if (fam && !/^(system-ui|sans-serif|serif|monospace|-apple-system|ui-[a-z-]+)$/i.test(fam)) faces.set(fam + ":" + cs.fontWeight, [fam, cs.fontWeight]);
      for (let i = 0; i < a.children.length; i++) walk(a.children[i], b.children[i]);
    };
    walk(el, root);
    root.querySelectorAll(".tile-glow, .tile-hard").forEach((n) => n.remove());
    Object.assign(root.style, { transform: "none", position: "relative", left: "0", top: "0", margin: "0", visibility: "visible", opacity: "1", transition: "none" });
    const W = w + 2 * pad, H = h + 2 * pad;
    // As many pixels as the tile has on the screen (at least 1 per layout px), so the card at t = 0 is sampled one to one; later, as it grows, it is a little soft.
    const shown = el.getBoundingClientRect().width / Math.max(1, w), scale = Math.min(3, Math.max(2, shown * (window.devicePixelRatio || 1)));
    const css = await Promise.all([...faces.values()].map(([f, wt]) => faceCss(f, wt)));
    const fonts = css.join("\n"), complete = css.every((c) => c);
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}"><style>${fonts}</style><foreignObject x="${pad}" y="${pad}" width="${w}" height="${h}" style="overflow:visible">${new XMLSerializer().serializeToString(root)}</foreignObject></svg>`;
    const img = new Image(); img.src = "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);
    await img.decode();
    const c = document.createElement("canvas"); c.width = Math.round(W * scale); c.height = Math.round(H * scale);
    c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
    // A browser that taints the canvas (foreignObject) cannot upload it: report none and the stand-in is used.
    try { c.getContext("2d").getImageData(0, 0, 1, 1); } catch (e) { return null; }
    const surf = el.querySelector(".tile-surface");
    return { canvas: c, pad, surfW: (surf && surf.offsetWidth) || w, complete };
  }
  /** Takes the picture of a tile (one run per tile and look at a time) and keeps it as the focused tile's; null when it cannot be had. */
  function take(el) {
    const key = snapKey(el), sig = sigOf(el), run = inflight.get(key);
    if (run && run.sig === sig) return run.promise;
    const gen = S.gen;
    const promise = (async () => {
      try {
        const snap = await snapshotEl(el);
        if (!snap) return null;
        // Dropped if the overlay was released meanwhile (nothing is kept after a launch) or another tile took the focus.
        if (gen !== S.gen) return snap;
        for (const k of [...snaps.keys()]) if (k !== key) snaps.delete(k);
        const entry = { sig, ...snap }; snaps.set(key, entry); return entry;
      } catch (e) { return null; } finally { if (inflight.get(key) && inflight.get(key).promise === promise) inflight.delete(key); }
    })();
    inflight.set(key, { sig, promise });
    return promise;
  }
  /** Take the picture ahead of A (called when a tile is focused), so A starts the sequence at once. Nothing is taken when the animation is Off. */
  function prime(el) {
    clearTimeout(primeT);
    if (mode() === "off") { snaps.clear(); return; }
    if (!el || !(el.dataset.game || el.dataset.hero) || S.active) return;
    const key = snapKey(el);
    for (const k of [...snaps.keys()]) if (k !== key) snaps.delete(k);
    primeT = setTimeout(() => {
      try {
        if (!el.isConnected || S.active || mode() === "off") return;
        const have = snaps.get(key);
        if (have && have.sig === sigOf(el) && have.complete) return;
        take(el);
      } catch (e) { /* no picture: the stand-in is drawn */ }
    }, 100);
  }
  function snapFor(el) {
    const have = el && snaps.get(snapKey(el));
    return have && have.sig === sigOf(el) ? have : null;
  }
  function radiusOf(el) {
    const surf = el && el.querySelector(".tile-surface"), r = surf ? parseFloat(getComputedStyle(surf).borderTopLeftRadius) : NaN;
    return Number.isFinite(r) ? r : theme.shape.tileRadius;
  }
  function stopNow() { cancelAnimationFrame(S.raf); S.onDone = null; release(); }
  function run() { prepare(); show(); startClock(); draw(); S.raf = requestAnimationFrame(tick); }
  function run() { prepare(); show(); startClock(); draw(); S.raf = requestAnimationFrame(tick); }
  function startClock() { S.clock = LaunchJS.clock(nowMs(), P.marks.total); S.running = true; S.cuesDone = 0; S.clicked = false; S.scrubT = 0; }

  return {
    available() { return ensure(); },
    failure() { return failure; },
    active() { return S.active; },
    /** True while a launch started by A is on screen (running, in the black hold, or fading out): every button but B-before-the-click is ignored. */
    locked() { return S.active && S.live; },
    prime,
    effectiveMode: mode,
    /** A on a game tile in the mock. Returns false when the sequence does not run (Off, or no WebGL2), and the caller launches as before. */
    begin({ el, game, key, onClick, onDone }) {
      const m = mode();
      if (m === "off" || S.active || !ensure()) return false;
      try {
        clearTimers(); clearTimeout(primeT);
        const sys = game.sys || game.systemId || "nds";
        Object.assign(S, { mode: m, shape: LaunchJS.shapeForSystem(theme.launch, sys), art: game.ratio != null, single: false, fromPlay: !el, systemId: sys, title: game.title,
          artRatio: game.ratio || 1, key: key || game.key, onClick, onDone, tile: el ? tileRect(el) : null, live: true, snap: null, pending: false, lateKind: null,
          cardRadius: radiusOf(el), startedAt: nowMs() });
        const have = el ? snapFor(el) : null;
        if (have || !el) { S.snap = have; S.active = true; run(); return true; }
        // The picture is not ready (A came before it was taken): the tile stays as it is while it is taken, for up to the pre-roll;
        // only then is a drawn stand-in used. The keys are already locked.
        S.active = true; S.pending = true;
        const gen = ++S.gen, go = (snap) => {
          if (!S.pending || S.gen !== gen) return;
          S.pending = false; S.snap = snap || null;
          if (el.isConnected) S.tile = tileRect(el);
          try { run(); } catch (e) { release("lost"); }
        };
        take(el).then(go, () => go(null));
        later(() => go(null), theme.launch.prerollMs);
        return true;
      } catch (e) { console.warn("Launch preview failed: " + (e && e.message)); stopNow(); return false; }
    },
    /** B before the click: the clock turns round. */
    cancel(kind = "back") {
      if (S.active && S.pending) { release(kind); return true; }
      if (!S.active || !S.running || S.clock.reversing) return false;
      if (!LaunchJS.canCancel(theme.launch, S.mode, currentT())) return false;
      S.clock = S.clock.reversed(nowMs(), theme.launch.reverseSpeed); S.cuesDone = 99; S.reverseKind = kind;
      sound(kind === "fail" ? "bump" : "back"); return true;
    },
    /** A launch that fails (any time before black): the same reverse, with the bump. */
    fail() {
      if (S.active && S.pending) { release("fail"); return true; }
      if (!S.active || !S.running || S.clock.reversing) return false;
      sound("bump");
      // Before the glow: the cartridge pops out and flies back. Later (black is coming): no reverse, the overlay fades out.
      if (currentT() >= P.marks.seatEnd) { S.running = false; S.scrubT = currentT(); S.clock = null; S.lateKind = "fail"; for (const g of [top, bottom]) { g.canvas.style.transition = `opacity ${theme.launch.lateFailFadeMs}ms`; g.canvas.style.opacity = "0"; } clearTimers(); later(() => release("fail"), theme.launch.lateFailFadeMs + 20); return true; }
      S.clock = S.clock.reversed(nowMs(), theme.launch.reverseSpeed); S.cuesDone = 99; S.reverseKind = "fail"; return true;
    },
    /** Workbench controls: show one frame (no sound), or play from the start. */
    setup(opts) {
      if (!ensure()) return false;
      clearTimers(); S.live = false;
      // With no tile given, the sequence starts from the real first tile on the top screen, as a launch from it would.
      const el = opts.el || (opts.tile === undefined && !opts.fromPlay ? defaultEl() : null);
      S.snap = opts.snap || snapFor(el); S.cardRadius = el ? radiusOf(el) : theme.shape.tileRadius;
      const tile = opts.tile === undefined ? (el ? tileRect(el) : { x: 120, y: 150, w: 196, h: 196 }) : opts.tile;
      const g = opts.game || (el && typeof findGame === "function" && findGame(snapKey(el))) || { title: "Star Courier", sys: "nds", ratio: 1.1 };
      Object.assign(S, { mode: opts.mode || S.mode, shape: opts.shape || LaunchJS.shapeForSystem(theme.launch, g.sys), art: opts.art !== false, single: !!opts.single, fromPlay: !!opts.fromPlay,
        systemId: g.sys, title: g.title, artRatio: g.ratio || 1, tile, key: el ? snapKey(el) : null, onClick: null, onDone: null });
      prepare(); S.active = true; show();
      return true;
    },
    frame(t) { S.running = false; S.scrubT = t; S.clock = null; cancelAnimationFrame(S.raf); draw(); },
    play() { if (!S.active) return; startClock(); cancelAnimationFrame(S.raf); S.raf = requestAnimationFrame(tick); },
    pause() { if (S.running) { S.scrubT = currentT(); S.running = false; } },
    resume() { if (!S.active || S.running) return; S.clock = LaunchJS.clock(nowMs() - S.scrubT, P.marks.total); S.running = true; S.raf = requestAnimationFrame(tick); },
    reverseNow() { if (!S.active) return; const t = currentT(); S.clock = LaunchJS.clock(nowMs() - t, P.marks.total).reversed(nowMs(), theme.launch.reverseSpeed); S.running = true; S.cuesDone = 99; S.reverseKind = S.reverseKind || "preview"; cancelAnimationFrame(S.raf); S.raf = requestAnimationFrame(tick); },
    stop() { stopNow(); },
    refresh() { if (S.active) { prepare(); draw(); } },
    state() { return { active: S.active, pending: S.pending, running: S.running, t: S.active ? currentT() : 0, reversing: !!(S.clock && S.clock.reversing), mode: S.mode, shape: S.shape }; },
    snapshotState() { return { ...ST }; },
    /** Tests: drive time by hand (fn returns ms), and draw one frame now. */
    testClock(fn) { testNow = fn; },
    step() { if (S.active) { cancelAnimationFrame(S.raf); S.raf = 0; tick(); } },
    shapeSheet(canvasEls, opts = {}) { return renderSheet(canvasEls, opts); },
    toolsHtml,
    bindTools,
  };

  // ---- the controls in the "Launch sequence" group
  function toolsHtml() {
    const opt = (v, t, sel) => `<option value="${v}"${sel ? " selected" : ""}>${t}</option>`;
    const shapes = LaunchJS.SHAPES.map((sh) => opt(sh, LaunchJS.SHAPE_NAMES[sh], sh === "cart")).join("");
    return `<div class="launch-tools" id="launchTools">
      <p class="group-desc">The preview draws the launcher's own world: the same scene function, camera, meshes and shaders. It plays over both mock screens above. Press A on a game in the mock to run it from that tile, or use these controls. Dark mode is the toggle under the screens.</p>
      <div class="group-tools" role="group" aria-label="Preview controls">
        <label>Timeline <select id="launchMode">${opt("on", "On (about 2 s)", true)}${opt("short", "Short (about 1 s)")}</select></label>
        <label>Shape <select id="launchShape">${shapes}</select></label>
        <label>Art <select id="launchArt">${opt("art", "With art", true)}${opt("none", "No art")}</select></label>
        <label>Starts from <select id="launchFrom">${opt("tile", "A on a tile", true)}${opt("play", "The bottom screen's Play button")}</select></label>
        <label>Screens <select id="launchScreens">${opt("both", "Both", true)}${opt("top", "Top only (no bottom screen)")}</select></label>
      </div>
      <div class="group-tools">
        <button type="button" class="btn primary" data-lt="play">Play</button>
        <button type="button" class="btn" data-lt="pause" aria-pressed="false">Pause</button>
        <button type="button" class="btn" data-lt="fail">Make it fail</button>
        <button type="button" class="btn" data-lt="close">Close preview</button>
      </div>
      <div class="launch-scrub"><input type="range" id="launchScrub" min="0" max="2000" step="1" value="0" aria-label="Time in the sequence"><span class="num" id="launchT" aria-live="off">0 ms</span></div>
      <h3 class="launch-h">Shapes at rest</h3>
      <div class="launch-sheet" id="launchSheet">${LaunchJS.SHAPES.map((sh) => `<figure><canvas width="180" height="180" data-shape="${sh}" role="img" aria-label="${LaunchJS.SHAPE_NAMES[sh]}"></canvas><figcaption>${LaunchJS.SHAPE_NAMES[sh]}</figcaption></figure>`).join("")}</div>
      <h3 class="launch-h">Slots on the bottom screen</h3>
      <div class="launch-sheet" id="launchSlots">${["card", "handheld", "cart", "disc", "umd", "generic"].map((sl) => `<figure><canvas width="180" height="180" data-shape="slot_${sl}" role="img" aria-label="Slot for ${sl}"></canvas><figcaption>${sl}</figcaption></figure>`).join("")}</div>
    </div>`;
  }
  function ui() {
    const v = (id) => document.getElementById(id).value;
    return { mode: v("launchMode"), shape: v("launchShape"), art: v("launchArt") === "art", fromPlay: v("launchFrom") === "play", single: v("launchScreens") === "top" };
  }
  function setupFromUi(t) {
    const o = ui(), el = document.querySelector("#topScreen [data-game], #topScreen [data-hero]");
    const key = el ? el.dataset.game || el.dataset.hero : null, game = key && typeof findGame === "function" ? findGame(key) : null;
    const was = S.active ? currentT() : 0;
    if (!LaunchPreview.setup({ ...o, game: game || undefined, tile: el ? tileRect(el) : undefined, el })) return false;
    S.key = key; LaunchPreview.frame(t == null ? was : t);
    return true;
  }
  function drawSheets() {
    const art = document.getElementById("launchArt") ? document.getElementById("launchArt").value === "art" : true;
    const root = document.getElementById("launchTools"); if (!root) return;
    LaunchPreview.shapeSheet([...root.querySelectorAll("#launchSheet canvas")], { art });
    LaunchPreview.shapeSheet([...root.querySelectorAll("#launchSlots canvas")], { art, flat: false });
  }
  function bindTools() {
    const root = document.getElementById("launchTools"); if (!root) return;
    root.addEventListener("click", (e) => {
      const b = e.target.closest("[data-lt]"); if (!b) return;
      const act = b.dataset.lt;
      if (act === "play") { if (setupFromUi(0)) { document.querySelector('[data-lt="pause"]').textContent = "Pause"; LaunchPreview.play(); } }
      else if (act === "pause") { if (!S.active) return; if (S.running) { LaunchPreview.pause(); b.textContent = "Resume"; } else { LaunchPreview.resume(); b.textContent = "Pause"; } }
      else if (act === "fail") { if (!S.active) setupFromUi(0); if (S.active && !(S.clock && S.clock.reversing)) { if (!S.running) LaunchPreview.reverseNow(); else LaunchPreview.fail(); } }
      else if (act === "close") LaunchPreview.stop();
    });
    root.addEventListener("input", (e) => {
      if (e.target.id === "launchScrub") { LaunchPreview.pause(); const pb = document.querySelector('[data-lt="pause"]'); if (pb) pb.textContent = "Resume"; setupFromUi(Number(e.target.value)); }
    });
    root.addEventListener("change", (e) => {
      if (e.target.tagName !== "SELECT") return;
      // A change in the middle of a run carries on from the same moment, with the button telling the truth.
      const wasRunning = S.active && S.running;
      if (S.active) { setupFromUi(); if (wasRunning) LaunchPreview.resume(); } else if (e.target.id === "launchArt") drawSheets();
      const pb = document.querySelector('[data-lt="pause"]'); if (pb) pb.textContent = S.active && !S.running ? "Resume" : "Pause";
      if (e.target.id === "launchArt") drawSheets();
    });
    document.querySelector("#g-launch")?.addEventListener("toggle", () => { if (document.querySelector("#g-launch").open) drawSheets(); });
    setTimeout(drawSheets, 50);
  }

  function defaultEl() { return document.querySelector("#topScreen [data-hero], #topScreen [data-game]"); }
  // Render each shape at rest, turned a little, on its own small canvas.
  function renderSheet(canvasEls, opts) {
    if (!ensure()) return false;
    if (!sheet) { const c = document.createElement("canvas"); c.width = 360; c.height = 360; sheet = new LaunchGL(c); }
    const g = sheet, off = sheet.canvas;
    const k = theme.launch, art = opts.art !== false;
    const label = launchCover("Star Courier", "nds", 1.1, art, 512, 512); g.setTexture("label", label);
    for (const el of canvasEls) {
      const shape = el.dataset.shape, isSlot = shape.startsWith("slot_"), mesh = g.mesh(shape), ms = LaunchAssets.meshes[shape].size;
      const sizeArr = isSlot ? ms : LaunchJS.shapeSize(k, shape);
      g.resize(360, 360); g.clear();
      const gl = g.gl; gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL);
      // A simple camera: eye 560 dp in front, 360 px = 220 dp across the middle plane.
      const l = LaunchJS.layout({ ...k, hingeGapDp: 0, eyeDp: 560, near: 100, far: 4000 }, true);
      l.eyeX = 0; l.eyeY = 0; l.top = { x0: -100, y0: -100, x1: 100, y1: 100 };
      const VP = LaunchJS.viewProjection(l, "top");
      const sysHex = theme.systemColors[opts.system || "nds"] || theme.colors.accent;
      const pal = launchPalette(k, sysHex, isSlot ? "slot" : "cart");
      const prog = g.progs.lit; g.use(prog);
      gl.uniformMatrix4fv(prog.u.uVP, false, VP);
      const rot = opts.flat ? [0, 0] : [-0.35, 0.5];
      const sc = isSlot ? 0.9 : 1;
      const { m, nm } = LaunchJS.model(0, isSlot ? -40 : 0, 0, rot[0], rot[1], 0, sc * sizeArr[0] / ms[0], sc * sizeArr[1] / ms[1], sc * sizeArr[2] / ms[2]);
      gl.uniformMatrix4fv(prog.u.uModel, false, m); gl.uniformMatrix3fv(prog.u.uNormalMat, false, nm); gl.uniform3fv(prog.u.uPal, new Float32Array(pal));
      const amb = lc.rgb(k.ambientTint), mx = Math.max(...amb);
      g.set("uKeyDir", k.keyX, k.keyY, k.keyZ); g.set("uEye", 0, 0, 560); g.set("uKeyStrength", k.keyStrength); g.set("uAmbTint", amb[0] / mx, amb[1] / mx, amb[2] / mx);
      g.set("uSky", k.skyAmbient); g.set("uGround", k.groundAmbient); g.set("uSpec", k.specPower, k.specStrength, k.labelPower, k.labelStrength); g.set("uRim", k.rimStrength, k.rimPower);
      g.set("uAlpha", 1); g.set("uLed", 0.8); g.set("uClipY", 1e9); g.set("uLip", k.lipShadeDp, k.lipShade);
      g.set("uHasLabel", 1); g.set("uCrop", ...LaunchJS.labelCrop(1.1, mesh.labelAspect));
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, g.tex.label); g.seti("uLabel", 0);
      gl.bindVertexArray(mesh.vao); gl.drawElements(gl.TRIANGLES, mesh.count, gl.UNSIGNED_INT, 0); gl.bindVertexArray(null);
      const c2 = el.getContext("2d"); c2.clearRect(0, 0, el.width, el.height); c2.drawImage(off, 0, 0, el.width, el.height);
    }
    return true;
  }
})();
