package baker

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Material ids shared with the game's stone shader. */
object Mat {
    const val STONE = 0
    const val CLOTH = 1
    const val ARMOR = 2
    const val SKIN = 3
    const val HAIR = 4
    const val MAIL = 5
    const val WOOD = 6
    const val EMBER = 7
    const val GILD = 8
    const val MARBLE_L = 9
    const val MARBLE_D = 10
    const val SLAB = 11
    const val IRON = 12
    const val LEATHER = 13
    const val FUR = 14
    const val ROCK = 15
}

class Bone(val name: String, val parent: Int, val pivot: V3)

class Rig(vararg defs: Triple<String, String?, V3>) {
    val bones = ArrayList<Bone>()

    init {
        for ((n, p, v) in defs) {
            val pi = if (p == null) -1 else idx(p)
            require(p == null || pi >= 0) { "unknown parent $p" }
            bones.add(Bone(n, pi, v))
        }
    }

    fun idx(name: String) = bones.indexOfFirst { it.name == name }
    fun p(name: String): V3 = bones[idx(name).also { require(it >= 0) { "no bone $name" } }].pivot
}

fun b(name: String, parent: String?, x: Double, y: Double, z: Double) = Triple(name, parent, V3(x, y, z))

/** Skinning override for cloth: returns bone a, bone b and the weight of a. */
fun interface WeightFn { fun w(x: Double, y: Double, z: Double): Triple<Int, Int, Double> }

class Part(val shape: Shape, val bone: Int, val mat: Int, val k: Double, val wf: WeightFn?, val late: Boolean = false)
class Carve(val shape: Shape, val k: Double, val mat: Int)

/**
 * A statue under construction: parts smoothly unioned, then carved, then weathered with
 * erosion, pitting and edge chips.
 */
class Sculpt(val name: String, val rig: Rig) {
    val parts = ArrayList<Part>()
    val carves = ArrayList<Carve>()
    var erosion = 0.0018
    var pitting = 0.6
    var chipCount = 90
    var chipMax = 0.02
    var seed = 1L
    private var chips: ChipGrid? = null

    fun bone(n: String) = rig.idx(n).also { require(it >= 0) { "no bone $n" } }
    fun p(n: String) = rig.p(n)

    fun add(bone: String, mat: Int, s: Shape, k: Double = 0.008, wf: WeightFn? = null) {
        parts.add(Part(s, bone(bone), mat, k, wf))
    }

    /** Added after carving (things set into recesses: doors, embers behind slits). */
    fun addLate(bone: String, mat: Int, s: Shape, k: Double = 0.0, wf: WeightFn? = null) {
        parts.add(Part(s, bone(bone), mat, k, wf, true))
    }

    fun carve(s: Shape, k: Double = 0.004, mat: Int = -1) {
        carves.add(Carve(s, k, mat))
    }

    /** Un-weathered field. */
    val base = object : Shape() {
        override fun d(x: Double, y: Double, z: Double): Double {
            var res = 1e9
            for (p in parts) {
                if (p.late || p.shape.bd(x, y, z) > res + p.k) continue
                res = smin(res, p.shape.d(x, y, z), p.k)
            }
            for (c in carves) {
                if (c.shape.bd(x, y, z) > abs(res) + c.k) continue
                res = smax(res, -c.shape.d(x, y, z), c.k)
            }
            for (p in parts) {
                if (!p.late || p.shape.bd(x, y, z) > res + p.k) continue
                res = smin(res, p.shape.d(x, y, z), p.k)
            }
            return res
        }
    }

    /** Final field with weathering. */
    val field = object : Shape() {
        override fun d(x: Double, y: Double, z: Double): Double {
            var res = base.d(x, y, z)
            if (abs(res) > 0.03) return res
            res += weather(x, y, z)
            val cg = chips
            if (cg != null) res = cg.apply(x, y, z, res)
            return res
        }
    }

    fun weather(x: Double, y: Double, z: Double): Double {
        var w = erosion * Noise.fbm(x * 34.0, y * 34.0, z * 34.0, 3)
        // clustered pitting
        if (pitting > 0) {
            val mask = Noise.perlin(x * 5.0 + 3.1, y * 5.0, z * 5.0 - 1.7)
            if (mask > 0.05) {
                val f1 = worleyF1(x * 48.0, y * 48.0, z * 48.0)
                val pit = max(0.0, 0.26 - f1)
                w += pit * pit * 0.09 * min(1.0, (mask - 0.05) * 4) * pitting
            }
        }
        return w
    }

