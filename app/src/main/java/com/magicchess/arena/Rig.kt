package com.magicchess.arena

import kotlin.math.cos
import kotlin.math.sin

/** Bone hierarchy from a baked model. Rest orientation is identity, so each bone is just a pivot. */
class Skeleton(bones: List<BoneDef>) {
    val n = bones.size
    val names = Array(n) { bones[it].name }
    val parent = IntArray(n) { bones[it].parent }
    val pivot = FloatArray(n * 3).also {
        for (i in 0 until n) { it[i * 3] = bones[i].px; it[i * 3 + 1] = bones[i].py; it[i * 3 + 2] = bones[i].pz }
    }

    fun idx(name: String) = names.indexOf(name)
}

/** Euler angles in radians per bone (R = Ry * Rx * Rz about the bone pivot) plus a root translation. */
class Pose(val n: Int) {
    val r = FloatArray(n * 3)
    val t = FloatArray(3)

    fun clear() { r.fill(0f); t.fill(0f) }

    fun set(o: Pose) {
        System.arraycopy(o.r, 0, r, 0, r.size)
        System.arraycopy(o.t, 0, t, 0, 3)
    }

    fun lerp(a: Pose, b: Pose, f: Float) {
        for (i in r.indices) r[i] = a.r[i] + (b.r[i] - a.r[i]) * f
        for (k in 0 until 3) t[k] = a.t[k] + (b.t[k] - a.t[k]) * f
    }

    fun add(o: Pose, w: Float) {
        if (w == 0f) return
        for (i in r.indices) r[i] += o.r[i] * w
        for (k in 0 until 3) t[k] += o.t[k] * w
    }

    /** Adds rotation in degrees to bone [i] (ignored when the rig has no such bone). */
    fun rot(i: Int, x: Float, y: Float = 0f, z: Float = 0f) {
        if (i < 0) return
        r[i * 3] += x * DEG; r[i * 3 + 1] += y * DEG; r[i * 3 + 2] += z * DEG
    }

    companion object {
        const val DEG = 0.017453292f
    }
}

/** Computes world-space skinning matrices (column-major) for a pose. */
object Skin {
    private val local = FloatArray(16)

    fun compute(sk: Skeleton, pose: Pose, world: FloatArray, out: FloatArray) {
        for (b in 0 until sk.n) {
            val ex = pose.r[b * 3]; val ey = pose.r[b * 3 + 1]; val ez = pose.r[b * 3 + 2]
            val cx = cos(ex); val sx = sin(ex)
            val cy = cos(ey); val sy = sin(ey)
            val cz = cos(ez); val sz = sin(ez)
            val m00 = cy * cz + sy * sx * sz; val m01 = -cy * sz + sy * sx * cz; val m02 = sy * cx
            val m10 = cx * sz; val m11 = cx * cz; val m12 = -sx
            val m20 = -sy * cz + cy * sx * sz; val m21 = sy * sz + cy * sx * cz; val m22 = cy * cx
            val px = sk.pivot[b * 3]; val py = sk.pivot[b * 3 + 1]; val pz = sk.pivot[b * 3 + 2]
            var tx = px - (m00 * px + m01 * py + m02 * pz)
            var ty = py - (m10 * px + m11 * py + m12 * pz)
            var tz = pz - (m20 * px + m21 * py + m22 * pz)
            if (b == 0) { tx += pose.t[0]; ty += pose.t[1]; tz += pose.t[2] }
            val l = local
            l[0] = m00; l[1] = m10; l[2] = m20; l[3] = 0f
            l[4] = m01; l[5] = m11; l[6] = m21; l[7] = 0f
            l[8] = m02; l[9] = m12; l[10] = m22; l[11] = 0f
            l[12] = tx; l[13] = ty; l[14] = tz; l[15] = 1f
            val p = sk.parent[b]
            if (p < 0) mulInto(world, 0, l, out, b * 16) else mulInto(out, p * 16, l, out, b * 16)
        }
    }

    /** out[o..] = a[ao..] * b (affine column-major). */
    fun mulInto(a: FloatArray, ao: Int, b: FloatArray, out: FloatArray, o: Int) {
        for (c in 0 until 4) {
            val b0 = b[c * 4]; val b1 = b[c * 4 + 1]; val b2 = b[c * 4 + 2]; val b3 = b[c * 4 + 3]
            for (r in 0 until 4) {
                out[o + c * 4 + r] = a[ao + r] * b0 + a[ao + 4 + r] * b1 + a[ao + 8 + r] * b2 + a[ao + 12 + r] * b3
            }
        }
    }

    /** Transforms a rest-space point by bone matrix [b] of [m]. */
    fun point(m: FloatArray, b: Int, x: Float, y: Float, z: Float, out: FloatArray) {
        val o = b * 16
        out[0] = m[o] * x + m[o + 4] * y + m[o + 8] * z + m[o + 12]
        out[1] = m[o + 1] * x + m[o + 5] * y + m[o + 9] * z + m[o + 13]
        out[2] = m[o + 2] * x + m[o + 6] * y + m[o + 10] * z + m[o + 14]
    }
}

/** A hand-authored pose: bone name to Euler degrees, plus a root offset. */
class Key(val root: FloatArray, val bones: Map<String, FloatArray>) {
    private val cache = HashMap<Skeleton, Pose>()

    fun pose(sk: Skeleton): Pose = cache.getOrPut(sk) {
        val p = Pose(sk.n)
        for ((name, d) in bones) p.rot(sk.idx(name), d[0], d[1], d[2])
        for (k in 0 until 3) p.t[k] = root[k]
        p
    }
}

fun key(root: FloatArray = floatArrayOf(0f, 0f, 0f), vararg b: Pair<String, FloatArray>) = Key(root, mapOf(*b))
fun d(x: Number, y: Number = 0, z: Number = 0) = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())
fun at(x: Number, y: Number, z: Number) = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())

/** Named bone indices (-1 when a rig lacks the bone). */
class RigMap(sk: Skeleton) {
    val root = 0
    val pelvis = sk.idx("pelvis")
    val spine = sk.idx("spine")
    val chest = sk.idx("chest")
    val head = sk.idx("head")
    val armL = sk.idx("armL"); val foreL = sk.idx("foreL"); val handL = sk.idx("handL")
    val armR = sk.idx("armR"); val foreR = sk.idx("foreR"); val handR = sk.idx("handR")
    val thighL = sk.idx("thighL"); val shinL = sk.idx("shinL"); val footL = sk.idx("footL")
    val thighR = sk.idx("thighR"); val shinR = sk.idx("shinR"); val footR = sk.idx("footR")
    // horse and rider
    val body = sk.idx("body"); val neck = sk.idx("neck"); val tail = sk.idx("tail")
    val flU = sk.idx("flU"); val flL = sk.idx("flL"); val frU = sk.idx("frU"); val frL = sk.idx("frL")
    val blU = sk.idx("blU"); val blL = sk.idx("blL"); val brU = sk.idx("brU"); val brL = sk.idx("brL")
    val rPelvis = sk.idx("rPelvis"); val rChest = sk.idx("rChest"); val rHead = sk.idx("rHead")
    val rArmL = sk.idx("rArmL"); val rForeL = sk.idx("rForeL"); val rArmR = sk.idx("rArmR"); val rForeR = sk.idx("rForeR")
    // tower
    val base = sk.idx("base"); val mid = sk.idx("mid"); val top = sk.idx("top")

    /** Bones turned when the statue looks around: (upper body, head). */
    val lookChest = if (rChest >= 0) rChest else chest
    val lookHead = if (rHead >= 0) rHead else head
}
