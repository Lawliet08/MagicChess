package com.magicchess.arena

/** GLSL sources. Variants are selected with #defines injected by [Program]. */
object Shaders {
    const val MAX_BONES = 24
    const val MAX_SEEDS = 32

    // ------------------------------------------------------------------ stone (statues, rubble, hall)

    const val STONE_VS = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aNrm;
layout(location = 2) in vec4 aData;
layout(location = 3) in vec2 aBones;
#ifdef INSTANCED
layout(location = 4) in vec4 aI0;
layout(location = 5) in vec4 aI1;
layout(location = 6) in vec4 aI2;
#endif
uniform vec3 uPosLo;
uniform vec3 uPosScale;
uniform mat4 uVP;
uniform mat4 uLightVP;
#ifdef SKINNED
uniform mat4 uBones[MAX_BONES];
#else
uniform mat4 uModel;
#endif
uniform vec3 uAlbedo;
uniform float uStatue;
uniform float uShadowBias;

out vec3 vWorld;
out vec3 vNormal;
out vec3 vRest;
centroid out vec4 vData;
centroid out vec4 vMatA;
centroid out vec4 vMatB;
centroid out vec4 vAlb;
out vec4 vShadow;

// roughness, gilding, ember, relief
const vec4 MAT_A[16] = vec4[16](
    vec4(0.80, 0.0, 0.0, 1.0),
    vec4(0.88, 0.0, 0.0, 0.8),
    vec4(0.46, 0.0, 0.0, 0.45),
    vec4(0.58, 0.0, 0.0, 0.35),
    vec4(0.84, 0.0, 0.0, 1.0),
    vec4(0.6, 0.0, 0.0, 0.7),
    vec4(0.82, 0.0, 0.0, 0.9),
    vec4(0.4, 0.0, 1.0, 0.0),
    vec4(0.32, 1.0, 0.0, 0.3),
    vec4(0.2, 0.0, 0.0, 0.3),
    vec4(0.22, 0.0, 0.0, 0.3),
    vec4(0.72, 0.0, 0.0, 1.0),
    vec4(0.44, 0.0, 0.0, 0.6),
    vec4(0.74, 0.0, 0.0, 0.8),
    vec4(0.93, 0.0, 0.0, 1.4),
    vec4(0.9, 0.0, 0.0, 1.3));
// statues: mail, weave, grain, -; hall: veins, speckles, grain, metal
const vec4 MAT_B[16] = vec4[16](
    vec4(0.0), vec4(0.0, 1.0, 0.0, 0.0), vec4(0.0), vec4(0.0),
    vec4(0.0, 0.0, 1.0, 0.0), vec4(1.0, 0.0, 0.0, 0.0), vec4(0.0, 0.0, 0.8, 0.0), vec4(0.0),
    vec4(0.0), vec4(0.6, 0.08, 0.0, 0.0), vec4(0.55, 0.3, 0.0, 0.0), vec4(0.0, 0.7, 0.0, 0.0),
    vec4(0.0, 0.0, 0.0, 1.0), vec4(0.0, 0.5, 0.0, 0.0), vec4(0.0, 0.0, 0.7, 0.0), vec4(0.0, 0.3, 0.0, 0.0));
const float TONE[16] = float[16](1.0, 0.97, 0.84, 1.05, 0.9, 0.82, 0.95, 0.35, 1.0, 1.0, 1.0, 1.0, 0.8, 0.9, 1.0, 1.0);
const vec3 HALL_ALB[16] = vec3[16](
    vec3(0.3), vec3(0.3), vec3(0.3), vec3(0.3), vec3(0.3), vec3(0.3), vec3(0.3),
    vec3(0.05, 0.035, 0.03), vec3(0.6, 0.45, 0.2),
    vec3(0.5, 0.48, 0.44), vec3(0.028, 0.028, 0.031), vec3(0.15, 0.142, 0.133),
    vec3(0.04, 0.036, 0.034), vec3(0.3), vec3(0.3), vec3(0.17, 0.16, 0.145));

void main() {
    vec3 p = uPosLo + aPos * uPosScale;
    vec3 n = aNrm.xyz;
    int id = int(aData.y + 0.5);
    vec4 wp;
    vec3 wn;
    vec3 alb;
    float dis = 0.0;
#if defined(SKINNED)
    float w0 = aData.z / 255.0;
    mat4 m = uBones[int(aBones.x + 0.5)] * w0 + uBones[int(aBones.y + 0.5)] * (1.0 - w0);
    wp = m * vec4(p, 1.0);
    wn = mat3(m) * n;
    alb = uAlbedo * TONE[id];
#elif defined(INSTANCED)
    vec4 q = aI1;
    vec3 sp = p * aI0.w;
    wp = vec4(aI0.xyz + sp + 2.0 * cross(q.xyz, cross(q.xyz, sp) + q.w * sp), 1.0);
    wn = n + 2.0 * cross(q.xyz, cross(q.xyz, n) + q.w * n);
    alb = aI2.rgb;
    dis = aI2.a;
#else
    wp = uModel * vec4(p, 1.0);
    wn = mat3(uModel) * n;
    alb = uStatue > 0.5 ? uAlbedo * TONE[id] : HALL_ALB[id];
#endif
    vWorld = wp.xyz;
    vNormal = wn;
    vRest = p;
    vData = vec4(aData.x / 255.0, aNrm.w, aData.w / 255.0, 0.0);
    vec4 mb = MAT_B[id];
    if (uStatue > 0.5) mb.w = 0.0;
    vMatA = MAT_A[id];
    vMatB = mb;
    vAlb = vec4(alb, dis);
    vShadow = uLightVP * vec4(wp.xyz + normalize(wn) * uShadowBias, 1.0);
    gl_Position = uVP * wp;
}
"""

    /** Lighting shared by the stone and floor fragment shaders. */
    private const val LIGHTING = """
uniform sampler3D uNoise;
uniform sampler2DShadow uShadowMap;
uniform float uShadowOn;
uniform vec2 uShadowTexel;
uniform vec3 uEye;
uniform vec3 uSunDir;
uniform vec3 uSunCol;
uniform vec3 uSkyCol;
uniform vec3 uGroundCol;
uniform vec4 uPtPos[4];
uniform vec3 uPtCol[4];
uniform vec4 uFog;
uniform vec4 uFogH;
uniform float uOutScale;
uniform float uTime;

float shadowFactor(vec4 sc) {
    if (uShadowOn < 0.5) return 1.0;
    vec3 p = sc.xyz / sc.w * 0.5 + 0.5;
    if (p.x <= 0.002 || p.x >= 0.998 || p.y <= 0.002 || p.y >= 0.998 || p.z >= 1.0) return 1.0;
    vec2 t = uShadowTexel;
    float s = texture(uShadowMap, vec3(p.xy + vec2(-0.9, -0.3) * t, p.z));
    s += texture(uShadowMap, vec3(p.xy + vec2(0.3, -0.9) * t, p.z));
    s += texture(uShadowMap, vec3(p.xy + vec2(0.9, 0.3) * t, p.z));
    s += texture(uShadowMap, vec3(p.xy + vec2(-0.3, 0.9) * t, p.z));
    return s * 0.25;
}

vec3 bumpNormal(vec3 pos, vec3 n, float h) {
    vec3 dpdx = dFdx(pos);
    vec3 dpdy = dFdy(pos);
    float dhdx = dFdx(h);
    float dhdy = dFdy(h);
    vec3 r1 = cross(dpdy, n);
    vec3 r2 = cross(n, dpdx);
    float det = dot(dpdx, r1);
    if (abs(det) < 1e-14) return n;
    vec3 grad = sign(det) * (dhdx * r1 + dhdy * r2);
    vec3 b = abs(det) * n - grad;
    float bl = length(b);
    return bl > 1e-14 ? b / bl : n;
}

vec3 envApprox(vec3 F0, float rough, float NdV) {
    vec4 r = rough * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
    float a004 = min(r.x * r.x, exp2(-9.28 * NdV)) * r.x + r.y;
    vec2 ab = vec2(-1.04, 1.04) * a004 + r.zw;
    return F0 * ab.x + ab.y;
}

vec3 lightTerm(vec3 N, vec3 V, vec3 L, vec3 radiance, vec3 dif, vec3 F0, float a, float k, float NdV, float wrap) {
    float nl = dot(N, L);
    float NdL = max(nl, 0.0);
    float wd = max((nl + wrap) / (1.0 + wrap), 0.0);
    vec3 H = normalize(V + L);
    float NdH = max(dot(N, H), 0.0);
    float VdH = max(dot(V, H), 0.0);
    float a2 = a * a;
    float dd = NdH * NdH * (a2 - 1.0) + 1.0;
    float D = a2 / (3.14159 * dd * dd);
    float vis = 0.25 / ((NdV * (1.0 - k) + k) * (NdL * (1.0 - k) + k));
    vec3 F = F0 + (1.0 - F0) * pow(clamp(1.0 - VdH, 0.0, 1.0), 5.0);
    return (dif * wd + D * vis * F * NdL * 3.14159) * radiance;
}

vec3 shade(vec3 N, vec3 V, vec3 P, vec3 alb, float metal, float rough, float occ, float sh, float wrap, float spec) {
    vec3 F0 = mix(vec3(0.04 * spec), alb, metal);
    vec3 dif = alb * (1.0 - metal);
    float a = max(rough * rough, 0.003);
    float k = (rough + 1.0) * (rough + 1.0) * 0.125;
    float NdV = max(dot(N, V), 1e-3);
    vec3 col = lightTerm(N, V, uSunDir, uSunCol * sh, dif, F0, a, k, NdV, wrap);
    for (int i = 0; i < 4; i++) {
        vec3 L = uPtPos[i].xyz - P;
        float d2 = dot(L, L);
        L *= inversesqrt(d2);
        float att = 1.0 / (1.0 + d2 * uPtPos[i].w);
        col += lightTerm(N, V, L, uPtCol[i] * att, dif, F0, a, k, NdV, wrap);
    }
    vec3 amb = mix(uGroundCol, uSkyCol, N.y * 0.5 + 0.5);
    col += dif * amb * occ;
    col += amb * envApprox(F0, rough, NdV) * occ * 1.3;
    return col;
}

vec3 applyFog(vec3 col, vec3 P) {
    vec3 d = P - uEye;
    float dist = length(d);
    vec3 dir = d / max(dist, 1e-4);
    float fd = 1.0 - exp(-dist * uFog.w);
    float hf = uFogH.z * exp(-max(P.y - uFogH.x, 0.0) * uFogH.y) * (1.0 - exp(-dist * 0.12));
    float f = clamp(fd + hf * (1.0 - fd), 0.0, 1.0);
    vec3 fc = uFog.rgb + uSunCol * uFogH.w * pow(max(dot(dir, uSunDir), 0.0), 6.0);
    return mix(col, fc, f);
}
"""

    const val STONE_FS = """#version 300 es
precision highp float;
precision highp sampler3D;
precision highp sampler2DShadow;
in vec3 vWorld;
in vec3 vNormal;
in vec3 vRest;
centroid in vec4 vData;
centroid in vec4 vMatA;
centroid in vec4 vMatB;
centroid in vec4 vAlb;
in vec4 vShadow;
""" + LIGHTING + """
uniform vec3 uNoiseOfs;
uniform float uStatue;
uniform vec3 uGildCol;
uniform vec3 uEmberCol;
uniform float uEmber;
uniform vec4 uVein;
uniform vec3 uGrimeCol;
uniform vec3 uDustCol;
uniform vec3 uFreshCol;
uniform float uSpeck;
uniform float uWear;
uniform float uWrap;
uniform float uRoughK;
uniform float uDissolve;
uniform vec4 uCrack;
uniform vec3 uSeeds[MAX_SEEDS];
uniform int uSeedCount;
uniform vec4 uGlow;
uniform float uFreshGlow;
uniform float uBump;
out vec4 frag;

int gI1;
int gI2;

float crackDist(vec3 p) {
    float d1 = 1e9;
    float d2 = 1e9;
    int i1 = 0;
    int i2 = 0;
    for (int i = 0; i < MAX_SEEDS; i++) {
        if (i >= uSeedCount) break;
        vec3 q = p - uSeeds[i];
        float d = dot(q, q);
        if (d < d1) { d2 = d1; i2 = i1; d1 = d; i1 = i; }
        else if (d < d2) { d2 = d; i2 = i; }
    }
    gI1 = i1;
    gI2 = i2;
    return (d2 - d1) / (2.0 * length(uSeeds[i2] - uSeeds[i1]) + 1e-5);
}

void main() {
    vec3 P = vRest + uNoiseOfs;
    vec4 nA = texture(uNoise, P * 1.15);
    vec4 nB = texture(uNoise, P * 5.1 + vec3(0.37));
    vec4 nC = texture(uNoise, P * 17.0 + vec3(0.71));
    float ao = clamp(vData.x, 0.0, 1.0);
    float cav = clamp(vData.y, -1.0, 1.0);
    float fresh = clamp(vData.z, 0.0, 1.0);
    float rough = vMatA.x;
    float gild = clamp(vMatA.y, 0.0, 1.0);
    float ember = clamp(vMatA.z, 0.0, 1.0);
    bool statue = uStatue > 0.5;

    // crumbling away
    float dis = max(uDissolve, vAlb.a);
    float burn = 0.0;
    if (dis > 0.0) {
        float d = nB.r * 0.6 + nC.g * 0.4 - dis;
        if (d < 0.0) discard;
        burn = 1.0 - smoothstep(0.0, 0.05, d);
    }

    // carved relief and wear
    float h = (nB.r - 0.5) * 0.0026 + (nC.r - 0.5) * 0.001 - smoothstep(0.17, 0.03, nC.b) * 0.0011;
    if (statue) {
        if (vMatB.x > 0.01) {
            float m = texture(uNoise, P * 46.0).b;
            h += vMatB.x * ((1.0 - smoothstep(0.04, 0.14, abs(m - 0.3))) - 0.5) * 0.0018;
        }
        if (vMatB.z > 0.01) {
            float s = texture(uNoise, vec3(P.x * 40.0, P.y * 4.0, P.z * 40.0)).g;
            h += vMatB.z * (s - 0.5) * 0.0032;
        }
        h += vMatB.y * (nC.g - 0.5) * 0.0013;
    }
    h *= vMatA.w;
    float hf = (nC.r - 0.5) * 0.0034 + (nB.g - 0.5) * 0.0024 - smoothstep(0.2, 0.02, nC.b) * 0.002;
    h = mix(h, hf, fresh);
    vec3 Ng = normalize(vNormal);
    vec3 N = bumpNormal(vWorld, Ng, h * uBump);

    // albedo: mottling, veins, crystals
    vec3 alb = vAlb.rgb;
    alb *= 0.78 + 0.44 * (nA.r * 0.6 + nB.g * 0.4);
    float veinAmt = statue ? uVein.a : vMatB.x;
    float speck = statue ? uSpeck : vMatB.y;
    float vn = abs(nA.g - 0.5 + (nB.r - 0.5) * 0.2);
    float vein = (1.0 - smoothstep(0.0, 0.022, vn)) * (0.55 + 0.45 * nB.g);
    float lum = dot(alb, vec3(0.333));
    vec3 veinCol = statue ? uVein.rgb : (lum > 0.12 ? alb * 0.45 : alb * 4.0 + vec3(0.06));
    alb = mix(alb, veinCol, vein * veinAmt);
    float sp = smoothstep(0.12, 0.04, nC.b);
    alb = mix(alb, alb * 1.8 + vec3(0.012), sp * speck);

    // grime in crevices, rain streaks, dirt at the base, dust on top
    float up = Ng.y;
    float grime = clamp(cav * 2.2, 0.0, 1.0) * 0.7 + (1.0 - ao) * 0.62;
    float streak = texture(uNoise, vec3(P.x * 6.5, P.y * 0.6, P.z * 6.5) + vec3(0.5)).r;
    grime += smoothstep(0.55, 0.85, streak) * 0.45 * (1.0 - abs(up));
    if (statue) grime += (1.0 - smoothstep(0.0, 0.22, vRest.y)) * 0.35;
    grime *= uWear * (0.65 + 0.7 * nB.b);
    alb = mix(alb, uGrimeCol, clamp(grime, 0.0, 0.9) * (1.0 - fresh));
    if (statue) {
        float pit = smoothstep(0.11, 0.03, texture(uNoise, P * 29.0 + vec3(0.13)).b);
        alb *= 1.0 - 0.45 * pit * (1.0 - fresh);
    }
    float dust = smoothstep(0.45, 0.92, up) * (0.3 + 0.7 * nB.g) * uWear;
    alb = mix(alb, uDustCol, dust * 0.5 * (1.0 - fresh));
    rough = mix(rough, 0.95, dust * 0.7);
    float edge = smoothstep(0.0, -0.5, cav);
    alb *= 1.0 + 0.22 * edge * (1.0 - fresh);
    rough *= mix(1.0, 0.85, edge);
    rough *= statue ? uRoughK : 1.0;

    // worn gilding
    float metal = vMatB.w;
    if (gild > 0.01) {
        float worn = smoothstep(0.45, 0.66, nB.r * 0.7 + nC.g * 0.3 + cav * 0.2 - edge * 0.25);
        float g = gild * (1.0 - worn * 0.75);
        vec3 gc = uGildCol * (0.7 + 0.4 * nC.r) * (1.0 - 0.6 * clamp(cav * 2.0, 0.0, 1.0));
        alb = mix(alb, gc, g);
        metal = max(metal, g);
        rough = mix(rough, 0.26 + 0.24 * nC.g, g);
    }
    // freshly broken stone
    alb = mix(alb, uFreshCol * (0.85 + 0.3 * nC.r), fresh * 0.85);
    rough = mix(rough, 0.93, fresh);
    rough = clamp(rough, 0.06, 1.0);

    float occ = ao * (1.0 - 0.45 * clamp(cav, 0.0, 1.0));
    float sh = shadowFactor(vShadow);
    vec3 V = normalize(uEye - vWorld);
    vec3 col = shade(N, V, vWorld, alb, metal, rough, occ, sh, uWrap, 1.0);

    // embers, cracks, crumbling edges, selection glow
    float flick = 0.75 + 0.25 * sin(uTime * 3.1 + P.y * 23.0) * sin(uTime * 1.7 + P.x * 17.0);
    vec3 emis = uEmberCol * (ember * uEmber * flick * (0.7 + 0.6 * nC.r));
    emis += uEmberCol * burn * 4.0;
    emis += uEmberCol * fresh * uFreshGlow * (0.3 + 1.2 * nB.r);
    if (uCrack.w > 0.0) {
        // seams between fracture cells open one after another, jagged, glowing from inside
        float b = crackDist(vRest) + (nC.g - 0.5) * 0.007 + (nB.r - 0.5) * 0.011;
        int lo = min(gI1, gI2);
        int hi = max(gI1, gI2);
        float ph = fract(sin(float(lo * 131 + hi * 17) * 0.731) * 43758.5453);
        float front = uCrack.w * 1.7 - length(vRest - uCrack.xyz) - ph * 0.45;
        float reach = smoothstep(0.0, 0.12, front);
        float w = (0.0008 + 0.0042 * clamp(front, 0.0, 1.0)) * (0.55 + 0.9 * nB.g);
        float line = (1.0 - smoothstep(w * 0.3, w, abs(b))) * reach;
        float halo = (1.0 - smoothstep(w, w * 3.5, abs(b))) * reach;
        col *= 1.0 - 0.8 * halo;
        emis += uEmberCol * (line * (2.0 + 5.0 * nC.r) + halo * 0.2);
    }
    float NdV = clamp(dot(N, V), 0.0, 1.0);
    emis += uGlow.rgb * uGlow.a * pow(1.0 - NdV, 2.5);
    col += max(emis, vec3(0.0));
    col = applyFog(max(col, vec3(0.0)), vWorld);
    frag = vec4(col * uOutScale, 1.0);
}
"""

    const val DEPTH_FS = """#version 300 es
precision mediump float;
void main() {}
"""

    // ------------------------------------------------------------------ hall floor

    const val FLOOR_VS = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aXZ;
uniform mat4 uVP;
uniform mat4 uLightVP;
uniform float uFloorY;
uniform float uShadowBias;
out vec3 vWorld;
out vec4 vShadow;
void main() {
    vec3 p = vec3(aXZ.x, uFloorY, aXZ.y);
    vWorld = p;
    vShadow = uLightVP * vec4(p + vec3(0.0, uShadowBias, 0.0), 1.0);
    gl_Position = uVP * vec4(p, 1.0);
}
"""

