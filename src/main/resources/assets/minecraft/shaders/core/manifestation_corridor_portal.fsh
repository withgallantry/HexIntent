#version 150

#moj_import <fog.glsl>

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

uniform vec4 PortalSize;
uniform vec4 PortalAnim;
uniform vec4 PortalTint;
uniform vec4 PortalAccent;

in vec3 localPos;
in vec3 camLocal;
in float vertexDistance;

out vec4 fragColor;

#define TEXELS 16.0
#define ROAD_LEN 64.0
#define DDA_STEPS 48
#define RUBBLE_SLICES 8
#define NO_HIT 1.0e9

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

float noise1(float x, float salt) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash12(vec2(i, salt)), hash12(vec2(i + 1.0, salt)), f);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float lightLevel(float l) {
    return floor(clamp(l, 0.0, 1.0) * 15.0 + 0.5) / 15.0;
}

bool isThreshold() {
    return PortalSize.w > 0.5;
}

float aperture(vec2 c, vec2 q, float ticks, float open, float seed, out float seamDist) {
    vec2 halfSize = PortalSize.xy;
    seamDist = 1.0e3;

    if (isThreshold()) {
        float frameDist = min(halfSize.x - abs(c.x), halfSize.y - abs(c.y)) * TEXELS;
        if (open < 0.999) {
            float rowJag = (hash12(vec2(q.y, seed)) - 0.5) * 3.0
                + (noise1(q.y * 0.23 + seed, 3.0) - 0.5) * 5.0;
            float crumble = (hash12(q + seed) - 0.5) * 2.0;
            seamDist = (halfSize.x * open - abs(c.x)) * TEXELS + (rowJag + crumble) * (1.0 - open);
            return min(frameDist, seamDist);
        }
        return frameDist;
    }

    float t = ticks * 0.042;
    float scale = max(halfSize.y, 0.1);
    float hh = halfSize.y * (0.3 + 0.7 * open);
    float hw = halfSize.x * open;
    float ny = c.y / max(hh, 1.0e-4);
    float body = sqrt(max(1.0 - ny * ny, 0.0));

    float a = sin(ny * 21.0 + t * 2.6);
    float b = sin(ny * 43.0 - t * 1.9);
    float n = clamp(a * 0.5 + b * 0.32 + 0.18 * (hash12(vec2(q.y, floor(t * 1.5) + seed)) * 2.0 - 1.0), -1.0, 1.0);
    float jag = (0.038 + 0.034 * abs(ny)) * scale * open * (0.55 + n) * smoothstep(1.0, 0.8, abs(ny));
    float wobble = 0.03 * scale * open * max(1.0 - ny * ny, 0.0)
        * (sin(t * 2.9 + ny * 7.4) + 0.55 * sin(t * 5.6 - ny * 12.0));

    float width = hw * body + jag;
    float d = (width - abs(c.x - wobble)) * TEXELS;
    return min(d, (hh - abs(c.y)) * TEXELS);
}

float roadDecay(vec2 cell, vec4 shape, vec4 decay) {
    return clamp(decay.x + max(cell.y - shape.w, 0.0) * decay.y, 0.0, 1.0);
}

bool roadBlock(vec2 cell, vec4 shape, vec4 decay, float salt) {
    if (cell.y < shape.y || cell.y > shape.z) {
        return false;
    }
    if (decay.w > 0.0 && cell.y >= decay.z && cell.y < decay.z + decay.w) {
        return hash13(vec3(cell, salt + 5.0)) < 0.12 && abs(cell.x) < shape.x;
    }
    float centre = abs(cell.x);
    float h = hash13(vec3(cell, salt));
    float d = roadDecay(cell, shape, decay);
    if (centre < shape.x) {
        return cell.y < shape.w || h > 0.02 + 0.2 * d;
    }
    if (centre < shape.x + 1.0) {
        return cell.y < 1.0 || h < 0.62 - 0.5 * d;
    }
    if (centre < shape.x + 2.0) {
        return cell.y >= shape.w && h < 0.12 * (1.0 - d);
    }
    return false;
}

