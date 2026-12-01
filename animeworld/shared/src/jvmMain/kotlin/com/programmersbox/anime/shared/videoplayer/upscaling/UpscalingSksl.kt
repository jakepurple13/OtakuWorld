package com.programmersbox.anime.shared.videoplayer.upscaling

/*
 * SkSL ports of FSR 1 (EASU + RCAS) and Anime4K classic, used by [DesktopUpscaler].
 *
 * Shared conventions:
 * - Filter passes (`content` child) run over already scaled pixels. A neighbour that is less
 *   opaque than the centre lies outside the drawn frame, so the centre stands in for it. This
 *   keeps the frame border from picking up transparent black.
 * - Filter passes return transparent where the centre is transparent, so nothing leaks outside
 *   the frame.
 */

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
 * FSR 1 EASU. A shader drawn over `dst`; `image` is the source frame at its own resolution
 * (nearest sampling, clamp tiling, identity local matrix so coordinates are source pixels).
 *
 * Uniforms: `con0` = (srcW / dstW, srcH / dstH, 0.5 * srcW / dstW - 0.5, 0.5 * srcH / dstH - 0.5),
 * `dstOrigin` = top-left of `dst`. Approximate reciprocals are replaced by guarded exact ones.
 */
internal const val EASU_SKSL = """
uniform shader image;
uniform float4 con0;
uniform float2 dstOrigin;

half4 tap(float2 fp, float2 off) {
    return image.eval(fp + off + 0.5);
}

float luma2(half4 c) {
    return c.b * 0.5 + (c.r * 0.5 + c.g);
}

void easuSet(inout float2 dir, inout float len, float w,
             float lA, float lB, float lC, float lD, float lE) {
    float dc = lD - lC;
    float cb = lC - lB;
    float lenX = 1.0 / max(max(abs(dc), abs(cb)), 1.0 / 65536.0);
    float dirX = lD - lB;
    dir.x += dirX * w;
    lenX = saturate(abs(dirX) * lenX);
    lenX *= lenX;
    len += lenX * w;

    float ec = lE - lC;
    float ca = lC - lA;
    float lenY = 1.0 / max(max(abs(ec), abs(ca)), 1.0 / 65536.0);
    float dirY = lE - lA;
    dir.y += dirY * w;
    lenY = saturate(abs(dirY) * lenY);
    lenY *= lenY;
    len += lenY * w;
}

void easuTap(inout float3 aC, inout float aW, float2 off, float2 dir, float2 len,
             float lob, float clp, float3 c) {
    float2 v;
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

half4 main(float2 coord) {
    float2 ip = floor(coord - dstOrigin);
    float2 pp = ip * con0.xy + con0.zw;
    float2 fp = floor(pp);
    pp -= fp;

    //    b c
    //  e f g h
    //  i j k l
    //    n o
    half4 b = tap(fp, float2( 0.0, -1.0));
    half4 c = tap(fp, float2( 1.0, -1.0));
    half4 e = tap(fp, float2(-1.0,  0.0));
    half4 f = tap(fp, float2( 0.0,  0.0));
    half4 g = tap(fp, float2( 1.0,  0.0));
    half4 h = tap(fp, float2( 2.0,  0.0));
    half4 i = tap(fp, float2(-1.0,  1.0));
    half4 j = tap(fp, float2( 0.0,  1.0));
    half4 k = tap(fp, float2( 1.0,  1.0));
    half4 l = tap(fp, float2( 2.0,  1.0));
    half4 n = tap(fp, float2( 0.0,  2.0));
    half4 o = tap(fp, float2( 1.0,  2.0));

    float bL = luma2(b); float cL = luma2(c);
    float eL = luma2(e); float fL = luma2(f); float gL = luma2(g); float hL = luma2(h);
    float iL = luma2(i); float jL = luma2(j); float kL = luma2(k); float lL = luma2(l);
    float nL = luma2(n); float oL = luma2(o);

    float2 dir = float2(0.0);
    float len = 0.0;
    easuSet(dir, len, (1.0 - pp.x) * (1.0 - pp.y), bL, eL, fL, gL, jL);
    easuSet(dir, len, pp.x * (1.0 - pp.y), cL, fL, gL, hL, kL);
    easuSet(dir, len, (1.0 - pp.x) * pp.y, fL, iL, jL, kL, nL);
    easuSet(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);

    float2 dir2 = dir * dir;
    float dirR = dir2.x + dir2.y;
    bool zro = dirR < 1.0 / 32768.0;
    dirR = zro ? 1.0 : inversesqrt(dirR);
    dir.x = zro ? 1.0 : dir.x;
    dir *= dirR;
    len = len * 0.5;
    len *= len;
    float stretch = (dir.x * dir.x + dir.y * dir.y) / max(abs(dir.x), abs(dir.y));
    float2 len2 = float2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);
    float lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;
    float clp = 1.0 / lob;

    float3 min4 = min(min(min(f.rgb, g.rgb), j.rgb), k.rgb);
    float3 max4 = max(max(max(f.rgb, g.rgb), j.rgb), k.rgb);

    float3 aC = float3(0.0);
    float aW = 0.0;
    easuTap(aC, aW, float2( 0.0, -1.0) - pp, dir, len2, lob, clp, b.rgb);
    easuTap(aC, aW, float2( 1.0, -1.0) - pp, dir, len2, lob, clp, c.rgb);
    easuTap(aC, aW, float2(-1.0,  1.0) - pp, dir, len2, lob, clp, i.rgb);
    easuTap(aC, aW, float2( 0.0,  1.0) - pp, dir, len2, lob, clp, j.rgb);
    easuTap(aC, aW, float2( 0.0,  0.0) - pp, dir, len2, lob, clp, f.rgb);
    easuTap(aC, aW, float2(-1.0,  0.0) - pp, dir, len2, lob, clp, e.rgb);
    easuTap(aC, aW, float2( 1.0,  1.0) - pp, dir, len2, lob, clp, k.rgb);
    easuTap(aC, aW, float2( 2.0,  1.0) - pp, dir, len2, lob, clp, l.rgb);
    easuTap(aC, aW, float2( 2.0,  0.0) - pp, dir, len2, lob, clp, h.rgb);
    easuTap(aC, aW, float2( 1.0,  0.0) - pp, dir, len2, lob, clp, g.rgb);
    easuTap(aC, aW, float2( 1.0,  2.0) - pp, dir, len2, lob, clp, o.rgb);
    easuTap(aC, aW, float2( 0.0,  2.0) - pp, dir, len2, lob, clp, n.rgb);

    float3 pix = min(max4, max(min4, aC / aW));
    // Alpha follows the bilinear blend of the 4 nearest taps; rgb stays premultiplied.
    float a = mix(mix(f.a, g.a, pp.x), mix(j.a, k.a, pp.x), pp.y);
    return half4(clamp(pix, 0.0, a), a);
}
"""

