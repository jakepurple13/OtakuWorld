package com.programmersbox.anime.shared.videoplayer.upscaling

/*
 * GLSL ES 3.0 ports of FSR 1 (EASU + RCAS) and Anime4K classic for the Media3 effects in
 * UpscalingEffects.kt. Same math as the desktop SkSL in jvmMain UpscalingSksl.kt.
 *
 * Shared conventions:
 * - `uTexSampler` is the previous pass's output, `uInputSize` its size in pixels and
 *   `uOutputSize` the size of the pass being drawn. Pixels are read with texelFetch and clamped
 *   to the frame, so the edge pixel stands in for anything outside it.
 * - gl_FragCoord and texelFetch share the same origin, so passes run in the frame's own pixel
 *   grid. Every kernel here is symmetric in how it treats up and down, so the GL bottom-left
 *   origin does not change the result.
 * - Media3 frames are opaque, so (unlike the desktop port) there is no transparent border to
 *   guard against. Every pass that ends a chain writes alpha = 1.
 */

/** Pass-through vertex shader for the full-frame quad from GlUtil.getNormalizedCoordinateBounds. */
internal const val UPSCALE_VERTEX_GLSL = """#version 300 es
in vec4 aFramePosition;
void main() {
    gl_Position = aFramePosition;
}
"""

private const val HEADER = """#version 300 es
precision highp float;
precision highp int;
uniform sampler2D uTexSampler;
uniform vec2 uInputSize;
uniform vec2 uOutputSize;
out vec4 outColor;

vec4 at(ivec2 p) {
    return texelFetch(uTexSampler, clamp(p, ivec2(0), ivec2(uInputSize) - 1), 0);
}
"""

// FSR 1 EASU and RCAS are ported from ffx_fsr1.h (FsrEasuF, FsrRcasF), v1.20210629:
//
// FidelityFX Super Resolution Sample
//
// Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files(the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions :
// The above copyright notice and this permission notice shall be included in
// all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
// THE SOFTWARE.

/**
 * FSR 1 EASU: scales `uInputSize` up to `uOutputSize`. con0 is derived from the two sizes the
 * same way the desktop sets it. Approximate reciprocals are replaced by guarded exact ones.
 */
