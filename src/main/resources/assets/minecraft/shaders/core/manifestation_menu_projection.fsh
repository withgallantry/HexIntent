#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec4 Projection;

in vec2 texCoord;

out vec4 fragColor;

const float PI = 3.14159265;

void main() {
    vec4 color = texture(Sampler0, texCoord);
    if (color.a < 0.002 && max(color.r, max(color.g, color.b)) < 0.002) {
        discard;
    }

    float time = Projection.x;
    float row = (1.0 - texCoord.y) * Projection.w;

    float rowsPerPixel = fwidth(row);
    float lineFade = clamp(1.6 - rowsPerPixel * 1.6, 0.0, 1.0);
    float lines = 0.5 + 0.5 * sin((row + time * 3.0) * PI);
    float scan = 1.0 - Projection.z * lineFade * lines;

    float sweepRow = fract(time * 0.16) * 1.4 - 0.2;
    float band = 1.0 - smoothstep(0.0, 0.07, abs((1.0 - texCoord.y) - sweepRow));

    float flicker = 1.0 - Projection.y * (0.5 + 0.5 * sin(time * 21.0) * sin(time * 6.7 + 1.3));

    vec4 lit = color * (scan * flicker);
    lit.rgb += color.rgb * band * 0.18;
    lit *= ColorModulator.a;
    lit.rgb *= ColorModulator.rgb;
    fragColor = lit;
}