    fun updateBounds() {
        var lo = parts[0].shape.lo; var hi = parts[0].shape.hi
        for (p in parts) { lo = lo.min(p.shape.lo); hi = hi.max(p.shape.hi) }
        base.bounds(lo, hi); field.bounds(lo, hi)
    }

    /** Nearest part to a point (material and default bone). */
    fun nearest(x: Double, y: Double, z: Double): Part {
        var best = parts[0]; var bd = 1e9
        for (p in parts) {
            if (p.shape.bd(x, y, z) > bd) continue
            val d = p.shape.d(x, y, z)
            if (d < bd) { bd = d; best = p }
        }
        return best
    }

    fun material(x: Double, y: Double, z: Double): Int {
        for (p in parts) if (p.late && p.shape.bd(x, y, z) < 0.004 && p.shape.d(x, y, z) < 0.003) return p.mat
        for (c in carves) if (c.mat >= 0 && c.shape.bd(x, y, z) < 0.004 && c.shape.d(x, y, z) < 0.003) return c.mat
        return nearest(x, y, z).mat
    }

    /** Two most influential bones and the weight of the first. */
    fun weights(x: Double, y: Double, z: Double): Triple<Int, Int, Double> {
        val np = nearest(x, y, z)
        np.wf?.let { return it.w(x, y, z) }
        val nb = rig.bones.size
        val bd = DoubleArray(nb) { 1e9 }
        val near = np.shape.d(x, y, z)
        for (p in parts) {
            if (p.wf != null) continue
            if (p.shape.bd(x, y, z) > near + 0.05) continue
            val d = p.shape.d(x, y, z)
            if (d < bd[p.bone]) bd[p.bone] = d
        }
        var b0 = np.bone; var d0 = bd[b0].coerceAtMost(near)
        var b1 = b0; var d1 = 1e9
        for (i in 0 until nb) {
            if (i == b0) continue
            if (bd[i] < d1) { d1 = bd[i]; b1 = i }
        }
        if (d1 > 1e8) return Triple(b0, b0, 1.0)
        val s = 0.011
        val e = exp(-(d1 - d0) / s)
        return Triple(b0, b1, 1.0 / (1.0 + e))
    }

    /** Places edge chips on convex, thick-enough spots. */
    fun makeChips() {
        updateBounds()
        val rnd = java.util.Random(seed * 7919 + 13)
        val cand = ArrayList<DoubleArray>()
        val lo = base.lo; val hi = base.hi
        var tries = 0
        while (cand.size < 12000 && tries < 400000) {
            tries++
            var x = lo.x + rnd.nextDouble() * (hi.x - lo.x)
            var y = lo.y + rnd.nextDouble() * (hi.y - lo.y)
            var z = lo.z + rnd.nextDouble() * (hi.z - lo.z)
            var d = base.d(x, y, z)
            if (abs(d) > 0.06) continue
            var ok = false
            for (i in 0 until 6) {
                val g = grad(base, x, y, z, 0.002)
                x -= d * g.x; y -= d * g.y; z -= d * g.z
                d = base.d(x, y, z)
                if (abs(d) < 3e-4) { ok = true; break }
            }
            if (!ok || y < 0.02) continue
            val n = grad(base, x, y, z, 0.002)
            val e = 0.006
            val lap = (base.d(x + e, y, z) + base.d(x - e, y, z) + base.d(x, y + e, z) + base.d(x, y - e, z) +
                base.d(x, y, z + e) + base.d(x, y, z - e) - 6 * base.d(x, y, z)) / (e * e)
            val depth = -base.d(x - n.x * 0.016, y - n.y * 0.016, z - n.z * 0.016)
            val mat = nearest(x, y, z).mat
            if (mat == Mat.SKIN || mat == Mat.EMBER || mat == Mat.HAIR) continue
            cand.add(doubleArrayOf(x, y, z, n.x, n.y, n.z, lap, depth))
        }
        cand.sortByDescending { it[6] }
        val list = ArrayList<DoubleArray>()
        for (c in cand) {
            if (list.size >= chipCount) break
            if (c[6] < 60) break
            if (rnd.nextDouble() < 0.55) continue
            val depth = c[7]
            if (depth < 0.006) continue
            val r = clamp(depth * (0.6 + rnd.nextDouble() * 0.9), 0.006, chipMax)
            if (list.any { sq(it[0] - c[0]) + sq(it[1] - c[1]) + sq(it[2] - c[2]) < sq(r * 1.8) }) continue
            val off = r * (0.45 + rnd.nextDouble() * 0.35)
            // slightly flattened, irregular bite
            list.add(doubleArrayOf(c[0] + c[3] * off, c[1] + c[4] * off, c[2] + c[5] * off, r, rnd.nextDouble() * 10))
        }
        chips = ChipGrid(list)
        println("  ${name}: ${list.size} chips from ${cand.size} candidates")
    }
}