float traceRoad(vec3 ro, vec3 rd, vec4 shape, vec4 decay, float salt, float tLimit, out vec3 nHit, out vec2 cellHit) {
    nHit = vec3(0.0, 1.0, 0.0);
    cellHit = vec2(0.0);
    float tA;
    float tB;
    if (abs(rd.y) < 1.0e-6) {
        if (ro.y > 0.0 || ro.y < -1.0) {
            return NO_HIT;
        }
        tA = 0.0;
        tB = tLimit;
    } else {
        float t0 = -ro.y / rd.y;
        float t1 = (-1.0 - ro.y) / rd.y;
        tA = max(min(t0, t1), 0.0);
        tB = min(max(t0, t1), tLimit);
    }
    if (tB <= tA) {
        return NO_HIT;
    }

    vec3 p = ro + rd * (tA + 1.0e-4);
    vec2 cell = floor(p.xz);
    vec2 dir = rd.xz;
    vec2 stp = vec2(dir.x >= 0.0 ? 1.0 : -1.0, dir.y >= 0.0 ? 1.0 : -1.0);
    vec2 inv = 1.0 / max(abs(dir), vec2(1.0e-6));
    vec2 tNext = tA + ((cell + max(stp, vec2(0.0))) - p.xz) * stp * inv;
    float t = tA;
    int axis = -1;

    for (int i = 0; i < DDA_STEPS; i++) {
        if (roadBlock(cell, shape, decay, salt)) {
            cellHit = cell;
            if (axis < 0) {
                nHit = vec3(0.0, rd.y < 0.0 ? 1.0 : -1.0, 0.0);
            } else if (axis == 0) {
                nHit = vec3(-stp.x, 0.0, 0.0);
            } else {
                nHit = vec3(0.0, 0.0, -stp.y);
            }
            return t;
        }
        if (tNext.x < tNext.y) {
            t = tNext.x;
            tNext.x += inv.x;
            cell.x += stp.x;
            axis = 0;
        } else {
            t = tNext.y;
            tNext.y += inv.y;
            cell.y += stp.y;
            axis = 1;
        }
        if (t > tB || (stp.y > 0.0 && cell.y > shape.z) || (stp.y < 0.0 && cell.y < shape.y)) {
            return NO_HIT;
        }
    }
    return NO_HIT;
}

float magicAlive(vec2 cell, float salt, float decay, float ticks) {
    float h = hash13(vec3(cell, salt + 91.0));
    if (h < 0.4 + 0.45 * decay) {
        return 0.0;
    }
    float breath = 0.45 + 0.55 * noise1(ticks * 0.035 + h * 37.0, 4.0);
    float sputter = step(0.3, noise1(ticks * 0.22 + h * 53.0, 8.0));
    return breath * mix(0.15, 1.0, sputter);
}