    const val FLOOR_FS = """#version 300 es
precision highp float;
precision highp sampler3D;
precision highp sampler2DShadow;
in vec3 vWorld;
in vec4 vShadow;
""" + LIGHTING + """
uniform vec3 uFloorCol;
uniform float uBoardHalf;
uniform vec4 uOccluders[12];
out vec4 frag;

float hash1(float n) { return fract(sin(n * 127.1) * 43758.5453); }
float hash2(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

void main() {
    vec2 p = vWorld.xz;
    float rowH = 1.2;
    float row = floor(p.y / rowH);
    float colW = 1.5 + hash1(row + 3.0) * 0.5;
    float off = hash1(row) * colW;
    float cx = (p.x + off) / colW;
    float c = floor(cx);
    vec2 cell = vec2(c, row);
    vec2 l = vec2(fract(cx) * colW, fract(p.y / rowH) * rowH);
    vec4 n1 = texture(uNoise, vec3(p * 0.21, 0.2));
    vec4 n2 = texture(uNoise, vec3(p * 1.3, 0.6));
    vec4 n3 = texture(uNoise, vec3(p * 5.5, 0.9));
    float e = min(min(l.x, colW - l.x), min(l.y, rowH - l.y)) + (n2.r - 0.5) * 0.035;
    float grout = 1.0 - smoothstep(0.012, 0.04, e);
    float bevel = smoothstep(0.1, 0.0, e);
    float tone = hash2(cell);
    // gentle tilt per slab plus wear
    vec2 tilt = (vec2(hash2(cell + 7.0), hash2(cell + 13.0)) - 0.5) * 0.012;
    float h = dot(l - vec2(colW, rowH) * 0.5, tilt) - bevel * 0.006 - grout * 0.01
        + (n2.r - 0.5) * 0.006 + (n3.g - 0.5) * 0.0025 - smoothstep(0.16, 0.03, n3.b) * 0.002;
    float wet = smoothstep(0.56, 0.64, n1.g + (n2.b - 0.5) * 0.12);
    h *= 1.0 - wet * 0.9;
    vec3 N = bumpNormal(vWorld, vec3(0.0, 1.0, 0.0), h);
    vec3 alb = uFloorCol * (0.7 + 0.6 * tone) * (0.75 + 0.5 * n1.r) * (0.85 + 0.3 * n3.r);
    alb = mix(alb, uFloorCol * 0.3, grout);
    float moss = smoothstep(0.62, 0.75, n1.r) * (0.4 + grout);
    alb = mix(alb, vec3(0.03, 0.038, 0.025), clamp(moss, 0.0, 0.8));
    alb *= mix(1.0, 0.5, wet);
    float rough = mix(0.86 - 0.1 * n3.r, 0.07, wet);
    rough = mix(rough, 0.95, grout);
    // contact darkening near the board and props
    float m = max(abs(p.x), abs(p.y)) - uBoardHalf;
    float occ = mix(0.35, 1.0, smoothstep(0.0, 0.9, m));
    for (int i = 0; i < 12; i++) {
        float d = length(p - uOccluders[i].xy) - uOccluders[i].z;
        occ *= mix(1.0 - uOccluders[i].w, 1.0, smoothstep(0.0, 0.7, d));
    }
    float sh = shadowFactor(vShadow);
    vec3 V = normalize(uEye - vWorld);
    vec3 col = shade(N, V, vWorld, alb, 0.0, rough, occ, sh, 0.0, mix(1.0, 1.6, wet));
    col = applyFog(max(col, vec3(0.0)), vWorld);
    frag = vec4(col * uOutScale, 1.0);
}
"""

