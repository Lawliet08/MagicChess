package baker

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * A signed distance field with a conservative bounding box. Groups use the box to skip
 * children that cannot influence the result, which keeps statues with hundreds of parts fast.
 */
abstract class Shape {
    @JvmField var lx = 0.0; @JvmField var ly = 0.0; @JvmField var lz = 0.0
    @JvmField var hx = 0.0; @JvmField var hy = 0.0; @JvmField var hz = 0.0

    abstract fun d(x: Double, y: Double, z: Double): Double

    fun bounds(lo: V3, hi: V3): Shape {
        lx = lo.x; ly = lo.y; lz = lo.z; hx = hi.x; hy = hi.y; hz = hi.z
        return this
    }

    fun grow(m: Double): Shape {
        lx -= m; ly -= m; lz -= m; hx += m; hy += m; hz += m
        return this
    }

    val lo get() = V3(lx, ly, lz)
    val hi get() = V3(hx, hy, hz)

    /** Distance from a point to the bounding box (0 inside). */
    fun bd(x: Double, y: Double, z: Double): Double {
        val dx = max(max(lx - x, x - hx), 0.0)
        val dy = max(max(ly - y, y - hy), 0.0)
        val dz = max(max(lz - z, z - hz), 0.0)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun d(p: V3) = d(p.x, p.y, p.z)
}

fun smin(a: Double, b: Double, k: Double): Double {
    if (k <= 0) return min(a, b)
    val h = max(k - abs(a - b), 0.0) / k
    return min(a, b) - h * h * k * 0.25
}

fun smax(a: Double, b: Double, k: Double) = -smin(-a, -b, k)

/** Bounds of a set of points, used for transformed local boxes. */
private fun boxOf(pts: List<V3>, pad: Double): Pair<V3, V3> {
    var lo = V3(1e9, 1e9, 1e9)
    var hi = V3(-1e9, -1e9, -1e9)
    for (p in pts) { lo = lo.min(p); hi = hi.max(p) }
    return lo.add(-pad, -pad, -pad) to hi.add(pad, pad, pad)
}

private fun rotatedBox(c: V3, rot: M3?, ex: V3): Pair<V3, V3> {
    if (rot == null) return (c - ex) to (c + ex)
    val pts = ArrayList<V3>()
    for (sx in listOf(-1.0, 1.0)) for (sy in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0))
        pts.add(c + rot.mul(V3(ex.x * sx, ex.y * sy, ex.z * sz)))
    return boxOf(pts, 0.0)
}

// --------------------------------------------------------------------------------- primitives

class Sphere(private val c: V3, private val r: Double) : Shape() {
    init { bounds(c.add(-r, -r, -r), c.add(r, r, r)) }
    override fun d(x: Double, y: Double, z: Double) = sqrt(sq(x - c.x) + sq(y - c.y) + sq(z - c.z)) - r
}

/** Approximate ellipsoid distance (Quilez), optionally rotated (local -> world). */
class Ellipsoid(private val c: V3, private val r: V3, private val rot: M3? = null) : Shape() {
    private val m = rot?.a
    init {
        val (lo, hi) = rotatedBox(c, rot, r)
        bounds(lo, hi)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        var px = x - c.x; var py = y - c.y; var pz = z - c.z
        if (m != null) {
            val qx = m[0] * px + m[3] * py + m[6] * pz
            val qy = m[1] * px + m[4] * py + m[7] * pz
            val qz = m[2] * px + m[5] * py + m[8] * pz
            px = qx; py = qy; pz = qz
        }
        val k0 = sqrt(sq(px / r.x) + sq(py / r.y) + sq(pz / r.z))
        val k1 = sqrt(sq(px / (r.x * r.x)) + sq(py / (r.y * r.y)) + sq(pz / (r.z * r.z)))
        if (k1 < 1e-12) return -min(r.x, min(r.y, r.z))
        return k0 * (k0 - 1.0) / k1
    }
}

/** Cone with spherical caps between a (radius r1) and b (radius r2). Exact (Quilez). */
class RoundCone(private val a: V3, private val b: V3, private val r1: Double, private val r2: Double) : Shape() {
    private val bax = b.x - a.x; private val bay = b.y - a.y; private val baz = b.z - a.z
    private val l2 = bax * bax + bay * bay + baz * baz
    private val rr = r1 - r2
    private val a2 = l2 - rr * rr
    private val il2 = 1.0 / l2

