#version 300 es
// Launch sequence: lit meshes and the textured card. World units are dp (x right, y down, z toward the viewer).
uniform mat4 uVP;
uniform mat4 uModel;
uniform mat3 uNormalMat;
in vec3 aPos;
in vec3 aNormal;
in vec2 aUV;
in float aMat;
out vec3 vWorld;
out vec3 vNormal;
out vec2 vUV;
flat out int vMat;

void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNormal = uNormalMat * aNormal;
    vUV = aUV;
    vMat = int(aMat + 0.5);
    gl_Position = uVP * w;
}
