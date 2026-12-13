package com.magicchess.arena

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

class Program(vs: String, fs: String, defines: String = "") {
    val id: Int
    private val locs = HashMap<String, Int>()

    init {
        val v = compile(GLES30.GL_VERTEX_SHADER, inject(vs, defines))
        val f = compile(GLES30.GL_FRAGMENT_SHADER, inject(fs, defines))
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, v)
        GLES30.glAttachShader(id, f)
        GLES30.glLinkProgram(id)
        val st = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, st, 0)
        if (st[0] == 0) throw RuntimeException("Link failed: " + GLES30.glGetProgramInfoLog(id))
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
    }

    private fun inject(src: String, defines: String): String {
        val s = src.trimStart()
        val nl = s.indexOf('\n')
        return s.substring(0, nl + 1) + defines + "\n" + s.substring(nl + 1)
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
    fun mat4v(name: String, m: FloatArray, count: Int) { if (count > 0) GLES30.glUniformMatrix4fv(loc(name), count, false, m, 0) }
    fun vec3v(name: String, v: FloatArray, count: Int) { if (count > 0) GLES30.glUniform3fv(loc(name), count, v, 0) }
    fun vec4v(name: String, v: FloatArray, count: Int) { if (count > 0) GLES30.glUniform4fv(loc(name), count, v, 0) }
    fun vec3(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(loc(name), x, y, z)
    fun vec3(name: String, v: FloatArray) = GLES30.glUniform3f(loc(name), v[0], v[1], v[2])
    fun vec2(name: String, x: Float, y: Float) = GLES30.glUniform2f(loc(name), x, y)
    fun vec4(name: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(loc(name), x, y, z, w)
    fun vec4(name: String, v: FloatArray) = GLES30.glUniform4f(loc(name), v[0], v[1], v[2], v[3])
    fun f(name: String, v: Float) = GLES30.glUniform1f(loc(name), v)
    fun i(name: String, v: Int) = GLES30.glUniform1i(loc(name), v)
}

fun directBytes(n: Int): ByteBuffer = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
fun floatBuffer(n: Int): FloatBuffer = directBytes(n * 4).asFloatBuffer()

fun genBuffer(): Int { val a = IntArray(1); GLES30.glGenBuffers(1, a, 0); return a[0] }
fun genVao(): Int { val a = IntArray(1); GLES30.glGenVertexArrays(1, a, 0); return a[0] }
fun genTexture(): Int { val a = IntArray(1); GLES30.glGenTextures(1, a, 0); return a[0] }
fun genFbo(): Int { val a = IntArray(1); GLES30.glGenFramebuffers(1, a, 0); return a[0] }
fun genRbo(): Int { val a = IntArray(1); GLES30.glGenRenderbuffers(1, a, 0); return a[0] }

/** A range of indices inside a [GpuModel], with its own position quantisation. */
class SubMesh(val name: String, val byteOffset: Int, val count: Int, val lo: FloatArray, val scale: FloatArray)

/**
 * Several baked meshes packed in one vertex buffer and one index buffer. Vertex attributes are read
 * straight from the 20-byte baked layout.
 */
class GpuModel(meshes: List<MeshData>) {
    val vao: Int
    val vbo: Int
    val ibo: Int
    val subs: List<SubMesh>
    val indexType: Int

    init {
        val totalV = meshes.sumOf { it.vcount }
        val totalI = meshes.sumOf { it.indices.size }
        val wide = totalV >= 65536
        indexType = if (wide) GLES30.GL_UNSIGNED_INT else GLES30.GL_UNSIGNED_SHORT
        val indexSize = if (wide) 4 else 2
        val vb = directBytes(totalV * MeshData.STRIDE)
        val ib = directBytes(totalI * indexSize)
        val list = ArrayList<SubMesh>()
        var base = 0
        var ioff = 0
        for (m in meshes) {
            val src = m.vertices.duplicate()
            src.position(0).limit(m.vcount * MeshData.STRIDE)
            vb.put(src)
            for (k in m.indices) {
                if (wide) ib.putInt(k + base) else ib.putShort((k + base).toShort())
            }
            val scale = FloatArray(3) { m.hi[it] - m.lo[it] }
            list.add(SubMesh(m.name, ioff * indexSize, m.indices.size, m.lo, scale))
            base += m.vcount
            ioff += m.indices.size
        }
        vb.flip(); ib.flip()
        subs = list
        vbo = genBuffer()
        ibo = genBuffer()
        vao = genVao()
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vb.remaining(), vb, GLES30.GL_STATIC_DRAW)
        bindVertexLayout()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, ib.remaining(), ib, GLES30.GL_STATIC_DRAW)
        GLES30.glBindVertexArray(0)
    }

    fun index(name: String) = subs.indexOfFirst { it.name == name }

    /** Builds an extra VAO over the same buffers for instanced drawing; per-instance vec4s start at location 4. */
    fun instancedVao(instanceVbo: Int, vec4s: Int): Int {
        val v = genVao()
        GLES30.glBindVertexArray(v)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        bindVertexLayout()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
        for (k in 0 until vec4s) {
            GLES30.glEnableVertexAttribArray(4 + k)
            GLES30.glVertexAttribPointer(4 + k, 4, GLES30.GL_FLOAT, false, vec4s * 16, k * 16)
            GLES30.glVertexAttribDivisor(4 + k, 1)
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBindVertexArray(0)
        return v
    }

    private fun bindVertexLayout() {
        val s = MeshData.STRIDE
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_UNSIGNED_SHORT, true, s, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_BYTE, true, s, 8)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_UNSIGNED_BYTE, false, s, 12)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 2, GLES30.GL_UNSIGNED_BYTE, false, s, 16)
    }

    fun bind() = GLES30.glBindVertexArray(vao)

    /** Draws sub-mesh [i]; the model's VAO must be bound. */
    fun draw(p: Program, i: Int) {
        val s = subs[i]
        GLES30.glUniform3f(p.loc("uPosLo"), s.lo[0], s.lo[1], s.lo[2])
        GLES30.glUniform3f(p.loc("uPosScale"), s.scale[0], s.scale[1], s.scale[2])
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, s.count, indexType, s.byteOffset)
    }

    fun drawInstanced(p: Program, i: Int, n: Int) {
        val s = subs[i]
        GLES30.glUniform3f(p.loc("uPosLo"), s.lo[0], s.lo[1], s.lo[2])
        GLES30.glUniform3f(p.loc("uPosScale"), s.scale[0], s.scale[1], s.scale[2])
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, s.count, indexType, s.byteOffset, n)
    }
}