    init {
        bounds(a.add(-r1, -r1, -r1).min(b.add(-r2, -r2, -r2)), a.add(r1, r1, r1).max(b.add(r2, r2, r2)))
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        val pax = x - a.x; val pay = y - a.y; val paz = z - a.z
        val yy = pax * bax + pay * bay + paz * baz
        val zz = yy - l2
        val qx = pax * l2 - bax * yy; val qy = pay * l2 - bay * yy; val qz = paz * l2 - baz * yy
        val x2 = qx * qx + qy * qy + qz * qz
        val y2 = yy * yy * l2
        val z2 = zz * zz * l2
        val k = sign(rr) * rr * rr * x2
        if (sign(zz) * a2 * z2 > k) return sqrt(x2 + z2) * il2 - r2
        if (sign(yy) * a2 * y2 < k) return sqrt(x2 + y2) * il2 - r1
        return (sqrt(x2 * a2 * il2) + yy * rr) * il2 - r1
    }
}

class Capsule(private val a: V3, private val b: V3, private val r: Double) : Shape() {
    private val bax = b.x - a.x; private val bay = b.y - a.y; private val baz = b.z - a.z
    private val l2 = bax * bax + bay * bay + baz * baz
    init { bounds(a.min(b).add(-r, -r, -r), a.max(b).add(r, r, r)) }
    override fun d(x: Double, y: Double, z: Double): Double {
        val pax = x - a.x; val pay = y - a.y; val paz = z - a.z
        val h = clamp((pax * bax + pay * bay + paz * baz) / l2, 0.0, 1.0)
        return sqrt(sq(pax - bax * h) + sq(pay - bay * h) + sq(paz - baz * h)) - r
    }
}

/** Rounded box centred at c with half extents [h] (rounding included), optionally rotated. */
class RBox(private val c: V3, private val h: V3, private val round: Double, private val rot: M3? = null) : Shape() {
    private val m = rot?.a
    init {
        val (lo, hi) = rotatedBox(c, rot, h)
        bounds(lo, hi)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        var px = x - c.x; var py = y - c.y; var pz = z - c.z
        if (m != null) {
            val qx = m[0] * px + m[3] * py + m[6] * pz
            val qy = m[1] * px + m[4] * py + m[7] * pz
            val qz = m[2] * px + m[5] * py + m[8] * pz
            px = qx; py = qy; pz = qz
        }
        val qx = abs(px) - h.x + round
        val qy = abs(py) - h.y + round
        val qz = abs(pz) - h.z + round
        val ox = max(qx, 0.0); val oy = max(qy, 0.0); val oz = max(qz, 0.0)
        return sqrt(ox * ox + oy * oy + oz * oz) + min(max(qx, max(qy, qz)), 0.0) - round
    }
}

/** Capped cylinder between a and b (exact, Quilez) with optional edge rounding. */
class Cyl(a0: V3, b0: V3, r0: Double, private val round: Double = 0.0) : Shape() {
    private val a: V3
    private val b: V3
    private val r = r0 - round
    init {
        val dir = (b0 - a0).norm()
        a = a0 + dir * round
        b = b0 - dir * round
        bounds(a0.min(b0).add(-r0, -r0, -r0), a0.max(b0).add(r0, r0, r0))
    }
    private val bax = b.x - a.x; private val bay = b.y - a.y; private val baz = b.z - a.z
    private val baba = bax * bax + bay * bay + baz * baz

    override fun d(x: Double, y: Double, z: Double): Double {
        val pax = x - a.x; val pay = y - a.y; val paz = z - a.z
        val paba = pax * bax + pay * bay + paz * baz
        val cx = sqrt(sq(pax * baba - bax * paba) + sq(pay * baba - bay * paba) + sq(paz * baba - baz * paba)) - r * baba
        val cy = abs(paba - baba * 0.5) - baba * 0.5
        val x2 = cx * cx
        val y2 = cy * cy * baba
        val dd = if (max(cx, cy) < 0.0) -min(x2, y2 / 1.0) else ((if (cx > 0.0) x2 else 0.0) + (if (cy > 0.0) y2 else 0.0))
        return sign(dd) * sqrt(abs(dd)) / baba - round
    }
}

