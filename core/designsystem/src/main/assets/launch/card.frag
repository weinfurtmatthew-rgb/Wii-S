#version 300 es
// Launch sequence: the flat card (the tile's snapshot) with rounded corners, on the lit.vert quad.
precision highp float;
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUV;
flat in int vMat;
uniform sampler2D uTex;
uniform vec2 uSize;     // card size in dp
uniform float uRadius;  // corner radius in dp
uniform float uAlpha;
uniform vec3 uKeyDir;
out vec4 outColor;

void main() {
    vec2 p = (vUV - 0.5) * uSize;
    vec2 q = abs(p) - uSize * 0.5 + uRadius;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uRadius;
    float w = max(fwidth(d), 0.0001);
    float a = clamp(0.5 - d / w, 0.0, 1.0);
    vec3 c = texture(uTex, vUV).rgb;
    // A little shading as the card turns, so its tilt reads.
    float shade = 0.9 + 0.1 * clamp(dot(normalize(gl_FrontFacing ? vNormal : -vNormal), normalize(uKeyDir)) / 0.76, 0.0, 1.2);
    c *= shade;
    outColor = vec4(c * uAlpha * a, uAlpha * a);
}
