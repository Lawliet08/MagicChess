package baker

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Quadric error metric edge-collapse decimation (Garland & Heckbert) with link-condition and
 * normal-flip checks, so closed statue meshes stay closed and keep their creases.
 */
class Decimator(mesh: TriMesh, private val lengthPenalty: Double = 0.004) {
    private val nv0 = mesh.nv
    private val px = mesh.pos.copyOf()
    private val faces = mesh.tris.copyOf()
    private val nf0 = faces.size / 3
    private val faceAlive = BooleanArray(nf0) { true }
    private val vAlive = BooleanArray(nv0) { true }
    private val ver = IntArray(nv0)
    private val locked = BooleanArray(nv0)
    private val vFaces = Array(nv0) { IntArrayList(8) }
    private val q = DoubleArray(nv0 * 10)
    private var aliveFaces = nf0

    // binary heap of candidate collapses
    private var hCost = DoubleArray(1 shl 16)
    private var hA = IntArray(1 shl 16)
    private var hB = IntArray(1 shl 16)
    private var hVa = IntArray(1 shl 16)
    private var hVb = IntArray(1 shl 16)
    private var hx = DoubleArray(1 shl 16)
    private var hy = DoubleArray(1 shl 16)
    private var hz = DoubleArray(1 shl 16)
    private var hn = 0

    init {
        for (f in 0 until nf0) for (j in 0 until 3) vFaces[faces[f * 3 + j]].add(f)
        for (f in 0 until nf0) {
            val a = faces[f * 3]; val b = faces[f * 3 + 1]; val c = faces[f * 3 + 2]
            if (a == b || b == c || a == c) { killFace(f); continue }
            val n = normal(a, b, c)
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (l < 1e-20) continue
            val nx = n[0] / l; val ny = n[1] / l; val nz = n[2] / l
            val d = -(nx * px[a * 3] + ny * px[a * 3 + 1] + nz * px[a * 3 + 2])
            for (v in intArrayOf(a, b, c)) addQ(v, nx, ny, nz, d)
        }
        // lock vertices on non-manifold edges
        val edgeCount = HashMap<Long, Int>()
        for (f in 0 until nf0) {
            if (!faceAlive[f]) continue
            for (j in 0 until 3) {
                val a = faces[f * 3 + j]; val b = faces[f * 3 + (j + 1) % 3]
                val k = key(a, b)
                edgeCount[k] = (edgeCount[k] ?: 0) + 1
            }
        }
        for ((k, c) in edgeCount) if (c != 2) { locked[(k shr 32).toInt()] = true; locked[(k and 0xffffffffL).toInt()] = true }
        for (k in edgeCount.keys) pushEdge((k shr 32).toInt(), (k and 0xffffffffL).toInt())
    }

    private fun key(a: Int, b: Int): Long = if (a < b) (a.toLong() shl 32) or b.toLong() else (b.toLong() shl 32) or a.toLong()

    private fun killFace(f: Int) {
        if (faceAlive[f]) { faceAlive[f] = false; aliveFaces-- }
    }

    private fun normal(a: Int, b: Int, c: Int): DoubleArray {
        val e1x = px[b * 3] - px[a * 3]; val e1y = px[b * 3 + 1] - px[a * 3 + 1]; val e1z = px[b * 3 + 2] - px[a * 3 + 2]
        val e2x = px[c * 3] - px[a * 3]; val e2y = px[c * 3 + 1] - px[a * 3 + 1]; val e2z = px[c * 3 + 2] - px[a * 3 + 2]
        return doubleArrayOf(e1y * e2z - e1z * e2y, e1z * e2x - e1x * e2z, e1x * e2y - e1y * e2x)
    }

    private fun addQ(v: Int, a: Double, b: Double, c: Double, d: Double) {
        val o = v * 10
        q[o] += a * a; q[o + 1] += a * b; q[o + 2] += a * c; q[o + 3] += a * d
        q[o + 4] += b * b; q[o + 5] += b * c; q[o + 6] += b * d
        q[o + 7] += c * c; q[o + 8] += c * d; q[o + 9] += d * d
    }

