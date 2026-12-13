package baker

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class TriMesh(@JvmField val pos: DoubleArray, @JvmField val tris: IntArray) {
    val nv get() = pos.size / 3
    val nt get() = tris.size / 3
    fun p(i: Int) = V3(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2])

    fun bounds(): Pair<V3, V3> {
        var lo = V3(1e9, 1e9, 1e9); var hi = V3(-1e9, -1e9, -1e9)
        for (i in 0 until nv) { val q = p(i); lo = lo.min(q); hi = hi.max(q) }
        return lo to hi
    }

    fun faceNormals(): DoubleArray {
        val n = DoubleArray(nv * 3)
        for (t in 0 until nt) {
            val a = tris[t * 3]; val b = tris[t * 3 + 1]; val c = tris[t * 3 + 2]
            val e1 = p(b) - p(a); val e2 = p(c) - p(a)
            val fn = e1 cross e2
            for (v in intArrayOf(a, b, c)) { n[v * 3] += fn.x; n[v * 3 + 1] += fn.y; n[v * 3 + 2] += fn.z }
        }
        for (i in 0 until nv) {
            val l = sqrt(sq(n[i * 3]) + sq(n[i * 3 + 1]) + sq(n[i * 3 + 2])).coerceAtLeast(1e-12)
            n[i * 3] /= l; n[i * 3 + 1] /= l; n[i * 3 + 2] /= l
        }
        return n
    }

    /** Signed volume and centroid (divergence theorem). */
    fun volumeCentroid(): Pair<Double, V3> {
        var vol = 0.0; var cx = 0.0; var cy = 0.0; var cz = 0.0
        for (t in 0 until nt) {
            val a = p(tris[t * 3]); val b = p(tris[t * 3 + 1]); val c = p(tris[t * 3 + 2])
            val v = (a dot (b cross c)) / 6.0
            vol += v
            cx += v * (a.x + b.x + c.x) / 4; cy += v * (a.y + b.y + c.y) / 4; cz += v * (a.z + b.z + c.z) / 4
        }
        if (abs(vol) < 1e-15) return 0.0 to bounds().let { (l, h) -> l.lerp(h, 0.5) }
        return vol to V3(cx / vol, cy / vol, cz / vol)
    }

    /** Splits into connected components (by shared vertices). */
    fun components(): List<TriMesh> {
        val parent = IntArray(nv) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        for (t in 0 until nt) {
            val a = find(tris[t * 3]); val b = find(tris[t * 3 + 1]); val c = find(tris[t * 3 + 2])
            parent[b] = a; parent[find(c)] = a
        }
        val groups = HashMap<Int, ArrayList<Int>>()
        for (t in 0 until nt) groups.getOrPut(find(tris[t * 3])) { ArrayList() }.add(t)
        return groups.values.map { ts ->
            val remap = HashMap<Int, Int>()
            val np = ArrayList<Double>()
            val nt2 = IntArray(ts.size * 3)
            for ((k, t) in ts.withIndex()) for (j in 0 until 3) {
                val v = tris[t * 3 + j]
                nt2[k * 3 + j] = remap.getOrPut(v) {
                    np.add(pos[v * 3]); np.add(pos[v * 3 + 1]); np.add(pos[v * 3 + 2]); remap.size
                }
            }
            TriMesh(np.toDoubleArray(), nt2)
        }
    }
}

/**
 * Naive surface nets on a narrow band: the field is only evaluated in 8x8x8 blocks whose
 * centre is close enough to the surface, so statues can be meshed at millimetre-scale cells.
 */
object SurfaceNets {
    private const val B = 8

