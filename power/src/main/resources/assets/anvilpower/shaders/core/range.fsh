#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:oit.glsl>

uniform samplerBuffer Ranges;
layout(location = 0) in vec3 ray;
layout(location = 1) flat in int body;
layout(location = 2) flat in int front;
layout(location = 3) flat in vec3 rayOrigin;
layout(location = 4) flat in vec3 cameraOffset;
#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

mat3 axes(int i) {
    return mat3(texelFetch(Ranges, i + 2).xyz, texelFetch(Ranges, i + 3).xyz, texelFetch(Ranges, i + 4).xyz);
}

float largest(vec3 p) { return max(max(p.x, p.y), p.z); }
float smallest(vec3 p) { return min(min(p.x, p.y), p.z); }

// Locate the two true intersections, including the exit when the camera is inside.
float hit(vec3 dir, vec4 shape, vec3 halfSize) {
    if (shape.w > 0.0) {
        float t = dot(shape.xyz, dir);
        vec3 radial = shape.xyz - t * dir;
        float det = shape.w * shape.w - dot(radial, radial);
        if (det < 0.0) discard;
        return t + (front == 0 ? sqrt(det) : -sqrt(det));
    }
    mat3 local = transpose(axes(body));
    vec3 c = local * shape.xyz;
    vec3 d = local * dir;
    d = mix(d, vec3(1e-12), lessThan(abs(d), vec3(1e-12)));
    vec3 a = (c - halfSize) / d;
    vec3 b = (c + halfSize) / d;
    float nearT = largest(min(a, b));
    float farT = smallest(max(a, b));
    if (nearT > farT) discard;
    return front == 0 ? farT : nearT;
}

float boxEdge(vec3 delta) {
    vec3 edge = abs(delta);
    return min(max(edge.x, edge.y), max(min(edge.x, edge.y), edge.z));
}

// World-space width of the exposed parallels, meridians and actual box edges.
float gridDistance(vec3 v, vec4 shape, vec3 halfSize) {
    if (shape.w > 0.0) {
        float parallel = min(abs(v.y), abs(abs(v.y) - shape.w * 0.70710678) * 1.41421356);
        float meridian = min(min(abs(v.x), abs(v.z)), abs(abs(v.x) - abs(v.z)) * 0.70710678);
        return min(parallel, meridian);
    }
    return boxEdge(abs(transpose(axes(body)) * v) - halfSize);
}

// Walk either a compact list of leaf addresses or the full stackless per-grid BVH.
float exposed(vec3 p, vec3 normal, float pixel, int cursor, int end, bool indirect, vec3 camera, bool sharedFace, inout float line) {
    float rim = 1e10;
    float side = 0.0;
    while (cursor < end) {
        int node = indirect ? int(texelFetch(Ranges, cursor).x) : cursor;
        vec4 low = texelFetch(Ranges, node);
        vec3 high = texelFetch(Ranges, node + 1).xyz;
        low.xyz -= camera;
        high -= camera;
        int tag = int(low.w);
        cursor += indirect ? 1 : 2;
        if (any(lessThan(p, low.xyz - pixel)) || any(greaterThan(p, high + pixel))) {
            if (tag > 0) cursor = tag;
            continue;
        }
        if (tag >= 0 || -tag == body) continue;
        int other = -tag;
        vec4 s = texelFetch(Ranges, other);
        vec3 v = p - (s.xyz - camera);
        float dist;
        vec3 n;
        vec3 delta;
        if (s.w > 0.0) {
            float len = length(v);
            dist = len - s.w;
            n = v / max(len, 1e-7);
        } else {
            mat3 basis = axes(other);
            vec3 local = transpose(basis) * v;
            delta = abs(local) - texelFetch(Ranges, other + 1).xyz;
            dist = largest(delta);
            n = basis * (step(vec3(dist), delta) * sign(local));
        }
        if (dist < -0.00005) return -1.0;
        float cosine = dot(n, normal);
        if (sharedFace) {
            if (abs(dist) <= 0.00005 && abs(cosine) > 0.99999) {
                // 两个供电盒的反向贴面藏在并集内部，应保留此处的传电边界。
                if (side * cosine < 0.0) return -1.0;
                side = sign(cosine);
                rim = 0.0;
            }
            continue;
        }
        if (abs(dist) <= 0.00005) {
            if (cosine < -0.99999 || (cosine > 0.99999 && other < body)) return -1.0;
            // 同向共面区域只有同时接近两张盒面的边沿才是外棱，不能画出盒子之间的平接缝。
            if (cosine > 0.99999 && s.w < 0.0) line = max(line, boxEdge(delta));
        }
        if (abs(cosine) < 0.99999) rim = min(rim, abs(dist) * inversesqrt(max(1e-6, 1.0 - cosine * cosine)));
    }
    return rim;
}