/**
 * FSR 1 RCAS, an image filter over the EASU output. `sharpness` is linear: exp2(-stops).
 * Runs without FSR_RCAS_DENOISE; alpha passes through.
 */
internal const val RCAS_SKSL = """
uniform shader content;
uniform float sharpness;

const float FSR_RCAS_LIMIT = 0.25 - (1.0 / 16.0);

float3 ring(float2 p, half4 centre) {
    half4 v = content.eval(p);
    return v.a < centre.a ? centre.rgb : v.rgb;
}

half4 main(float2 p) {
    //    b
    //  d e f
    //    h
    half4 ee = content.eval(p);
    if (ee.a == 0.0) return ee;
    float3 b = ring(p + float2( 0.0, -1.0), ee);
    float3 d = ring(p + float2(-1.0,  0.0), ee);
    float3 e = ee.rgb;
    float3 f = ring(p + float2( 1.0,  0.0), ee);
    float3 h = ring(p + float2( 0.0,  1.0), ee);

    float3 mn4 = min(min(min(b, d), f), h);
    float3 mx4 = max(max(max(b, d), f), h);
    // Limiters. The guards stand in for the GPU rcp of 0 on flat black or flat white.
    float3 hitMin = min(mn4, e) / max(4.0 * mx4, 1.0 / 65536.0);
    float3 hitMax = (1.0 - max(mx4, e)) / min(4.0 * mn4 - 4.0, -1.0 / 65536.0);
    float3 lobeRgb = max(-hitMin, hitMax);
    float lobe = max(-FSR_RCAS_LIMIT, min(max(max(lobeRgb.r, lobeRgb.g), lobeRgb.b), 0.0)) * sharpness;
    float rcpL = 1.0 / (4.0 * lobe + 1.0);
    float3 pix = (lobe * b + lobe * d + lobe * h + lobe * f + e) * rcpL;
    return half4(clamp(pix, 0.0, ee.a), ee.a);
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
// The original keeps luma (ComputeLum) and then the gradient (ComputeGradient) in the alpha
// channel. Skia keeps filter results premultiplied, so that trick would corrupt colour. Here
// luma is computed inline (the ComputeLum step folds into each pass), and the gradient pass
// writes its value into a separate grey image that the push-gradient pass reads as a second
// input. Alpha stays the frame's own alpha throughout.

/** Min and max of the comparison key (in `.a`) used by both Anime4K push passes. */
private const val ANIME4K_KERNELS = """
float min3(float4 a, float4 b, float4 c) { return min(min(a.a, b.a), c.a); }
float max3(float4 a, float4 b, float4 c) { return max(max(a.a, b.a), c.a); }
"""

/** Anime4K luma approximation from Anime4K_ComputeLum. */
private const val ANIME4K_LUM = """
float lum(half4 c) { return (c.r + c.r + c.g + c.g + c.g + c.b) / 6.0; }
"""

/**
 * Anime4K Push (colour). Pushes lighter neighbours into darker pixels to thin lines.
 * `strength` = min(scale / 6, 1).
 */
internal const val ANIME4K_PUSH_COLOR_SKSL = """
uniform shader content;
uniform float strength;
$ANIME4K_LUM
$ANIME4K_KERNELS

