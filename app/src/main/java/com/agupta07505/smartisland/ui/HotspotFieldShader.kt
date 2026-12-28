package com.agupta07505.smartisland.ui

/**
 * The hotspot's radio field: an electromagnetic wave leaving the phone, seen in perspective. The electric part swings
 * up and down, the magnetic part swings towards and away from the viewer, over a noisy modulated carrier, with a few
 * tiny 0 and 1 carried along. It is a drawing of how such a signal looks, not a measurement of the antenna.
 *
 * uSrc = where the phone is, in pixels. All lengths are in units of the height, so any size works.
 */
internal object HotspotFieldShader {
    const val SRC = """
uniform float2 uRes;
uniform float2 uSrc;
uniform float uTime;
uniform float3 uTint;

const float K = 5.2;
const float W = 5.0;

float hash(float n) { return fract(sin(n * 91.3458) * 47453.5453); }

float vnoise(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash(i), hash(i + 1.0), f);
}

// thin bright core plus a soft halo
float glow(float d, float w) {
    float c = w / (abs(d) + w);
    return c * c;
}

float bitShape(float2 q, float one) {
    float zero = abs(length(q * float2(1.5, 1.0)) - 0.070);
    float bar = max(abs(q.x) - 0.002, abs(q.y) - 0.072);
    return mix(zero, bar, one);
}

half4 main(float2 frag) {
    float h = uRes.y;
    float2 p = (frag - uSrc) / h;
    float px = 1.0 / h;
    float len = max((uRes.x - uSrc.x) / h, 1.0);
    float x = p.x;
    float y = p.y;
    float t = uTime;
    float3 cold = float3(0.16, 0.78, 1.0);
    float3 col = float3(0.0);

    float out0 = smoothstep(0.18, 0.75, x);
    float far = clamp(x / len, 0.0, 1.0);
    float amp = 0.36 * out0 * (1.0 - 0.45 * far);

    // real carriers look like this: a fast sine whose envelope is the data
    float env = 0.25 + 0.75 * vnoise(x * 3.1 - t * 2.6);
    env *= 0.55 + 0.45 * vnoise(x * 9.0 - t * 7.5 + 40.0);
    float rf = sin(x * 46.0 - t * 21.0) * env * 0.44;
    float rfFill = smoothstep(env * 0.44 + 0.03, env * 0.44 - 0.05, abs(y));
    col += mix(uTint, cold, 0.6) * out0 * (0.11 * rfFill + 0.30 * glow(y - rf, 0.026));

    // wave fronts: shells opening from the phone, squeezed by the perspective
    for (int i = 0; i < 4; i++) {
        float ph = fract(t * 0.42 + float(i) * 0.25);
        float r = 0.30 + ph * len * 1.05;
        float d = length(float2(x, y * (1.0 + 1.1 * ph))) - r;
        float fade = (1.0 - ph) * (1.0 - ph) * smoothstep(0.0, 0.12, ph) * smoothstep(-0.05, 0.25, x);
        // lit on the leading edge, so the shell reads as a volume
        float lit = d < 0.0 ? exp(d * 9.0) : exp(-d * 60.0);
        col += mix(uTint, float3(1.0), 0.25) * fade * lit * 0.55;
    }

    // magnetic part: lies in the horizontal plane, drawn slanted. Solve for the point of the curve seen at this x.
    float s = x;
    for (int i = 0; i < 3; i++) {
        s = x - 0.62 * amp * sin(K * s - W * t);
    }
    float bw = sin(K * s - W * t);
    float by = 0.60 * amp * bw;
    float bNear = 0.55 + 0.45 * bw;
    float bIn = step(0.0, y * sign(by)) * step(abs(y), abs(by));
    col += cold * out0 * (0.20 * bIn * bNear + (0.45 + 0.75 * bNear) * glow(y - by, 0.026 + 0.020 * bNear));

    // electric part: upright, in front
    float ew = sin(K * x - W * t);
    float ey = amp * ew;
    float slope = amp * K * cos(K * x - W * t);
    float ed = (y - ey) / sqrt(1.0 + slope * slope);
    float eIn = step(0.0, y * sign(ey)) * step(abs(y), abs(ey));
    // field arrows, travelling with the wave
    float cell = fract((K * x - W * t) / 0.5236) - 0.5;
    float line = smoothstep(0.16, 0.04, abs(cell));
    col += uTint * out0 * eIn * (0.10 + 0.34 * line);
    col += uTint * out0 * 1.15 * glow(ed, 0.030);
    col += float3(1.0, 0.96, 0.88) * out0 * smoothstep(px * 1.6, 0.0, abs(ed)) * 0.85;

    // axis
    col += float3(0.5) * out0 * 0.16 * smoothstep(px * 1.2, 0.0, abs(y));

    // now and then a tiny bit rides along
    float lane = x * 1.15 - t * 0.62;
    float id = floor(lane);
    float pick = hash(id + 7.0);
    if (pick > 0.60) {
        float2 q = float2((fract(lane) - 0.5) / 1.15, y - (hash(id + 3.0) - 0.5) * 0.50);
        float d = bitShape(q, step(0.5, hash(id + 19.0)));
        float ink = smoothstep(px * 1.5, 0.0, d - 0.012);
        float a = out0 * (1.0 - 0.5 * far) * (0.7 + 0.3 * sin(t * 5.0 + id));
        col = mix(col, float3(0.90, 1.0, 0.96), ink * a * 0.95);
        col += cold * a * 0.18 * glow(d, 0.03);
    }

    // the antenna itself pulses
    float r0 = length(p);
    col += uTint * 0.30 * exp(-r0 * r0 * 7.0) * (0.7 + 0.3 * sin(W * t));

    col *= 1.0 - smoothstep(0.80, 1.0, far) * 0.75;
    col = col / (1.0 + 0.35 * col);
    float a = clamp(max(col.r, max(col.g, col.b)), 0.0, 1.0);
    return half4(half3(min(col, float3(a))), half(a));
}
"""
}
