uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float FogStart;
uniform float FogEnd;

uniform vec4 EqFit;
uniform vec4 EqOrigin;
uniform vec4 EqAnim;
uniform vec4 EqParams;
uniform vec4 EqMotion;

out vec4 vertexColor;
out vec2 corner;
out vec2 spark;

void eqEmit(vec3 shape, vec3 color, vec2 packedUv) {
    float idx = floor((packedUv.x + 2.0) / 4.0);
    corner = vec2(packedUv.x - idx * 4.0, packedUv.y);

    bool skipped = mod(idx + EqParams.w, max(EqParams.z, 1.0)) >= 0.5;
    if (skipped || any(isnan(shape)) || any(isinf(shape)) || any(greaterThan(abs(shape), vec3(1.0e7)))) {
        vertexColor = vec4(0.0);
        spark = vec2(0.0);
        gl_Position = vec4(-4.0, -4.0, -4.0, 1.0);
        return;
    }

    float anim = EqAnim.x;
    vec3 p = eqAnimate((shape - EqFit.xyz) * EqFit.w, anim * EqAnim.y, int(EqAnim.z + 0.5));

    float len = length(p);
    if (len > 1.0e-3) {
        float drift = EqMotion.x * (0.45 + 0.55 * sin(anim * 0.08 + idx * 0.309));
        p += (p / len) * drift;
    }
    p.x += sin(anim * 0.11 + idx * 0.26) * EqMotion.y;
    p.z += cos(anim * 0.10 + idx * 0.28) * EqMotion.y;

    float shimmer = 0.65 + 0.35 * sin(anim * 0.23 + idx * 0.81);
    float twinkle = 0.55 + 0.45 * sin(anim * 0.34 + idx * 1.57);

    vec4 view = ModelViewMat * vec4(EqOrigin.xyz + p, 1.0);
    view.xy += corner * EqOrigin.w * (0.75 + 0.25 * shimmer);

    float fog = linear_fog_fade(length(view.xyz), FogStart, FogEnd);
    vertexColor = vec4(clamp(color, 0.0, 1.0), EqParams.x * fog);
    spark = vec2(shimmer, twinkle);
    gl_Position = ProjMat * view;
}