vec3 roadSurface(vec3 p, vec3 n, vec2 cell, vec4 shape, vec4 decay, float salt, float ticks, out float glow) {
    glow = 0.0;
    float d = roadDecay(cell, shape, decay);
    float alive = magicAlive(cell, salt, d, ticks);

    if (n.y > 0.5) {
        vec2 tq = floor(p.xz * TEXELS);
        vec2 local = tq - cell * TEXELS;
        vec2 slab = floor(local / 8.0);
        float slabHash = hash13(vec3(cell * 2.0 + slab, salt + 17.0));
        float speck = hash13(vec3(tq, salt + 3.0));
        vec3 col = mix(vec3(0.2, 0.195, 0.2), vec3(0.3, 0.29, 0.285), slabHash);
        col *= 0.84 + 0.24 * speck;
        if (speck > 0.955 - 0.05 * d) {
            col *= 0.55;
        }

        vec2 seam = mod(local, 8.0);
        bool mortar = seam.x < 0.5 || seam.y < 0.5;
        if (mortar) {
            col = vec3(0.09, 0.09, 0.095);
        }

        float crackHash = hash13(vec3(cell, salt + 29.0));
        if (crackHash < 0.35 + 0.5 * d) {
            float lane = 3.0 + floor(crackHash * 10.0);
            float wander = floor((noise1(local.y * 0.35 + crackHash * 20.0, 6.0) - 0.5) * 7.0);
            if (abs(local.x - lane - wander) < 0.5) {
                col = vec3(0.07, 0.07, 0.08);
                glow = max(glow, alive);
            }
        }

        float chipX0 = roadBlock(cell - vec2(1.0, 0.0), shape, decay, salt) ? 0.0 : 1.0 + floor(hash12(vec2(local.y, cell.x * 7.0 + cell.y)) * 3.0);
        float chipX1 = roadBlock(cell + vec2(1.0, 0.0), shape, decay, salt) ? 0.0 : 1.0 + floor(hash12(vec2(local.y, cell.x * 5.0 - cell.y)) * 3.0);
        float chipZ1 = roadBlock(cell + vec2(0.0, 1.0), shape, decay, salt) ? 0.0 : 1.0 + floor(hash12(vec2(local.x, cell.y * 3.0 + cell.x)) * 3.0);
        if (local.x < chipX0 || 15.0 - local.x < chipX1 || 15.0 - local.y < chipZ1) {
            col = vec3(0.11, 0.105, 0.11) * (0.8 + 0.3 * speck);
            glow = 0.0;
        } else if ((chipX0 > 0.0 && local.x < chipX0 + 1.0) || (chipX1 > 0.0 && 14.0 - local.x < chipX1)) {
            glow = max(glow, alive * 0.8);
        }
        return col;
    }

    vec2 uv = abs(n.x) > 0.5 ? vec2(p.z, p.y) : vec2(p.x, p.y);
    vec2 tq = floor(uv * TEXELS);
    float speck = hash13(vec3(tq, salt + 41.0));
    if (n.y < -0.5) {
        vec2 tb = floor(p.xz * TEXELS);
        return vec3(0.1, 0.1, 0.11) * (0.8 + 0.3 * hash13(vec3(tb, salt + 43.0)));
    }
    if (abs(n.x) > 0.5 && p.y > -1.0 / TEXELS) {
        float run = hash12(vec2(floor(p.z), cell.x + salt));
        glow = run > 0.25 ? alive * 1.2 : 0.0;
        return vec3(0.1, 0.1, 0.105);
    }
    float layer = floor(-tq.y / 4.0);
    vec3 col = vec3(0.15, 0.15, 0.16) * (0.85 + 0.12 * hash12(vec2(layer, salt)) + 0.15 * speck);
    if (mod(-tq.y, 4.0) < 0.5) {
        col *= 0.7;
    }
    return col;
}

float portalLight(vec3 wp, float open, float ticks) {
    vec3 src = vec3(0.0, PortalSize.y * 0.2, -0.6);
    vec3 dv = wp - src;
    float gutter = 0.78 + 0.22 * noise1(ticks * 0.08, 21.0);
    return (0.95 / (1.0 + 0.1 * dot(dv, dv))) * open * gutter + 0.035;
}

float heartbeat(float ticks) {
    float ph = fract(ticks / 44.0);
    float first = exp(-pow((ph - 0.05) / 0.035, 2.0));
    float second = 0.6 * exp(-pow((ph - 0.2) / 0.04, 2.0));
    return first + second;
}

float faceShade(vec3 n) {
    if (n.y > 0.5) {
        return 1.0;
    }
    if (n.y < -0.5) {
        return 0.5;
    }
    return abs(n.z) > 0.5 ? 0.8 : 0.6;
}

