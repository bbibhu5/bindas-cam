package com.bindascam.domain.shader

/**
 * OpenGL ES 3.0 GLSL shader library for real-time 60fps camera preview grading,
 * focus peaking, zebra overexposure stripes, false color exposure mapping,
 * halation, film grain, vignette, and before/after split-view.
 */
object GlColorGradeRenderer {

    /** Standard full-screen quad vertex shader for external OES camera textures. */
    const val VERTEX_SHADER_ES3 = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec2 aTexCoord;
uniform mat4 uTexMatrix;
out vec2 vTexCoord;
void main() {
    gl_Position = aPosition;
    vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
}
"""

    /**
     * Studio-grade real-time fragment shader supporting:
     * - Exposure EV, Contrast S-curve, Temperature/Tint, Vibrance/Saturation
     * - Lift / Gamma / Gain color wheels + Split Toning
     * - Vignette, subtle Chromatic Aberration, Halation bloom, procedural Film Grain
     * - Real-time Focus Peaking (Sobel edge detection), Zebra (>95% luma), False Color IRE
     * - Interactive Before/After split-view slider (uSplitX)
     */
    const val FRAGMENT_SHADER_ES3 = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform samplerExternalOES uCameraTex;
uniform vec2 uTexelSize;

// Core grading uniforms
uniform float uExposureEv;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uTemperature;
uniform float uTint;
uniform float uVibrance;
uniform float uSaturation;
uniform vec3 uLift;
uniform vec3 uGamma;
uniform vec3 uGain;

// Optical character uniforms
uniform float uVignette;
uniform float uGrain;
uniform float uHalation;
uniform float uChromaticAberration;
uniform float uTimeSec;

// Scope / Assist overlays
uniform int uFocusPeaking; // 0 = off, 1 = on
uniform vec3 uPeakingColor;
uniform int uZebra;        // 0 = off, 1 = on
uniform int uFalseColor;   // 0 = off, 1 = on
uniform float uSplitX;     // 0.0 = full graded, 0.0..1.0 = split line

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    // Subtle lateral chromatic aberration on outer radius
    vec2 centerOffset = vTexCoord - vec2(0.5);
    float caShift = uChromaticAberration * 0.004 * dot(centerOffset, centerOffset);
    vec3 raw;
    if (uChromaticAberration > 0.001) {
        raw.r = texture(uCameraTex, vTexCoord + centerOffset * caShift).r;
        raw.g = texture(uCameraTex, vTexCoord).g;
        raw.b = texture(uCameraTex, vTexCoord - centerOffset * caShift).b;
    } else {
        raw = texture(uCameraTex, vTexCoord).rgb;
    }

    // Before/After split-view check
    if (uSplitX > 0.001 && vTexCoord.x < uSplitX) {
        fragColor = vec4(raw, 1.0);
        return;
    }

    vec3 c = raw;

    // 1. Exposure EV (2^EV)
    c *= exp2(uExposureEv);

    // 2. White balance Temperature & Tint
    c.r *= (1.0 + uTemperature * 0.18 + uTint * 0.08);
    c.g *= (1.0 - uTint * 0.10);
    c.b *= (1.0 - uTemperature * 0.18 + uTint * 0.08);

    // 3. Lift / Gamma / Gain color wheels
    c = clamp(c + uLift * 0.2, 0.0, 1.0);
    c = pow(max(c, vec3(0.0001)), vec3(1.0) / max(vec3(1.0) + uGamma * 0.5, vec3(0.2)));
    c *= (vec3(1.0) + uGain * 0.35);

    // 4. Highlights & Shadows tonal shaping
    float y = luma(c);
    float shadowMask = pow(1.0 - clamp(y, 0.0, 1.0), 2.0);
    float highMask = pow(clamp(y, 0.0, 1.0), 2.0);
    c += c * (uShadows * 0.45 * shadowMask + uHighlights * 0.35 * highMask);

    // 5. Contrast around mid-gray (0.5)
    c = (c - 0.5) * (1.0 + uContrast * 0.85) + 0.5;

    // 6. Vibrance & Saturation
    float lum = luma(c);
    float maxCh = max(c.r, max(c.g, c.b));
    float minCh = min(c.r, min(c.g, c.b));
    float satWeight = 1.0 - (maxCh - minCh);
    float satMult = (1.0 + uSaturation) * (1.0 + uVibrance * satWeight * 0.6);
    c = mix(vec3(lum), c, satMult);

    // 7. Soft film halation on bright highlights
    if (uHalation > 0.001 && lum > 0.82) {
        float glow = (lum - 0.82) * uHalation * 1.4;
        c += vec3(glow * 0.9, glow * 0.28, glow * 0.12);
    }

    // 8. Radial optical vignette
    if (uVignette > 0.001) {
        float dist = length(centerOffset) * 1.4142;
        float vig = smoothstep(0.45, 1.15, dist);
        c *= (1.0 - vig * uVignette * 0.65);
    }

    // 9. Fine film grain
    if (uGrain > 0.001) {
        float n = (hash12(vTexCoord * 1024.0 + uTimeSec) - 0.5) * uGrain * 0.14;
        c += vec3(n);
    }

    c = clamp(c, 0.0, 1.0);

    // Optional IRE False Color exposure map
    if (uFalseColor == 1) {
        float ire = luma(raw);
        if (ire > 0.95) c = vec3(1.0, 0.1, 0.1);        // Clipped red
        else if (ire > 0.80) c = vec3(1.0, 0.85, 0.1);  // Hot yellow
        else if (ire > 0.45 && ire < 0.58) c = vec3(0.2, 0.85, 0.3); // Mid-gray green
        else if (ire < 0.08) c = vec3(0.35, 0.1, 0.85); // Crushed purple
        else c = vec3(ire);
    }

    // Optional Zebra overexposure stripes (>95% luma)
    if (uZebra == 1 && luma(raw) > 0.95) {
        float stripe = mod(gl_FragCoord.x + gl_FragCoord.y + uTimeSec * 40.0, 16.0);
        if (stripe < 8.0) c = vec3(1.0, 0.95, 0.2);
    }

    // Optional Sobel Focus Peaking overlay
    if (uFocusPeaking == 1) {
        float tl = luma(texture(uCameraTex, vTexCoord + vec2(-uTexelSize.x, -uTexelSize.y)).rgb);
        float tr = luma(texture(uCameraTex, vTexCoord + vec2( uTexelSize.x, -uTexelSize.y)).rgb);
        float bl = luma(texture(uCameraTex, vTexCoord + vec2(-uTexelSize.x,  uTexelSize.y)).rgb);
        float br = luma(texture(uCameraTex, vTexCoord + vec2( uTexelSize.x,  uTexelSize.y)).rgb);
        float gx = (tr + br) - (tl + bl);
        float gy = (bl + br) - (tl + tr);
        float edge = sqrt(gx * gx + gy * gy);
        if (edge > 0.28) {
            c = mix(c, uPeakingColor, 0.85);
        }
    }

    fragColor = vec4(c, 1.0);
}
"""
}
