package com.magicchess.arena

import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

object Sprite {
    const val SMOKE = 0
    const val GLOW = 1
    const val SPARK = 2
    const val FIRE = 3
    const val BEAM = 4
    const val RING = 5
    const val RUNE = 6
    const val DOT = 7
    const val SHADOW = 8
    const val SQUARE = 9
    const val MOTE = 10
    const val GROUND_GLOW = 11
    const val FLOATS = 16
}

/** Height of the walkable surface: tiles, the raised frame, or the hall floor. */
object Ground {
    var frameHalf = 4.66f
    const val FLOOR = -0.4f
    const val FRAME_TOP = 0.035f

    fun y(x: Float, z: Float): Float {
        val m = max(abs(x), abs(z))
        return if (m < 4.0f) 0f else if (m < frameHalf) FRAME_TOP else FLOOR
    }
}

/** Free-flying sprites with simple ballistic motion. */
class Particles(private val max: Int) {
    private val px = FloatArray(max); private val py = FloatArray(max); private val pz = FloatArray(max)
    private val vx = FloatArray(max); private val vy = FloatArray(max); private val vz = FloatArray(max)
    private val life = FloatArray(max); private val maxLife = FloatArray(max)
    private val size = FloatArray(max); private val grow = FloatArray(max)
    private val cr = FloatArray(max); private val cg = FloatArray(max); private val cb = FloatArray(max); private val ca = FloatArray(max)
    private val type = IntArray(max)
    private val seed = FloatArray(max)
    private val drag = FloatArray(max); private val grav = FloatArray(max)
    private val rot = FloatArray(max); private val spin = FloatArray(max)
    private val stretch = FloatArray(max)
    private val fadeIn = FloatArray(max)
    private val fixed = BooleanArray(max)
    private val ax = FloatArray(max); private val ay = FloatArray(max); private val az = FloatArray(max)
    private var last = -1
    var count = 0
        private set

    fun spawn(
        t: Int, x: Float, y: Float, z: Float, vx0: Float, vy0: Float, vz0: Float,
        lifeS: Float, sz: Float, r: Float, g: Float, b: Float, a: Float,
        growRate: Float = 0f, dragK: Float = 0f, gravity: Float = 0f, streak: Float = 0f, fade: Float = 0.1f,
    ) {
        if (count >= max) { last = -1; return }
        val i = count++
        last = i
        fixed[i] = false
        type[i] = t
        px[i] = x; py[i] = y; pz[i] = z
        vx[i] = vx0; vy[i] = vy0; vz[i] = vz0
        life[i] = lifeS; maxLife[i] = lifeS
        size[i] = sz; grow[i] = growRate
        cr[i] = r; cg[i] = g; cb[i] = b; ca[i] = a
        seed[i] = Random.nextFloat() * 10f
        drag[i] = dragK; grav[i] = gravity
        rot[i] = Random.nextFloat() * 6.283f
        spin[i] = (Random.nextFloat() - 0.5f) * 1.2f
        stretch[i] = streak
        fadeIn[i] = fade
    }

    /** Gives the sprite spawned last a fixed axis (beams, trails) instead of one from its velocity. */
    fun axisLast(x: Float, y: Float, z: Float) {
        val i = last
        if (i < 0) return
        fixed[i] = true; ax[i] = x; ay[i] = y; az[i] = z
    }

    fun clear() { count = 0; last = -1 }

    fun update(dt: Float) {
        var i = 0
        while (i < count) {
            life[i] -= dt
            if (life[i] <= 0f) { removeAt(i); continue }
            vy[i] += grav[i] * dt
            val k = 1f / (1f + drag[i] * dt)
            vx[i] *= k; vy[i] *= k; vz[i] *= k
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt
            size[i] = max(0.005f, size[i] + grow[i] * dt)
            rot[i] += spin[i] * dt
            if (type[i] == Sprite.SPARK) {
                val g = Ground.y(px[i], pz[i])
                if (py[i] < g + 0.005f) {
                    py[i] = g + 0.005f
                    if (vy[i] < 0f) { vy[i] = -vy[i] * 0.35f; vx[i] *= 0.55f; vz[i] *= 0.55f }
                }
            }
            i++
        }
    }