    private fun qerr(o1: Int, o2: Int, x: Double, y: Double, z: Double): Double {
        val a2 = q[o1] + q[o2]; val ab = q[o1 + 1] + q[o2 + 1]; val ac = q[o1 + 2] + q[o2 + 2]; val ad = q[o1 + 3] + q[o2 + 3]
        val b2 = q[o1 + 4] + q[o2 + 4]; val bc = q[o1 + 5] + q[o2 + 5]; val bd = q[o1 + 6] + q[o2 + 6]
        val c2 = q[o1 + 7] + q[o2 + 7]; val cd = q[o1 + 8] + q[o2 + 8]; val d2 = q[o1 + 9] + q[o2 + 9]
        return a2 * x * x + 2 * ab * x * y + 2 * ac * x * z + 2 * ad * x +
            b2 * y * y + 2 * bc * y * z + 2 * bd * y + c2 * z * z + 2 * cd * z + d2
    }

    private fun pushEdge(a: Int, b: Int) {
        if (locked[a] && locked[b]) return
        val o1 = a * 10; val o2 = b * 10
        val ax = px[a * 3]; val ay = px[a * 3 + 1]; val az = px[a * 3 + 2]
        val bx = px[b * 3]; val by = px[b * 3 + 1]; val bz = px[b * 3 + 2]
        val len2 = sq(ax - bx) + sq(ay - by) + sq(az - bz)
        var bestX: Double; var bestY: Double; var bestZ: Double
        if (locked[a] || locked[b]) {
            val k = if (locked[a]) a else b
            bestX = px[k * 3]; bestY = px[k * 3 + 1]; bestZ = px[k * 3 + 2]
        } else {
            val a2 = q[o1] + q[o2]; val ab = q[o1 + 1] + q[o2 + 1]; val ac = q[o1 + 2] + q[o2 + 2]; val ad = q[o1 + 3] + q[o2 + 3]
            val b2 = q[o1 + 4] + q[o2 + 4]; val bc = q[o1 + 5] + q[o2 + 5]; val bd = q[o1 + 6] + q[o2 + 6]
            val c2 = q[o1 + 7] + q[o2 + 7]; val cd = q[o1 + 8] + q[o2 + 8]
            val det = a2 * (b2 * c2 - bc * bc) - ab * (ab * c2 - bc * ac) + ac * (ab * bc - b2 * ac)
            val mx = (ax + bx) / 2; val my = (ay + by) / 2; val mz = (az + bz) / 2
            var ok = false
            bestX = mx; bestY = my; bestZ = mz
            if (abs(det) > 1e-14) {
                val rx = -ad; val ry = -bd; val rz = -cd
                val x = (rx * (b2 * c2 - bc * bc) - ab * (ry * c2 - bc * rz) + ac * (ry * bc - b2 * rz)) / det
                val y = (a2 * (ry * c2 - bc * rz) - rx * (ab * c2 - bc * ac) + ac * (ab * rz - ry * ac)) / det
                val z = (a2 * (b2 * rz - ry * bc) - ab * (ab * rz - ry * ac) + rx * (ab * bc - b2 * ac)) / det
                if (sq(x - mx) + sq(y - my) + sq(z - mz) < len2 * 0.5) { bestX = x; bestY = y; bestZ = z; ok = true }
            }
            if (!ok) {
                var be = qerr(o1, o2, mx, my, mz)
                val ea = qerr(o1, o2, ax, ay, az); val eb = qerr(o1, o2, bx, by, bz)
                if (ea < be) { be = ea; bestX = ax; bestY = ay; bestZ = az }
                if (eb < be) { bestX = bx; bestY = by; bestZ = bz }
            }
        }
        val cost = qerr(o1, o2, bestX, bestY, bestZ).coerceAtLeast(0.0) + lengthPenalty * len2
        heapPush(cost, a, b, bestX, bestY, bestZ)
    }