/** Spatial hash of chip bites (subtracted lumpy spheres). */
class ChipGrid(private val list: List<DoubleArray>) {
    private val cell = 0.05
    private val map = HashMap<Long, ArrayList<DoubleArray>>()

    init {
        for (c in list) {
            val r = c[3] + 0.01
            for (i in floor((c[0] - r) / cell).toInt()..floor((c[0] + r) / cell).toInt())
                for (j in floor((c[1] - r) / cell).toInt()..floor((c[1] + r) / cell).toInt())
                    for (k in floor((c[2] - r) / cell).toInt()..floor((c[2] + r) / cell).toInt())
                        map.getOrPut(key(i, j, k)) { ArrayList() }.add(c)
        }
    }

    private fun key(i: Int, j: Int, k: Int) = ((i + 4096).toLong() shl 40) or ((j + 4096).toLong() shl 20) or (k + 4096).toLong()

    fun apply(x: Double, y: Double, z: Double, d0: Double): Double {
        val l = map[key(floor(x / cell).toInt(), floor(y / cell).toInt(), floor(z / cell).toInt())] ?: return d0
        var d = d0
        for (c in l) {
            val dx = x - c[0]; val dy = y - c[1]; val dz = z - c[2]
            val lump = 1.0 + 0.35 * Noise.perlin(dx * 90 + c[4], dy * 90, dz * 90)
            val s = sqrt(dx * dx + dy * dy + dz * dz) - c[3] * lump
            d = smax(d, -s, 0.002)
        }
        return d
    }
}

fun worleyF1(x: Double, y: Double, z: Double): Double {
    val ix = floor(x).toInt(); val iy = floor(y).toInt(); val iz = floor(z).toInt()
    var f1 = 9.0
    for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
        val cx = ix + dx; val cy = iy + dy; val cz = iz + dz
        val fx = cx + Noise.hash01(cx, cy, cz, 1); val fy = cy + Noise.hash01(cx, cy, cz, 2); val fz = cz + Noise.hash01(cx, cy, cz, 3)
        val d = sq(fx - x) + sq(fy - y) + sq(fz - z)
        if (d < f1) f1 = d
    }
    return sqrt(f1)
}

fun grad(f: Shape, x: Double, y: Double, z: Double, e: Double): V3 {
    val gx = f.d(x + e, y, z) - f.d(x - e, y, z)
    val gy = f.d(x, y + e, z) - f.d(x, y - e, z)
    val gz = f.d(x, y, z + e) - f.d(x, y, z - e)
    return V3(gx, gy, gz).norm()
}

// ------------------------------------------------------------------------------- baked meshes

/** GPU-ready mesh: 20-byte vertices as described in Writer. */
class Baked(
    val name: String,
    val pos: FloatArray, val nrm: FloatArray, val ao: FloatArray, val cav: FloatArray,
    val mat: IntArray, val b0: IntArray, val b1: IntArray, val w0: FloatArray, val fresh: FloatArray,
    val tris: IntArray,
) {
    val nv get() = pos.size / 3
}

/** Fixed cosine-weighted hemisphere directions around +Z. */
private val hemi: List<V3> by lazy {
    val r = java.util.Random(5)
    List(24) {
        val u = (it + r.nextDouble()) / 24.0
        val phi = it * 2.399963 + r.nextDouble() * 0.3
        val rr = sqrt(u)
        V3(rr * cos(phi), rr * sin(phi), sqrt(1 - u))
    }
}

