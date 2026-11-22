#version 150


in vec2 localPos;

uniform vec4 ColorModulator;

uniform vec4 Sigil;       
uniform vec4 SigilColor;  
uniform vec4 GlowColor;   

out vec4 fragColor;

const float PI = 3.14159265;
const float TAU = 6.28318531;

// Sine-free hash because some older drivers can't use sine
float hash1(float n) {
    n = fract(n * 0.1031);
    n *= n + 33.33;
    n *= n + n;
    return fract(n);
}

float ring(float r, float radius, float width, float px) {
    return clamp(0.5 - (abs(r - radius) - width * 0.5) / px, 0.0, 1.0);
}

float box(vec2 p, vec2 halfSize, float px) {
    vec2 q = abs(p) - halfSize;
    return clamp(0.5 - max(q.x, q.y) / px, 0.0, 1.0);
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

vec2 polar(float angle, float radius) {
    return radius * vec2(sin(angle), -cos(angle));
}


float motes(vec2 p, float colWidth, float speed, float span, float limit, float seed, float time, float px) {
    float col = floor(p.x / colWidth);
    float h = hash1(col * 1.7 + seed);
    if (h < 0.5) {
        return 0.0;
    }
    float rise = speed * (0.6 + 0.8 * hash1(col * 3.1 + seed + 1.0));
    float y = (0.5 - fract(hash1(col * 5.3 + seed + 2.0) + time * rise / span)) * span;
    float x = (col + 0.3 + 0.4 * hash1(col * 7.7 + seed + 4.0)) * colWidth + sin(time * 0.9 + h * 30.0);
    vec2 m = vec2(x, y);
    float d = length(p - m);
    float life = 1.0 - smoothstep(limit * 0.5, limit, length(m));
    float twinkle = 0.6 + 0.4 * sin(time * 3.0 + h * 40.0);
    float core = clamp(0.5 - (d - 0.6) / px, 0.0, 1.0);
    return (core * 0.9 + exp(-d * d * 0.6) * 0.35) * life * twinkle;
}

vec4 over(vec4 top, vec4 under) {
    return top + under * (1.0 - top.a);
}

void main() {
  
    float px = max(fwidth(localPos.x), 1.0e-4);

    float radius = Sigil.x;
    float time = Sigil.y;
    float appear = Sigil.z;
    vec2 p = localPos;
    float r = length(p);
    if (appear <= 0.001 || r > radius + 24.0) {
        discard;
    }

    float angS = r > 1.0e-4 ? atan(p.x, -p.y) : 0.0;  // 0 at the top, clockwise, -PI..PI
    float ang = angS < 0.0 ? angS + TAU : angS;

 
    float settle = (1.0 - appear) * (1.0 - appear);
    float spin = time * 0.05 + settle * 1.4;
    float R = radius * mix(0.9, 1.0, appear);
    float Ri = R * 0.8;

    float reveal = clamp((appear * 1.15 - abs(angS) / PI) * 8.0, 0.0, 1.0);

    float lines = 0.0;
    lines += ring(r, R, 1.0, px) * 0.8;
    lines += ring(r, R - 7.0, 1.0, px) * 0.45;
    lines += ring(r, Ri, 1.0, px) * 0.4;

    float bandMid = R - 3.5;
    if (abs(r - bandMid) < 3.5) {
        float cells = max(8.0, floor(TAU * bandMid / 8.0));
        float u = fract(ang / TAU + spin) * cells;
        float cell = floor(u);
        float h = hash1(cell + 3.0);
        vec2 q = vec2((u - cell - 0.5) * (TAU * bandMid / cells), r - bandMid);
        float glyph = 0.0;
        if (h > 0.72) {
            glyph = box(q, vec2(0.6, 2.4), px);
        } else if (h > 0.48) {
            float side = hash1(cell + 11.0) > 0.5 ? 1.2 : -1.2;
            glyph = box(q - vec2(0.0, side), vec2(0.6, 1.2), px);
        } else if (h > 0.3) {
            glyph = clamp(0.5 - (length(q) - 1.0) / px, 0.0, 1.0);
        } else if (h > 0.14) {
            glyph = box(q, vec2(2.2, 0.5), px);
        }
        lines += glyph * 0.85;
    }

    if (r < Ri && r > Ri - 6.0) {
        float u = fract(ang / TAU - spin * 0.7) * 72.0;
        float major = mod(floor(u), 6.0) < 0.5 ? 1.0 : 0.0;
        float across = abs(fract(u) - 0.5) * (TAU * r / 72.0);
        float len = mix(2.0, 5.0, major);
        float tick = clamp(0.5 - (across - 0.5) / px, 0.0, 1.0) * clamp((r - (Ri - len)) / px + 0.5, 0.0, 1.0);
        lines += tick * 0.5;
    }

    if (Sigil.w > 0.0) {
        float rot = -spin * 0.5 * TAU;
        vec2 a0 = polar(rot, Ri);
        vec2 a1 = polar(rot + PI / 3.0, Ri);
        vec2 a2 = polar(rot + 2.0 * PI / 3.0, Ri);
        vec2 a3 = polar(rot + PI, Ri);
        vec2 a4 = polar(rot + 4.0 * PI / 3.0, Ri);
        vec2 a5 = polar(rot + 5.0 * PI / 3.0, Ri);
        float d = min(min(segment(p, a0, a2), segment(p, a2, a4)), segment(p, a4, a0));
        d = min(d, min(min(segment(p, a1, a3), segment(p, a3, a5)), segment(p, a5, a1)));
        lines += clamp(0.5 - (d - 0.5) / px, 0.0, 1.0) * 0.35 * Sigil.w;
    }

    lines = clamp(lines, 0.0, 1.0) * reveal;

    float k = floor((ang / TAU + spin) * 6.0 + 0.5);
    vec2 bead = polar((k / 6.0 - spin) * TAU, R);
    float bd = length(p - bead);
    float beads = (clamp(0.5 - (bd - 2.0) / px, 0.0, 1.0) + exp(-bd * 0.45) * 0.45) * reveal;

    float halo = exp(-abs(r - R) / 5.0) * 0.18 * reveal + exp(-(r * r) / (R * R) * 2.5) * 0.12;

    float span = 2.0 * (radius + 24.0);
    float mote = motes(p, 11.0, 10.0, span, radius + 10.0, 0.0, time, px)
               + motes(p, 17.0, 6.0, span, radius + 10.0, 19.0, time, px) * 0.7;

    vec4 result = vec4(GlowColor.rgb, 1.0) * halo * GlowColor.a;
    float la = lines * SigilColor.a;
    result = over(vec4(SigilColor.rgb * la, la), result);
    vec3 bright = mix(SigilColor.rgb, vec3(1.0), 0.5);
    float ba = clamp(beads, 0.0, 1.0) * SigilColor.a;
    result = over(vec4(bright * ba, ba), result);
    float ma = clamp(mote, 0.0, 1.0) * GlowColor.a;
    result = over(vec4(mix(GlowColor.rgb, vec3(1.0), 0.5) * ma, ma), result);

    result *= appear;
    if (result.a <= 0.002) {
        discard;
    }
    fragColor = vec4(result.rgb / result.a, result.a) * ColorModulator;
}