    private fun removeAt(i: Int) {
        val j = --count
        if (i == j) return
        px[i] = px[j]; py[i] = py[j]; pz[i] = pz[j]
        vx[i] = vx[j]; vy[i] = vy[j]; vz[i] = vz[j]
        life[i] = life[j]; maxLife[i] = maxLife[j]
        size[i] = size[j]; grow[i] = grow[j]
        cr[i] = cr[j]; cg[i] = cg[j]; cb[i] = cb[j]; ca[i] = ca[j]
        type[i] = type[j]; seed[i] = seed[j]; drag[i] = drag[j]; grav[i] = grav[j]
        rot[i] = rot[j]; spin[i] = spin[j]; stretch[i] = stretch[j]; fadeIn[i] = fadeIn[j]
        fixed[i] = fixed[j]; ax[i] = ax[j]; ay[i] = ay[j]; az[i] = az[j]
        if (last == j) last = i
    }

    /** Writes sprites whose blending class matches: smoke first (alpha), then everything additive. */
    fun write(buf: FloatBuffer, smoke: Boolean): Int {
        var n = 0
        for (i in 0 until count) {
            if ((type[i] == Sprite.SMOKE) != smoke) continue
            if (buf.remaining() < Sprite.FLOATS) break
            val age = 1f - life[i] / maxLife[i]
            val fi = if (fadeIn[i] > 0f) min(1f, age / fadeIn[i]) else 1f
            val alpha = when (type[i]) {
                Sprite.SMOKE -> ca[i] * fi * (1f - age) * (1f - age)
                Sprite.FIRE -> ca[i] * fi
                Sprite.MOTE -> ca[i] * fi * min(1f, (1f - age) * 3f)
                else -> ca[i] * fi * (1f - age)
            }
            buf.put(px[i]).put(py[i]).put(pz[i]).put(size[i])
            buf.put(cr[i]).put(cg[i]).put(cb[i]).put(alpha)
            if (fixed[i]) buf.put(ax[i]).put(ay[i]).put(az[i]).put(type[i].toFloat())
            else {
                val s = stretch[i]
                buf.put(vx[i] * s).put(vy[i] * s).put(vz[i] * s).put(type[i].toFloat())
            }
            buf.put(seed[i]).put(age).put(0f).put(rot[i])
            n++
        }
        return n
    }
}

/** One broken-off piece of a statue: a rigid body bouncing on the board. */
class Chunk(
    val model: StatueModel,
    val frag: Int,
    val team: Int,
    val scale: Float,
    val noiseOfs: FloatArray,
) {
    val pos = FloatArray(3)
    val q = floatArrayOf(0f, 0f, 0f, 1f)
    val v = FloatArray(3)
    val w = FloatArray(3)
    var invMass = 1f
    var invI = 1f
    var radius = 0.05f
    lateinit var hull: FloatArray
    var sleeping = false
    var still = 0f
    var age = 0f
    var life = 8f
    var dissolve = 0f
    val matrix = FloatArray(16)
    val rotM = FloatArray(9)

    fun updateRot() {
        val x = q[0]; val y = q[1]; val z = q[2]; val ww = q[3]
        rotM[0] = 1 - 2 * (y * y + z * z); rotM[1] = 2 * (x * y + z * ww); rotM[2] = 2 * (x * z - y * ww)
        rotM[3] = 2 * (x * y - z * ww); rotM[4] = 1 - 2 * (x * x + z * z); rotM[5] = 2 * (y * z + x * ww)
        rotM[6] = 2 * (x * z + y * ww); rotM[7] = 2 * (y * z - x * ww); rotM[8] = 1 - 2 * (x * x + y * y)
    }

    /** World matrix mapping rest-space fragment vertices: T(pos) * R * S * T(-centroid). */
    fun buildMatrix() {
        val f = model.data.frags[frag]
        val s = scale
        val r = rotM
        for (c in 0 until 3) for (row in 0 until 3) matrix[c * 4 + row] = r[c * 3 + row] * s
        matrix[3] = 0f; matrix[7] = 0f; matrix[11] = 0f; matrix[15] = 1f
        val cx = f.cx; val cy = f.cy; val cz = f.cz
        matrix[12] = pos[0] - (matrix[0] * cx + matrix[4] * cy + matrix[8] * cz)
        matrix[13] = pos[1] - (matrix[1] * cx + matrix[5] * cy + matrix[9] * cz)
        matrix[14] = pos[2] - (matrix[2] * cx + matrix[6] * cy + matrix[10] * cz)
    }
}

