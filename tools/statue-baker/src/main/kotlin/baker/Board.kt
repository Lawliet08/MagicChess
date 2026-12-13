package baker

import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Chips bitten out of a shape's upper edges. */
private fun chipped(s: Shape, chips: List<Pair<V3, Double>>, k: Double = 0.006): Shape {
    if (chips.isEmpty()) return s
    return Subtract(s, Group(chips.map { (c, r) ->
        Displace(sph(c, r), r * 0.25, r) { x, y, z -> r * 0.2 * Noise.perlin(x / r * 1.2, y / r * 1.2, z / r * 1.2) }
    }, 0.0), k)
}

/** One marble floor tile, top face at y = 0, centred on the origin. */
fun tileShape(seed: Int, crack: Boolean): Shape {
    val rnd = java.util.Random(seed * 977L + 3)
    val half = 0.496
    val base = box(v(0.0, -0.03, 0.0), half, 0.03, half, 0.009)
    // worn, very slightly dished top
    val worn = Displace(base, 0.004, 0.02) { x, y, z ->
        if (y < -0.01) 0.0 else 0.0025 * (1 - (x * x + z * z) / 0.5) + 0.0012 * Noise.fbm(x * 9.0 + seed, z * 9.0, seed * 1.7, 3) +
            0.0006 * Noise.perlin(x * 70.0, z * 70.0, seed.toDouble())
    }
    val chips = ArrayList<Pair<V3, Double>>()
    repeat(2 + rnd.nextInt(4)) {
        val side = rnd.nextInt(4)
        val t = (rnd.nextDouble() - 0.5) * 2 * half
        val p = when (side) { 0 -> v(t, 0.0, half); 1 -> v(t, 0.0, -half); 2 -> v(half, 0.0, t); else -> v(-half, 0.0, t) }
        chips.add(p.add(0.0, 0.004, 0.0) to (0.012 + rnd.nextDouble() * 0.03))
    }
    if (rnd.nextDouble() < 0.6) {
        val cx = if (rnd.nextBoolean()) half else -half; val cz = if (rnd.nextBoolean()) half else -half
        chips.add(v(cx, 0.0, cz) to (0.03 + rnd.nextDouble() * 0.035))
    }
    var s: Shape = chipped(worn, chips)
    if (crack) {
        val a0 = rnd.nextDouble() * 3.14
        val dx = kotlin.math.cos(a0); val dz = kotlin.math.sin(a0)
        val off = (rnd.nextDouble() - 0.5) * 0.3
        s = Subtract(s, Field(v(-0.55, -0.02, -0.55), v(0.55, 0.02, 0.55)) { x, y, z ->
            val along = x * dx + z * dz
            val across = -x * dz + z * dx - off + 0.03 * Noise.fbm(along * 6.0, seed.toDouble(), 0.5, 3)
            max(abs(across) - 0.0022 * (1 + 0.6 * Noise.perlin(along * 30.0, 0.0, 1.0)), -y - 0.012)
        }, 0.002)
    }
    return s
}

/** Raised granite border around the 8x8 tiles, on a slab that stands on the hall floor (y = -0.4). */
fun frameShape(): Shape {
    val outer = box(v(0.0, -0.185, 0.0), 4.62, 0.22, 4.62, 0.035)
    val recess = box(v(0.0, 0.04, 0.0), 4.004, 0.1, 4.004, 0.0)
    val ring = Subtract(outer, recess, 0.004)
    // carved channel around the border
    val channel = Field(v(-4.5, -0.01, -4.5), v(4.5, 0.06, 4.5)) { x, y, z ->
        val m = max(abs(x), abs(z))
        max(abs(m - 4.3) - 0.012, 0.022 - y)
    }
    var s: Shape = Subtract(ring, channel, 0.004)
    // corner plinths
    val posts = ArrayList<Shape>()
    for (sx in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0))
        posts.add(box(v(4.32 * sx, 0.06, 4.32 * sz), 0.24, 0.05, 0.24, 0.02))
    s = Group(listOf(s) + posts, 0.01)
    // chips on the outer edges
    val rnd = java.util.Random(77)
    val chips = ArrayList<Pair<V3, Double>>()
    repeat(46) {
        val side = rnd.nextInt(4)
        val t = (rnd.nextDouble() - 0.5) * 9.0
        val y = if (rnd.nextDouble() < 0.7) 0.035 else -0.1 - rnd.nextDouble() * 0.25
        val p = when (side) { 0 -> v(t, y, 4.62); 1 -> v(t, y, -4.62); 2 -> v(4.62, y, t); else -> v(-4.62, y, t) }
        chips.add(p to (0.04 + rnd.nextDouble() * 0.11))
    }
    repeat(24) {
        val side = rnd.nextInt(4)
        val t = (rnd.nextDouble() - 0.5) * 8.0
        val p = when (side) { 0 -> v(t, 0.035, 4.004); 1 -> v(t, 0.035, -4.004); 2 -> v(4.004, 0.035, t); else -> v(-4.004, 0.035, t) }
        chips.add(p to (0.015 + rnd.nextDouble() * 0.03))
    }
    s = chipped(s, chips, 0.01)
    return Displace(s, 0.006, 0.03) { x, y, z -> 0.004 * Noise.fbm(x * 7.0, y * 7.0, z * 7.0, 4) + 0.0015 * Noise.perlin(x * 40.0, y * 40.0, z * 40.0) }
}