internal const val EASU_GLSL = HEADER + """
float luma2(vec4 c) {
    return c.b * 0.5 + (c.r * 0.5 + c.g);
}

void easuSet(inout vec2 dir, inout float len, float w,
             float lA, float lB, float lC, float lD, float lE) {
    float dc = lD - lC;
    float cb = lC - lB;
    float lenX = 1.0 / max(max(abs(dc), abs(cb)), 1.0 / 65536.0);
    float dirX = lD - lB;
    dir.x += dirX * w;
    lenX = clamp(abs(dirX) * lenX, 0.0, 1.0);
    lenX *= lenX;
    len += lenX * w;

    float ec = lE - lC;
    float ca = lC - lA;
    float lenY = 1.0 / max(max(abs(ec), abs(ca)), 1.0 / 65536.0);
    float dirY = lE - lA;
    dir.y += dirY * w;
    lenY = clamp(abs(dirY) * lenY, 0.0, 1.0);
    lenY *= lenY;
    len += lenY * w;
}

void easuTap(inout vec3 aC, inout float aW, vec2 off, vec2 dir, vec2 len,
             float lob, float clp, vec3 c) {
    vec2 v;
    v.x = (off.x * ( dir.x)) + (off.y * dir.y);
    v.y = (off.x * (-dir.y)) + (off.y * dir.x);
    v *= len;
    float d2 = min(v.x * v.x + v.y * v.y, clp);
    float wB = (2.0 / 5.0) * d2 - 1.0;
    float wA = lob * d2 - 1.0;
    wB *= wB;
    wA *= wA;
    wB = (25.0 / 16.0) * wB - (25.0 / 16.0 - 1.0);
    float w = wB * wA;
    aC += c * w;
    aW += w;
}

void main() {
    vec2 scale = uInputSize / uOutputSize;
    vec4 con0 = vec4(scale, 0.5 * scale - 0.5);
    vec2 ip = floor(gl_FragCoord.xy);
    vec2 pp = ip * con0.xy + con0.zw;
    vec2 fp = floor(pp);
    pp -= fp;
    ivec2 f0 = ivec2(fp);

    //    b c
    //  e f g h
    //  i j k l
    //    n o
    vec4 b = at(f0 + ivec2( 0, -1));
    vec4 c = at(f0 + ivec2( 1, -1));
    vec4 e = at(f0 + ivec2(-1,  0));
    vec4 f = at(f0 + ivec2( 0,  0));
    vec4 g = at(f0 + ivec2( 1,  0));
    vec4 h = at(f0 + ivec2( 2,  0));
    vec4 i = at(f0 + ivec2(-1,  1));
    vec4 j = at(f0 + ivec2( 0,  1));
    vec4 k = at(f0 + ivec2( 1,  1));
    vec4 l = at(f0 + ivec2( 2,  1));
    vec4 n = at(f0 + ivec2( 0,  2));
    vec4 o = at(f0 + ivec2( 1,  2));

    float bL = luma2(b); float cL = luma2(c);
    float eL = luma2(e); float fL = luma2(f); float gL = luma2(g); float hL = luma2(h);
    float iL = luma2(i); float jL = luma2(j); float kL = luma2(k); float lL = luma2(l);
    float nL = luma2(n); float oL = luma2(o);

    vec2 dir = vec2(0.0);
    float len = 0.0;
    easuSet(dir, len, (1.0 - pp.x) * (1.0 - pp.y), bL, eL, fL, gL, jL);
    easuSet(dir, len, pp.x * (1.0 - pp.y), cL, fL, gL, hL, kL);
    easuSet(dir, len, (1.0 - pp.x) * pp.y, fL, iL, jL, kL, nL);
    easuSet(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);

    vec2 dir2 = dir * dir;
    float dirR = dir2.x + dir2.y;
    bool zro = dirR < 1.0 / 32768.0;
    dirR = zro ? 1.0 : inversesqrt(dirR);
    dir.x = zro ? 1.0 : dir.x;
    dir *= dirR;
    len = len * 0.5;
    len *= len;
    float stretch = (dir.x * dir.x + dir.y * dir.y) / max(abs(dir.x), abs(dir.y));
    vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);
    float lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;
    float clp = 1.0 / lob;

    vec3 min4 = min(min(min(f.rgb, g.rgb), j.rgb), k.rgb);
    vec3 max4 = max(max(max(f.rgb, g.rgb), j.rgb), k.rgb);

    vec3 aC = vec3(0.0);
    float aW = 0.0;
    easuTap(aC, aW, vec2( 0.0, -1.0) - pp, dir, len2, lob, clp, b.rgb);
    easuTap(aC, aW, vec2( 1.0, -1.0) - pp, dir, len2, lob, clp, c.rgb);
    easuTap(aC, aW, vec2(-1.0,  1.0) - pp, dir, len2, lob, clp, i.rgb);
    easuTap(aC, aW, vec2( 0.0,  1.0) - pp, dir, len2, lob, clp, j.rgb);
    easuTap(aC, aW, vec2( 0.0,  0.0) - pp, dir, len2, lob, clp, f.rgb);
    easuTap(aC, aW, vec2(-1.0,  0.0) - pp, dir, len2, lob, clp, e.rgb);
    easuTap(aC, aW, vec2( 1.0,  1.0) - pp, dir, len2, lob, clp, k.rgb);
    easuTap(aC, aW, vec2( 2.0,  1.0) - pp, dir, len2, lob, clp, l.rgb);
    easuTap(aC, aW, vec2( 2.0,  0.0) - pp, dir, len2, lob, clp, h.rgb);
    easuTap(aC, aW, vec2( 1.0,  0.0) - pp, dir, len2, lob, clp, g.rgb);
    easuTap(aC, aW, vec2( 1.0,  2.0) - pp, dir, len2, lob, clp, o.rgb);
    easuTap(aC, aW, vec2( 0.0,  2.0) - pp, dir, len2, lob, clp, n.rgb);

    vec3 pix = min(max4, max(min4, aC / aW));
    outColor = vec4(clamp(pix, 0.0, 1.0), 1.0);
}
"""

