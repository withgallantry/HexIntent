#version 150

in vec2 localPos;

uniform vec4 ColorModulator;

uniform vec4 Box;
uniform vec4 View;
uniform vec4 Center;
uniform vec4 BgInner;
uniform vec4 BgOuter;
uniform vec4 GridColor;
uniform vec4 GizmoA;
uniform vec4 GizmoB;

out vec4 fragColor;

const float PI = 3.14159265;

float roundBox(vec2 p, vec2 halfSize, float r) {
    vec2 q = abs(p) - halfSize + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float gridLine(float v) {
    float w = max(fwidth(v), 1.0e-4);
    return 1.0 - clamp(abs(fract(v - 0.5) - 0.5) / w - 0.5, 0.0, 1.0);
}

float segment(vec2 p, vec2 a, vec2 b, float width) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
    float d = length(pa - ba * h);
    return 1.0 - smoothstep(width * 0.5, width * 0.5 + 1.0, d);
}

void main() {
    vec2 size = max(Box.xy, vec2(1.0));
    vec2 halfSize = size * 0.5;
    float px = max(fwidth(localPos.x), 1.0e-4);
    float edge = roundBox(localPos - halfSize, halfSize, Box.z);
    float inside = clamp(0.5 - edge / px, 0.0, 1.0);
    if (inside <= 0.0) {
        discard;
    }
    float time = Box.w;

    vec2 q = localPos - Center.xy;
    float r = length(q) / max(size.x, size.y);
    vec3 col = mix(BgInner.rgb, BgOuter.rgb, smoothstep(0.0, 0.85, r));

    vec2 np = localPos * 0.012;
    float neb = valueNoise(np + vec2(time * 0.02, -time * 0.015)) * 0.6
              + valueNoise(np * 2.7 + vec2(-time * 0.03, time * 0.02)) * 0.4;
    col += GridColor.rgb * (neb - 0.45) * 0.08;

    vec2 cell = floor(localPos / 3.0);
    float h = hash(cell);
    float star = step(0.992, h) * (0.45 + 0.55 * sin(time * (1.0 + h * 3.0) + h * 80.0));
    col += vec3(0.85, 0.8, 1.0) * max(star, 0.0) * 0.35;

    float cy = cos(View.x);
    float sy = sin(View.x);
    float cp = cos(View.y);
    float sp = sin(View.y);
    if (abs(sp) > 0.03 && View.z > 0.0) {
        vec2 s = vec2(q.x, -q.y) / View.z;
        float z1 = (View.w * cp - s.y) / sp;
        float gx = s.x * cy - z1 * sy;
        float gz = s.x * sy + z1 * cy;
        float rad = length(vec2(gx, gz));
        float ang = atan(gz, gx);

        float rings = gridLine(rad * 2.0);
        float spokes = gridLine(ang / (PI / 6.0)) * smoothstep(0.08, 0.35, rad);
        float mainRing = 1.0 - smoothstep(0.0, max(fwidth(rad), 1.0e-4) * 1.5, abs(rad - 1.0));
        float fade = (1.0 - smoothstep(0.9, 2.4, rad)) * smoothstep(0.03, 0.3, abs(sp));
        float pulse = 0.85 + 0.15 * sin(time * 1.2 - rad * 3.0);
        col += GridColor.rgb * (rings * 0.45 + spokes * 0.22 + mainRing * 0.55 * pulse) * fade * GridColor.a * Center.z;
    }

    vec2 o = GizmoA.xy;
    col += vec3(1.0, 0.38, 0.42) * segment(localPos, o, GizmoA.zw, 1.4) * 0.9;
    col += vec3(0.45, 1.0, 0.55) * segment(localPos, o, GizmoB.xy, 1.4) * 0.9;
    col += vec3(0.45, 0.65, 1.0) * segment(localPos, o, GizmoB.zw, 1.4) * 0.9;

    float vignette = smoothstep(1.05, 0.35, length((localPos - halfSize) / halfSize) * 0.8);
    col *= mix(0.55, 1.0, vignette);

    fragColor = vec4(col, BgInner.a * inside) * ColorModulator;
}