/** Stone pedestal with an iron fire bowl full of coals; base at y = 0. */
fun brazierShape(): Pair<Shape, (Double, Double, Double) -> Int> {
    val ped = Revolve(ORIGIN, prof(0.0, 0.0, 0.24, 0.0, 0.24, 0.07, 0.2, 0.1, 0.14, 0.13, 0.12, 0.5, 0.15, 0.56, 0.19, 0.6, 0.19, 0.64, 0.0, 0.64),
        radial = { a, y -> if (y > 0.14 && y < 0.5) 0.012 * abs(sin(a * 6.0)) - 0.006 else 0.0 }, radialMax = 0.012)
    val bowlOuter = Revolve(ORIGIN, prof(0.0, 0.62, 0.1, 0.63, 0.22, 0.7, 0.29, 0.82, 0.31, 0.86, 0.0, 0.86))
    val bowlInner = Revolve(ORIGIN, prof(0.0, 0.66, 0.1, 0.665, 0.21, 0.73, 0.27, 0.83, 0.3, 0.9, 0.0, 0.9))
    val bowl = Subtract(bowlOuter, bowlInner, 0.006)
    val rim = tor(v(0.0, 0.855, 0.0), 0.3, 0.018)
    val claws = (0 until 3).map { i ->
        val a = i * TAU / 3
        rc(v(0.17 * sin(a), 0.6, 0.17 * kotlin.math.cos(a)), v(0.27 * sin(a), 0.76, 0.27 * kotlin.math.cos(a)), 0.03, 0.02)
    }
    val coals = Displace(ell(v(0.0, 0.79, 0.0), 0.26, 0.07, 0.26), 0.02, 0.05) { x, y, z -> 0.02 * Noise.fbm(x * 18.0, y * 18.0, z * 18.0, 3) }
    val iron = Group(listOf(bowl, rim) + claws, 0.01)
    val all = Group(listOf(ped, iron, coals), 0.006)
    val mat: (Double, Double, Double) -> Int = { x, y, z ->
        when {
            coals.d(x, y, z) < 0.004 && y > 0.76 -> Mat.EMBER
            iron.d(x, y, z) < 0.004 -> Mat.IRON
            else -> Mat.SLAB
        }
    }
    return all to mat
}

