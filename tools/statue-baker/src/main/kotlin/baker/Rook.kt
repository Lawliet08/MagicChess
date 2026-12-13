package baker

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

val ROOK_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("base", "root", 0.0, 0.04, 0.0),
    b("mid", "base", 0.0, 0.4, 0.0),
    b("top", "mid", 0.0, 0.76, 0.0),
)

/**
 * Round ashlar wall: courses of pillowed blocks with mortar joints, between y0 and y1,
 * radius r(y). Each block bulges a little and gets its own erosion.
 */
private class Ashlar(val r0: Double, val r1: Double, val y0: Double, val y1: Double, val course: Double, val blocks: Int, val seed: Int) : Shape() {
    init { bounds(V3(-r0 - 0.02, y0 - 0.01, -r0 - 0.02), V3(r0 + 0.02, y1 + 0.01, r0 + 0.02)) }
    override fun d(x: Double, y: Double, z: Double): Double {
        val t = clamp((y - y0) / (y1 - y0), 0.0, 1.0)
        val r = r0 + (r1 - r0) * t
        val rr = sqrt(x * x + z * z)
        var d = rr - r
        // caps
        d = max(d, max(y0 - y, y - y1))
        if (abs(rr - r) > 0.03) return d
        val row = floor((y - y0) / course)
        val fy = (y - y0) / course - row
        val ang = atan2(x, z) / TAU + 0.5 + (if (row.toInt() % 2 == 0) 0.0 else 0.5 / blocks) + Noise.hash01(row.toInt(), seed, 0) * 0.02
        val col = floor(ang * blocks)
        val fx = ang * blocks - col
        // distance to joints in "block units"
        val jy = min(fy, 1 - fy) * course
        val jx = min(fx, 1 - fx) * (TAU * r / blocks)
        val joint = min(jx, jy)
        val pillow = 0.004 * smoothstep(0.0, 0.025, joint)
        val rough = Noise.hash01(row.toInt(), col.toInt(), seed, 3) * 0.004
        val groove = 0.006 * (1 - smoothstep(0.0025, 0.007, joint))
        return d - pillow - rough + groove + 0.002
    }
}

