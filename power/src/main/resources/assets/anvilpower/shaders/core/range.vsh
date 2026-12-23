#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>

uniform samplerBuffer Ranges;
layout(location = 0) out vec3 ray;
layout(location = 1) flat out int body;
layout(location = 2) flat out int front;
layout(location = 3) flat out vec3 rayOrigin;

void main() {
    // One quad per ray endpoint. Project the conservative power-cell proxy, not the full sphere.
    int count = int(texelFetch(Ranges, 0).w);
    body = 4 + 7 * (gl_InstanceIndex % count);
    front = gl_InstanceIndex / count;
    vec3 lo = texelFetch(Ranges, body + 5).xyz;
    vec3 hi = texelFetch(Ranges, body + 6).xyz;
    vec4 shape = texelFetch(Ranges, body);
    mat3 view = mat3(texelFetch(Ranges, 0).xyz, texelFetch(Ranges, 1).xyz, texelFetch(Ranges, 2).xyz);
    // Minecraft folds view bobbing (including translation) into ProjMat. The perspective
    // eye maps to (0, 0, z, 0), so column 2 of its inverse gives the homogeneous eye.
    mat4 unproject = inverse(ProjMat);
    vec3 eye = unproject[2].xyz / unproject[2].w;
    rayOrigin = transpose(view) * eye;
    if (shape.w > 0.0) {
        // An exit normal points away from the camera; an entry normal points towards it.
        // If only one cap can satisfy that inequality, omit the long empty space between caps.
        vec3 span = max(abs(lo - shape.xyz), abs(hi - shape.xyz));
        vec3 relativeCenter = shape.xyz - rayOrigin;
        vec3 weight = span * abs(relativeCenter);
        int axis = span.x > span.y ? 0 : 1;
        if (span.z > span[axis]) axis = 2;
        span[axis] = 0.0;
        weight[axis] = 0.0;
        float gap = sqrt(max(0.0, shape.w * shape.w - dot(span, span)));
        float bound = dot(weight, vec3(1.0)) + (front == 0 ? 1.0 : -1.0) * shape.w * shape.w;
        float along = relativeCenter[axis] * (front == 0 ? 1.0 : -1.0);
        if (gap > 0.0 && abs(along) * gap > bound + 0.01) {
            if (along > 0.0) lo[axis] = max(lo[axis], shape[axis] + gap - 0.001);
            else hi[axis] = min(hi[axis], shape[axis] - gap + 0.001);
        }
    }
    if (any(greaterThan(lo, hi))) {
        gl_Position = vec4(2, 2, 2, 1);
        return;
    }
    vec2 minimum = vec2(1.0);
    vec2 maximum = vec2(-1.0);
    for (int i = 0; i < 8; i++) {
        vec3 p = mix(lo, hi, bvec3((i & 1) != 0, (i & 2) != 0, (i & 4) != 0));
        vec4 clip = ProjMat * vec4(view * p, 1.0);
        if (clip.w <= 0.001) {
            minimum = vec2(-1.0);
            maximum = vec2(1.0);
            break;
        }
        minimum = min(minimum, clip.xy / clip.w);
        maximum = max(maximum, clip.xy / clip.w);
    }
    vec2 corners[6] = vec2[](vec2(0, 0), vec2(0, 1), vec2(1, 1), vec2(1, 1), vec2(1, 0), vec2(0, 0));
    vec2 xy = mix(max(minimum, vec2(-1.0)), min(maximum, vec2(1.0)), corners[gl_VertexIndex]);
    // Subtract the eye before interpolation. This also works when the far point is at infinity.
    vec4 point = unproject * vec4(xy, 0.0, 1.0);
    ray = transpose(view) * (point.xyz - eye * point.w);
    gl_Position = vec4(xy, 0.5, 1.0);
}
