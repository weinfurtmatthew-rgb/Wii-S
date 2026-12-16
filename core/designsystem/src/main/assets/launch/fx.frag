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
        float d = distance(vPos, uGlow.xy);
        float g = 1.0 - smoothstep(uGlow.z * (1.0 - uGlowP.x), max(uGlow.z, 0.001), d);
        vec3 rgb = uGlowCol * (g * uGlow.w) * (1.0 - uGlowP.y);
        outColor = vec4(rgb, uGlowP.y);
    }
}