/** Re-encodes transformed copies of baked meshes into one mesh (used for the static hall). */
class MeshMerger(private val name: String) {
    private var px = FloatArray(4096)
    private var py = FloatArray(4096)
    private var pz = FloatArray(4096)
    private var rest = ByteArray(4096 * 14)
    private val idx = ArrayList<Int>()
    private var nv = 0

    private fun grow(n: Int) {
        if (n <= px.size) return
        val cap = maxOf(n, px.size * 2)
        px = px.copyOf(cap); py = py.copyOf(cap); pz = pz.copyOf(cap); rest = rest.copyOf(cap * 14)
    }

    /** Adds [m] turned by [yaw] radians about Y, scaled by [s] and moved to (tx, ty, tz). */
    fun add(m: MeshData, tx: Float, ty: Float, tz: Float, yaw: Float = 0f, s: Float = 1f) {
        val c = cos(yaw); val sn = sin(yaw)
        grow(nv + m.vcount)
        val tmp = ByteArray(MeshData.STRIDE)
        for (i in 0 until m.vcount) {
            val x = m.x(i); val y = m.y(i); val z = m.z(i)
            val k = nv + i
            px[k] = tx + s * (c * x + sn * z); py[k] = ty + s * y; pz[k] = tz + s * (-sn * x + c * z)
            m.vertices.position(i * MeshData.STRIDE)
            m.vertices.get(tmp)
            val nx = tmp[8] / 127f; val nz = tmp[10] / 127f
            tmp[8] = ((c * nx + sn * nz) * 127f).toInt().coerceIn(-127, 127).toByte()
            tmp[10] = ((-sn * nx + c * nz) * 127f).toInt().coerceIn(-127, 127).toByte()
            System.arraycopy(tmp, 6, rest, k * 14, 14)
        }
        m.vertices.position(0)
        for (k in m.indices) idx.add(k + nv)
        nv += m.vcount
    }

