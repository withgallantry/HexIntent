float m_pow(float a, float b) {
    if (a > 0.0) {
        return pow(a, b);
    }
    if (a == 0.0) {
        return b > 0.0 ? 0.0 : (b == 0.0 ? 1.0 : 1.0e30);
    }
    if (fract(b) != 0.0) {
        return 1.0e30;
    }
    float r = pow(-a, b);
    return mod(b, 2.0) == 1.0 ? -r : r;
}

vec3 eqAnimate(vec3 p, float st, int mode) {
    float bob = sin(st * 0.09) * 0.08;
    if (mode == 5) {
        return p;
    }
    if (mode == 2) {
        return p + vec3(0.0, bob, 0.0);
    }
    if (mode == 3) {
        return p * (1.0 + 0.18 * sin(st * 0.12));
    }
    if (mode == 4) {
        vec2 xz = p.xz + vec2(cos(st * 0.05), sin(st * 0.05)) * 0.08;
        float a = radians(st * 1.4);
        float c = cos(a);
        float s = sin(a);
        return vec3(xz.x * c - xz.y * s, p.y, xz.x * s + xz.y * c);
    }
    float a = radians(st * 1.9);
    float c = cos(a);
    float s = sin(a);
    vec3 r = vec3(p.x * c - p.z * s, p.y, p.x * s + p.z * c);
    if (mode == 1) {
        r.y += bob;
    }
    return r;
}
