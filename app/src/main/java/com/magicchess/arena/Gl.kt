package com.magicchess.arena

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

object Shaders {
    const val LIT_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNormal;
layout(location=2) in vec4 aColor;
uniform mat4 uModel;
uniform mat4 uVP;
out vec3 vWorld;
out vec3 vNormal;
out vec4 vColor;
out vec3 vLocal;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNormal = mat3(uModel) * aNormal;
    vColor = aColor;
    vLocal = aPos;
    gl_Position = uVP * w;
}
"""

    const val LIT_FS = """#version 300 es
precision highp float;
in vec3 vWorld;
in vec3 vNormal;
in vec4 vColor;
in vec3 vLocal;
uniform vec3 uEye;
uniform vec3 uStoneTint;
uniform vec3 uTrimTint;
uniform vec3 uVeinColor;
uniform vec3 uGlowColor;
uniform vec3 uFogColor;
uniform float uGlow;
uniform float uSeed;
uniform float uWorldNoise;
uniform float uNoiseScale;
out vec4 frag;

float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1,0,0)), f.x),
                   mix(hash(i + vec3(0,1,0)), hash(i + vec3(1,1,0)), f.x), f.y),
               mix(mix(hash(i + vec3(0,0,1)), hash(i + vec3(1,0,1)), f.x),
                   mix(hash(i + vec3(0,1,1)), hash(i + vec3(1,1,1)), f.x), f.y), f.z);
}
float fbm(vec3 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) { s += a * noise(p); p *= 2.07; a *= 0.5; }
    return s;
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    if (dot(N, V) < 0.0) N = -N;
    float m = vColor.a;
    float stone = step(0.9, m);
    float plain = step(0.6, m) * (1.0 - stone);
    float steel = step(0.3, m) * (1.0 - step(0.6, m));
    float trim = 1.0 - step(0.3, m);

    vec3 p = mix(vLocal, vWorld, uWorldNoise) * uNoiseScale + vec3(uSeed);
    float n = fbm(p);
    float v = abs(sin(p.x * 1.3 + p.y * 1.9 + p.z * 0.7 + n * 7.0));
    float vein = 1.0 - smoothstep(0.0, 0.14, v);
    vec3 stoneCol = vColor.rgb * uStoneTint * (0.86 + 0.28 * n);
    stoneCol = mix(stoneCol, uVeinColor * vColor.rgb, vein * mix(0.6, 0.3, uWorldNoise));

    vec3 base = stone * stoneCol + (plain + steel) * vColor.rgb + trim * uTrimTint * vColor.rgb;

    vec3 L1 = normalize(vec3(-0.45, 0.85, 0.4));
    vec3 c1 = vec3(1.0, 0.86, 0.66) * 0.95;
    vec3 L2 = normalize(vec3(0.6, 0.45, -0.65));
    vec3 c2 = vec3(0.35, 0.42, 0.75) * 0.55;
    float d1 = max(dot(N, L1), 0.0);
    float d2 = max(dot(N, L2), 0.0);
    float hemi = 0.5 + 0.5 * N.y;
    vec3 amb = mix(vec3(0.09, 0.07, 0.11), vec3(0.27, 0.24, 0.3), hemi);
    float metal = trim + steel;
    float shin = mix(28.0, 90.0, metal);
    float ks = stone * 0.45 + plain * 0.06 + metal * 1.3;
    vec3 H1 = normalize(L1 + V);
    vec3 H2 = normalize(L2 + V);
    vec3 spec = (c1 * pow(max(dot(N, H1), 0.0), shin) + c2 * pow(max(dot(N, H2), 0.0), shin)) * ks;
    vec3 col = base * (amb + c1 * d1 + c2 * d2) * (1.0 - metal * 0.35);
    col += spec * mix(vec3(1.0), base, metal * 0.7);
    vec3 R = reflect(-V, N);
    col += metal * base * (0.18 + 0.4 * smoothstep(-0.2, 0.9, R.y));
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    col += rim * (vec3(0.22, 0.2, 0.34) * 0.7 + uGlowColor * uGlow * 2.2);
    col += uGlowColor * uGlow * 0.22;
    float dist = length(uEye - vWorld);
    col = mix(col, uFogColor, smoothstep(18.0, 42.0, dist));
    frag = vec4(col, 1.0);
}
"""

    const val DECAL_VS = """#version 300 es