    fun build(): MeshData {
        val lo = FloatArray(3) { Float.MAX_VALUE }
        val hi = FloatArray(3) { -Float.MAX_VALUE }
        for (i in 0 until nv) {
            lo[0] = minOf(lo[0], px[i]); hi[0] = maxOf(hi[0], px[i])
            lo[1] = minOf(lo[1], py[i]); hi[1] = maxOf(hi[1], py[i])
            lo[2] = minOf(lo[2], pz[i]); hi[2] = maxOf(hi[2], pz[i])
        }
        for (k in 0 until 3) if (hi[k] - lo[k] < 1e-5f) hi[k] = lo[k] + 1e-5f
        val vb = ByteBuffer.allocate(nv * MeshData.STRIDE).order(ByteOrder.LITTLE_ENDIAN)
        fun q(v: Float, k: Int) = ((v - lo[k]) / (hi[k] - lo[k]) * 65535f + 0.5f).toInt().coerceIn(0, 65535).toShort()
        for (i in 0 until nv) {
            vb.putShort(q(px[i], 0)); vb.putShort(q(py[i], 1)); vb.putShort(q(pz[i], 2))
            vb.put(rest, i * 14, 14)
        }
        vb.flip()
        return MeshData(name, lo, hi, nv, vb, idx.toIntArray())
    }
}

/** A colour render target: texture plus framebuffer, optionally with a depth renderbuffer. */
class Target(val w: Int, val h: Int, internal: Int, format: Int, type: Int, depth: Boolean = false) {
    val tex = genTexture()
    val fbo = genFbo()
    private var depthRbo = 0

    init {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
        if (depth) {
            depthRbo = genRbo()
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthRbo)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthRbo)
        }
    }

    val complete: Boolean
        get() {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }

    fun release() {
        GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (depthRbo != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(depthRbo), 0)
    }
}

/** Multisampled colour + depth renderbuffers; resolved into a [Target] with a blit. */
class MsaaTarget(val w: Int, val h: Int, internal: Int, samples: Int) {
    val fbo = genFbo()
    private val color = genRbo()
    private val depth = genRbo()

    init {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, color)
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, internal, w, h)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, color)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depth)
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, GLES30.GL_DEPTH_COMPONENT24, w, h)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depth)
    }

    val complete: Boolean
        get() {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        GLES30.glDeleteRenderbuffers(2, intArrayOf(color, depth), 0)
    }
}

/** Depth texture with hardware comparison, for the moonlight shadow map. */
class ShadowMap(val size: Int) {
    val tex = genTexture()
    val fbo = genFbo()

    init {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, size, size, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_MODE, GLES30.GL_COMPARE_REF_TO_TEXTURE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_FUNC, GLES30.GL_LEQUAL)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, tex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
    }

    val complete: Boolean
        get() {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }
}

/**
 * Tileable 64^3 RGBA noise used for all stone detail: R and G are two independent fractal noises,
 * B is the Worley F1 distance and A is F2 - F1 (cell borders).
 */
object NoiseVolume {
    const val N = 64