    private fun heapPush(cost: Double, a: Int, b: Int, x: Double, y: Double, z: Double) {
        if (hn == hCost.size) {
            val n = hn * 2
            hCost = hCost.copyOf(n); hA = hA.copyOf(n); hB = hB.copyOf(n); hVa = hVa.copyOf(n); hVb = hVb.copyOf(n)
            hx = hx.copyOf(n); hy = hy.copyOf(n); hz = hz.copyOf(n)
        }
        var i = hn++
        hCost[i] = cost; hA[i] = a; hB[i] = b; hVa[i] = ver[a]; hVb[i] = ver[b]; hx[i] = x; hy[i] = y; hz[i] = z
        while (i > 0) {
            val p = (i - 1) / 2
            if (hCost[p] <= hCost[i]) break
            swap(i, p); i = p
        }
    }

    private fun swap(i: Int, j: Int) {
        var t = hCost[i]; hCost[i] = hCost[j]; hCost[j] = t
        var u = hA[i]; hA[i] = hA[j]; hA[j] = u
        u = hB[i]; hB[i] = hB[j]; hB[j] = u
        u = hVa[i]; hVa[i] = hVa[j]; hVa[j] = u
        u = hVb[i]; hVb[i] = hVb[j]; hVb[j] = u
        t = hx[i]; hx[i] = hx[j]; hx[j] = t
        t = hy[i]; hy[i] = hy[j]; hy[j] = t
        t = hz[i]; hz[i] = hz[j]; hz[j] = t
    }

    private fun heapPop() {
        hn--
        if (hn == 0) return
        swap(0, hn)
        var i = 0
        while (true) {
            val l = i * 2 + 1; val r = l + 1
            var m = i
            if (l < hn && hCost[l] < hCost[m]) m = l
            if (r < hn && hCost[r] < hCost[m]) m = r
            if (m == i) break
            swap(i, m); i = m
        }
    }

    private val markA = IntArray(nv0)
    private var stamp = 0

    private fun neighbours(v: Int, out: IntArrayList) {
        out.clear()
        val fl = vFaces[v]
        for (i in 0 until fl.size) {
            val f = fl[i]
            if (!faceAlive[f]) continue
            for (j in 0 until 3) { val w = faces[f * 3 + j]; if (w != v) out.add(w) }
        }
    }

    private val nbA = IntArrayList()
    private val nbB = IntArrayList()

    private fun canCollapse(a: Int, b: Int, x: Double, y: Double, z: Double): Boolean {
        // link condition: vertices adjacent to both must be exactly the two opposite corners
        neighbours(a, nbA); neighbours(b, nbB)
        stamp++
        for (i in 0 until nbA.size) markA[nbA[i]] = stamp
        var common = 0
        stamp++
        val st = stamp
        for (i in 0 until nbB.size) {
            val w = nbB[i]
            if (markA[w] == st - 1) { markA[w] = st; common++ }
        }
        var shared = 0
        val fl = vFaces[a]
        for (i in 0 until fl.size) {
            val f = fl[i]
            if (!faceAlive[f]) continue
            if (faces[f * 3] == b || faces[f * 3 + 1] == b || faces[f * 3 + 2] == b) shared++
        }
        if (shared != 2 || common != 2) return false
        // no flipped or degenerate faces
        for (v in intArrayOf(a, b)) {
            val l = vFaces[v]
            for (i in 0 until l.size) {
                val f = l[i]
                if (!faceAlive[f]) continue
                val f0 = faces[f * 3]; val f1 = faces[f * 3 + 1]; val f2 = faces[f * 3 + 2]
                if ((f0 == a || f1 == a || f2 == a) && (f0 == b || f1 == b || f2 == b)) continue
                val old = normal(f0, f1, f2)
                val ol = sqrt(old[0] * old[0] + old[1] * old[1] + old[2] * old[2])
                val sx = px[v * 3]; val sy = px[v * 3 + 1]; val sz = px[v * 3 + 2]
                px[v * 3] = x; px[v * 3 + 1] = y; px[v * 3 + 2] = z
                val nw = normal(f0, f1, f2)
                px[v * 3] = sx; px[v * 3 + 1] = sy; px[v * 3 + 2] = sz
                val nl = sqrt(nw[0] * nw[0] + nw[1] * nw[1] + nw[2] * nw[2])
                if (nl < 1e-14 || ol < 1e-14) return false
                val dot = (old[0] * nw[0] + old[1] * nw[1] + old[2] * nw[2]) / (ol * nl)
                if (dot < 0.25) return false
                // reject slivers: area vs longest edge
                var maxE = 0.0
                for (e in 0 until 3) {
                    val p0 = faces[f * 3 + e]; val p1 = faces[f * 3 + (e + 1) % 3]
                    val ax = if (p0 == v) x else px[p0 * 3]; val ay = if (p0 == v) y else px[p0 * 3 + 1]; val az = if (p0 == v) z else px[p0 * 3 + 2]
                    val bx = if (p1 == v) x else px[p1 * 3]; val by = if (p1 == v) y else px[p1 * 3 + 1]; val bz = if (p1 == v) z else px[p1 * 3 + 2]
                    maxE = maxOf(maxE, sq(ax - bx) + sq(ay - by) + sq(az - bz))
                }
                if (nl / maxE < 0.03) return false
            }
        }
        return true
    }