/** A standing statue's footprint, so rubble is shoved aside instead of passing through. */
class Collider(var x: Float, var z: Float, var r: Float, var h: Float)

/** Rubble: rigid fragments plus instanced gravel. */
class Rubble {
    val chunks = ArrayList<Chunk>()

    // gravel, structure of arrays
    val maxPebbles = 900
    var pebbles = 0
        private set
    private val gx = FloatArray(maxPebbles); private val gy = FloatArray(maxPebbles); private val gz = FloatArray(maxPebbles)
    private val gvx = FloatArray(maxPebbles); private val gvy = FloatArray(maxPebbles); private val gvz = FloatArray(maxPebbles)
    private val gq = FloatArray(maxPebbles * 4)
    private val gw = FloatArray(maxPebbles * 3)
    private val gs = FloatArray(maxPebbles)
    private val gcol = FloatArray(maxPebbles * 3)
    private val gage = FloatArray(maxPebbles)
    private val glife = FloatArray(maxPebbles)
    private val grest = BooleanArray(maxPebbles)

    /** Called when a chunk starts to crumble away, so the scene can puff dust. */
    var onCrumble: ((Chunk) -> Unit)? = null

    /** True while any fragment or pebble is still flying, tumbling or sliding. */
    var moving = false
        private set
    var onThud: ((Float, Float, Float, Float) -> Unit)? = null

    fun clear() { chunks.clear(); pebbles = 0 }

    fun addPebble(x: Float, y: Float, z: Float, vx: Float, vy: Float, vz: Float, s: Float, r: Float, g: Float, b: Float, life: Float) {
        val i = if (pebbles < maxPebbles) pebbles++ else Random.nextInt(maxPebbles)
        gx[i] = x; gy[i] = y; gz[i] = z; gvx[i] = vx; gvy[i] = vy; gvz[i] = vz
        val ax = Random.nextFloat() - 0.5f; val ay = Random.nextFloat() - 0.5f; val az = Random.nextFloat() - 0.5f
        val l = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(1e-3f)
        val ang = Random.nextFloat() * 6.283f
        val sh = kotlin.math.sin(ang / 2)
        gq[i * 4] = ax / l * sh; gq[i * 4 + 1] = ay / l * sh; gq[i * 4 + 2] = az / l * sh; gq[i * 4 + 3] = kotlin.math.cos(ang / 2)
        gw[i * 3] = (Random.nextFloat() - 0.5f) * 30f; gw[i * 3 + 1] = (Random.nextFloat() - 0.5f) * 30f; gw[i * 3 + 2] = (Random.nextFloat() - 0.5f) * 30f
        gs[i] = s
        gcol[i * 3] = r; gcol[i * 3 + 1] = g; gcol[i * 3 + 2] = b
        gage[i] = 0f; glife[i] = life; grest[i] = false
    }

    fun update(dt: Float, colliders: List<Collider>) {
        val sub = if (dt > 0.02f) 3 else 2
        val h = dt / sub
        repeat(sub) { stepChunks(h, colliders) }
        val it = chunks.iterator()
        while (it.hasNext()) {
            val c = it.next()
            c.age += dt
            if (c.age > c.life) {
                if (c.dissolve == 0f) onCrumble?.invoke(c)
                c.dissolve += dt / 1.4f
                if (c.dissolve >= 1f) { it.remove(); continue }
            }
            c.updateRot()
            c.buildMatrix()
        }
        stepPebbles(dt, colliders)
        var m = false
        for (c in chunks) if (!c.sleeping) { m = true; break }
        if (!m) for (i in 0 until pebbles) if (!grest[i]) { m = true; break }
        moving = m
    }