    fun create(): Int {
        val r = fbm(4, 4, 11)
        val g = fbm(4, 4, 23)
        val f = worley(8, 5)
        normalise(r); normalise(g)
        val buf = directBytes(N * N * N * 4)
        for (i in 0 until N * N * N) {
            buf.put(byte(r[i])); buf.put(byte(g[i])); buf.put(byte(f[0][i])); buf.put(byte(f[1][i]))
        }
        buf.flip()
        val tex = genTexture()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, tex)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8, N, N, N, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_3D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_REPEAT)
        return tex
    }

    private fun byte(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()

    private fun normalise(a: FloatArray) {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (v in a) { if (v < lo) lo = v; if (v > hi) hi = v }
        val k = 1f / (hi - lo)
        for (i in a.indices) a[i] = (a[i] - lo) * k
    }

    private fun hash(x: Int, y: Int, z: Int, s: Int): Int {
        var h = x * 374761393 + y * 668265263 + z * 1274126177 + s * 1103515245
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    /** Periodic gradient noise summed over [octaves], starting at [period] lattice cells per tile. */
    private fun fbm(period: Int, octaves: Int, seed: Int): FloatArray {
        val out = FloatArray(N * N * N)
        var p = period
        var amp = 1f
        for (o in 0 until octaves) {
            val n3 = p * p * p
            val gx = FloatArray(n3); val gy = FloatArray(n3); val gz = FloatArray(n3)
            for (i in 0 until n3) {
                val h = hash(i % p, (i / p) % p, i / (p * p), seed + o * 31)
                val a = ((h and 0xFFFF) / 65535f) * 6.2831853f
                val zc = (((h ushr 16) and 0x7FFF) / 32767f) * 2f - 1f
                val rr = sqrt(1f - zc * zc)
                gx[i] = rr * cos(a); gy[i] = rr * sin(a); gz[i] = zc
            }
            val cell = N.toFloat() / p
            for (z in 0 until N) for (y in 0 until N) for (x in 0 until N) {
                val fx = x / cell; val fy = y / cell; val fz = z / cell
                val ix = floor(fx).toInt(); val iy = floor(fy).toInt(); val iz = floor(fz).toInt()
                val tx = fx - ix; val ty = fy - iy; val tz = fz - iz
                val ux = fade(tx); val uy = fade(ty); val uz = fade(tz)
                var acc = 0f
                for (c in 0 until 8) {
                    val dx = c and 1; val dy = (c shr 1) and 1; val dz = (c shr 2) and 1
                    val gi = ((ix + dx) % p) + ((iy + dy) % p) * p + ((iz + dz) % p) * p * p
                    val d = gx[gi] * (tx - dx) + gy[gi] * (ty - dy) + gz[gi] * (tz - dz)
                    val w = (if (dx == 1) ux else 1 - ux) * (if (dy == 1) uy else 1 - uy) * (if (dz == 1) uz else 1 - uz)
                    acc += d * w
                }
                out[x + y * N + z * N * N] += acc * amp
            }
            p *= 2
            amp *= 0.5f
        }
        return out
    }

    private fun worley(cells: Int, seed: Int): Array<FloatArray> {
        val n3 = cells * cells * cells
        val fpx = FloatArray(n3); val fpy = FloatArray(n3); val fpz = FloatArray(n3)
        for (i in 0 until n3) {
            val h = hash(i % cells, (i / cells) % cells, i / (cells * cells), seed)
            fpx[i] = (h and 1023) / 1023f
            fpy[i] = ((h ushr 10) and 1023) / 1023f
            fpz[i] = ((h ushr 20) and 1023) / 1023f
        }
        val f1 = FloatArray(N * N * N); val f21 = FloatArray(N * N * N)
        val cell = N.toFloat() / cells
        for (z in 0 until N) for (y in 0 until N) for (x in 0 until N) {
            val fx = (x + 0.5f) / cell; val fy = (y + 0.5f) / cell; val fz = (z + 0.5f) / cell
            val cx = floor(fx).toInt(); val cy = floor(fy).toInt(); val cz = floor(fz).toInt()
            var d1 = 9f; var d2 = 9f
            for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
                val ix = cx + dx; val iy = cy + dy; val iz = cz + dz
                val k = ((ix % cells + cells) % cells) + ((iy % cells + cells) % cells) * cells +
                    ((iz % cells + cells) % cells) * cells * cells
                val px = ix + fpx[k] - fx; val py = iy + fpy[k] - fy; val pz = iz + fpz[k] - fz
                val d = px * px + py * py + pz * pz
                if (d < d1) { d2 = d1; d1 = d } else if (d < d2) d2 = d
            }
            val a = sqrt(d1); val b = sqrt(d2)
            val i = x + y * N + z * N * N
            f1[i] = (a / 1.1f).coerceIn(0f, 1f)
            f21[i] = ((b - a) / 0.9f).coerceIn(0f, 1f)
        }
        return arrayOf(f1, f21)
    }

    private fun fade(t: Float) = t * t * t * (t * (t * 6f - 15f) + 10f)
}
