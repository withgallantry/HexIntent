#version 150

in vec2 localPos;

uniform vec4 ColorModulator;

uniform vec4 Ring;
uniform vec4 HoverA;
uniform vec4 HoverB;
uniform vec4 FillColor;
uniform vec4 HoverColor;
uniform vec4 BorderColor;
uniform vec4 GlowColor;
uniform vec4 Backdrop;
uniform vec4 Effects;

out vec4 fragColor;

const float TAU = 6.28318531;

vec4 over(vec4 top, vec4 under) {
    return top + under * (1.0 - top.a);
}

void main() {
    float px = max(fwidth(localPos.x), 1.0e-4);
    float r = length(localPos);
    float time = Effects.x;
    float intro = Effects.y;
    float count = max(Ring.z, 1.0);
    float sector = TAU / count;
    float inner = Ring.x;
    float baseOuter = Ring.y;

    float ang = r > 1.0e-4 ? atan(localPos.x, -localPos.y) : 0.0;
    if (ang < 0.0) {
        ang += TAU;
    }
    float idx = min(floor(ang / sector), count - 1.0);
    float local = ang - idx * sector;

    vec4 pick0 = vec4(equal(vec4(idx), vec4(0.0, 1.0, 2.0, 3.0)));
    vec4 pick1 = vec4(equal(vec4(idx), vec4(4.0, 5.0, 6.0, 7.0)));
    float hover = clamp(dot(HoverA, pick0) + dot(HoverB, pick1), 0.0, 1.0);

    float appear = clamp(intro * 1.7 - (idx / count) * 0.7, 0.0, 1.0);

    float outer = baseOuter + hover * Effects.z;
    float edgeDist = 1.0e4;
    if (count > 1.0) {
        edgeDist = r * sin(min(min(local, sector - local), 1.5707963));
    }
    float dRing = max(inner - r, r - outer);
    float dWedge = max(dRing, Ring.w * 0.5 - edgeDist);

    vec4 result = vec4(0.0);

    float backdrop = Backdrop.a * (1.0 - smoothstep(baseOuter - 6.0, baseOuter + 22.0, r)) * intro;
    result = over(vec4(Backdrop.rgb * backdrop, backdrop), result);

    float coreR = inner - 6.0;
    float coreBody = clamp(0.5 - (r - coreR) / px, 0.0, 1.0) * intro;
    float coreA = clamp(FillColor.a * 0.55 + 0.25, 0.0, 1.0) * coreBody;
    result = over(vec4(FillColor.rgb * 0.55 * coreA, coreA), result);
    float coreRim = clamp(0.5 - (abs(r - coreR) - 0.5) / px, 0.0, 1.0) * BorderColor.a * 0.45 * intro;
    result = over(vec4(BorderColor.rgb * coreRim, coreRim), result);

    float orbitR = baseOuter + 7.0;
    float orbitLine = clamp(0.5 - (abs(r - orbitR) - 0.5) / px, 0.0, 1.0);
    float glint = pow(0.5 + 0.5 * cos(ang - time * 0.7), 16.0);
    float orbit = orbitLine * (0.14 + glint * 0.45) * BorderColor.a * intro;
    vec3 orbitColor = mix(BorderColor.rgb, vec3(1.0), glint * 0.5);
    result = over(vec4(orbitColor * orbit, orbit), result);

    float g = clamp(1.0 - max(dWedge, 0.0) / 9.0, 0.0, 1.0);
    float glow = g * g * GlowColor.a * hover * appear;
    result = over(vec4(GlowColor.rgb * glow, glow), result);

    float body = clamp(0.5 - dWedge / px, 0.0, 1.0) * appear;
    float radial = clamp((r - inner) / max(outer - inner, 1.0), 0.0, 1.0);
    vec4 fill = mix(FillColor, HoverColor, hover);
    fill.rgb *= mix(0.80, 1.18, radial);
    float fa = fill.a * body;
    result = over(vec4(fill.rgb * fa, fa), result);

    float edge = clamp(0.5 - (abs(dWedge + 0.5) - 0.5) / px, 0.0, 1.0) * appear;
    float rim = smoothstep(outer - 3.0, outer, r);
    vec3 bc = mix(BorderColor.rgb, vec3(1.0), hover * 0.35 + rim * 0.15);
    float ba = edge * BorderColor.a * mix(0.45, 1.0, max(hover, rim * 0.6));
    result = over(vec4(bc * ba, ba), result);

    if (result.a <= 0.002) {
        discard;
    }
    fragColor = vec4(result.rgb / result.a, result.a) * ColorModulator;
}
