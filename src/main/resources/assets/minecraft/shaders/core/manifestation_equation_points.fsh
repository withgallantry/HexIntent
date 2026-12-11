#version 150

in vec4 vertexColor;
in vec2 corner;
in vec2 spark;

uniform vec4 ColorModulator;

out vec4 fragColor;

void main() {
    float d2 = dot(corner, corner);
    if (d2 >= 1.0 || vertexColor.a <= 0.0) {
        discard;
    }
    float core = exp(-d2 * 24.0);
    float halo = exp(-d2 * 4.5) * (1.0 - d2);
    float a = core * (0.7 + 0.3 * spark.y) + halo * 0.3 * (0.75 + 0.25 * spark.x);
    vec3 c = mix(vertexColor.rgb, vec3(1.0), core * 0.4);
    fragColor = vec4(c, a * vertexColor.a) * ColorModulator;
}
