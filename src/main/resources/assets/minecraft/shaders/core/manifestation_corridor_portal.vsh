#version 150

#moj_import <fog.glsl>

in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

uniform vec4 PortalSize;

out vec3 localPos;
out vec3 camLocal;
out float vertexDistance;

void main() {
    vec2 extent = PortalSize.xy + vec2(PortalSize.z);
    vec3 pos = vec3(Position.xy * extent, 0.0);

    localPos = pos;
    camLocal = (inverse(ModelViewMat) * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vertexDistance = fog_distance(ModelViewMat, pos, FogShape);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
}
