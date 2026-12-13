uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

uniform vec4 EqView;
uniform vec4 EqFit;
uniform vec4 EqScreen;
uniform vec4 EqParams;

out vec4 vertexColor;
out vec2 corner;
out vec2 spark;

void eqEmit(vec3 world, vec3 color, vec2 packedUv) {
    float idx = floor((packedUv.x + 2.0) / 4.0);
    corner = vec2(packedUv.x - idx * 4.0, packedUv.y);

    if (any(isnan(world)) || any(isinf(world)) || any(greaterThan(abs(world), vec3(1.0e7)))) {
        vertexColor = vec4(0.0);
        spark = vec2(0.0);
        gl_Position = vec4(-4.0, -4.0, -4.0, 1.0);
        return;
    }

    float anim = EqScreen.z;
    vec3 p = (eqAnimate(world, anim * EqScreen.w, int(EqParams.x + 0.5)) - EqFit.xyz) * EqFit.w;

    float cy = cos(EqView.x);
    float sy = sin(EqView.x);
    float cp = cos(EqView.y);
    float sp = sin(EqView.y);
    float x1 = p.x * cy + p.z * sy;
    float z1 = -p.x * sy + p.z * cy;
    float y1 = p.y * cp - z1 * sp;
    float depth = p.y * sp + z1 * cp;

    float persp = 1.0 / clamp(1.0 - depth * 0.16, 0.6, 1.6);
    float near = clamp(depth * 0.5 + 0.5, 0.0, 1.0);

    float shimmer = 0.65 + 0.35 * sin(anim * 0.23 + idx * 0.81);
    float twinkle = 0.55 + 0.45 * sin(anim * 0.34 + idx * 1.57);

    vec2 screen = EqScreen.xy + vec2(x1, -y1) * EqView.z * persp;
    screen += vec2(sin(anim * 0.12 + idx * 0.27), cos(anim * 0.11 + idx * 0.29)) * 0.5;
    float size = EqView.w * (0.75 + 0.25 * shimmer) * mix(0.8, 1.2, near) * persp;

    vertexColor = vec4(clamp(color, 0.0, 1.0), EqParams.z * mix(0.45, 1.0, near));
    spark = vec2(shimmer, twinkle);
    gl_Position = ProjMat * ModelViewMat * vec4(screen + corner * size, 0.0, 1.0);
}