float4 px(float2 p, half4 centre) {
    half4 v = content.eval(p);
    if (v.a < centre.a) v = centre;
    return float4(v.rgb, lum(v));
}

float4 getLargest(float4 cc, float4 lightestColor, float4 a, float4 b, float4 c) {
    float4 newColor = cc * (1.0 - strength) + ((a + b + c) / 3.0) * strength;
    if (newColor.a > lightestColor.a) {
        return newColor;
    }
    return lightestColor;
}

half4 main(float2 p) {
    half4 centre = content.eval(p);
    if (centre.a == 0.0) return centre;
    float4 cc = float4(centre.rgb, lum(centre));

    float4 t = px(p + float2( 0.0, -1.0), centre);
    float4 tl = px(p + float2(-1.0, -1.0), centre);
    float4 tr = px(p + float2( 1.0, -1.0), centre);
    float4 l = px(p + float2(-1.0,  0.0), centre);
    float4 r = px(p + float2( 1.0,  0.0), centre);
    float4 b = px(p + float2( 0.0,  1.0), centre);
    float4 bl = px(p + float2(-1.0,  1.0), centre);
    float4 br = px(p + float2( 1.0,  1.0), centre);

    float4 lightestColor = cc;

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

    return half4(clamp(lightestColor.rgb, 0.0, centre.a), centre.a);
}
"""

/**
 * Anime4K ComputeGradient. Writes 1 - |sobel(luma)| as an opaque grey image (the original
 * stored it in alpha).
 */
internal const val ANIME4K_GRADIENT_SKSL = """
uniform shader content;
$ANIME4K_LUM

float lumAt(float2 p, half4 centre) {
    half4 v = content.eval(p);
    return lum(v.a < centre.a ? centre : v);
}

