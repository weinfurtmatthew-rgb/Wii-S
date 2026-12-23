#version 300 es
// Launch sequence: stylised lit plastic, a printed laminated label, contacts, rim, LED.
// Materials by index: 0 plastic, 1 label, 2 metal, 3 glass, 4 dark, 5 led, 6 rim, 7 hub, 8 grip, 9 bezel.
precision highp float;
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUV;
flat in int vMat;

uniform vec3 uPal[10];       // linear-ish sRGB colours per material
uniform vec3 uEye;           // eye position in world dp
uniform vec3 uKeyDir;        // towards the key light, normalised
uniform float uKeyStrength;
uniform vec3 uAmbTint;
uniform float uSky;
uniform float uGround;
uniform vec4 uSpec;          // plastic power, plastic strength, label power, label strength
uniform vec2 uRim;           // strength, power
uniform sampler2D uLabel;
uniform vec4 uCrop;          // label crop: offset u, offset v, scale u, scale v
uniform float uHasLabel;     // 1 when uLabel holds the art
uniform float uAlpha;        // whole-object opacity
uniform float uLed;          // LED level 0..1
uniform float uClipY;        // fragments below this world y are inside the slot; 1e9 disables
uniform vec2 uLip;           // shade distance in dp, shade amount (slot-lip occlusion)
out vec4 outColor;

void main() {
    if (vWorld.y > uClipY) discard;
    vec3 N = normalize(vNormal);
    if (!gl_FrontFacing) N = -N;
    vec3 V = normalize(uEye - vWorld);
    vec3 L = normalize(uKeyDir);
    int m = vMat;
    vec3 albedo = uPal[m];
    float specPow = uSpec.x;
    float specStr = uSpec.y;
    if (m == 1) {
        if (uHasLabel > 0.5) albedo = texture(uLabel, uCrop.xy + vUV * uCrop.zw).rgb;
        specPow = uSpec.z;
        specStr = uSpec.w;
    } else if (m == 2 || m == 6) {
        specPow = 24.0;
        specStr = 0.9;
    } else if (m == 3) {
        specPow = 120.0;
        specStr = 1.0;
    }
    float diff = max(dot(N, L), 0.0) * uKeyStrength;
    float hemi = 0.5 - 0.5 * N.y; // up is -y
    vec3 amb = uAmbTint * mix(uGround, uSky, hemi);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), specPow) * specStr * uKeyStrength;
    float rim = pow(1.0 - max(dot(N, V), 0.0), uRim.y) * uRim.x;
    vec3 col = albedo * (amb + diff) + vec3(spec) + vec3(rim) * 0.6;
    if (m == 5) col = albedo * (0.25 + 1.1 * uLed);
    if (uClipY < 1.0e8) {
        float d = uClipY - vWorld.y;
        col *= mix(1.0 - uLip.y, 1.0, smoothstep(0.0, uLip.x, d));
    }
    col = clamp(col, 0.0, 1.0);
    outColor = vec4(col * uAlpha, uAlpha);
}