/** Torus around local Y. */
class Torus(private val c: V3, private val big: Double, private val small: Double, private val rot: M3? = null) : Shape() {
    private val m = rot?.a
    init {
        val (lo, hi) = rotatedBox(c, rot, V3(big + small, small, big + small))
        bounds(lo, hi)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        var px = x - c.x; var py = y - c.y; var pz = z - c.z
        if (m != null) {
            val qx = m[0] * px + m[3] * py + m[6] * pz
            val qy = m[1] * px + m[4] * py + m[7] * pz
            val qz = m[2] * px + m[5] * py + m[8] * pz
            px = qx; py = qy; pz = qz
        }
        val q = sqrt(px * px + pz * pz) - big
        return sqrt(q * q + py * py) - small
    }
}

/** 2D polygon distance (Quilez). Points are (u, v) pairs. */
class Poly2(pts: List<Pair<Double, Double>>) {
    private val u = DoubleArray(pts.size) { pts[it].first }
    private val w = DoubleArray(pts.size) { pts[it].second }
    val maxU = u.max()
    val minV = w.min()
    val maxV = w.max()

    fun d(px: Double, py: Double): Double {
        val n = u.size
        var dd = sq(px - u[0]) + sq(py - w[0])
        var s = 1.0
        var j = n - 1
        for (i in 0 until n) {
            val ex = u[j] - u[i]; val ey = w[j] - w[i]
            val wx = px - u[i]; val wy = py - w[i]
            val t = clamp((wx * ex + wy * ey) / (ex * ex + ey * ey), 0.0, 1.0)
            val bx = wx - ex * t; val by = wy - ey * t
            dd = min(dd, bx * bx + by * by)
            val c1 = py >= w[i]; val c2 = py < w[j]; val c3 = ex * wy > ey * wx
            if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) s = -s
            j = i
        }
        return s * sqrt(dd)
    }
}

/**
 * Solid of revolution around local Y from a closed (radius, height) profile.
 * [radial] optionally offsets the radius by angle/height (cloth folds, fluting); it gets the
 * angle measured from local +Z toward +X.
 */
class Revolve(
    private val c: V3,
    profile: List<Pair<Double, Double>>,
    private val rot: M3? = null,
    private val radial: ((ang: Double, y: Double) -> Double)? = null,
    radialMax: Double = 0.0,
    private val ex: Double = 1.0,
    private val ez: Double = 1.0,
) : Shape() {
    private val poly = Poly2(profile)
    private val m = rot?.a
    private val lip = min(1.0, min(ex, ez))
    init {
        val r = poly.maxU + radialMax
        val (lo, hi) = rotatedBox(c.add(0.0, (poly.minV + poly.maxV) / 2, 0.0).let { cc ->
            if (rot == null) cc else c + rot.mul(V3(0.0, (poly.minV + poly.maxV) / 2, 0.0))
        }, rot, V3(r * ex, (poly.maxV - poly.minV) / 2, r * ez))
        bounds(lo, hi)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        var px = x - c.x; var py = y - c.y; var pz = z - c.z
        if (m != null) {
            val qx = m[0] * px + m[3] * py + m[6] * pz
            val qy = m[1] * px + m[4] * py + m[7] * pz
            val qz = m[2] * px + m[5] * py + m[8] * pz
            px = qx; py = qy; pz = qz
        }
        var rr = sqrt(sq(px / ex) + sq(pz / ez))
        if (radial != null) rr -= radial.invoke(atan2(px / ex, pz / ez), py)
        // scaled radii stretch the field: shrink it so it stays a conservative bound
        return poly.d(rr, py) * lip
    }
}

/** Arbitrary field with explicit bounds. */
class Field(lo: V3, hi: V3, private val f: (Double, Double, Double) -> Double) : Shape() {
    init { bounds(lo, hi) }
    override fun d(x: Double, y: Double, z: Double) = f(x, y, z)
}

// --------------------------------------------------------------------------------- operators