/** A living siege tower: ashlar masonry, machicolations, crenellations, ember-lit slits and door. */
fun sculptRook(): Sculpt {
    val sc = Sculpt("rook", ROOK_RIG)
    sc.seed = 5
    sc.chipCount = 130
    sc.chipMax = 0.028
    fun tw(y: Double): WeightFn = WeightFn { _, yy, _ ->
        // smooth blend between tower sections so the tower can bend and lurch
        when {
            yy < 0.4 -> Triple(sc.bone("base"), sc.bone("mid"), 1 - smoothstep(0.2, 0.4, yy) * 0.5)
            yy < 0.76 -> Triple(sc.bone("mid"), if (yy < 0.58) sc.bone("base") else sc.bone("top"), 1 - (if (yy < 0.58) (1 - smoothstep(0.4, 0.58, yy)) * 0.5 else smoothstep(0.58, 0.76, yy) * 0.5))
            else -> Triple(sc.bone("top"), sc.bone("mid"), 1 - (1 - smoothstep(0.76, 0.86, yy)) * 0.5)
        }
    }
    val w = tw(0.0)
    // stepped plinth
    sc.add("base", Mat.SLAB, Revolve(ORIGIN, prof(0.0, 0.0, 0.3, 0.0, 0.3, 0.035, 0.285, 0.05, 0.27, 0.05, 0.27, 0.07, 0.0, 0.07)), 0.006, w)
    // battered (sloped) lower wall then straight shaft
    sc.add("base", Mat.STONE, Ashlar(0.27, 0.245, 0.06, 0.3, 0.06, 13, 1), 0.006, w)
    sc.add("mid", Mat.STONE, Ashlar(0.245, 0.235, 0.29, 0.74, 0.064, 12, 2), 0.006, w)
    // string course moulding
    sc.add("mid", Mat.SLAB, Revolve(ORIGIN, prof(0.0, 0.29, 0.252, 0.29, 0.258, 0.3, 0.252, 0.31, 0.0, 0.31)), 0.004, w)
    // machicolation corbels under the parapet
    val parY = 0.8
    for (i in 0 until 14) {
        val a = TAU * i / 14
        val dir = v(sin(a), 0.0, cos(a))
        val p = dir * 0.235
        sc.add("top", Mat.STONE, Place(RBox(ORIGIN, V3(0.018, 0.045, 0.04), 0.006), p.add(0.0, parY - 0.06, 0.0) + dir * 0.03, M3.ry(Math.toDegrees(a)) * M3.rx(-18.0)), 0.004, w)
    }
    // parapet ring overhanging the shaft
    val parapet = Revolve(ORIGIN, prof(0.0, parY - 0.02, 0.29, parY - 0.02, 0.295, parY, 0.29, parY + 0.18, 0.0, parY + 0.18))
    val walk = Revolve(ORIGIN, prof(0.0, parY + 0.12, 0.245, parY + 0.12, 0.245, parY + 0.3, 0.0, parY + 0.3))
    sc.add("top", Mat.STONE, parapet.minus(walk, 0.006), 0.006, w)
    // crenellations: 8 merlons with arrow loops, one broken
    for (i in 0 until 8) {
        val a = TAU * (i + 0.5) / 8
        val dir = v(sin(a), 0.0, cos(a))
        val c = dir * 0.268
        val rot = M3.ry(Math.toDegrees(a))
        val broken = i == 5
        val h = if (broken) 0.05 else 0.095
        val m = Place(RBox(ORIGIN, V3(0.07, h / 2, 0.026), 0.006), c.add(0.0, parY + 0.18 + h / 2 - 0.005, 0.0), rot)
        sc.add("top", Mat.STONE, if (broken) Displace(m, 0.01, 0.03) { x, y, z -> 0.008 * Noise.fbm(x * 40.0, y * 40.0, z * 40.0, 2) } else m, 0.005, w)
        if (!broken) sc.carve(Place(RBox(ORIGIN, V3(0.0065, 0.03, 0.05), 0.003), c.add(0.0, parY + 0.225, 0.0), rot), 0.002)
    }
    // arrow slits glowing from within
    for ((a, y) in listOf(0.0 to 0.52, 2.2 to 0.36, -2.2 to 0.4, 3.14 to 0.55)) {
        val dir = v(sin(a), 0.0, cos(a))
        val rot = M3.ry(Math.toDegrees(a))
        sc.carve(Place(RBox(ORIGIN, V3(0.009, 0.055, 0.065), 0.003), dir * 0.265 + v(0.0, y, 0.0), rot), 0.003)
        sc.addLate(if (y < 0.4) "base" else "mid", Mat.EMBER, Place(RBox(ORIGIN, V3(0.012, 0.057, 0.008), 0.003), dir * 0.202 + v(0.0, y, 0.0), rot), 0.0, w)
    }
    // the tower's "eyes": two narrow lit slits under the parapet, facing forward
    sides { s, _ ->
        val a = 0.32 * s
        val dir = v(sin(a), 0.0, cos(a))
        val rot = M3.ry(Math.toDegrees(a))
        sc.carve(Place(RBox(ORIGIN, V3(0.024, 0.0075, 0.06), 0.003), dir * 0.265 + v(0.0, 0.68, 0.0), rot * M3.rz(-12.0 * s)), 0.003)
        sc.addLate("mid", Mat.EMBER, Place(RBox(ORIGIN, V3(0.028, 0.011, 0.008), 0.003), dir * 0.207 + v(0.0, 0.68, 0.0), rot * M3.rz(-12.0 * s)), 0.0, w)
        // heavy brow above the eyes
        sc.add("mid", Mat.STONE, Place(RBox(ORIGIN, V3(0.038, 0.012, 0.02), 0.006), dir * 0.25 + v(0.0, 0.705, 0.0), rot * M3.rz(-14.0 * s)), 0.006, w)
    }
    // arched door with iron bands, studded
    val doorArch = group(0.0,
        box(v(0.0, 0.135, 0.25), 0.07, 0.075, 0.08, 0.004),
        cyl(v(0.0, 0.21, 0.17), v(0.0, 0.21, 0.33), 0.07),
    )
    sc.carve(doorArch, 0.004)
    val door = group(0.0, box(v(0.0, 0.13, 0.216), 0.068, 0.072, 0.012, 0.003), cyl(v(0.0, 0.205, 0.204), v(0.0, 0.205, 0.228), 0.068))
    sc.addLate("base", Mat.WOOD, Displace(door, 0.003, 0.02) { x, _, _ -> 0.0025 * abs(sin(x * 110.0)) }, 0.0, w)
    for (yy in listOf(0.1, 0.19)) sc.addLate("base", Mat.IRON, box(v(0.0, yy, 0.23), 0.066, 0.007, 0.004, 0.002), 0.002, w)
    sc.addLate("base", Mat.IRON, Place(Torus(ORIGIN, 0.014, 0.0035), v(0.03, 0.14, 0.234), M3.rx(90.0)), 0.002, w)
    // voussoirs around the arch
    for (i in 0 until 9) {
        val a = Math.PI * i / 8
        val p = v(0.0, 0.205, 0.25) + v(cos(a) * 0.082, sin(a) * 0.082, 0.0)
        sc.add("base", Mat.SLAB, Place(RBox(ORIGIN, V3(0.012, 0.02, 0.012), 0.003), p, M3.rz(Math.toDegrees(a) - 90.0)), 0.003, w)
    }
    // a few ivy-like roots / cracks: deep crack running down the shaft
    sc.carve(Field(v(-0.3, 0.3, 0.0), v(0.3, 0.75, 0.3)) { x, y, z ->
        val a = atan2(x, z)
        val path = -0.75 + 0.08 * sin(y * 25.0) + 0.04 * Noise.perlin(y * 12.0, 1.0, 2.0)
        val dd = abs(a - path) * 0.24 - 0.0035
        max(max(dd, 0.222 - sqrt(x * x + z * z)), max(y - 0.72, 0.36 - y))
    }, 0.003)
    return sc
}