vec3 shadeHit(vec3 wp, vec3 pRoad, vec3 nRoad, vec3 nWorld, vec2 cell, vec4 shape, vec4 decay, float salt,
              float ticks, float open) {
    float glow;
    vec3 albedo = roadSurface(pRoad, nRoad, cell, shape, decay, salt, ticks, glow);

    vec3 snapped = (floor(wp * TEXELS) + 0.5) / TEXELS;
    snapped = mix(snapped, wp, abs(nWorld));
    float drift = noise2(snapped.xz * 0.2 + vec2(ticks * 0.006, -ticks * 0.004) + salt);
    float shadow = smoothstep(0.4, 0.75, drift);
    float light = portalLight(snapped, open, ticks) * (1.0 - 0.6 * shadow);
    float level = lightLevel(light * faceShade(nWorld));
    vec3 lit = albedo * level * vec3(0.86, 0.9, 1.0) * 1.8;

    vec3 ember = vec3(0.62, 0.07, 0.035);
    float pulse = 0.18 + 0.9 * heartbeat(ticks);
    float distanceFade = exp(-wp.z * 0.012);
    return lit + ember * glow * pulse * distanceFade * open;
}

vec4 rubble(vec3 ro, vec3 rd, float tSolid, float roadTop, float core, float ticks, float seed, float open) {
    for (int i = 0; i < RUBBLE_SLICES; i++) {
        float z = 1.5 + float(i) * 2.25;
        float tz = z / rd.z;
        if (tz >= tSolid) {
            break;
        }
        vec2 pp = ro.xy + rd.xy * tz;
        float cx = floor(pp.x + 0.5);
        float centre = abs(cx);
        if (centre < core || centre > core + 2.0) {
            continue;
        }
        float h = hash13(vec3(cx, float(i), seed + 61.0));
        if (h > 0.45) {
            continue;
        }
        float fall = fract(ticks * 0.0035 * (0.6 + h) + h * 7.0);
        float size = (1.0 + floor(hash12(vec2(cx, h * 31.0)) * 2.5)) / TEXELS;
        vec2 piece = vec2(cx - 0.3 + 0.6 * hash12(vec2(h, cx)), roadTop - 0.2 - fall * fall * 16.0);
        vec2 dd = abs(pp - piece);
        if (dd.x < size && dd.y < size) {
            vec3 wp = vec3(piece, z);
            float level = lightLevel(portalLight(wp, open, ticks));
            vec3 col = vec3(0.3, 0.3, 0.31) * level * 1.6 * (0.8 + 0.4 * h);
            return vec4(col, 1.0 - smoothstep(0.75, 1.0, fall));
        }
    }
    return vec4(0.0);
}

vec3 voidColour(vec3 rd, float ticks) {
    vec2 a = rd.xy / rd.z;
    float wind = noise2(vec2(a.x * 3.0 - ticks * 0.004, a.y * 7.0 + a.x * 1.5));
    wind = wind * noise2(vec2(a.x * 1.3 + ticks * 0.0025, a.y * 2.2) + 9.0);
    return vec3(0.004, 0.004, 0.005) + vec3(0.016, 0.014, 0.016) * wind;
}