/** Ambient occlusion by sphere tracing the field (plus the ground plane at y = 0). */
fun bakeAO(f: Shape, p: V3, n: V3, rays: Int, maxT: Double, ground: Boolean): Double {
    val basis = M3.alongZ(n)
    var occ = 0.0
    val step = max(1, hemi.size / rays)
    var cnt = 0
    for (i in hemi.indices step step) {
        val d = basis.mul(hemi[i])
        cnt++
        var t = 0.012
        var hit = false
        while (t < maxT) {
            val x = p.x + d.x * t; val y = p.y + d.y * t; val z = p.z + d.z * t
            if (ground && y < 0.0) { hit = true; break }
            val dd = f.d(x, y, z)
            if (dd < 0.0015) { hit = true; break }
            t += max(dd * 0.9, 0.003)
        }
        if (hit) occ += 1.0 - (t / maxT) * 0.5
    }
    return 1.0 - occ / cnt
}

/** Signed concavity: positive in creases, negative on ridges. */
fun bakeCavity(f: Shape, p: V3, n: V3): Double {
    var s = 0.0
    var wsum = 0.0
    for (dl in doubleArrayOf(0.005, 0.01, 0.018, 0.03)) {
        val d = f.d(p.x + n.x * dl, p.y + n.y * dl, p.z + n.z * dl)
        s += (dl - d) / dl
        wsum += 1.0
    }
    return clamp(s / wsum * 1.6, -1.0, 1.0)
}

fun bakeStatueMesh(sc: Sculpt, m: TriMesh, label: String, aoRays: Int): Baked {
    val n = m.nv
    val pos = FloatArray(n * 3); val nrm = FloatArray(n * 3); val ao = FloatArray(n); val cav = FloatArray(n)
    val mat = IntArray(n); val b0 = IntArray(n); val b1 = IntArray(n); val w0 = FloatArray(n); val fresh = FloatArray(n)
    val fn = m.faceNormals()
    IntStream.range(0, n).parallel().forEach { i ->
        val p = m.p(i)
        var g = grad(sc.field, p.x, p.y, p.z, 0.0025)
        val fnn = V3(fn[i * 3], fn[i * 3 + 1], fn[i * 3 + 2])
        if ((g dot fnn) < 0.55) g = (g + fnn).norm().let { if ((it dot fnn) < 0.5) fnn else it }
        pos[i * 3] = p.x.toFloat(); pos[i * 3 + 1] = p.y.toFloat(); pos[i * 3 + 2] = p.z.toFloat()
        nrm[i * 3] = g.x.toFloat(); nrm[i * 3 + 1] = g.y.toFloat(); nrm[i * 3 + 2] = g.z.toFloat()
        ao[i] = bakeAO(sc.field, p + g * 0.002, g, aoRays, 0.35, true).toFloat()
        cav[i] = bakeCavity(sc.field, p, g).toFloat()
        mat[i] = sc.material(p.x, p.y, p.z)
        val (ba, bb, w) = sc.weights(p.x, p.y, p.z)
        b0[i] = ba; b1[i] = bb; w0[i] = w.toFloat()
    }
    return Baked(label, pos, nrm, ao, cav, mat, b0, b1, w0, fresh, m.tris)
}

/** Generic (unskinned) mesh bake for board pieces and props. */
fun bakeStatic(label: String, f: Shape, m: TriMesh, matFn: (Double, Double, Double) -> Int, aoRays: Int, aoDist: Double, ground: Boolean): Baked {
    val n = m.nv
    val pos = FloatArray(n * 3); val nrm = FloatArray(n * 3); val ao = FloatArray(n); val cav = FloatArray(n)
    val mat = IntArray(n); val b0 = IntArray(n); val b1 = IntArray(n); val w0 = FloatArray(n) { 1f }; val fresh = FloatArray(n)
    val fn = m.faceNormals()
    IntStream.range(0, n).parallel().forEach { i ->
        val p = m.p(i)
        var g = grad(f, p.x, p.y, p.z, 0.003)
        val fnn = V3(fn[i * 3], fn[i * 3 + 1], fn[i * 3 + 2])
        if ((g dot fnn) < 0.55) g = (g + fnn).norm().let { if ((it dot fnn) < 0.5) fnn else it }
        pos[i * 3] = p.x.toFloat(); pos[i * 3 + 1] = p.y.toFloat(); pos[i * 3 + 2] = p.z.toFloat()
        nrm[i * 3] = g.x.toFloat(); nrm[i * 3 + 1] = g.y.toFloat(); nrm[i * 3 + 2] = g.z.toFloat()
        ao[i] = if (aoRays > 0) bakeAO(f, p + g * 0.002, g, aoRays, aoDist, ground).toFloat() else 1f
        cav[i] = bakeCavity(f, p, g).toFloat()
        mat[i] = matFn(p.x, p.y, p.z)
    }
    return Baked(label, pos, nrm, ao, cav, mat, b0, b1, w0, fresh, m.tris)
}

