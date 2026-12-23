#version 300 es
// Launch sequence full-window effects, premultiplied alpha:
// pass 0 the dim, pass 1 a soft shadow, pass 2 the power-on glow (additive) and the fade to black.
precision highp float;
in vec2 vPos;
uniform int uPass;
uniform float uDim;      // pass 0: black opacity
uniform vec4 uSh;        // pass 1: centre x, centre y, half width, half height
uniform vec3 uShP;       // pass 1: corner radius, blur, opacity
uniform vec3 uGlowCol;   // pass 2
uniform vec4 uGlow;      // pass 2: centre x, centre y, radius, opacity
uniform vec2 uGlowP;     // pass 2: soft edge share, fade to black 0..1
uniform vec3 uGlowShape; // pass 2: falloff power, front strength, front width (share of the radius)
out vec4 outColor;

void main() {
    if (uPass == 0) {
        outColor = vec4(0.0, 0.0, 0.0, uDim);
    } else if (uPass == 1) {
        vec2 q = abs(vPos - uSh.xy) - uSh.zw + uShP.x;
        float sd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uShP.x;
        float a = uShP.z * (1.0 - smoothstep(-uShP.y, uShP.y, sd));
        outColor = vec4(0.0, 0.0, 0.0, a);
    } else {
        // Brightest at the slot, falling off with distance, with a brighter front riding the expanding edge.
        float d = distance(vPos, uGlow.xy);
        float r = max(uGlow.z, 0.001);
        float edge = 1.0 - smoothstep(r * (1.0 - uGlowP.x), r, d);
        float fall = pow(clamp(1.0 - d / r, 0.0, 1.0), uGlowShape.x);
        float w = max(uGlowShape.z * r, 1.0);
        float front = uGlowShape.y * exp(-pow((d - r * (1.0 - uGlowShape.z)) / w, 2.0));
        front *= 1.0 - smoothstep(r * 0.95, r, d);
        float g = clamp(fall * edge + front, 0.0, 1.0);
        vec3 rgb = uGlowCol * (g * uGlow.w) * (1.0 - uGlowP.y);
        outColor = vec4(rgb, uGlowP.y);
    }
}