vec3 waysView(vec3 ro, vec3 rd, float ticks, float seed, float open) {
    float roadTop = -PortalSize.y;
    float core = 1.0;

    vec4 mainShape = vec4(core, 0.0, ROAD_LEN, 3.0);
    vec4 mainDecay = vec4(0.0, 0.025, 0.0, 0.0);
    vec3 ro0 = ro - vec3(-0.5, roadTop, 0.0);

    float belowZ = 13.0 + floor(hash12(vec2(seed, 1.0)) * 6.0);
    float belowY = roadTop - 5.0 - floor(hash12(vec2(seed, 2.0)) * 3.0);
    vec4 belowShape = vec4(1.0, -48.0, 48.0, -1.0e4);
    vec4 belowDecay = vec4(0.45, 0.0, -3.0 + floor(hash12(vec2(seed, 3.0)) * 8.0), 3.0);
    vec3 ro1 = vec3(ro.z - belowZ + 0.5, ro.y - belowY, ro.x);
    vec3 rd1 = vec3(rd.z, rd.y, rd.x);

    float aboveZ = 27.0 + floor(hash12(vec2(seed, 4.0)) * 8.0);
    float aboveY = roadTop + 8.0 + floor(hash12(vec2(seed, 5.0)) * 4.0);
    vec4 aboveShape = vec4(1.0, -48.0, 48.0, -1.0e4);
    vec4 aboveDecay = vec4(0.55, 0.0, -9.0 + floor(hash12(vec2(seed, 6.0)) * 6.0), 4.0);
    vec3 ro2 = vec3(ro.z - aboveZ + 0.5, ro.y - aboveY, -ro.x);
    vec3 rd2 = vec3(rd.z, rd.y, -rd.x);

    float tLimit = 90.0;
    vec3 n0;
    vec3 n1;
    vec3 n2;
    vec2 c0;
    vec2 c1;
    vec2 c2;
    float t0 = traceRoad(ro0, rd, mainShape, mainDecay, seed, tLimit, n0, c0);
    float t1 = traceRoad(ro1, rd1, belowShape, belowDecay, seed + 101.0, tLimit, n1, c1);
    float t2 = traceRoad(ro2, rd2, aboveShape, aboveDecay, seed + 202.0, tLimit, n2, c2);

    float tSolid = min(t0, min(t1, t2));
    vec3 col;
    if (tSolid >= NO_HIT) {
        col = voidColour(rd, ticks);
    } else {
        vec3 wp = ro + rd * tSolid;
        if (t0 <= t1 && t0 <= t2) {
            col = shadeHit(wp, ro0 + rd * t0, n0, n0, c0, mainShape, mainDecay, seed, ticks, open);
        } else if (t1 <= t2) {
            vec3 nw = vec3(n1.z, n1.y, n1.x);
            col = shadeHit(wp, ro1 + rd1 * t1, n1, nw, c1, belowShape, belowDecay, seed + 101.0, ticks, open);
        } else {
            vec3 nw = vec3(-n2.z, n2.y, n2.x);
            col = shadeHit(wp, ro2 + rd2 * t2, n2, nw, c2, aboveShape, aboveDecay, seed + 202.0, ticks, open);
        }
    }

    vec4 debris = rubble(ro, rd, tSolid, roadTop, core, ticks, seed, open);
    return mix(col, debris.rgb, debris.a);
}

#define TAU 6.28318530718
#define VORTEX_SPIN 0.0045
#define VORTEX_TWIST 0.07
#define VORTEX_POUR 0.05
#define VORTEX_GRAIN 0.4
#define SHADOW_NEAR 1.5
#define SHADOW_FAR 8.0

#define CHIP_PLANES 6
#define CHIP_LANES 24.0
#define CHIP_DENSITY 0.12
#define CHIP_CYCLE 0.012
#define CHIP_DEPTH 9.0
#define CHIP_PULL 0.55
#define CHIP_TURN 0.45

