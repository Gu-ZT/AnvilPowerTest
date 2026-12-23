#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>

uniform samplerBuffer Ranges;
layout(location = 0) out vec3 ray;
layout(location = 1) flat out int body;
layout(location = 2) flat out int front;
layout(location = 3) flat out vec3 rayOrigin;
layout(location = 4) flat out vec3 cameraOffset;

// Support in the four screen directions (+X, +Y, -X, -Y). The component-wise
// maximum of two such rectangles encloses both without drawing any pixel twice.
const vec4 EMPTY = vec4(-1.0);

vec4 projectPatch(vec3 lo, vec3 hi, vec4 shape, mat3 view) {
    if (any(greaterThan(lo, hi))) return EMPTY;
    if (shape.w > 0.0) {
        // For v = hit - center, an exit needs dot(v, center - eye) + r^2 >= 0.
        // Bound that linear term on this cap's box. Entries need the opposite sign.
        float signOfHit = front == 0 ? 1.0 : -1.0;
        vec3 c = signOfHit * (shape.xyz - rayOrigin);
        vec3 support = max(c * (lo - shape.xyz), c * (hi - shape.xyz));
        if (dot(support, vec3(1.0)) + signOfHit * shape.w * shape.w < -0.01) return EMPTY;
    }

    vec4 ahead = EMPTY;
    vec4 behind = vec4(-2.0);
    bool visible = false;
    for (int i = 0; i < 8; i++) {
        vec3 p = mix(lo, hi, bvec3((i & 1) != 0, (i & 2) != 0, (i & 4) != 0));
        vec4 clip = ProjMat * vec4(view * p, 1.0);
        vec4 sides = vec4(clip.xy, -clip.xy);
        if (clip.w > 0.0) {
            ahead = max(ahead, sides / clip.w);
            visible = true;
        } else {
            // Pad outward at w = 0 rather than divide by zero.
            behind = max(behind, (sides + 0.00001) / max(-clip.w, 0.00001));
        }
    }
    if (!visible) return EMPTY;
    // A projected upper bound u holds on the entire convex proxy iff side <= u*w
    // at every corner. For w < 0 this is side / -w <= -u. Only a violating side
    // needs to extend to the viewport edge; a rear corner alone is not full screen.
    ahead = min(ahead, vec4(1.0));
    vec4 bounds = mix(ahead, vec4(1.0), greaterThanEqual(ahead + behind, vec4(-0.00001)));
    if (any(lessThanEqual(bounds.xy + bounds.zw, vec2(0.0)))) return EMPTY;
    return bounds;
}

vec4 projectRange(vec3 lo, vec3 hi, vec4 shape, mat3 view) {
    if (any(greaterThan(lo, hi))) return EMPTY;
    // Enclose the fragment shader's hit tolerance as well as the exact power cell.
    lo -= 0.001;
    hi += 0.001;
    if (shape.w > 0.0) {
        vec3 c = shape.xyz - rayOrigin;
        float r2 = shape.w * shape.w;
        if (front != 0 && dot(c, c) < r2 - 0.0001) return EMPTY;
        vec3 span = max(abs(lo - shape.xyz), abs(hi - shape.xyz));
        if (dot(span, span) < r2 - 0.0001) return EMPTY;
        int axis = span.x > span.y ? 0 : 1;
        if (span.z > span[axis]) axis = 2;
        span[axis] = 0.0;
        float gap = sqrt(max(0.0, r2 - dot(span, span))) - 0.001;
        if (gap > 0.0) {
            // The sphere cannot touch the slab between these caps. Test their
            // facing and projection separately, even for an eye inside the sphere.
            vec3 lower = hi;
            vec3 upper = lo;
            lower[axis] = min(hi[axis], shape[axis] - gap);
            upper[axis] = max(lo[axis], shape[axis] + gap);
            return max(projectPatch(lo, lower, shape, view), projectPatch(upper, hi, shape, view));
        }
    }
    return projectPatch(lo, hi, shape, view);
}

void main() {
    // One quad per ray endpoint. Project the conservative power-cell proxy, not the full sphere.
    int count = int(texelFetch(Ranges, 0).w);
    body = 4 + 7 * (gl_InstanceIndex % count);
    front = gl_InstanceIndex / count;
    vec3 camera = texelFetch(Ranges, 3).xyz;
    cameraOffset = camera;
    vec3 lo = texelFetch(Ranges, body + 5).xyz - camera;
    vec3 hi = texelFetch(Ranges, body + 6).xyz - camera;
    vec4 shape = texelFetch(Ranges, body);
    shape.xyz -= camera;
    mat3 view = mat3(texelFetch(Ranges, 0).xyz, texelFetch(Ranges, 1).xyz, texelFetch(Ranges, 2).xyz);
    // Minecraft folds view bobbing (including translation) into ProjMat. The perspective
    // eye maps to (0, 0, z, 0), so column 2 of its inverse gives the homogeneous eye.
    mat4 unproject = inverse(ProjMat);
    vec3 eye = unproject[2].xyz / unproject[2].w;
    rayOrigin = transpose(view) * eye;
    vec4 bounds = projectRange(lo, hi, shape, view);
    if (bounds == EMPTY) {
        gl_Position = vec4(2, 2, 2, 1);
        return;
    }
    vec2 corners[6] = vec2[](vec2(0, 0), vec2(0, 1), vec2(1, 1), vec2(1, 1), vec2(1, 0), vec2(0, 0));
    vec2 xy = mix(-bounds.zw, bounds.xy, corners[gl_VertexIndex]);
    // Subtract the eye before interpolation. This also works when the far point is at infinity.
    vec4 point = unproject * vec4(xy, 0.0, 1.0);
    ray = transpose(view) * (point.xyz - eye * point.w);
    gl_Position = vec4(xy, 0.5, 1.0);
}
