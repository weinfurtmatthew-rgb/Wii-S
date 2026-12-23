#version 300 es
// Launch sequence: a quad over the whole window, giving each fragment its position on the screen plane in dp.
uniform vec4 uRect; // the window's rectangle in world dp: x, y, width, height
in vec2 aPos;       // 0..1, top left to bottom right
out vec2 vPos;

void main() {
    vPos = uRect.xy + aPos * uRect.zw;
    gl_Position = vec4(aPos.x * 2.0 - 1.0, 1.0 - aPos.y * 2.0, 0.0, 1.0);
}