float wrapNoise(vec2 p, float period) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float x0 = mod(i.x, period);
    float x1 = mod(i.x + 1.0, period);
    float a = hash12(vec2(x0, i.y));
    float b = hash12(vec2(x1, i.y));
    float c = hash12(vec2(x0, i.y + 1.0));
    float d = hash12(vec2(x1, i.y + 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float smokeField(vec2 p, float period, float detail) {
    float sum = 0.0;
    float norm = 0.0;
    float amp = 1.0;
    for (int i = 0; i < 4; i++) {
        float w = amp * clamp(detail - float(i), 0.0, 1.0);
        sum += w * wrapNoise(p, period);
        norm += w;
        p = p * 2.0 + vec2(0.0, 17.31);
        period *= 2.0;
        amp *= 0.5;
    }
    return sum / norm;
}

float tubeExit(vec2 o, vec2 dv) {
    float a = max(dot(dv, dv), 1.0e-7);
    float b = dot(o, dv);
    float c = dot(o, o) - 1.0;
    return (-b + sqrt(max(b * b - a * c, 0.0))) / a;
}

vec4 rimChips(vec3 ro, vec3 rd, vec2 ell, float wallDepth, float ticks, float seed, vec3 hot, vec3 cool) {
    vec4 found = vec4(0.0);
    float nearest = 1.0e9;
    for (int i = 0; i < CHIP_PLANES; i++) {
        float clock = ticks * CHIP_CYCLE + float(i) / float(CHIP_PLANES) + fract(seed * 0.377);
        float age = fract(clock);
        float z = 0.03 + age * age * CHIP_DEPTH;
        if (z >= wallDepth || z >= nearest) {
            continue;
        }
        vec2 p = ro.xy + rd.xy * (z / rd.z);
        vec2 pn = p / ell;
        float pull = age * CHIP_PULL;
        float band = length(pn) + pull;
        if (band < 0.7 || band > 0.96) {
            continue;
        }

        float salt = seed + floor(clock) * 7.13 + float(i) * 19.0;
        float turn = age * age * CHIP_TURN;
        float s = (atan(pn.y, pn.x) / TAU + turn) * CHIP_LANES;
        float laneA = floor(s);
        float laneB = laneA + (fract(s) < 0.5 ? -1.0 : 1.0);
        for (int k = 0; k < 2; k++) {
            float laneIdx = k == 0 ? laneA : laneB;
            float lane = mod(laneIdx, CHIP_LANES);
            float h = hash12(vec2(lane, salt));
            if (h > CHIP_DENSITY) {
                continue;
            }
            float rc = 0.76 + 0.14 * hash12(vec2(lane + 3.1, salt)) - pull;
            float th = ((laneIdx + 0.25 + 0.5 * hash12(vec2(lane + 7.7, salt))) / CHIP_LANES - turn) * TAU;
            vec2 off = abs(p - ell * rc * vec2(cos(th), sin(th)));
            float halfSize = (h < CHIP_DENSITY * 0.35 ? 1.0 : 0.5) / TEXELS;
            if (max(off.x, off.y) <= halfSize) {
                float fade = smoothstep(0.0, 0.05, age) * (1.0 - smoothstep(0.45, 1.0, age));
                vec3 col = mix(hot, cool, smoothstep(0.03, 0.45, age)) * (1.0 - smoothstep(SHADOW_NEAR, SHADOW_FAR, z));
                found = vec4(col, 0.72 * fade);
                nearest = z;
            }
        }
    }
    return found;
}

vec3 vortexView(vec3 ro, vec3 rd, float ticks, float seed, float open, vec3 tint, vec3 accent, vec3 rimCol) {
    vec2 ell = PortalSize.xy * vec2(1.18, 1.08);
    vec2 o = ro.xy / ell;
    vec2 dv = rd.xy / ell;
    float t = tubeExit(o, dv);
    float depth = min(t * rd.z, 300.0);
    vec2 hit = o + dv * t;
    float ang = atan(hit.y, hit.x) / TAU + 0.5;

    float spin = ticks * VORTEX_SPIN + fract(seed * 0.618);
    float swirl = ang + spin + depth * VORTEX_TWIST;
    float pour = depth - ticks * VORTEX_POUR;
    float detail = max(4.0 - depth * 0.2, 1.0);

    float warp = wrapNoise(vec2(swirl * 4.0, pour * 0.3 + seed), 4.0) - 0.5;
    vec2 sp = vec2((swirl + warp * 0.16) * 5.0, pour * VORTEX_GRAIN);
    float n = smokeField(sp, 5.0, detail);
    float nBack = smokeField(sp + vec2(0.0, 0.3), 5.0, detail);

    float hue = wrapNoise(vec2(swirl * 3.0, pour * 0.2 + 40.0), 3.0);
    vec3 tone = mix(tint, mix(accent, tint.bgr, 0.35), smoothstep(0.35, 0.75, hue));
    float body = smoothstep(0.3, 0.78, n);
    float edge = clamp((n - nBack) * 4.0, 0.0, 1.0) * body;

    vec3 col = mix(vec3(0.004, 0.003, 0.007), tone * 0.13, body);
    col += tone * edge * 0.4;
    col += tint * exp(-depth * 0.7) * 0.12 * (0.3 + body);

    col *= 1.0 - smoothstep(SHADOW_NEAR, SHADOW_FAR, depth);

    vec4 chip = rimChips(ro, rd, ell, depth, ticks, seed, mix(rimCol, vec3(1.0), 0.55), tint * 0.4);
    col = mix(col, chip.rgb, chip.a);

    return col * open;
}

void main() {
    float ticks = PortalAnim.x;
    float open = clamp(PortalAnim.y, 0.0, 1.0);
    float reveal = clamp(PortalAnim.z, 0.0, 1.0);
    float seed = PortalAnim.w;
    vec3 tint = PortalTint.rgb;
    vec3 accent = PortalAccent.rgb;
    vec3 rimCol = mix(tint, vec3(1.0), 0.3);

    vec2 q = floor(localPos.xy * TEXELS);
    vec2 c = (q + 0.5) / TEXELS;
    float seam;
    float d = aperture(c, q, ticks, open, seed, seam);

    float gutter = 0.55 + 0.45 * noise1(ticks * 0.09 + seed, 12.0);
    float fray = step(0.18, hash12(q + floor(ticks / 5.0) * 2.71 + seed));

    if (d <= 0.0) {
        if (isThreshold()) {
            discard;
        }
        float out_ = -d;
        float halo = exp(-out_ / 1.8) * open * gutter;
        float spark = step(0.92, hash12(q + floor(ticks / 3.0) * 1.37)) * exp(-out_ / 3.0);
        float a = clamp(halo * 0.75 * fray + spark * 0.6 * open, 0.0, 1.0);
        a = floor(a * 8.0 + 0.5) / 8.0;
        if (a < 0.02) {
            discard;
        }
        vec3 col = mix(accent * 0.6, rimCol, clamp(halo + spark, 0.0, 1.0));
        fragColor = linear_fog(vec4(col, a) * ColorModulator, vertexDistance, FogStart, FogEnd, FogColor);
        return;
    }

    vec3 ro = vec3(localPos.xy, 0.0);
    vec3 rd = localPos - camLocal;
    rd.z = abs(rd.z);
    rd = normalize(rd);

    float rimWeight = exp(-d / 6.0);
    float ripple = sin(ticks * 0.09 + c.y * 4.0 + seed) + 0.6 * sin(ticks * 0.13 - c.x * 6.0 + seed * 0.5);
    rd.xy += rd.z * (0.03 * rimWeight + 0.002) * vec2(ripple, -0.5 * ripple);
    rd.z = max(rd.z, 1.0e-3);
    rd = normalize(rd);

    vec3 col = isThreshold() ? waysView(ro, rd, ticks, seed, open) : vortexView(ro, rd, ticks, seed, open, tint, accent, rimCol);

    float creep = noise2(c * 2.5 + vec2(ticks * 0.012, -ticks * 0.009) + seed);
    float bleed = exp(-d / (1.5 + 5.0 * creep));
    col = mix(col, vec3(0.0), clamp(bleed * 0.8, 0.0, 1.0));

    float sparkle = step(0.9, hash12(q + floor(ticks / 4.0) * 1.37));
    float rimCore = d < 1.0 ? 1.0 : 0.0;
    float rimSoft = exp(-(d - 0.5) / 2.0);
    float rimStrength = (isThreshold() ? reveal : open) * gutter;
    col += rimCol * (rimCore * 0.7 * fray + rimSoft * 0.22 + sparkle * rimSoft * 0.6) * rimStrength;
    if (!isThreshold()) {
        float hot = d < 1.0 ? 1.0 : (d < 2.0 ? 0.6 : 0.0);
        col = mix(col, mix(rimCol, vec3(1.0), 0.7 * hot), hot * fray * rimStrength);
    }

    if (seam < 3.0) {
        float burn = 1.0 - clamp(seam / 3.0, 0.0, 1.0);
        col += rimCol * burn * (0.9 + 0.6 * sparkle);
    }

    fragColor = linear_fog(vec4(col, 1.0) * ColorModulator, vertexDistance, FogStart, FogEnd, FogColor);
}