// ------------------------------------------------------------------------------- fracture

class Fragment(val mesh: Baked, val bone: Int, val centroid: V3, val volume: Double, val radius: Double, val hull: List<V3>)

private class CellField(
    val f: Shape, val seeds: List<V3>, val i: Int, val rough: Double, lo: V3, hi: V3,
) : Shape() {
    init { bounds(lo, hi) }
    val si = seeds[i]
    fun cell(x: Double, y: Double, z: Double): Double {
        var c = -1e9
        val n = rough * Noise.fbm(x * 14.0 + 5.0, y * 14.0, z * 14.0 - 2.0, 3)
        for (j in seeds.indices) {
            if (j == i) continue
            val sj = seeds[j]
            val dx = sj.x - si.x; val dy = sj.y - si.y; val dz = sj.z - si.z
            val l = sqrt(dx * dx + dy * dy + dz * dz)
            val b = (sq(x - si.x) + sq(y - si.y) + sq(z - si.z) - sq(x - sj.x) - sq(y - sj.y) - sq(z - sj.z)) / (2 * l)
            val v = b + (if (i < j) n else -n)
            if (v > c) c = v
        }
        return c
    }

    override fun d(x: Double, y: Double, z: Double): Double {
        val fd = f.d(x, y, z)
        if (fd > 0.02) return fd
        return max(fd, cell(x, y, z))
    }
}

fun fracture(sc: Sculpt, count: Int, h: Double, trisPerFrag: Int): Pair<List<Fragment>, List<V3>> {
    sc.updateBounds()
    val rnd = java.util.Random(sc.seed * 31 + 7)
    val lo = sc.base.lo; val hi = sc.base.hi
    val inside = ArrayList<V3>()
    var tries = 0
    while (inside.size < 30000 && tries < 3_000_000) {
        tries++
        val p = V3(lo.x + rnd.nextDouble() * (hi.x - lo.x), lo.y + rnd.nextDouble() * (hi.y - lo.y), lo.z + rnd.nextDouble() * (hi.z - lo.z))
        if (sc.base.d(p) < -0.004) inside.add(p)
    }
    // farthest point sampling
    val seeds = ArrayList<V3>()
    seeds.add(inside[rnd.nextInt(inside.size)])
    val dist = DoubleArray(inside.size) { 1e9 }
    while (seeds.size < count) {
        val s = seeds.last()
        var bi = 0; var bv = -1.0
        for (k in inside.indices) {
            val d = sq(inside[k].x - s.x) + sq(inside[k].y - s.y) * 0.8 + sq(inside[k].z - s.z)
            if (d < dist[k]) dist[k] = d
            if (dist[k] > bv) { bv = dist[k]; bi = k }
        }
        seeds.add(inside[bi])
    }
    // cell bounds from the samples
    val clo = Array(count) { V3(1e9, 1e9, 1e9) }
    val chi = Array(count) { V3(-1e9, -1e9, -1e9) }
    for (p in inside) {
        var bi = 0; var bd = 1e9
        for ((k, s) in seeds.withIndex()) { val d = sq(p.x - s.x) + sq(p.y - s.y) + sq(p.z - s.z); if (d < bd) { bd = d; bi = k } }
        clo[bi] = clo[bi].min(p); chi[bi] = chi[bi].max(p)
    }
    val rough = 0.011
    val frags = ArrayList<Fragment>()
    for (i in 0 until count) {
        if (clo[i].x > chi[i].x) continue
        val m = 0.035
        val cf = CellField(sc.field, seeds, i, rough, clo[i].add(-m, -m, -m).max(lo.add(-0.01, -0.01, -0.01)), chi[i].add(m, m, m).min(hi.add(0.01, 0.01, 0.01)))
        val raw = SurfaceNets.mesh(cf, cf.lo, cf.hi, h, 1.7, 1)
        for (comp in raw.components()) {
            val (vol, _) = comp.volumeCentroid()
            if (vol < 1.2e-6) continue
            val target = clamp(trisPerFrag * (vol / 1.5e-4).let { sqrt(it) }, 60.0, trisPerFrag * 1.6).toInt()
            val dm = decimate(comp, target, 0.002)
            frags.add(bakeFragment(sc, cf, dm, vol))
        }
    }
    println("  ${sc.name}: ${frags.size} fragments, ${frags.sumOf { it.mesh.tris.size / 3 }} tris")
    return frags to seeds
}