layout(location=0) in vec2 aUV;
uniform mat4 uVP;
uniform vec3 uCenter;
uniform vec2 uHalf;
out vec2 vUV;
void main() {
    vUV = aUV;
    gl_Position = uVP * vec4(uCenter + vec3(aUV.x * uHalf.x, 0.0, aUV.y * uHalf.y), 1.0);
}
"""

    const val DECAL_FS = """#version 300 es
precision mediump float;
in vec2 vUV;
uniform vec4 uColor;
uniform int uShape;
out vec4 frag;
void main() {
    float r = length(vUV);
    float a;
    if (uShape == 0) a = 1.0 - smoothstep(0.0, 1.0, r);                         // soft glow
    else if (uShape == 1) a = smoothstep(0.62, 0.78, r) * (1.0 - smoothstep(0.84, 1.0, r)); // ring
    else if (uShape == 2) { vec2 q = abs(vUV); a = 1.0 - smoothstep(0.82, 1.0, max(q.x, q.y)); } // square
    else a = (1.0 - smoothstep(0.15, 1.0, r));                                   // shadow
    a *= uColor.a;
    frag = vec4(uColor.rgb * a, a);
}
"""

    const val PARTICLE_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec4 aColor;
layout(location=2) in float aSize;
uniform mat4 uVP;
uniform float uScale;
out vec4 vColor;
void main() {
    vColor = aColor;
    gl_Position = uVP * vec4(aPos, 1.0);
    gl_PointSize = clamp(aSize * uScale / gl_Position.w, 1.0, 256.0);
}
"""

    const val PARTICLE_FS = """#version 300 es
precision mediump float;
in vec4 vColor;
out vec4 frag;
void main() {
    float d = length(gl_PointCoord - vec2(0.5)) * 2.0;
    float a = 1.0 - smoothstep(0.0, 1.0, d);
    a = a * a * vColor.a;
    frag = vec4(vColor.rgb * a, a);
}
"""
}

class Program(vs: String, fs: String) {
    val id: Int
    private val locs = HashMap<String, Int>()

    init {
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, v)
        GLES30.glAttachShader(id, f)
        GLES30.glLinkProgram(id)
        val st = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, st, 0)
        if (st[0] == 0) throw RuntimeException("Link failed: " + GLES30.glGetProgramInfoLog(id))
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val st = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, st, 0)
        if (st[0] == 0) throw RuntimeException("Shader compile failed: " + GLES30.glGetShaderInfoLog(s))
        return s
    }

    fun use() = GLES30.glUseProgram(id)
    fun loc(name: String): Int = locs.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
    fun mat4(name: String, m: FloatArray) = GLES30.glUniformMatrix4fv(loc(name), 1, false, m, 0)
    fun vec3(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(loc(name), x, y, z)
    fun vec3(name: String, v: FloatArray) = GLES30.glUniform3f(loc(name), v[0], v[1], v[2])
    fun vec2(name: String, x: Float, y: Float) = GLES30.glUniform2f(loc(name), x, y)
    fun vec4(name: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(loc(name), x, y, z, w)
    fun f(name: String, v: Float) = GLES30.glUniform1f(loc(name), v)
    fun i(name: String, v: Int) = GLES30.glUniform1i(loc(name), v)
}

/** Static mesh with the [MeshBuilder] vertex layout. */
class Mesh(data: FloatArray) {
    private val vbo: Int
    val count = data.size / MeshBuilder.STRIDE

    init {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        val fb = floatBuffer(data.size)
        fb.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
    }

    fun draw() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = MeshBuilder.STRIDE * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, count)
    }
}

fun floatBuffer(n: Int): FloatBuffer =
    ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