    private fun stepChunks(dt: Float, colliders: List<Collider>) {
        val n = chunks.size
        for (c in chunks) {
            if (c.sleeping) continue
            c.v[1] -= 9.8f * dt
            for (k in 0 until 3) c.pos[k] += c.v[k] * dt
            // integrate orientation
            val wx = c.w[0]; val wy = c.w[1]; val wz = c.w[2]
            val qx = c.q[0]; val qy = c.q[1]; val qz = c.q[2]; val qw = c.q[3]
            c.q[0] += 0.5f * dt * (wx * qw + wy * qz - wz * qy)
            c.q[1] += 0.5f * dt * (wy * qw + wz * qx - wx * qz)
            c.q[2] += 0.5f * dt * (wz * qw + wx * qy - wy * qx)
            c.q[3] += 0.5f * dt * (-wx * qx - wy * qy - wz * qz)
            val ql = sqrt(c.q[0] * c.q[0] + c.q[1] * c.q[1] + c.q[2] * c.q[2] + c.q[3] * c.q[3])
            for (k in 0 until 4) c.q[k] /= ql
            c.updateRot()
            contacts(c, dt)
            // statues push rubble aside
            for (col in colliders) {
                val dx = c.pos[0] - col.x; val dz = c.pos[2] - col.z
                val rr = col.r + c.radius * 0.5f
                val d2 = dx * dx + dz * dz
                if (d2 < rr * rr && c.pos[1] < col.h) {
                    val d = sqrt(d2).coerceAtLeast(1e-4f)
                    val nx = dx / d; val nz = dz / d
                    c.pos[0] += nx * (rr - d); c.pos[2] += nz * (rr - d)
                    val vn = c.v[0] * nx + c.v[2] * nz
                    if (vn < 0f) { c.v[0] -= nx * vn * 1.4f; c.v[2] -= nz * vn * 1.4f }
                }
            }
            val sp = c.v[0] * c.v[0] + c.v[1] * c.v[1] + c.v[2] * c.v[2]
            val sw = c.w[0] * c.w[0] + c.w[1] * c.w[1] + c.w[2] * c.w[2]
            if (sp < 0.01f && sw < 0.15f && c.pos[1] < Ground.y(c.pos[0], c.pos[2]) + c.radius * 1.2f) {
                c.still += dt
                if (c.still > 0.5f) { c.sleeping = true; c.v.fill(0f); c.w.fill(0f) }
            } else c.still = 0f
        }
        // chunks knock into each other (spheres)
        for (i in 0 until n) {
            val a = chunks[i]
            for (j in i + 1 until n) {
                val b = chunks[j]
                if (a.sleeping && b.sleeping) continue
                val dx = b.pos[0] - a.pos[0]; val dy = b.pos[1] - a.pos[1]; val dz = b.pos[2] - a.pos[2]
                val rr = (a.radius + b.radius) * 0.5f
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 >= rr * rr || d2 < 1e-10f) continue
                val d = sqrt(d2)
                val nx = dx / d; val ny = dy / d; val nz = dz / d
                val pen = rr - d
                val wa = a.invMass / (a.invMass + b.invMass); val wb = 1f - wa
                if (!a.sleeping) { a.pos[0] -= nx * pen * wa; a.pos[1] -= ny * pen * wa; a.pos[2] -= nz * pen * wa }
                if (!b.sleeping) { b.pos[0] += nx * pen * wb; b.pos[1] += ny * pen * wb; b.pos[2] += nz * pen * wb }
                val rv = (b.v[0] - a.v[0]) * nx + (b.v[1] - a.v[1]) * ny + (b.v[2] - a.v[2]) * nz
                if (rv < 0f) {
                    val j0 = -1.25f * rv / (a.invMass + b.invMass)
                    for (k in 0 until 3) {
                        val nk = if (k == 0) nx else if (k == 1) ny else nz
                        a.v[k] -= nk * j0 * a.invMass
                        b.v[k] += nk * j0 * b.invMass
                    }
                    if (rv < -0.6f) { a.sleeping = false; b.sleeping = false; a.still = 0f; b.still = 0f }
                }
            }
        }
    }

    private val r = FloatArray(3)
    private val around = FloatArray(64)

    /**
     * Whether a piece's centre of mass is over what it stands on: one supporting corner is right under it,
     * or the directions to the supporting corners (the first [n] of [around]) leave no gap wider than half
     * a turn, so they surround it.
     */
    private fun supported(n: Int, under: Boolean): Boolean {
        if (under) return true
        if (n < 2) return false
        for (i in 1 until n) {
            val a = around[i]
            var j = i - 1
            while (j >= 0 && around[j] > a) { around[j + 1] = around[j]; j-- }
            around[j + 1] = a
        }
        var gap = around[0] + 2f * PI.toFloat() - around[n - 1]
        for (i in 1 until n) gap = max(gap, around[i] - around[i - 1])
        return gap <= PI.toFloat() + 0.05f
    }

    private fun contacts(c: Chunk, dt: Float) {
        val hull = c.hull
        var deepest = 0f
        var touching = false
        var resting = false
        var thud = 0f
        // hull corners on the board or within a centimetre of it: what the piece stands on
        var near = 0
        var nearX = 0f; var nearY = 0f; var nearZ = 0f
        var dirs = 0
        var under = false
        val underR = 0.05f * c.radius
        val m = c.rotM
        for (k in 0 until hull.size / 3) {
            val hx = hull[k * 3]; val hy = hull[k * 3 + 1]; val hz = hull[k * 3 + 2]
            r[0] = m[0] * hx + m[3] * hy + m[6] * hz
            r[1] = m[1] * hx + m[4] * hy + m[7] * hz
            r[2] = m[2] * hx + m[5] * hy + m[8] * hz
            val px = c.pos[0] + r[0]; val py = c.pos[1] + r[1]; val pz = c.pos[2] + r[2]
            val g = Ground.y(px, pz)
            val pen = g - py
            if (pen > -0.012f) {
                near++; nearX += r[0]; nearY += r[1]; nearZ += r[2]
                if (r[0] * r[0] + r[2] * r[2] < underR * underR) under = true
                else if (dirs < around.size) around[dirs++] = atan2(r[2], r[0])
            }
            if (pen <= 0f) continue
            touching = true
            if (pen > deepest) deepest = pen
            // velocity of the contact point: v + w x r
            var vpx = c.v[0] + c.w[1] * r[2] - c.w[2] * r[1]
            var vpy = c.v[1] + c.w[2] * r[0] - c.w[0] * r[2]
            var vpz = c.v[2] + c.w[0] * r[1] - c.w[1] * r[0]
            if (vpy >= 0f) continue
            // A slow contact is a piece lying on the board. It is held up below without an impulse at
            // the corner: a fragment's small inertia turns that into spin, and it would rock forever.
            if (vpy > -0.4f) { resting = true; continue }
            // normal impulse; (r x n) = (-rz, 0, rx)
            val rnx = -r[2]; val rnz = r[0]
            val kn = c.invMass + c.invI * (rnx * rnx + rnz * rnz)
            val e = if (vpy < -1.2f) 0.28f else 0.05f
            val j = -(1f + e) * vpy / kn
            if (-vpy > thud) thud = -vpy
            c.v[1] += j * c.invMass
            c.w[0] += c.invI * rnx * j
            c.w[2] += c.invI * rnz * j
            // friction
            vpx = c.v[0] + c.w[1] * r[2] - c.w[2] * r[1]
            vpz = c.v[2] + c.w[0] * r[1] - c.w[1] * r[0]
            val s = sqrt(vpx * vpx + vpz * vpz)
            if (s > 1e-4f) {
                val tx = vpx / s; val tz = vpz / s
                // r x t = (ry*tz, rz*tx - rx*tz, -ry*tx)
                val ctx = r[1] * tz; val cty = r[2] * tx - r[0] * tz; val ctz = -r[1] * tx
                val kt = c.invMass + c.invI * (ctx * ctx + cty * cty + ctz * ctz)
                val jt = min(s / kt, 0.65f * j)
                c.v[0] -= tx * jt * c.invMass; c.v[2] -= tz * jt * c.invMass
                c.w[0] -= c.invI * ctx * jt; c.w[1] -= c.invI * cty * jt; c.w[2] -= c.invI * ctz * jt
            }
        }
        if (touching) {
            c.pos[1] += deepest * 0.8f
            if (resting && c.v[1] < 0f) c.v[1] = 0f
            val stable = supported(dirs, under)
            if (resting && !stable) {
                // Balanced on a corner or an edge with its weight hanging off to one side, a piece tips
                // over: its weight turns it about what it stands on (inertia about that point, by parallel axes).
                val ax = nearX / near; val ay = nearY / near; val az = nearZ / near
                val pivotI = 1f / c.invI + (ax * ax + ay * ay + az * az) / c.invMass
                val k = 9.8f / c.invMass / pivotI * dt
                c.w[0] -= az * k
                c.w[2] += ax * k
            }
            // once a piece lies steady and has slowed to a crawl, bleed off its spin and creep quickly:
            // otherwise it rocks on its hull corners for seconds instead of settling and going to sleep
            val slow = c.v[0] * c.v[0] + c.v[1] * c.v[1] + c.v[2] * c.v[2] < 0.25f
            val damp = 1f / (1f + (if (slow && stable) 14f else 2.2f) * dt)
            for (k in 0 until 3) c.w[k] *= damp
            val drag = 1f / (1f + (if (slow) 5f else 0.6f) * dt)
            c.v[0] *= drag; c.v[2] *= drag
            if (thud > 1.6f && c.radius > 0.05f) onThud?.invoke(c.pos[0], c.pos[1], c.pos[2], thud)
        } else {
            val damp = 1f / (1f + 0.05f * dt)
            for (k in 0 until 3) c.w[k] *= damp
        }
    }

    private fun stepPebbles(dt: Float, colliders: List<Collider>) {
        var i = 0
        while (i < pebbles) {
            gage[i] += dt
            if (gage[i] > glife[i] + 1f) {
                val j = --pebbles
                if (i != j) copyPebble(j, i)
                continue
            }
            if (!grest[i]) {
                gvy[i] -= 9.8f * dt
                gx[i] += gvx[i] * dt; gy[i] += gvy[i] * dt; gz[i] += gvz[i] * dt
                val g = Ground.y(gx[i], gz[i]) + gs[i] * 0.02f
                if (gy[i] < g) {
                    gy[i] = g
                    if (gvy[i] < -0.5f) {
                        gvy[i] = -gvy[i] * 0.3f; gvx[i] *= 0.55f; gvz[i] *= 0.55f
                        for (k in 0 until 3) gw[i * 3 + k] *= 0.5f
                    } else {
                        gvy[i] = 0f; gvx[i] *= 0.8f; gvz[i] *= 0.8f
                        if (gvx[i] * gvx[i] + gvz[i] * gvz[i] < 0.004f) { grest[i] = true; gvx[i] = 0f; gvz[i] = 0f }
                    }
                }
                // spin
                val o = i * 4
                val wx = gw[i * 3]; val wy = gw[i * 3 + 1]; val wz = gw[i * 3 + 2]
                val qx = gq[o]; val qy = gq[o + 1]; val qz = gq[o + 2]; val qw = gq[o + 3]
                gq[o] += 0.5f * dt * (wx * qw + wy * qz - wz * qy)
                gq[o + 1] += 0.5f * dt * (wy * qw + wz * qx - wx * qz)
                gq[o + 2] += 0.5f * dt * (wz * qw + wx * qy - wy * qx)
                gq[o + 3] += 0.5f * dt * (-wx * qx - wy * qy - wz * qz)
                val l = sqrt(gq[o] * gq[o] + gq[o + 1] * gq[o + 1] + gq[o + 2] * gq[o + 2] + gq[o + 3] * gq[o + 3])
                for (k in 0 until 4) gq[o + k] /= l
            }
            for (col in colliders) {
                val dx = gx[i] - col.x; val dz = gz[i] - col.z
                val d2 = dx * dx + dz * dz
                if (d2 < col.r * col.r && gy[i] < col.h) {
                    val d = sqrt(d2).coerceAtLeast(1e-4f)
                    gx[i] = col.x + dx / d * col.r; gz[i] = col.z + dz / d * col.r
                    grest[i] = false
                    gvx[i] = dx / d * 0.6f; gvz[i] = dz / d * 0.6f; gvy[i] = 0.4f
                }
            }
            i++
        }
    }

    private fun copyPebble(from: Int, to: Int) {
        gx[to] = gx[from]; gy[to] = gy[from]; gz[to] = gz[from]
        gvx[to] = gvx[from]; gvy[to] = gvy[from]; gvz[to] = gvz[from]
        for (k in 0 until 4) gq[to * 4 + k] = gq[from * 4 + k]
        for (k in 0 until 3) { gw[to * 3 + k] = gw[from * 3 + k]; gcol[to * 3 + k] = gcol[from * 3 + k] }
        gs[to] = gs[from]; gage[to] = gage[from]; glife[to] = glife[from]; grest[to] = grest[from]
    }

    /** Pebble instances: (pos, scale), quaternion, (albedo, dissolve). */
    fun writePebbles(buf: FloatBuffer): Int {
        for (i in 0 until pebbles) {
            val dis = ((gage[i] - glife[i]) / 1f).coerceIn(0f, 1f)
            buf.put(gx[i]).put(gy[i]).put(gz[i]).put(gs[i])
            buf.put(gq[i * 4]).put(gq[i * 4 + 1]).put(gq[i * 4 + 2]).put(gq[i * 4 + 3])
            buf.put(gcol[i * 3]).put(gcol[i * 3 + 1]).put(gcol[i * 3 + 2]).put(dis)
        }
        return pebbles
    }
}
