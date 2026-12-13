package baker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Small vocabulary for sculpting.

val XA = V3(1.0, 0.0, 0.0)
val ZA = V3(0.0, 0.0, 1.0)

fun sph(c: V3, r: Double): Shape = Sphere(c, r)
fun rc(a: V3, b: V3, r1: Double, r2: Double = r1): Shape = RoundCone(a, b, r1, r2)
fun cap(a: V3, b: V3, r: Double): Shape = Capsule(a, b, r)
fun ell(c: V3, rx: Double, ry: Double, rz: Double, rot: M3? = null): Shape = Ellipsoid(c, V3(rx, ry, rz), rot)

/** Ellipsoid whose long axis spans a..b (plus [over] at each end). */
fun ellSeg(a: V3, b: V3, rw: Double, rd: Double = rw, over: Double = 0.0, side: V3 = XA): Shape {
    val c = a.lerp(b, 0.5)
    val l = (b - a).len() / 2 + over
    return Ellipsoid(c, V3(rw, l, rd), M3.alongY(b - a, side))
}

fun box(c: V3, hx: Double, hy: Double, hz: Double, r: Double = 0.0, rot: M3? = null): Shape = RBox(c, V3(hx, hy, hz), r, rot)
fun cyl(a: V3, b: V3, r: Double, round: Double = 0.0): Shape = Cyl(a, b, r, round)
fun tor(c: V3, big: Double, small: Double, rot: M3? = null): Shape = Torus(c, big, small, rot)
fun prof(vararg v: Double): List<Pair<Double, Double>> = v.toList().chunked(2) { it[0] to it[1] }
fun rev(
    c: V3, p: List<Pair<Double, Double>>, rot: M3? = null,
    radial: ((Double, Double) -> Double)? = null, rmax: Double = 0.0, ex: Double = 1.0, ez: Double = 1.0,
): Shape = Revolve(c, p, rot, radial, rmax, ex, ez)

/**
 * Blade along local +Y from 0 to [len] with a diamond cross-section: [width] and [thick] give
 * the half sizes along local X and Z as a function of t in 0..1.
 */
class Blade(
    private val len: Double, maxW: Double, maxT: Double,
    private val width: (Double) -> Double, private val thick: (Double) -> Double,
) : Shape() {
    init { bounds(V3(-maxW, -0.001, -maxT), V3(maxW, len + 0.001, maxT)) }
    override fun d(x: Double, y: Double, z: Double): Double {
        val t = clamp(y / len, 0.0, 1.0)
        val w = max(width(t), 2e-4); val th = max(thick(t), 2e-4)
        val dd = (abs(x) * th + abs(z) * w - w * th) / sqrt(w * w + th * th)
        val dy = max(-y, y - len)
        return if (dy > 0) sqrt(dy * dy + max(dd, 0.0).let { it * it }) else max(dd, dy)
    }
}

/** Leaf blade width profile. */
fun leaf(maxW: Double, base: Double = 0.25): (Double) -> Double = { t ->
    if (t < base) maxW * (0.35 + 0.65 * smoothstep(0.0, base, t)) else maxW * (1 - (t - base) / (1 - base)).pow(0.8)
}

/** Cloth on a skirt or robe follows the pelvis at the top and the legs lower down. */
fun skirtWeights(sc: Sculpt, top: Double, bottom: Double, maxLeg: Double, hip: String = "pelvis"): WeightFn {
    val pel = sc.bone(hip)
    val tl = sc.bone("thighL")
    val tr = sc.bone("thighR")
    return WeightFn { x, y, _ ->
        val t = smoothstep(top, bottom, y) * maxLeg * min(1.0, abs(x) / 0.06)
        Triple(pel, if (x >= 0) tl else tr, 1 - t)
    }
}

/** Cloak hanging from the shoulders: upper bone near the top, lower bone near the hem. */
fun hangWeights(sc: Sculpt, upper: String, lower: String, yTop: Double, yLow: Double): WeightFn {
    val u = sc.bone(upper); val l = sc.bone(lower)
    return WeightFn { _, y, _ -> Triple(u, l, smoothstep(yLow, yTop, y)) }
}

/** Fixed bone. */
fun rigid(sc: Sculpt, bone: String): WeightFn {
    val b = sc.bone(bone)
    return WeightFn { _, _, _ -> Triple(b, b, 1.0) }
}

/** Horizontal wrapping bands (leg wraps, rope coils). */
fun bands(shape: Shape, pitch: Double, depth: Double, tilt: Double = 0.0): Shape =
    Displace(shape, depth, 0.02) { x, y, z ->
        val ph = (y + tilt * kotlin.math.atan2(x, z)) / pitch
        val s = sin(ph * TAU)
        depth * (s * s) - depth * 0.3
    }

/** Fine strands for hair and beards: grooves running along local direction [dir]. */
fun strands(shape: Shape, dir: V3, freq: Double, depth: Double, seed: Double = 0.0): Shape {
    val d = dir.norm()
    val a = M3.alongY(d)
    return Displace(shape, depth, 0.02) { x, y, z ->
        val l = a.tmul(V3(x, y, z))
        val n = Noise.perlin(l.x * freq + seed, l.y * 4.0, l.z * freq)
        val s = sin((l.x + 0.4 * l.z) * freq * 3.0 + n * 3.0)
        depth * (0.5 + 0.5 * s)
    }
}

/** Mirror helper: runs [f] for the figure's left (s = +1, suffix L) and right (s = -1, suffix R). */
inline fun sides(f: (s: Double, side: String) -> Unit) {
    f(1.0, "L"); f(-1.0, "R")
}

fun V3.sx(s: Double) = V3(x * s, y, z)