    // ------------------------------------------------------------------ sprites: particles and board marks

    const val SPRITE_VS = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec4 iPos;
layout(location = 2) in vec4 iCol;
layout(location = 3) in vec4 iAxis;
layout(location = 4) in vec4 iMisc;
uniform mat4 uVP;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec3 uEye;
out vec2 vUV;
out vec4 vCol;
out vec4 vMisc;
out vec3 vWorld;
flat out int vType;
void main() {
    int type = int(iAxis.w + 0.5);
    vec3 c = iPos.xyz;
    float s = iPos.w;
    vec3 wp;
    vec2 uv = aCorner;
    vec4 misc = iMisc;
    if ((type >= 5 && type <= 9) || type == 11) {
        float r = iMisc.w;
        float cr = cos(r);
        float sr = sin(r);
        vec2 q = vec2(aCorner.x * cr - aCorner.y * sr, aCorner.x * sr + aCorner.y * cr) * s;
        wp = c + vec3(q.x, 0.0, q.y);
    } else if (type == 2 || type == 4) {
        vec3 ax = iAxis.xyz;
        float len = length(ax);
        vec3 dir = len > 1e-5 ? ax / len : uCamUp;
        vec3 side = cross(dir, normalize(c - uEye));
        float sl = length(side);
        side = sl > 1e-4 ? side / sl : uCamRight;
        float half_ = len * 0.5;
        wp = c + dir * aCorner.y * (half_ + s) + side * aCorner.x * s;
        uv = vec2(aCorner.x, aCorner.y * (half_ + s) / s);
        misc.z = half_ / s;
    } else {
        float r = iMisc.w;
        float cr = cos(r);
        float sr = sin(r);
        vec2 q = vec2(aCorner.x * cr - aCorner.y * sr, aCorner.x * sr + aCorner.y * cr);
        float sy = type == 3 ? s * 1.5 : s;
        wp = c + uCamRight * q.x * s + uCamUp * q.y * sy;
    }
    vUV = uv;
    vCol = iCol;
    vMisc = misc;
    vWorld = wp;
    vType = type;
    gl_Position = uVP * vec4(wp, 1.0);
}
"""

    const val SPRITE_FS = """#version 300 es
precision highp float;
precision highp sampler3D;
in vec2 vUV;
in vec4 vCol;
in vec4 vMisc;
in vec3 vWorld;
flat in int vType;
uniform sampler3D uNoise;
uniform float uTime;
uniform float uOutScale;
uniform float uBoardHalf;
out vec4 frag;

float groundY(vec2 p) {
    float m = max(abs(p.x), abs(p.y));
    return m < 4.0 ? 0.0 : (m < uBoardHalf ? 0.035 : -0.4);
}

void main() {
    vec2 uv = vUV;
    float r = length(uv);
    int t = vType;
    vec3 rgb = vec3(0.0);
    float a = 0.0;
    if (t == 0) {
        float n = texture(uNoise, vec3(uv * 0.3 + vMisc.x, vMisc.x * 1.7 + vMisc.y * 0.25)).r;
        float n2 = texture(uNoise, vec3(uv * 0.8 + vMisc.x * 2.0, vMisc.y * 0.4 + 0.3)).g;
        float d = r + (n - 0.5) * 0.9 + (n2 - 0.5) * 0.4;
        a = smoothstep(1.0, 0.25, d) * vCol.a;
        a *= clamp((vWorld.y - groundY(vWorld.xz)) * 5.0 + 0.1, 0.0, 1.0);
        rgb = vCol.rgb * (0.7 + 0.6 * n2) * a;
    } else if (t == 1 || t == 10) {
        rgb = vCol.rgb * exp(-r * r * 4.5) * vCol.a;
    } else if (t == 2 || t == 4) {
        vec2 q = vec2(uv.x, max(abs(uv.y) - vMisc.z, 0.0));
        float g = exp(-dot(q, q) * 3.5);
        if (t == 4) g *= 0.55 + 0.45 * texture(uNoise, vec3(uv.x * 0.15, uv.y * 0.04 - uTime * 0.5, vMisc.x)).r;
        rgb = vCol.rgb * g * vCol.a;
    } else if (t == 3) {
        float age = vMisc.y;
        float n = texture(uNoise, vec3(uv * 0.45 + vec2(vMisc.x, -uTime * 0.9), vMisc.x + 0.5)).r;
        float d = length(vec2(uv.x * (1.0 + 0.6 * (uv.y * 0.5 + 0.5)), uv.y)) + (n - 0.5) * 1.0;
        float g = smoothstep(1.0, 0.05, d);
        vec3 hot = vec3(1.0, 0.82, 0.5) * 3.0;
        vec3 mid = vec3(1.0, 0.38, 0.07) * 1.8;
        vec3 cool = vec3(0.5, 0.09, 0.02) * 0.6;
        vec3 c = age < 0.35 ? mix(hot, mid, age / 0.35) : mix(mid, cool, (age - 0.35) / 0.65);
        rgb = c * vCol.rgb * g * vCol.a * (1.0 - age * age);
    } else if (t == 5) {
        float n = texture(uNoise, vec3(uv * 1.3, vMisc.x)).r;
        float ring = exp(-pow((r - 0.82 - (n - 0.5) * 0.1) / 0.09, 2.0));
        rgb = vCol.rgb * ring * (0.5 + n) * vCol.a;
    } else if (t == 6) {
        float ang = atan(uv.y, uv.x);
        float ring1 = 1.0 - smoothstep(0.0, 0.03, abs(r - 0.88));
        float ring2 = (1.0 - smoothstep(0.0, 0.018, abs(r - 0.7))) * 0.7;
        float tick = step(0.6, fract(ang / 6.2831853 * 18.0)) * (1.0 - smoothstep(0.045, 0.06, abs(r - 0.79)));
        float glow = exp(-pow((r - 0.8) / 0.22, 2.0)) * 0.3;
        rgb = vCol.rgb * (max(max(ring1, ring2), tick * 0.75) + glow) * vCol.a;
    } else if (t == 7) {
        float core = 1.0 - smoothstep(0.28, 0.42, r);
        float halo = exp(-r * r * 3.0) * 0.45;
        rgb = vCol.rgb * (core + halo) * vCol.a;
    } else if (t == 8) {
        a = (1.0 - smoothstep(0.1, 1.0, r)) * vCol.a;
    } else if (t == 9) {
        float d = max(abs(uv.x), abs(uv.y));
        float v = (1.0 - smoothstep(0.93, 1.0, d)) * (0.25 + 0.75 * smoothstep(0.72, 0.97, d));
        rgb = vCol.rgb * v * vCol.a;
    } else if (t == 11) {
        rgb = vCol.rgb * exp(-r * r * 3.0) * (1.0 - smoothstep(0.7, 1.0, r)) * vCol.a;
    }
    frag = vec4(rgb * uOutScale, a);
}
"""

    // ------------------------------------------------------------------ post-processing

    const val FULLSCREEN_VS = """#version 300 es
out vec2 vUV;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUV = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    const val PREFILTER_FS = """#version 300 es
precision highp float;
in vec2 vUV;
uniform sampler2D uSrc;
uniform vec2 uTexel;
uniform float uThreshold;
uniform float uInvScale;
out vec4 frag;
void main() {
    vec3 c = texture(uSrc, vUV + uTexel * vec2(-1.0, -1.0)).rgb;
    c += texture(uSrc, vUV + uTexel * vec2(1.0, -1.0)).rgb;
    c += texture(uSrc, vUV + uTexel * vec2(-1.0, 1.0)).rgb;
    c += texture(uSrc, vUV + uTexel * vec2(1.0, 1.0)).rgb;
    c *= 0.25 * uInvScale;
    // never let a stray NaN or negative value into the blur chain: it would smear into blocks
    if (any(isnan(c)) || any(isinf(c))) c = vec3(0.0);
    c = clamp(c, 0.0, 48.0);
    float br = max(c.r, max(c.g, c.b));
    float knee = uThreshold * 0.6;
    float soft = clamp(br - uThreshold + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    float w = max(soft, br - uThreshold) / max(br, 1e-4);
    frag = vec4(c * w / uInvScale, 1.0);
}
"""