/** Smooth union with bounding-box culling. */
class Group(private val kids: List<Shape>, private val k: Double = 0.0) : Shape() {
    init {
        require(kids.isNotEmpty())
        var lo = kids[0].lo; var hi = kids[0].hi
        for (c in kids) { lo = lo.min(c.lo); hi = hi.max(c.hi) }
        bounds(lo, hi)
        grow(k * 0.25)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        var res = 1e9
        for (c in kids) {
            if (c.bd(x, y, z) > res + k) continue
            res = smin(res, c.d(x, y, z), k)
        }
        return res
    }
}

class Subtract(private val a: Shape, private val b: Shape, private val k: Double = 0.0) : Shape() {
    init { bounds(a.lo, a.hi) }
    override fun d(x: Double, y: Double, z: Double): Double {
        val da = a.d(x, y, z)
        if (b.bd(x, y, z) > abs(da) + k) return da
        return smax(da, -b.d(x, y, z), k)
    }
}

class Intersect(private val a: Shape, private val b: Shape, private val k: Double = 0.0) : Shape() {
    init { bounds(a.lo.max(b.lo), a.hi.min(b.hi)) }
    override fun d(x: Double, y: Double, z: Double) = smax(a.d(x, y, z), b.d(x, y, z), k)
}

/** Adds [f] to the distance near the surface (|d| < band). */
class Displace(private val a: Shape, private val amp: Double, private val band: Double = 0.04, private val f: (Double, Double, Double) -> Double) : Shape() {
    init { bounds(a.lo, a.hi); grow(amp) }
    override fun d(x: Double, y: Double, z: Double): Double {
        val da = a.d(x, y, z)
        if (abs(da) > band) return da
        return da + f(x, y, z)
    }
}

/** Hollow shell of thickness t around a surface. */
class Shell(private val a: Shape, private val t: Double) : Shape() {
    init { bounds(a.lo, a.hi); grow(t) }
    override fun d(x: Double, y: Double, z: Double) = abs(a.d(x, y, z)) - t
}

/** Places a shape defined in local space: world p -> local rot^T (p - t). */
class Place(private val s: Shape, private val t: V3, private val rot: M3 = M3.I) : Shape() {
    private val m = rot.a
    init {
        val pts = ArrayList<V3>()
        for (xx in listOf(s.lx, s.hx)) for (yy in listOf(s.ly, s.hy)) for (zz in listOf(s.lz, s.hz))
            pts.add(t + rot.mul(V3(xx, yy, zz)))
        var lo = pts[0]; var hi = pts[0]
        for (p in pts) { lo = lo.min(p); hi = hi.max(p) }
        bounds(lo, hi)
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        val px = x - t.x; val py = y - t.y; val pz = z - t.z
        return s.d(
            m[0] * px + m[3] * py + m[6] * pz,
            m[1] * px + m[4] * py + m[7] * pz,
            m[2] * px + m[5] * py + m[8] * pz,
        )
    }
}

fun Shape.at(t: V3, rot: M3 = M3.I): Shape = Place(this, t, rot)
fun Shape.minus(b: Shape, k: Double = 0.0): Shape = Subtract(this, b, k)
fun Shape.and(b: Shape, k: Double = 0.0): Shape = Intersect(this, b, k)
fun group(k: Double, vararg s: Shape): Shape = Group(s.toList(), k)

// --------------------------------------------------------------------------------- noise

object Noise {
    private val perm = IntArray(512)

    init {
        val r = java.util.Random(1337)
        val p = IntArray(256) { it }
        for (i in 255 downTo 1) {
            val j = r.nextInt(i + 1)
            val t = p[i]; p[i] = p[j]; p[j] = t
        }
        for (i in 0 until 512) perm[i] = p[i and 255]
    }

    private fun fade(t: Double) = t * t * t * (t * (t * 6 - 15) + 10)
    private fun grad(h: Int, x: Double, y: Double, z: Double): Double {
        val hh = h and 15
        val u = if (hh < 8) x else y
        val v = if (hh < 4) y else if (hh == 12 || hh == 14) x else z
        return (if (hh and 1 == 0) u else -u) + (if (hh and 2 == 0) v else -v)
    }

