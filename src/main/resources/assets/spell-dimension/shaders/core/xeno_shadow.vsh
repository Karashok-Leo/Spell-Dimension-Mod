#version 150
uniform mat4 Clip;
uniform float BackPass;
uniform vec3 Camera;
uniform vec3 Wrist;
uniform float Time;
uniform float MaterialDepth;
in vec3 Position;
in vec4 Color;
in vec2 UV0;
out vec3 material;
out vec3 p;
out vec3 n;

void main() {
    material = vec3(UV0, (Color.a-.5)*MaterialDepth);
    n = Color.rgb * 2.0 - 1.0;
    vec3 q = Position - Wrist;
    float wave = sin(q.y*.19-Time*.54+sin(q.x*.16+Time*.31)) * cos(q.z*.21-q.x*.13+Time*.43);
    p = Position + n*wave*.057;
    gl_Position = Clip * vec4(p - Camera, 1.0);
    if (BackPass > .5) {
        gl_Position.z = -gl_Position.z;
    }
}