half4 main(float2 p) {
    half4 centre = content.eval(p);
    if (centre.a == 0.0) return half4(0.0);
    //[tl  t tr]
    //[ l     r]
    //[bl  b br]
    float t  = lumAt(p + float2( 0.0, -1.0), centre);
    float tl = lumAt(p + float2(-1.0, -1.0), centre);
    float tr = lumAt(p + float2( 1.0, -1.0), centre);
    float l  = lumAt(p + float2(-1.0,  0.0), centre);
    float r  = lumAt(p + float2( 1.0,  0.0), centre);
    float b  = lumAt(p + float2( 0.0,  1.0), centre);
    float bl = lumAt(p + float2(-1.0,  1.0), centre);
    float br = lumAt(p + float2( 1.0,  1.0), centre);

    float xgrad = (-tl + tr - l - l + r + r - bl + br);
    float ygrad = (-tl - t - t - tr + bl + b + b + br);
    float g = 1.0 - clamp(sqrt(xgrad * xgrad + ygrad * ygrad), 0.0, 1.0);
    return half4(g, g, g, 1.0);
}
"""

/**
 * Anime4K PushGrad. Averages towards the neighbours on the flat side of an edge to sharpen it.
 * `content` is the colour after the push pass, `grad` the gradient image.
 * `strength` = min(scale / 2, 1).
 */
internal const val ANIME4K_PUSH_GRADIENT_SKSL = """
uniform shader content;
uniform shader grad;
uniform float strength;
$ANIME4K_KERNELS

float4 px(float2 p, float4 cc, half4 centre) {
    half4 v = content.eval(p);
    if (v.a < centre.a) return cc;
    return float4(v.rgb, grad.eval(p).r);
}

half4 getAverage(float4 cc, float4 a, float4 b, float4 c, half alpha) {
    float3 rgb = cc.rgb * (1.0 - strength) + ((a.rgb + b.rgb + c.rgb) / 3.0) * strength;
    return half4(clamp(rgb, 0.0, alpha), alpha);
}

half4 main(float2 p) {
    half4 centre = content.eval(p);
    if (centre.a == 0.0) return centre;
    float4 cc = float4(centre.rgb, grad.eval(p).r);

    float4 t = px(p + float2( 0.0, -1.0), cc, centre);
    float4 tl = px(p + float2(-1.0, -1.0), cc, centre);
    float4 tr = px(p + float2( 1.0, -1.0), cc, centre);
    float4 l = px(p + float2(-1.0,  0.0), cc, centre);
    float4 r = px(p + float2( 1.0,  0.0), cc, centre);
    float4 b = px(p + float2( 0.0,  1.0), cc, centre);
    float4 bl = px(p + float2(-1.0,  1.0), cc, centre);
    float4 br = px(p + float2( 1.0,  1.0), cc, centre);

    // Kernel 0 and 4
    float maxDark = max3(br, b, bl);
    float minLight = min3(tl, t, tr);
    if (minLight > cc.a && minLight > maxDark) {
        return getAverage(cc, tl, t, tr, centre.a);
    } else {
        maxDark = max3(tl, t, tr);
        minLight = min3(br, b, bl);
        if (minLight > cc.a && minLight > maxDark) {
            return getAverage(cc, br, b, bl, centre.a);
        }
    }

    // Kernel 1 and 5
    maxDark = max3(cc, l, b);
    minLight = min3(r, t, tr);
    if (minLight > maxDark) {
        return getAverage(cc, r, t, tr, centre.a);
    } else {
        maxDark = max3(cc, r, t);
        minLight = min3(bl, l, b);
        if (minLight > maxDark) {
            return getAverage(cc, bl, l, b, centre.a);
        }
    }

    // Kernel 2 and 6
    maxDark = max3(l, tl, bl);
    minLight = min3(r, br, tr);
    if (minLight > cc.a && minLight > maxDark) {
        return getAverage(cc, r, br, tr, centre.a);
    } else {
        maxDark = max3(r, br, tr);
        minLight = min3(l, tl, bl);
        if (minLight > cc.a && minLight > maxDark) {
            return getAverage(cc, l, tl, bl, centre.a);
        }
    }

    // Kernel 3 and 7
    maxDark = max3(cc, l, t);
    minLight = min3(r, br, b);
    if (minLight > maxDark) {
        return getAverage(cc, r, br, b, centre.a);
    } else {
        maxDark = max3(cc, r, b);
        minLight = min3(t, l, tl);
        if (minLight > maxDark) {
            return getAverage(cc, t, l, tl, centre.a);
        }
    }

    return centre;
}
"""