    fun run(targetFaces: Int): TriMesh {
        while (aliveFaces > targetFaces && hn > 0) {
            val a = hA[0]; val b = hB[0]; val va = hVa[0]; val vb = hVb[0]
            val x = hx[0]; val y = hy[0]; val z = hz[0]
            heapPop()
            if (!vAlive[a] || !vAlive[b] || ver[a] != va || ver[b] != vb) continue
            if (!canCollapse(a, b, x, y, z)) continue
            // keep b, remove a
            val keep = if (locked[a]) a else b
            val gone = if (keep == a) b else a
            val fl = vFaces[gone]
            for (i in 0 until fl.size) {
                val f = fl[i]
                if (!faceAlive[f]) continue
                val hasKeep = faces[f * 3] == keep || faces[f * 3 + 1] == keep || faces[f * 3 + 2] == keep
                if (hasKeep) { killFace(f); continue }
                for (j in 0 until 3) if (faces[f * 3 + j] == gone) faces[f * 3 + j] = keep
                vFaces[keep].add(f)
            }
            vAlive[gone] = false
            px[keep * 3] = x; px[keep * 3 + 1] = y; px[keep * 3 + 2] = z
            for (k in 0 until 10) q[keep * 10 + k] += q[gone * 10 + k]
            ver[keep]++
            // compact the face list of the survivor
            val kl = vFaces[keep]
            var w = 0
            for (i in 0 until kl.size) if (faceAlive[kl[i]]) kl.a[w++] = kl[i]
            kl.size = w
            // only edges touching the survivor changed cost
            neighbours(keep, nbA)
            stamp++
            for (i in 0 until nbA.size) {
                val n = nbA[i]
                if (markA[n] == stamp) continue
                markA[n] = stamp
                pushEdge(keep, n)
            }
        }
        return compact()
    }

    private fun compact(): TriMesh {
        val remap = IntArray(nv0) { -1 }
        val np = ArrayList<Double>()
        val tl = IntArrayList()
        for (f in 0 until nf0) {
            if (!faceAlive[f]) continue
            for (j in 0 until 3) {
                val v = faces[f * 3 + j]
                if (remap[v] < 0) {
                    remap[v] = np.size / 3
                    np.add(px[v * 3]); np.add(px[v * 3 + 1]); np.add(px[v * 3 + 2])
                }
                tl.add(remap[v])
            }
        }
        return TriMesh(np.toDoubleArray(), tl.toArray())
    }
}

fun decimate(m: TriMesh, target: Int, lengthPenalty: Double = 0.004): TriMesh =
    if (m.nt <= target) m else Decimator(m, lengthPenalty).run(target)
