#version 300 es
precision highp float;

in vec2 vTexCoord;
out vec4 outColor;

uniform sampler2D uImageTex;
uniform mediump sampler3D uLutTex;
uniform bool uHasLut;

uniform float uLutIntensity;    // 0.0 ~ 1.0
uniform float uExposure;        // -2.0 ~ +2.0 EV
uniform float uTemperature;     // -1.0 ~ +1.0
uniform float uBrightness;      // -1.0 ~ +1.0
uniform float uSaturation;      // -1.0 ~ +1.0
uniform float uContrast;        // -1.0 ~ +1.0
uniform float uGrain;           // 0.0 ~ 1.0
uniform float uChromatic;       // 0.0 ~ 1.0
uniform vec2  uResolution;
uniform float uTime;

float rand(vec2 co) {
    return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
}

vec3 applyTemperature(vec3 c, float t) {
    c.r += t * 0.15;
    c.g += t * 0.04;
    c.b -= t * 0.15;
    return c;
}

vec3 applySaturation(vec3 c, float s) {
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    return mix(vec3(luma), c, 1.0 + s);
}

vec3 applyContrast(vec3 c, float k) {
    return clamp((c - 0.5) * (1.0 + k) + 0.5, 0.0, 1.0);
}

void main() {
    vec2 uv = vTexCoord;
    vec3 col;

    // ── Chromatic Aberration ────────────────────────────────
    if (uChromatic > 0.001) {
        float str = uChromatic * 0.014;
        vec2 dir = uv - 0.5;
        float dist = length(dir);
        vec2 shift = normalize(dir + vec2(0.0001)) * dist * str;
        col.r = texture(uImageTex, clamp(uv + shift,       0.0, 1.0)).r;
        col.g = texture(uImageTex, uv).g;
        col.b = texture(uImageTex, clamp(uv - shift,       0.0, 1.0)).b;
    } else {
        col = texture(uImageTex, uv).rgb;
    }

    // ── Exposure (EV) ───────────────────────────────────────
    col *= pow(2.0, uExposure);

    // ── Brightness ─────────────────────────────────────────
    col += uBrightness * 0.4;

    // ── Contrast ───────────────────────────────────────────
    col = applyContrast(col, uContrast);

    // ── Temperature ────────────────────────────────────────
    col = applyTemperature(col, uTemperature);

    // ── Saturation ─────────────────────────────────────────
    col = applySaturation(col, uSaturation);

    col = clamp(col, 0.0, 1.0);

    // ── LUT lookup ─────────────────────────────────────────
    if (uHasLut) {
        vec3 lutColor = texture(uLutTex, col).rgb;
        col = mix(col, lutColor, uLutIntensity);
    }

    // ── Film Grain ─────────────────────────────────────────
    if (uGrain > 0.001) {
        vec2 noiseUv = uv * (uResolution / 256.0) + vec2(uTime * 0.37, uTime * 0.53);
        float noise = (rand(noiseUv) + rand(noiseUv * 1.7)) * 0.5;
        noise = noise * 2.0 - 1.0;
        float luma = dot(col, vec3(0.299, 0.587, 0.114));
        float mask = smoothstep(0.0, 0.3, luma) * smoothstep(1.0, 0.7, luma);
        col += noise * uGrain * mask * 0.20;
        col = clamp(col, 0.0, 1.0);
    }

    outColor = vec4(col, 1.0);
}