    fun mesh(f: Shape, lo0: V3, hi0: V3, h: Double, lipschitz: Double = 1.6, project: Int = 2): TriMesh {
        val pad = 3 * h
        val ox = lo0.x - pad; val oy = lo0.y - pad; val oz = lo0.z - pad
        val nx = ceil((hi0.x - lo0.x + 2 * pad) / h).toInt() + 1
        val ny = ceil((hi0.y - lo0.y + 2 * pad) / h).toInt() + 1
        val nz = ceil((hi0.z - lo0.z + 2 * pad) / h).toInt() + 1
        val bx = (nx - 1 + B - 1) / B; val by = (ny - 1 + B - 1) / B; val bz = (nz - 1 + B - 1) / B
        val vals = FloatArray(nx * ny * nz) { Float.NaN }
        val active = BooleanArray(bx * by * bz)
        val half = B * h * sqrt(3.0) / 2
        fun idx(i: Int, j: Int, k: Int) = (k * ny + j) * nx + i

        IntStream.range(0, bx * by * bz).parallel().forEach { b ->
            val bi = b % bx; val bj = (b / bx) % by; val bk = b / (bx * by)
            val cx = ox + (bi * B + B / 2.0) * h
            val cy = oy + (bj * B + B / 2.0) * h
            val cz = oz + (bk * B + B / 2.0) * h
            if (f.bd(cx, cy, cz) > half * 1.05 + h) return@forEach
            val dc = f.d(cx, cy, cz)
            if (abs(dc) > half * lipschitz + 2 * h) return@forEach
            active[b] = true
            for (k in bk * B..min(bk * B + B, nz - 1)) for (j in bj * B..min(bj * B + B, ny - 1)) for (i in bi * B..min(bi * B + B, nx - 1)) {
                val id = idx(i, j, k)
                if (vals[id].isNaN()) vals[id] = f.d(ox + i * h, oy + j * h, oz + k * h).toFloat()
            }
        }

        // ---- one vertex per sign-changing cell
        val cellVert = HashMap<Int, Int>()
        val cellList = ArrayList<Int>()
        for (b in 0 until bx * by * bz) {
            if (!active[b]) continue
            val bi = b % bx; val bj = (b / bx) % by; val bk = b / (bx * by)
            for (k in bk * B until min(bk * B + B, nz - 1)) for (j in bj * B until min(bj * B + B, ny - 1)) for (i in bi * B until min(bi * B + B, nx - 1)) {
                var neg = 0; var pos = 0; var nan = false
                for (c in 0 until 8) {
                    val v = vals[idx(i + (c and 1), j + ((c shr 1) and 1), k + ((c shr 2) and 1))]
                    if (v.isNaN()) { nan = true; break }
                    if (v < 0) neg++ else pos++
                }
                if (nan || neg == 0 || pos == 0) continue
                cellList.add(idx(i, j, k))
            }
        }
        val verts = DoubleArray(cellList.size * 3)
        for ((n, cid) in cellList.withIndex()) cellVert[cid] = n
        val edges = arrayOf(
            intArrayOf(0, 1), intArrayOf(2, 3), intArrayOf(4, 5), intArrayOf(6, 7),
            intArrayOf(0, 2), intArrayOf(1, 3), intArrayOf(4, 6), intArrayOf(5, 7),
            intArrayOf(0, 4), intArrayOf(1, 5), intArrayOf(2, 6), intArrayOf(3, 7),
        )
        IntStream.range(0, cellList.size).parallel().forEach { n ->
            val cid = cellList[n]
            val i = cid % nx; val j = (cid / nx) % ny; val k = cid / (nx * ny)
            val cv = FloatArray(8)
            for (c in 0 until 8) cv[c] = vals[idx(i + (c and 1), j + ((c shr 1) and 1), k + ((c shr 2) and 1))]
            var sx = 0.0; var sy = 0.0; var sz = 0.0; var cnt = 0
            for (e in edges) {
                val a = cv[e[0]]; val b = cv[e[1]]
                if ((a < 0) == (b < 0)) continue
                val t = a / (a - b).toDouble()
                val ax = (e[0] and 1).toDouble(); val ay = ((e[0] shr 1) and 1).toDouble(); val az = ((e[0] shr 2) and 1).toDouble()
                val bxx = (e[1] and 1).toDouble(); val byy = ((e[1] shr 1) and 1).toDouble(); val bzz = ((e[1] shr 2) and 1).toDouble()
                sx += ax + (bxx - ax) * t; sy += ay + (byy - ay) * t; sz += az + (bzz - az) * t
                cnt++
            }
            var px = ox + (i + sx / cnt) * h
            var py = oy + (j + sy / cnt) * h
            var pz = oz + (k + sz / cnt) * h
            // project onto the true surface, staying inside the cell neighbourhood
            val cx0 = ox + (i + 0.5) * h; val cy0 = oy + (j + 0.5) * h; val cz0 = oz + (k + 0.5) * h
            for (it in 0 until project) {
                val e = h * 0.25
                val d = f.d(px, py, pz)
                val gx = (f.d(px + e, py, pz) - f.d(px - e, py, pz)) / (2 * e)
                val gy = (f.d(px, py + e, pz) - f.d(px, py - e, pz)) / (2 * e)
                val gz = (f.d(px, py, pz + e) - f.d(px, py, pz - e)) / (2 * e)
                val g2 = gx * gx + gy * gy + gz * gz
                if (g2 < 1e-8) break
                px -= d * gx / g2; py -= d * gy / g2; pz -= d * gz / g2
                px = clamp(px, cx0 - h, cx0 + h); py = clamp(py, cy0 - h, cy0 + h); pz = clamp(pz, cz0 - h, cz0 + h)
            }
            verts[n * 3] = px; verts[n * 3 + 1] = py; verts[n * 3 + 2] = pz
        }

        // ---- quads across sign-changing grid edges
        val tris = IntArrayList()
        fun quad(a: Int, b: Int, c: Int, d: Int, flip: Boolean) {
            val va = cellVert[a] ?: return; val vb = cellVert[b] ?: return
            val vc = cellVert[c] ?: return; val vd = cellVert[d] ?: return
            val q = if (flip) intArrayOf(va, vd, vc, vb) else intArrayOf(va, vb, vc, vd)
            val d02 = sq(verts[q[0] * 3] - verts[q[2] * 3]) + sq(verts[q[0] * 3 + 1] - verts[q[2] * 3 + 1]) + sq(verts[q[0] * 3 + 2] - verts[q[2] * 3 + 2])
            val d13 = sq(verts[q[1] * 3] - verts[q[3] * 3]) + sq(verts[q[1] * 3 + 1] - verts[q[3] * 3 + 1]) + sq(verts[q[1] * 3 + 2] - verts[q[3] * 3 + 2])
            if (d02 <= d13) { tris.add(q[0], q[1], q[2]); tris.add(q[0], q[2], q[3]) }
            else { tris.add(q[0], q[1], q[3]); tris.add(q[1], q[2], q[3]) }
        }
        for (cid in cellList) {
            val i = cid % nx; val j = (cid / nx) % ny; val k = cid / (nx * ny)
            val v0 = vals[idx(i, j, k)]
            // the three edges leaving corner (i,j,k) in +x, +y, +z
            if (j > 0 && k > 0) {
                val v1 = vals[idx(i + 1, j, k)]
                if (!v1.isNaN() && (v0 < 0) != (v1 < 0))
                    quad(idx(i, j - 1, k - 1), idx(i, j, k - 1), idx(i, j, k), idx(i, j - 1, k), v0 >= 0)
            }
            if (i > 0 && k > 0) {
                val v1 = vals[idx(i, j + 1, k)]
                if (!v1.isNaN() && (v0 < 0) != (v1 < 0))
                    quad(idx(i - 1, j, k - 1), idx(i - 1, j, k), idx(i, j, k), idx(i, j, k - 1), v0 >= 0)
            }
            if (i > 0 && j > 0) {
                val v1 = vals[idx(i, j, k + 1)]
                if (!v1.isNaN() && (v0 < 0) != (v1 < 0))
                    quad(idx(i - 1, j - 1, k), idx(i, j - 1, k), idx(i, j, k), idx(i - 1, j, k), v0 >= 0)
            }
        }
        return TriMesh(verts, tris.toArray())
    }
}

class IntArrayList(cap: Int = 16) {
    @JvmField var a = IntArray(cap)
    @JvmField var size = 0
    fun add(v: Int) {
        if (size == a.size) a = a.copyOf(max(8, size * 2))
        a[size++] = v
    }
    fun add(x: Int, y: Int, z: Int) { add(x); add(y); add(z) }
    operator fun get(i: Int) = a[i]
    fun toArray() = a.copyOf(size)
    fun clear() { size = 0 }
}
