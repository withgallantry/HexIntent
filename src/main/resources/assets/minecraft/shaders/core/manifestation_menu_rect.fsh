#version 150

in vec2 localPos;

uniform vec4 ColorModulator;

uniform vec4 Box;
uniform vec4 FillTop;
uniform vec4 FillBottom;
uniform vec4 BorderColor;
uniform vec4 GlowColor;
uniform vec4 Effects;
uniform vec4 Effects2;
uniform vec4 Effects3;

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

void main() {
    vec2 size = max(Box.xy, vec2(1.0));
    vec2 halfSize = size * 0.5;
    vec2 p = localPos - halfSize;
    float radius = min(Box.z, min(halfSize.x, halfSize.y));
    float d = roundBox(p, halfSize, radius);
    float px = max(fwidth(localPos.x), 1.0e-4);

    float time = Effects.x;
    float t = clamp(localPos.y / size.y, 0.0, 1.0);
    vec2 dir = vec2(p.x / halfSize.x, -p.y / halfSize.y);
    float ang = dot(dir, dir) > 1.0e-8 ? atan(dir.x, dir.y) : 0.0;

    float mask = 1.0;
    float u = clamp(localPos.x / size.x, 0.0, 1.0);
    if (Effects3.x > 0.0) {
        mask *= smoothstep(0.0, Effects3.x, u);
    }
    if (Effects3.z > 0.0) {
        mask *= smoothstep(0.0, Effects3.z, 1.0 - u);
    }
    if (Effects2.w >= 0.0) {
        mask *= clamp((Effects2.w - localPos.x) / px + 0.5, 0.0, 1.0);
    }

    float body = clamp(0.5 - d / px, 0.0, 1.0);

    float front = 0.0;
    float solid = 1.0;
    float dissolve = Effects3.w;
    if (dissolve > 0.0) {
        float n = valueNoise(localPos * 0.11) * 0.6 + valueNoise(localPos * 0.29 + 7.0) * 0.4;
        float v = n * 0.35 + length(p / halfSize) * 0.62;
        float threshold = (1.0 - dissolve) * 1.32 - 0.06;
        solid = clamp((threshold - v) / 0.03, 0.0, 1.0);
        front = clamp(1.0 - abs(v - threshold) / 0.045, 0.0, 1.0) * body;
    }
    vec4 fill = mix(FillTop, FillBottom, t);

    if (Effects.z > 0.0) {
        vec2 q = localPos * 0.035;
        float n = valueNoise(q + vec2(time * 0.07, -time * 0.05)) * 0.65
                + valueNoise(q * 2.3 + vec2(-time * 0.045, time * 0.06)) * 0.35;
        fill.rgb += GlowColor.rgb * (n - 0.4) * Effects.z;
    }

    if (Effects.w > 0.0) {
        fill.rgb += GlowColor.rgb * exp(min(d, 0.0) / 2.5) * Effects.w;
    }

    if (Effects2.x >= 0.0) {
        float s = (localPos.x + (size.y - localPos.y) * 0.9) / (size.x + size.y * 0.9);
        float band = 1.0 - smoothstep(0.0, 0.09, abs(s - Effects2.x));
        fill.rgb += BorderColor.rgb * band * 0.20;
    }

    float bw = Box.w;
    float border = 0.0;
    if (bw > 0.0) {
        border = clamp(0.5 - (abs(d + bw * 0.5) - bw * 0.5) / px, 0.0, 1.0);
    }

    float trace = Effects2.y;
    float traceHead = 0.0;
    if (trace < 1.0) {
        float along = abs(ang) / PI;
        border *= clamp((trace * 1.05 - along) * 14.0, 0.0, 1.0);
        traceHead = exp(-abs(trace * 1.05 - along) * 28.0) * step(along, trace * 1.05);
    }

    float glint = 0.0;
    if (Effects2.z > 0.0) {
        glint = pow(0.5 + 0.5 * cos(ang - time * 0.8), 22.0) * Effects2.z;
    }

    vec4 bc = BorderColor;
    float top = 1.0 - t;
    bc.rgb = mix(bc.rgb, vec3(1.0), clamp(top * top * Effects3.y * 0.4 + glint + traceHead * 0.6, 0.0, 1.0));
    bc.a = min(1.0, bc.a * mix(1.0 - Effects3.y * 0.45, 1.0, top) + glint + traceHead);

    float glow = 0.0;
    if (Effects.y > 0.0) {
        float k = clamp(1.0 - max(d, 0.0) / Effects.y, 0.0, 1.0);
        glow = k * k * GlowColor.a * min(trace, 1.0) * (1.0 - dissolve);
    }

    float fa = fill.a * body * mask * solid;
    vec3 col = fill.rgb * fa;
    float alpha = fa;

    float ba = bc.a * border * mask * solid;
    col = bc.rgb * ba + col * (1.0 - ba);
    alpha = ba + alpha * (1.0 - ba);

    float ga = glow * mask * (1.0 - alpha);
    col += GlowColor.rgb * ga;
    alpha += ga;

    if (front > 0.0) {
        float la = front * 0.6 * mask;
        vec3 frontColor = mix(GlowColor.rgb, vec3(1.0), 0.45);
        col = frontColor * la + col * (1.0 - la);
        alpha = la + alpha * (1.0 - la);
    }

    if (alpha <= 0.002) {
        discard;
    }
    fragColor = vec4(col / alpha, alpha) * ColorModulator;
}