// Distinct sphere centers only. Coplanar tie-breaking uses the original leaf instead.
float sphereRim(vec3 p, vec3 normal, int first, int end, vec3 camera) {
    float rim = 1e10;
    for (int i = first; i < end; i++) {
        vec4 s = texelFetch(Ranges, i);
        vec3 diff = p - (s.xyz - camera);
        float len = length(diff);
        float dist = len - s.w;
        if (dist < -0.00005) return -1.0;
        float cosine = dot(diff, normal) / max(len, 1e-7);
        if (abs(cosine) < 0.99999) rim = min(rim, abs(dist) * inversesqrt(max(1e-6, 1.0 - cosine * cosine)));
    }
    return rim;
}

void main() {
    vec3 camera = cameraOffset;
    vec4 shape = texelFetch(Ranges, body);
    shape.xyz -= camera;
    vec4 meta = texelFetch(Ranges, body + 1);
    vec3 dir = normalize(ray);
    // Intersect in eye-relative space, then return to the camera-relative BVH and stripe field.
    float distanceToHit = hit(dir, vec4(shape.xyz - rayOrigin, shape.w), meta.xyz);
    if (distanceToHit <= 0.0) discard;
    vec3 p = rayOrigin + dir * distanceToHit;
    vec4 low = texelFetch(Ranges, body + 5);
    vec4 high = texelFetch(Ranges, body + 6);
    low.xyz -= camera;
    high.xyz -= camera;
    if (any(lessThan(p, low.xyz - 0.0002)) || any(greaterThan(p, high.xyz + 0.0002))) discard;
    mat3 view = mat3(texelFetch(Ranges, 0).xyz, texelFetch(Ranges, 1).xyz, texelFetch(Ranges, 2).xyz);
    vec4 clip = ProjMat * vec4(view * p, 1.0);
    float depth = clip.z / clip.w;
    #ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    depth = 0.5 * depth + 0.5;
    #endif
    if (depth < 0.0 || depth > 1.0) discard;
    gl_FragDepth = depth;
    vec3 v = p - shape.xyz;
    vec3 normal = normalize(v);
    if (shape.w < 0.0) {
        mat3 basis = axes(body);
        vec3 local = transpose(basis) * v;
        vec3 delta = abs(local) - meta.xyz;
        normal = basis * (step(vec3(largest(delta)), delta) * sign(local));
    }
    float pixel = max(0.0001, 2.0 * clip.w / (ScreenSize.y * abs(ProjMat[1][1])));
    int first = int(texelFetch(Ranges, body + 2).w);
    bool transmission = low.w < 0.0;
    int root = int(abs(low.w));
    float line = gridDistance(v, shape, meta.xyz);
    float rim;
    if (first > 0 && pixel < 1.0) {
        int split = int(texelFetch(Ranges, body + 3).w);
        int end = int(texelFetch(Ranges, body + 4).w);
        rim = sphereRim(p, normal, first, split, camera);
        if (split < end && rim >= 0.0) rim = min(rim, exposed(p, normal, pixel * 1.35, split, end, true, camera, false, line));
    } else {
        rim = exposed(p, normal, pixel * 1.35, root, int(high.w), false, camera, false, line);
    }
    if (rim < 0.0) discard;
    if (transmission) {
        // 两棵树只在共面处比较。供电边界即使位于传电区内部也必须保留。
        int supplyRoot = int(texelFetch(Ranges, root + 1).w);
        if (supplyRoot > 0 && exposed(p, normal, 0.0002, supplyRoot, root, false, camera, true, line) == 0.0) discard;
    }
    float fill = transmission ? 0.0471 : 0.1255;
    #ifdef OIT_DEPTH_BOUNDS
    executeAlphaOnlyPhase(depth, fill);
    #else
    line = min(line, rim);
    float wire = 1.0 - smoothstep(0.4 * pixel, 1.35 * pixel, line);
    float phase = texelFetch(Ranges, 3).w;
    float u = 0.65 * (p.x + p.y + p.z) + phase;
    float smoothWidth = min(0.25, pixel * 0.45);
    float stripe = 1.0 - smoothstep(0.15 - smoothWidth, 0.15 + smoothWidth, abs(fract(u) - 0.5));
    if (transmission) stripe = 0.0;
    float alpha = fill + (1.0 - fill) * stripe * 0.3451;
    float opacity = mix(alpha, transmission ? 0.4471 : 0.8157, wire);
    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(depth, opacity);
    #else
    int rgb = int(abs(meta.w)) - 1;
    vec3 tint = vec3((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255) / 255.0;
    vec3 band = meta.w < 0.0 ? vec3(1.0, 0.1255, 0.1255) : tint;
    vec3 face = mix(tint, band, stripe * 0.3451 / alpha);
    vec4 color = vec4(mix(face, tint, wire), opacity);
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color, depth);
    #endif
    fragColor = color;
    #endif
    #endif
}
