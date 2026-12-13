package baker

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class V3(@JvmField val x: Double, @JvmField val y: Double, @JvmField val z: Double) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = V3(x * s, y * s, z * s)
    operator fun div(s: Double) = V3(x / s, y / s, z / s)
    operator fun unaryMinus() = V3(-x, -y, -z)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = sqrt(x * x + y * y + z * z)
    fun norm(): V3 {
        val l = len()
        return if (l < 1e-12) V3(0.0, 1.0, 0.0) else V3(x / l, y / l, z / l)
    }
    /** Mirror across the YZ plane (figure's left <-> right). */
    fun mx() = V3(-x, y, z)
    fun lerp(o: V3, t: Double) = V3(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t)
    fun min(o: V3) = V3(min(x, o.x), min(y, o.y), min(z, o.z))
    fun max(o: V3) = V3(max(x, o.x), max(y, o.y), max(z, o.z))
    fun add(dx: Double, dy: Double, dz: Double) = V3(x + dx, y + dy, z + dz)
    override fun toString() = "(%.3f, %.3f, %.3f)".format(x, y, z)
}

fun v(x: Double, y: Double, z: Double) = V3(x, y, z)
val ORIGIN = V3(0.0, 0.0, 0.0)
val UP = V3(0.0, 1.0, 0.0)

/** Row-major 3x3 rotation. */
class M3(@JvmField val a: DoubleArray) {
    fun mul(v: V3) = V3(
        a[0] * v.x + a[1] * v.y + a[2] * v.z,
        a[3] * v.x + a[4] * v.y + a[5] * v.z,
        a[6] * v.x + a[7] * v.y + a[8] * v.z,
    )

    /** Multiplies by the transpose (the inverse for rotations). */
    fun tmul(v: V3) = V3(
        a[0] * v.x + a[3] * v.y + a[6] * v.z,
        a[1] * v.x + a[4] * v.y + a[7] * v.z,
        a[2] * v.x + a[5] * v.y + a[8] * v.z,
    )

    operator fun times(o: M3): M3 {
        val r = DoubleArray(9)
        for (i in 0 until 3) for (j in 0 until 3) {
            var s = 0.0
            for (k in 0 until 3) s += a[i * 3 + k] * o.a[k * 3 + j]
            r[i * 3 + j] = s
        }
        return M3(r)
    }

    fun t() = M3(doubleArrayOf(a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8]))

    companion object {
        val I = M3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
        private fun rad(d: Double) = Math.toRadians(d)
        fun rx(deg: Double): M3 {
            val c = cos(rad(deg)); val s = sin(rad(deg))
            return M3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c))
        }
        fun ry(deg: Double): M3 {
            val c = cos(rad(deg)); val s = sin(rad(deg))
            return M3(doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c))
        }
        fun rz(deg: Double): M3 {
            val c = cos(rad(deg)); val s = sin(rad(deg))
            return M3(doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0))
        }
        /** Same order as the game's poses: R = Ry * Rx * Rz. */
        fun euler(x: Double, y: Double, z: Double) = ry(y) * rx(x) * rz(z)
        fun cols(xa: V3, ya: V3, za: V3) = M3(doubleArrayOf(xa.x, ya.x, za.x, xa.y, ya.y, za.y, xa.z, ya.z, za.z))

        /** Rotation whose local +Y maps to [dir]; [side] hints where local +X should go. */
        fun alongY(dir: V3, side: V3 = V3(1.0, 0.0, 0.0)): M3 {
            val y = dir.norm()
            var xh = side - y * (side dot y)
            if (xh.len() < 1e-6) xh = V3(0.0, 0.0, 1.0) - y * y.z
            val x = xh.norm()
            val z = x cross y
            return cols(x, y, z)
        }

        /** Rotation whose local +Z maps to [dir] with local +Y as close to [up] as possible. */
        fun alongZ(dir: V3, up: V3 = UP): M3 {
            val z = dir.norm()
            var yh = up - z * (up dot z)
            if (yh.len() < 1e-6) yh = V3(1.0, 0.0, 0.0) - z * z.x
            val y = yh.norm()
            val x = y cross z
            return cols(x, y, z)
        }
    }
}

fun clamp(x: Double, a: Double, b: Double) = if (x < a) a else if (x > b) b else x
fun smoothstep(a: Double, b: Double, x: Double): Double {
    val t = clamp((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)
}
fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
fun sq(x: Double) = x * x