/**
 * FSR 1 RCAS over the EASU output, without FSR_RCAS_DENOISE. Sharpness is 0.2 stops below
 * maximum (FsrRcasCon), as the linear multiplier exp2(-0.2), matching the desktop.
 */
internal const val RCAS_GLSL = HEADER + """
const float FSR_RCAS_LIMIT = 0.25 - (1.0 / 16.0);
// exp2(-0.2)
const float SHARPNESS = 0.87055056;

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    //    b
    //  d e f
    //    h
    vec3 b = at(p + ivec2( 0, -1)).rgb;
    vec3 d = at(p + ivec2(-1,  0)).rgb;
    vec3 e = at(p).rgb;
    vec3 f = at(p + ivec2( 1,  0)).rgb;
    vec3 h = at(p + ivec2( 0,  1)).rgb;

    vec3 mn4 = min(min(min(b, d), f), h);
    vec3 mx4 = max(max(max(b, d), f), h);
    // Limiters. The guards stand in for the GPU rcp of 0 on flat black or flat white.
    vec3 hitMin = min(mn4, e) / max(4.0 * mx4, 1.0 / 65536.0);
    vec3 hitMax = (1.0 - max(mx4, e)) / min(4.0 * mn4 - 4.0, -1.0 / 65536.0);
    vec3 lobeRgb = max(-hitMin, hitMax);
    float lobe = max(-FSR_RCAS_LIMIT, min(max(max(lobeRgb.r, lobeRgb.g), lobeRgb.b), 0.0)) * SHARPNESS;
    float rcpL = 1.0 / (4.0 * lobe + 1.0);
    vec3 pix = (lobe * b + lobe * d + lobe * h + lobe * f + e) * rcpL;
    outColor = vec4(clamp(pix, 0.0, 1.0), 1.0);
}
"""