private fun bakeFragment(sc: Sculpt, cf: CellField, m: TriMesh, vol: Double): Fragment {
    val n = m.nv
    val pos = FloatArray(n * 3); val nrm = FloatArray(n * 3); val ao = FloatArray(n); val cav = FloatArray(n)
    val mat = IntArray(n); val b0 = IntArray(n); val b1 = IntArray(n); val w0 = FloatArray(n) { 1f }; val fresh = FloatArray(n)
    val fn = m.faceNormals()
    val boneVotes = DoubleArray(sc.rig.bones.size)
    IntStream.range(0, n).parallel().forEach { i ->
        val p = m.p(i)
        var g = grad(cf, p.x, p.y, p.z, 0.002)
        val fnn = V3(fn[i * 3], fn[i * 3 + 1], fn[i * 3 + 2])
        if ((g dot fnn) < 0.5) g = fnn
        pos[i * 3] = p.x.toFloat(); pos[i * 3 + 1] = p.y.toFloat(); pos[i * 3 + 2] = p.z.toFloat()
        nrm[i * 3] = g.x.toFloat(); nrm[i * 3 + 1] = g.y.toFloat(); nrm[i * 3 + 2] = g.z.toFloat()
        val fd = sc.field.d(p.x, p.y, p.z)
        val isFresh = cf.cell(p.x, p.y, p.z) > fd - 0.002
        fresh[i] = if (isFresh) 1f else 0f
        if (isFresh) {
            ao[i] = 0.92f; cav[i] = 0f; mat[i] = Mat.STONE
        } else {
            ao[i] = bakeAO(sc.field, p + g * 0.002, g, 8, 0.25, true).toFloat()
            cav[i] = bakeCavity(sc.field, p, g).toFloat()
            mat[i] = sc.material(p.x, p.y, p.z)
        }
        val (ba, _, _) = sc.weights(p.x, p.y, p.z)
        b0[i] = ba
        synchronized(boneVotes) { boneVotes[ba] += 1.0 }
    }
    var bone = 0
    for (k in boneVotes.indices) if (boneVotes[k] > boneVotes[bone]) bone = k
    for (i in 0 until n) { b0[i] = bone; b1[i] = bone }
    val (_, c) = m.volumeCentroid()
    var radius = 0.0
    for (i in 0 until n) radius = max(radius, (m.p(i) - c).len())
    // hull: extreme vertices along a set of directions
    val dirs = ArrayList<V3>()
    for (sx in -1..1) for (sy in -1..1) for (sz in -1..1) if (sx != 0 || sy != 0 || sz != 0) dirs.add(V3(sx.toDouble(), sy.toDouble(), sz.toDouble()).norm())
    val hull = LinkedHashSet<Int>()
    for (d in dirs) {
        var bi = 0; var bv = -1e9
        for (i in 0 until n) { val v = (m.p(i) - c) dot d; if (v > bv) { bv = v; bi = i } }
        hull.add(bi)
    }
    return Fragment(
        Baked("frag", pos, nrm, ao, cav, mat, b0, b1, w0, fresh, m.tris),
        bone, c, vol, radius, hull.map { m.p(it) - c },
    )
}

fun acosSafe(x: Double) = acos(clamp(x, -1.0, 1.0))
val TAU = 2 * PI