    const val DOWN_FS = """#version 300 es
precision highp float;
in vec2 vUV;
uniform sampler2D uSrc;
uniform vec2 uTexel;
out vec4 frag;
void main() {
    vec3 c = texture(uSrc, vUV).rgb * 4.0;
    c += texture(uSrc, vUV - uTexel).rgb;
    c += texture(uSrc, vUV + uTexel).rgb;
    c += texture(uSrc, vUV + vec2(uTexel.x, -uTexel.y)).rgb;
    c += texture(uSrc, vUV - vec2(uTexel.x, -uTexel.y)).rgb;
    frag = vec4(c * 0.125, 1.0);
}
"""

    const val UP_FS = """#version 300 es
precision highp float;
in vec2 vUV;
uniform sampler2D uSrc;
uniform vec2 uTexel;
uniform float uWeight;
out vec4 frag;
void main() {
    vec2 h = uTexel;
    vec3 c = texture(uSrc, vUV + vec2(-h.x * 2.0, 0.0)).rgb;
    c += texture(uSrc, vUV + vec2(-h.x, h.y)).rgb * 2.0;
    c += texture(uSrc, vUV + vec2(0.0, h.y * 2.0)).rgb;
    c += texture(uSrc, vUV + vec2(h.x, h.y)).rgb * 2.0;
    c += texture(uSrc, vUV + vec2(h.x * 2.0, 0.0)).rgb;
    c += texture(uSrc, vUV + vec2(h.x, -h.y)).rgb * 2.0;
    c += texture(uSrc, vUV + vec2(0.0, -h.y * 2.0)).rgb;
    c += texture(uSrc, vUV + vec2(-h.x, -h.y)).rgb * 2.0;
    frag = vec4(c / 12.0 * uWeight, 1.0);
}
"""