// Anime4K classic is ported from Anime4K v1.0 RC2 (hlsl/Anime4K_ComputeLum, Anime4K_Push,
// Anime4K_ComputeGradient, Anime4K_PushGrad):
//
// MIT License
//
// Copyright (c) 2019 bloc97
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files (the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions:
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.
//
// Like the original, the chain carries a value in alpha between passes (Media3 frames are
// opaque, so alpha is free): Luma writes luma, PushColor writes the luma of its result (the
// original's second ComputeLum), Gradient writes 1 - |sobel(luma)|, and PushGradient reads it
// and writes alpha = 1.

/** Anime4K luma approximation from Anime4K_ComputeLum. */
private const val ANIME4K_LUM = """
float lum(vec3 c) { return (c.r + c.r + c.g + c.g + c.g + c.b) / 6.0; }
"""

/** Min and max of the comparison key (in `.a`) used by both Anime4K push passes. */
private const val ANIME4K_KERNELS = """
float min3(vec4 a, vec4 b, vec4 c) { return min(min(a.a, b.a), c.a); }
float max3(vec4 a, vec4 b, vec4 c) { return max(max(a.a, b.a), c.a); }
"""

/** Bilinear scale from `uInputSize` to `uOutputSize`, the base the Anime4K passes refine. */
internal const val ANIME4K_SCALE_GLSL = HEADER + """
void main() {
    vec2 src = gl_FragCoord.xy * (uInputSize / uOutputSize) - 0.5;
    vec2 f = floor(src);
    vec2 t = src - f;
    ivec2 p = ivec2(f);
    vec3 top = mix(at(p).rgb, at(p + ivec2(1, 0)).rgb, t.x);
    vec3 bottom = mix(at(p + ivec2(0, 1)).rgb, at(p + ivec2(1, 1)).rgb, t.x);
    outColor = vec4(mix(top, bottom, t.y), 1.0);
}
"""

/** Anime4K ComputeLum: luma into alpha. */
internal const val ANIME4K_LUMA_GLSL = HEADER + ANIME4K_LUM + """
void main() {
    vec4 c = at(ivec2(gl_FragCoord.xy));
    outColor = vec4(c.rgb, lum(c.rgb));
}
"""

/**
 * Anime4K Push (colour). Pushes lighter neighbours into darker pixels to thin lines. Reads luma
 * from alpha and writes the luma of the result. `uStrength` = min(scale / 6, 1).
 */
internal const val ANIME4K_PUSH_COLOR_GLSL = HEADER + ANIME4K_LUM + ANIME4K_KERNELS + """
uniform float uStrength;

vec4 getLargest(vec4 cc, vec4 lightestColor, vec4 a, vec4 b, vec4 c) {
    vec4 newColor = cc * (1.0 - uStrength) + ((a + b + c) / 3.0) * uStrength;
    if (newColor.a > lightestColor.a) {
        return newColor;
    }
    return lightestColor;
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 cc = at(p);

    vec4 t = at(p + ivec2( 0, -1));
    vec4 tl = at(p + ivec2(-1, -1));
    vec4 tr = at(p + ivec2( 1, -1));
    vec4 l = at(p + ivec2(-1,  0));
    vec4 r = at(p + ivec2( 1,  0));
    vec4 b = at(p + ivec2( 0,  1));
    vec4 bl = at(p + ivec2(-1,  1));
    vec4 br = at(p + ivec2( 1,  1));

    vec4 lightestColor = cc;

    // Kernel 0 and 4
    float maxDark = max3(br, b, bl);
    float minLight = min3(tl, t, tr);
    if (minLight > cc.a && minLight > maxDark) {
        lightestColor = getLargest(cc, lightestColor, tl, t, tr);
    } else {
        maxDark = max3(tl, t, tr);
        minLight = min3(br, b, bl);
        if (minLight > cc.a && minLight > maxDark) {
            lightestColor = getLargest(cc, lightestColor, br, b, bl);
        }
    }

    // Kernel 1 and 5
    maxDark = max3(cc, l, b);
    minLight = min3(r, t, tr);
    if (minLight > maxDark) {
        lightestColor = getLargest(cc, lightestColor, r, t, tr);
    } else {
        maxDark = max3(cc, r, t);
        minLight = min3(bl, l, b);
        if (minLight > maxDark) {
            lightestColor = getLargest(cc, lightestColor, bl, l, b);
        }
    }

    // Kernel 2 and 6
    maxDark = max3(l, tl, bl);
    minLight = min3(r, br, tr);
    if (minLight > cc.a && minLight > maxDark) {
        lightestColor = getLargest(cc, lightestColor, r, br, tr);
    } else {
        maxDark = max3(r, br, tr);
        minLight = min3(l, tl, bl);
        if (minLight > cc.a && minLight > maxDark) {
            lightestColor = getLargest(cc, lightestColor, l, tl, bl);
        }
    }

    // Kernel 3 and 7
    maxDark = max3(cc, l, t);
    minLight = min3(r, br, b);
    if (minLight > maxDark) {
        lightestColor = getLargest(cc, lightestColor, r, br, b);
    } else {
        maxDark = max3(cc, r, b);
        minLight = min3(t, l, tl);
        if (minLight > maxDark) {
            lightestColor = getLargest(cc, lightestColor, t, l, tl);
        }
    }

    vec3 rgb = clamp(lightestColor.rgb, 0.0, 1.0);
    outColor = vec4(rgb, lum(rgb));
}
"""

/** Anime4K ComputeGradient. Reads luma from alpha and writes 1 - |sobel(luma)| into alpha. */
internal const val ANIME4K_GRADIENT_GLSL = HEADER + """
void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    //[tl  t tr]
    //[ l     r]
    //[bl  b br]
    float t  = at(p + ivec2( 0, -1)).a;
    float tl = at(p + ivec2(-1, -1)).a;
    float tr = at(p + ivec2( 1, -1)).a;
    float l  = at(p + ivec2(-1,  0)).a;
    float r  = at(p + ivec2( 1,  0)).a;
    float b  = at(p + ivec2( 0,  1)).a;
    float bl = at(p + ivec2(-1,  1)).a;
    float br = at(p + ivec2( 1,  1)).a;

    float xgrad = (-tl + tr - l - l + r + r - bl + br);
    float ygrad = (-tl - t - t - tr + bl + b + b + br);
    float g = 1.0 - clamp(sqrt(xgrad * xgrad + ygrad * ygrad), 0.0, 1.0);
    outColor = vec4(at(p).rgb, g);
}
"""

/**
 * Anime4K PushGrad. Averages towards the neighbours on the flat side of an edge to sharpen it.
 * Reads the gradient from alpha and writes alpha = 1. `uStrength` = min(scale / 2, 1).
 */
internal const val ANIME4K_PUSH_GRADIENT_GLSL = HEADER + ANIME4K_KERNELS + """
uniform float uStrength;

vec4 getAverage(vec4 cc, vec4 a, vec4 b, vec4 c) {
    vec3 rgb = cc.rgb * (1.0 - uStrength) + ((a.rgb + b.rgb + c.rgb) / 3.0) * uStrength;
    return vec4(clamp(rgb, 0.0, 1.0), 1.0);
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 cc = at(p);

    vec4 t = at(p + ivec2( 0, -1));
    vec4 tl = at(p + ivec2(-1, -1));
    vec4 tr = at(p + ivec2( 1, -1));
    vec4 l = at(p + ivec2(-1,  0));
    vec4 r = at(p + ivec2( 1,  0));
    vec4 b = at(p + ivec2( 0,  1));
    vec4 bl = at(p + ivec2(-1,  1));
    vec4 br = at(p + ivec2( 1,  1));

    // Kernel 0 and 4
    float maxDark = max3(br, b, bl);
    float minLight = min3(tl, t, tr);
    if (minLight > cc.a && minLight > maxDark) {
        outColor = getAverage(cc, tl, t, tr);
        return;
    } else {
        maxDark = max3(tl, t, tr);
        minLight = min3(br, b, bl);
        if (minLight > cc.a && minLight > maxDark) {
            outColor = getAverage(cc, br, b, bl);
            return;
        }
    }

    // Kernel 1 and 5
    maxDark = max3(cc, l, b);
    minLight = min3(r, t, tr);
    if (minLight > maxDark) {
        outColor = getAverage(cc, r, t, tr);
        return;
    } else {
        maxDark = max3(cc, r, t);
        minLight = min3(bl, l, b);
        if (minLight > maxDark) {
            outColor = getAverage(cc, bl, l, b);
            return;
        }
    }

    // Kernel 2 and 6
    maxDark = max3(l, tl, bl);
    minLight = min3(r, br, tr);
    if (minLight > cc.a && minLight > maxDark) {
        outColor = getAverage(cc, r, br, tr);
        return;
    } else {
        maxDark = max3(r, br, tr);
        minLight = min3(l, tl, bl);
        if (minLight > cc.a && minLight > maxDark) {
            outColor = getAverage(cc, l, tl, bl);
            return;
        }
    }

    // Kernel 3 and 7
    maxDark = max3(cc, l, t);
    minLight = min3(r, br, b);
    if (minLight > maxDark) {
        outColor = getAverage(cc, r, br, b);
        return;
    } else {
        maxDark = max3(cc, r, b);
        minLight = min3(t, l, tl);
        if (minLight > maxDark) {
            outColor = getAverage(cc, t, l, tl);
            return;
        }
    }

    outColor = vec4(cc.rgb, 1.0);
}
"""