/** A broken fluted column for the hall, base at y = 0. */
fun pillarShape(seed: Int): Shape {
    val rnd = java.util.Random(seed.toLong())
    val h = 4.2 + rnd.nextDouble() * 1.8
    val base = Group(listOf(
        box(v(0.0, 0.16, 0.0), 0.62, 0.16, 0.62, 0.03),
        tor(v(0.0, 0.36, 0.0), 0.47, 0.06),
        tor(v(0.0, 0.46, 0.0), 0.44, 0.045),
    ), 0.02)
    val shaft = Revolve(ORIGIN, prof(0.0, 0.3, 0.44, 0.3, 0.4, h, 0.0, h),
        radial = { a, _ -> -0.035 * (0.5 + 0.5 * kotlin.math.cos(a * 20.0)).let { it * it } }, radialMax = 0.0)
    val tilt = rnd.nextDouble() * 6.28
    val broken = Field(v(-0.6, h - 0.9, -0.6), v(0.6, h + 0.1, 0.6)) { x, y, z ->
        val plane = (h - 0.45) - y + 0.35 * (x * kotlin.math.cos(tilt) + z * kotlin.math.sin(tilt))
        plane + 0.12 * Noise.fbm(x * 4.0 + seed, y * 4.0, z * 4.0, 3)
    }
    val col = Subtract(Group(listOf(base, shaft), 0.03), broken, 0.01)
    return Displace(col, 0.02, 0.05) { x, y, z -> 0.012 * Noise.fbm(x * 3.0, y * 3.0, z * 3.0, 4) + 0.004 * Noise.perlin(x * 20.0, y * 20.0, z * 20.0) }
}

fun rockShape(size: Double, seed: Int): Shape {
    val r = java.util.Random(seed.toLong())
    return Displace(ell(ORIGIN, size * (0.8 + r.nextDouble() * 0.4), size * (0.5 + r.nextDouble() * 0.3), size * (0.7 + r.nextDouble() * 0.4)), size * 0.3, size) { x, y, z ->
        size * 0.25 * Noise.fbm(x / size * 1.3 + seed, y / size * 1.3, z / size * 1.3, 3)
    }
}

fun bakeBoardFile(fast: Boolean) {
    val mf = ModelFile()
    fun add(name: String, s: Shape, h: Double, target: Int, mat: (Double, Double, Double) -> Int, ao: Int, aoDist: Double, ground: Boolean, pad: Double = 0.0) {
        val raw = SurfaceNets.mesh(s, s.lo.add(-pad, -pad, -pad), s.hi.add(pad, pad, pad), if (fast) h * 1.6 else h, 1.8)
        val dm = decimate(raw, target, 0.001)
        val b = bakeStatic(name, s, dm, mat, if (fast) 0 else ao, aoDist, ground)
        mf.meshes.add(b)
        println("  $name: ${raw.nt} -> ${dm.nt} tris")
    }
    for (i in 0 until 4) {
        add("tileL$i", tileShape(i, i == 2), 0.006, 700, { _, _, _ -> Mat.MARBLE_L }, 6, 0.08, false)
        add("tileD$i", tileShape(i + 10, i == 1), 0.006, 700, { _, _, _ -> Mat.MARBLE_D }, 6, 0.08, false)
    }
    val frame = frameShape()
    add("frame", frame, 0.018, 9000, { _, _, _ -> Mat.SLAB }, 8, 0.3, false)
    val (br, brMat) = brazierShape()
    add("brazier", br, 0.007, 3200, brMat, 12, 0.25, true)
    for (i in 0 until 2) add("pillar$i", pillarShape(i + 3), 0.03, 2600, { _, _, _ -> Mat.SLAB }, 8, 0.6, true)
    add("rock0", rockShape(0.12, 1), 0.01, 160, { _, _, _ -> Mat.ROCK }, 0, 0.1, false)
    add("rock1", rockShape(0.16, 2), 0.012, 180, { _, _, _ -> Mat.ROCK }, 0, 0.1, false)
    add("pebble", rockShape(0.03, 3), 0.004, 40, { _, _, _ -> Mat.ROCK }, 0, 0.1, false)
    val file = File(ASSETS, "board.mcm")
    mf.write(file)
    println("  wrote ${file.path} (${file.length() / 1024} KB)")
    val all = mf.meshes
    // preview: a few tiles, the brazier and a pillar
    for (m in listOf(all[0], all[1], all[5], all.first { it.name == "brazier" }, all.first { it.name == "pillar0" })) {
        Preview.render(File(OUT, "board_${m.name}.png"), m.pos, m.nrm, shadeOf(m), m.tris, listOf(Preview.View(20.0, 35.0)), 420)
    }
    val fr = all.first { it.name == "frame" }
    Preview.render(File(OUT, "board_frame.png"), fr.pos, fr.nrm, shadeOf(fr), fr.tris, listOf(Preview.View(30.0, 30.0)), 640, V3(3.6, 0.0, 3.6), 1.4)
}