    const val COMPOSITE_FS = """#version 300 es
precision highp float;
in vec2 vUV;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uInvScale;
uniform float uExposure;
uniform float uBloomAmt;
uniform vec4 uFlash;
uniform float uSat;
uniform float uVignette;
uniform float uAberr;
uniform float uGrain;
uniform float uTime;
out vec4 frag;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    vec2 uv = vUV;
    vec2 dc = uv - 0.5;
    float r2 = dot(dc, dc);
    vec2 off = dc * r2 * uAberr;
    vec3 c;
    c.r = texture(uScene, uv - off).r;
    c.g = texture(uScene, uv).g;
    c.b = texture(uScene, uv + off).b;
    vec3 b = texture(uBloom, uv).rgb;
    c = max(c, vec3(0.0));
    c = (c * uExposure + max(b, vec3(0.0)) * uBloomAmt) * uInvScale;
    c += uFlash.rgb * uFlash.a;
    c = aces(c);
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(l), c, uSat);
    c *= mix(vec3(0.9, 0.98, 1.1), vec3(1.035, 1.0, 0.95), smoothstep(0.05, 0.6, l));
    c = mix(c, c * c * (3.0 - 2.0 * c), 0.42);
    c *= 1.0 - uVignette * smoothstep(0.1, 0.75, r2 * 1.7);
    c = pow(max(c, 0.0), vec3(1.0 / 2.2));
    float g = hash12(gl_FragCoord.xy + fract(uTime * 7.31) * 911.0) - 0.5;
    c += g * uGrain * (1.0 - 0.5 * l);
    frag = vec4(c, 1.0);
}
"""
}
