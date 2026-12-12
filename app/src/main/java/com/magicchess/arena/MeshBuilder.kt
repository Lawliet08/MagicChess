package com.magicchess.arena

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds interleaved vertex data: position(3) normal(3) color(4).
 * The color's alpha channel selects the material (see [Mat]).
 */
class MeshBuilder {
    companion object {
        const val STRIDE = 10
    }

    private var buf = FloatArray(4096)
    private var size = 0
    var color = Mat.STONE
    private var xf = M4.identity()
    private val stack = ArrayList<FloatArray>()

    fun push(m: FloatArray) { stack.add(xf); xf = M4.mul(xf, m) }
    fun pop() { xf = stack.removeAt(stack.size - 1) }
    inline fun with(m: FloatArray, block: () -> Unit) { push(m); block(); pop() }
    inline fun color(c: FloatArray, block: () -> Unit) { val old = color; color = c; block(); color = old }

    val vertexCount get() = size / STRIDE
    fun toArray(): FloatArray = buf.copyOf(size)

    private fun put(v: Float) {
        if (size == buf.size) buf = buf.copyOf(buf.size * 2)
        buf[size++] = v
    }

    private fun vertex(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float) {
        val m = xf
        put(m[0] * px + m[4] * py + m[8] * pz + m[12])
        put(m[1] * px + m[5] * py + m[9] * pz + m[13])
        put(m[2] * px + m[6] * py + m[10] * pz + m[14])
        var tx = m[0] * nx + m[4] * ny + m[8] * nz
        var ty = m[1] * nx + m[5] * ny + m[9] * nz
        var tz = m[2] * nx + m[6] * ny + m[10] * nz
        val l = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)
        tx /= l; ty /= l; tz /= l
        put(tx); put(ty); put(tz)
        put(color[0]); put(color[1]); put(color[2]); put(color[3])
    }

    /**
     * Surface of revolution around the Y axis. [profile] holds (radius, y) pairs, bottom to top.
     * Normals are smoothed across gentle bends and kept sharp across hard corners.
     */
    fun lathe(profile: FloatArray, seg: Int = 24) {
        val n = profile.size / 2
        if (n < 2) return
        // per-segment 2D normals (nr, ny)
        val sn = Array(n - 1) { i ->
            val dr = profile[(i + 1) * 2] - profile[i * 2]
            val dy = profile[(i + 1) * 2 + 1] - profile[i * 2 + 1]
            val l = sqrt(dr * dr + dy * dy).coerceAtLeast(1e-6f)
            floatArrayOf(dy / l, -dr / l)
        }
        fun normalAt(seg: Int, end: Int): FloatArray {
            val own = sn[seg]
            val nb = if (end == 0) seg - 1 else seg + 1
            if (nb < 0 || nb >= sn.size) return own
            val other = sn[nb]
            val dot = own[0] * other[0] + own[1] * other[1]
            if (acos(dot.coerceIn(-1f, 1f)) > 0.75f) return own
            val r = own[0] + other[0]; val y = own[1] + other[1]
            val l = sqrt(r * r + y * y).coerceAtLeast(1e-6f)
            return floatArrayOf(r / l, y / l)
        }
        for (i in 0 until n - 1) {
            val r0 = profile[i * 2]; val y0 = profile[i * 2 + 1]
            val r1 = profile[i * 2 + 2]; val y1 = profile[i * 2 + 3]
            if (abs(r0 - r1) < 1e-6f && abs(y0 - y1) < 1e-6f) continue
            val n0 = normalAt(i, 0); val n1 = normalAt(i, 1)
            for (k in 0 until seg) {
                val a0 = (k.toFloat() / seg * 2 * PI).toFloat()
                val a1 = ((k + 1).toFloat() / seg * 2 * PI).toFloat()
                val c0 = cos(a0); val s0 = sin(a0); val c1 = cos(a1); val s1 = sin(a1)
                // quad: (a0,y0) (a1,y0) (a1,y1) (a0,y1)
                vertex(r0 * c0, y0, r0 * s0, n0[0] * c0, n0[1], n0[0] * s0)
                vertex(r0 * c1, y0, r0 * s1, n0[0] * c1, n0[1], n0[0] * s1)
                vertex(r1 * c1, y1, r1 * s1, n1[0] * c1, n1[1], n1[0] * s1)
                vertex(r0 * c0, y0, r0 * s0, n0[0] * c0, n0[1], n0[0] * s0)
                vertex(r1 * c1, y1, r1 * s1, n1[0] * c1, n1[1], n1[0] * s1)
                vertex(r1 * c0, y1, r1 * s0, n1[0] * c0, n1[1], n1[0] * s0)
            }
        }
    }

    fun ellipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, su: Int = 18, sv: Int = 12) {
        fun pt(u: Int, v: Int) {
            val th = (u.toFloat() / su * 2 * PI).toFloat()
            val ph = (v.toFloat() / sv * PI).toFloat()
            val x = sin(ph) * cos(th); val y = cos(ph); val z = sin(ph) * sin(th)
            vertex(cx + x * rx, cy + y * ry, cz + z * rz, x / rx, y / ry, z / rz)
        }
        for (v in 0 until sv) for (u in 0 until su) {
            pt(u, v); pt(u + 1, v); pt(u + 1, v + 1)
            pt(u, v); pt(u + 1, v + 1); pt(u, v + 1)
        }
    }

    fun sphere(cx: Float, cy: Float, cz: Float, r: Float, su: Int = 16, sv: Int = 10) = ellipsoid(cx, cy, cz, r, r, r, su, sv)

    fun box(cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float) {
        fun face(nx: Float, ny: Float, nz: Float, ux: Float, uy: Float, uz: Float, vx: Float, vy: Float, vz: Float) {
            val ox = cx + nx * hx; val oy = cy + ny * hy; val oz = cz + nz * hz
            val ax = ux * hx; val ay = uy * hy; val az = uz * hz
            val bx = vx * hx; val by = vy * hy; val bz = vz * hz
            vertex(ox - ax - bx, oy - ay - by, oz - az - bz, nx, ny, nz)
            vertex(ox + ax - bx, oy + ay - by, oz + az - bz, nx, ny, nz)
            vertex(ox + ax + bx, oy + ay + by, oz + az + bz, nx, ny, nz)
            vertex(ox - ax - bx, oy - ay - by, oz - az - bz, nx, ny, nz)
            vertex(ox + ax + bx, oy + ay + by, oz + az + bz, nx, ny, nz)
            vertex(ox - ax + bx, oy - ay + by, oz - az + bz, nx, ny, nz)
        }
        face(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        face(-1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f)
        face(0f, 1f, 0f, 0f, 0f, 1f, 1f, 0f, 0f)
        face(0f, -1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        face(0f, 0f, 1f, 1f, 0f, 0f, 0f, 1f, 0f)
        face(0f, 0f, -1f, 0f, 1f, 0f, 1f, 0f, 0f)
    }

    /** Capped (possibly tapered) cylinder from point a to point b. */
    fun tube(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r0: Float, r1: Float, seg: Int = 12) {
        var dx = bx - ax; var dy = by - ay; var dz = bz - az
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-6f) return
        dx /= len; dy /= len; dz /= len
        // pick a helper axis not parallel to d
        var hx = 1f; var hy = 0f; var hz = 0f
        if (abs(dx) > 0.9f) { hx = 0f; hz = 1f }
        // u = normalize(h x d), w = d x u
        var ux = hy * dz - hz * dy; var uy = hz * dx - hx * dz; var uz = hx * dy - hy * dx
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val wx = dy * uz - dz * uy; val wy = dz * ux - dx * uz; val wz = dx * uy - dy * ux
        val m = floatArrayOf(ux, uy, uz, 0f, dx, dy, dz, 0f, wx, wy, wz, 0f, ax, ay, az, 1f)
        push(m)
        if (r1 > 0f) lathe(floatArrayOf(0f, 0f, r0, 0f, r1, len, 0f, len), seg)
        else lathe(floatArrayOf(0f, 0f, r0, 0f, 0f, len), seg)
        pop()
    }
}

/** Material colors; alpha encodes the material type for the shader. */
object Mat {
    /** Marble/obsidian stone, tinted per side. */
    val STONE = floatArrayOf(1f, 1f, 1f, 1f)
    val STONE_SHADE = floatArrayOf(0.82f, 0.82f, 0.82f, 1f)
    /** Precious-metal trim, tinted per side (gold / silver). */
    val TRIM = floatArrayOf(1f, 1f, 1f, 0.1f)
    /** Steel blades. */
    val STEEL = floatArrayOf(0.78f, 0.8f, 0.86f, 0.45f)
    /** Plain matte materials. */
    val WOOD = floatArrayOf(0.42f, 0.29f, 0.18f, 0.75f)
    val DARK = floatArrayOf(0.06f, 0.05f, 0.06f, 0.75f)
    val WAX = floatArrayOf(0.95f, 0.9f, 0.78f, 0.75f)
    fun plain(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b, 0.75f)
    fun marble(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b, 1f)
}