    /** Perlin noise in about [-1, 1]. */
    fun perlin(x0: Double, y0: Double, z0: Double): Double {
        val fx = floor(x0); val fy = floor(y0); val fz = floor(z0)
        val xi = fx.toInt() and 255; val yi = fy.toInt() and 255; val zi = fz.toInt() and 255
        val x = x0 - fx; val y = y0 - fy; val z = z0 - fz
        val u = fade(x); val v = fade(y); val w = fade(z)
        val a = perm[xi] + yi; val aa = perm[a] + zi; val ab = perm[a + 1] + zi
        val b = perm[xi + 1] + yi; val ba = perm[b] + zi; val bb = perm[b + 1] + zi
        return mix(
            mix(mix(grad(perm[aa], x, y, z), grad(perm[ba], x - 1, y, z), u),
                mix(grad(perm[ab], x, y - 1, z), grad(perm[bb], x - 1, y - 1, z), u), v),
            mix(mix(grad(perm[aa + 1], x, y, z - 1), grad(perm[ba + 1], x - 1, y, z - 1), u),
                mix(grad(perm[ab + 1], x, y - 1, z - 1), grad(perm[bb + 1], x - 1, y - 1, z - 1), u), v),
            w,
        )
    }

    fun fbm(x: Double, y: Double, z: Double, oct: Int = 4): Double {
        var s = 0.0; var a = 0.5; var f = 1.0
        for (i in 0 until oct) {
            s += a * perlin(x * f + i * 17.3, y * f - i * 9.1, z * f + i * 4.7)
            f *= 2.03; a *= 0.5
        }
        return s
    }

    private fun hash(x: Int, y: Int, z: Int, s: Int): Double {
        var h = x * 374761393 + y * 668265263 + z * 1274126177 + s * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xffffff) / 16777216.0
    }

    fun hash01(x: Int, y: Int, z: Int, s: Int = 0) = hash(x, y, z, s)

    /** Cellular noise: writes F1, F2 and a per-cell random value into [out]. */
    fun worley(x: Double, y: Double, z: Double, out: DoubleArray) {
        val ix = floor(x).toInt(); val iy = floor(y).toInt(); val iz = floor(z).toInt()
        var f1 = 9.0; var f2 = 9.0; var id = 0.0
        for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
            val cx = ix + dx; val cy = iy + dy; val cz = iz + dz
            val fx = cx + hash(cx, cy, cz, 1); val fy = cy + hash(cx, cy, cz, 2); val fz = cz + hash(cx, cy, cz, 3)
            val d = sq(fx - x) + sq(fy - y) + sq(fz - z)
            if (d < f1) { f2 = f1; f1 = d; id = hash(cx, cy, cz, 4) } else if (d < f2) f2 = d
        }
        out[0] = sqrt(f1); out[1] = sqrt(f2); out[2] = id
    }
}

/** Angle-dependent radial offset that imitates heavy cloth folds. */
fun folds(count: Int, depth: Double, seed: Int, drift: Double = 0.0): (Double, Double) -> Double {
    val rnd = java.util.Random(seed.toLong())
    val n = 5
    // integer frequencies keep the pattern seamless all the way around
    val freq = DoubleArray(n) { Math.round(count * (0.6 + rnd.nextDouble() * 0.9)).toDouble().coerceAtLeast(1.0) }
    val ph = DoubleArray(n) { rnd.nextDouble() * 6.28 }
    val amp = DoubleArray(n) { 0.5 + rnd.nextDouble() }
    val dr = DoubleArray(n) { (rnd.nextDouble() - 0.5) * drift }
    val total = amp.sum()
    return { ang, y ->
        var s = 0.0
        for (i in 0 until n) {
            // sharpened sine: ridges round, valleys narrow, like hanging fabric
            val w = kotlin.math.sin(freq[i] * ang + ph[i] + dr[i] * y)
            s += amp[i] * (w * 0.5 + 0.5).let { it * it }
        }
        depth * (s / total - 0.33) + depth * 0.25 * Noise.perlin(kotlin.math.cos(ang) * 1.5 + seed, y * 6.0, kotlin.math.sin(ang) * 1.5)
    }
}
