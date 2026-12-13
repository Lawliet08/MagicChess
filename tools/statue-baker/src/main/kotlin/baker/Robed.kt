package baker

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

val BISHOP_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("pelvis", "root", 0.0, 0.6, 0.0),
    b("spine", "pelvis", 0.0, 0.71, -0.005),
    b("chest", "spine", 0.0, 0.84, -0.01),
    b("head", "chest", 0.0, 0.985, 0.0),
    b("armL", "chest", 0.13, 0.95, -0.015),
    b("foreL", "armL", 0.155, 0.75, 0.015),
    b("handL", "foreL", 0.19, 0.64, 0.12),
    b("armR", "chest", -0.13, 0.95, -0.015),
    b("foreR", "armR", -0.155, 0.76, 0.02),
    b("handR", "foreR", -0.04, 0.745, 0.15),
    b("thighL", "pelvis", 0.065, 0.58, 0.0),
    b("shinL", "thighL", 0.07, 0.32, 0.015),
    b("thighR", "pelvis", -0.065, 0.58, 0.0),
    b("shinR", "thighR", -0.07, 0.32, 0.015),
)

/** Wide bell sleeve from shoulder to wrist, open at the end. */
private fun sleeve(sc: Sculpt, s: Double, sd: String, mat: Int, rEnd: Double = 0.07) {
    val sh = sc.p("arm$sd"); val el = sc.p("fore$sd"); val wr = sc.p("hand$sd")
    sc.add("arm$sd", mat, ell(sh.add(0.004 * s, -0.02, 0.0), 0.05, 0.056, 0.05), 0.022)
    sc.add("arm$sd", mat, rc(sh, el, 0.05, 0.048), 0.014)
    val dir = (wr - el).norm()
    val end = wr - dir * 0.02
    val outer = rc(el, end, 0.048, rEnd)
    val inner = rc(el + dir * 0.06, end + dir * 0.03, 0.03, rEnd - 0.012)
    val sl = Displace(outer.minus(inner, 0.006), 0.006, 0.02) { x, y, z -> 0.005 * Noise.perlin(x * 40.0, y * 40.0, z * 40.0) }
    sc.add("fore$sd", mat, sl, 0.012)
    // wrist inside the sleeve
    sc.add("fore$sd", Mat.SKIN, rc(el.lerp(wr, 0.5), wr, 0.026, 0.021), 0.006)
}

/** Hooded priest with crozier, holding a heavy book to his chest. */
fun sculptBishop(): Sculpt {
    val sc = Sculpt("bishop", BISHOP_RIG)
    sc.seed = 31
    sc.chipCount = 80

    // ---------------- robe from shoulders to the floor, deep folds
    val robe = Revolve(ORIGIN, prof(0.0, 0.0, 0.205, 0.0, 0.214, 0.012, 0.2, 0.08, 0.175, 0.3, 0.145, 0.52, 0.122, 0.64, 0.13, 0.75, 0.142, 0.86, 0.14, 0.93, 0.08, 0.985, 0.0, 0.99),
        radial = { a, y -> folds(10, 0.03, 7, 4.0)(a, y) * smoothstep(0.75, 0.1, y) + 0.004 * sin(a * 7.0 + y * 20.0) * smoothstep(0.62, 0.9, y) },
        radialMax = 0.03, ex = 1.0, ez = 0.86)
    sc.add("pelvis", Mat.CLOTH, robe, 0.02, WeightFn { x, y, z ->
        if (y > 0.66) Triple(sc.bone("chest"), sc.bone("spine"), smoothstep(0.66, 0.84, y))
        else skirtWeights(sc, 0.6, 0.15, 0.65).w(x, y, z)
    })
    // shoulders, chest volume under the robe
    sides { s, _ -> sc.add("chest", Mat.CLOTH, rc(v(0.035 * s, 0.97, -0.02), v(0.12 * s, 0.945, -0.02), 0.05, 0.05), 0.03) }
    sc.add("chest", Mat.CLOTH, ell(v(0.0, 0.86, 0.0), 0.14, 0.11, 0.1), 0.03)
    // sandalled toes peeking out under the hem
    sides { s, _ -> sc.add("root", Mat.LEATHER, box(v(0.07 * s, 0.016, 0.175), 0.03, 0.016, 0.04, 0.014), 0.008) }
    // rope cincture with hanging ends and knots
    sc.add("spine", Mat.LEATHER, bands(Revolve(v(0.0, 0.645, 0.0), prof(0.0, -0.012, 0.128, -0.012, 0.134, 0.0, 0.128, 0.012, 0.0, 0.012), ex = 1.0, ez = 0.86), 0.007, 0.002, 0.004), 0.006)
    val knot = v(-0.07, 0.635, 0.105)
    sc.add("pelvis", Mat.LEATHER, sph(knot, 0.016), 0.004)
    for ((i, d) in listOf(v(-0.01, -1.0, 0.18), v(0.03, -1.0, 0.22)).withIndex()) {
        val end = knot + d.norm() * (0.32 + i * 0.06)
        sc.add("pelvis", Mat.LEATHER, bands(cap(knot, end, 0.0075), 0.008, 0.0015, 0.004), 0.004, WeightFn { _, y, _ ->
            Triple(sc.bone("pelvis"), sc.bone("thighR"), smoothstep(0.3, 0.6, y) * 0.5 + 0.5)
        })
        sc.add("pelvis", Mat.LEATHER, sph(end, 0.012), 0.003)
        sc.add("pelvis", Mat.LEATHER, sph(knot.lerp(end, 0.5), 0.0105), 0.003)
    }

    // ---------------- short shoulder cape (mozzetta) with a hood up
    val capeOuter = Revolve(v(0.0, 0.0, -0.006), prof(0.0, 0.74, 0.205, 0.74, 0.19, 0.84, 0.16, 0.92, 0.09, 0.995, 0.0, 1.0),
        radial = folds(9, 0.016, 13, 2.0), radialMax = 0.016, ex = 1.0, ez = 0.88)
    val cape = Shell(capeOuter, 0.009).and(Field(v(-0.3, 0.7, -0.3), v(0.3, 1.05, 0.3)) { x, y, _ -> 0.75 - y + 0.01 * sin(x * 35.0) }, 0.004)
    sc.add("chest", Mat.CLOTH, cape, 0.01, rigid(sc, "chest"))
    // hood around the head with a deep opening
    val hc = v(0.0, 1.05, 0.004)
    val hoodSolid = group(0.03,
        ell(hc.add(0.0, 0.01, -0.012), 0.085, 0.093, 0.09),
        ell(hc.add(0.0, 0.03, -0.07), 0.055, 0.075, 0.06, M3.rx(30.0)),
        rc(v(0.0, 0.975, -0.02), hc.add(0.0, -0.01, -0.01), 0.088, 0.08),
    )
    val hoodOpening = group(0.02,
        ell(hc.add(0.0, -0.012, 0.085), 0.058, 0.08, 0.075),
        ell(hc.add(0.0, -0.07, 0.07), 0.05, 0.05, 0.06),
    )
    val hood = Displace(hoodSolid.minus(hoodOpening, 0.012), 0.006, 0.02) { x, y, z -> 0.004 * Noise.perlin(x * 30.0, y * 30.0, z * 30.0) }
    sc.add("head", Mat.CLOTH, hood, 0.012, WeightFn { _, y, _ -> Triple(sc.bone("head"), sc.bone("chest"), smoothstep(0.96, 1.02, y)) })
    // face inside the hood: aged, with a long beard
    sc.add("head", Mat.SKIN, ell(hc.add(0.0, -0.008, 0.004), 0.06, 0.074, 0.066), 0.01)
    Body.face(sc, "head", hc.add(0.0, -0.002, 0.064), 1.2, beard = false)
    val beard = group(0.02,
        ell(hc.add(0.0, -0.075, 0.046), 0.05, 0.05, 0.04),
        rc(hc.add(0.0, -0.08, 0.05), hc.add(0.0, -0.25, 0.095), 0.045, 0.016),
    )
    sc.add("head", Mat.HAIR, strands(beard.minus(ell(hc.add(0.0, -0.046, 0.085), 0.017, 0.007, 0.02), 0.004), v(0.0, -1.0, 0.2), 130.0, 0.003, 3.0), 0.012,
        WeightFn { _, y, _ -> Triple(sc.bone("head"), sc.bone("chest"), smoothstep(0.86, 0.98, y)) })
    sides { s, _ -> sc.add("head", Mat.HAIR, strands(rc(hc.add(0.004 * s, -0.035, 0.082), hc.add(0.035 * s, -0.062, 0.068), 0.009, 0.006), v(s, -0.5, 0.0), 160.0, 0.002), 0.006) }
    // pectoral cross on a chain
    for (i in 0 until 12) {
        val t = i / 11.0
        val a = (t - 0.5) * 2.4
        sc.add("chest", Mat.GILD, sph(v(0.11 * sin(a), 0.93 - 0.11 * cos(a) + 0.005, 0.07 + 0.03 * cos(a)), 0.0045), 0.0)
    }
    sc.add("chest", Mat.GILD, box(v(0.0, 0.79, 0.135), 0.008, 0.04, 0.007, 0.003, M3.rx(-12.0)), 0.004)
    sc.add("chest", Mat.GILD, box(v(0.0, 0.802, 0.132), 0.026, 0.008, 0.007, 0.003, M3.rx(-12.0)), 0.004)

    // ---------------- arms in bell sleeves
    sides { s, sd -> sleeve(sc, s, sd, Mat.CLOTH) }
    // left fist on the crozier
    val stx = 0.205; val stz = 0.145
    Body.fist(sc, "handL", v(stx, 0.62, stz), UP, v(0.1, 0.0, 1.0), 1.1, Mat.SKIN)
    val staffW = rigid(sc, "handL")
    sc.add("handL", Mat.WOOD, cyl(v(stx, 0.01, stz), v(stx, 1.24, stz), 0.0125, 0.003), 0.003, staffW)
    sc.add("handL", Mat.GILD, rc(v(stx, 0.005, stz), v(stx, 0.05, stz), 0.011, 0.014), 0.003, staffW)
    // knop and crook
    sc.add("handL", Mat.GILD, ell(v(stx, 1.25, stz), 0.026, 0.03, 0.026), 0.006, staffW)
    sc.add("handL", Mat.GILD, tor(v(stx, 1.235, stz), 0.024, 0.006), 0.004, staffW)
    sc.add("handL", Mat.GILD, rc(v(stx, 1.27, stz), v(stx, 1.33, stz), 0.014, 0.012), 0.005, staffW)
    val crookC = v(stx, 1.38, stz + 0.045)
    val crook = Place(Torus(ORIGIN, 0.048, 0.0115), crookC, M3.rz(90.0)).and(
        Field(crookC.add(-0.1, -0.1, -0.1), crookC.add(0.1, 0.1, 0.1)) { _, y, z -> if (z > crookC.z) -(y - (crookC.y - 0.012)) * 1.0 else -1.0 }, 0.0)
    sc.add("handL", Mat.GILD, crook, 0.006, staffW)
    sc.add("handL", Mat.GILD, rc(v(stx, 1.33, stz), v(stx, 1.385, stz - 0.003), 0.0115, 0.0115), 0.006, staffW)
    sc.add("handL", Mat.GILD, sph(crookC.add(0.0, -0.02, 0.046), 0.016), 0.004, staffW)
    // crockets along the crook
    for (deg in listOf(-45.0, 0.0, 45.0, 90.0, 130.0)) {
        val a = Math.toRadians(deg)
        sc.add("handL", Mat.GILD, sph(crookC + v(0.0, 0.058 * cos(a), 0.058 * sin(a)), 0.0085), 0.003, staffW)
    }
    // right hand holds the book against the chest
    val bookC = v(-0.035, 0.79, 0.165)
    val bookRot = M3.rx(-14.0) * M3.rz(-18.0)
    val bookW = rigid(sc, "handR")
    sc.add("handR", Mat.LEATHER, box(bookC, 0.07, 0.092, 0.024, 0.006, bookRot), 0.004, bookW)
    // page block (inset) and clasps
    sc.carve(Place(RBox(ORIGIN, V3(0.004, 0.084, 0.016), 0.002), bookC + bookRot.mul(V3(-0.072, 0.0, 0.0)), bookRot), 0.002, Mat.STONE)
    sc.add("handR", Mat.GILD, Place(RBox(ORIGIN, V3(0.03, 0.03, 0.004), 0.003), bookC + bookRot.mul(V3(0.0, 0.0, 0.025)), bookRot), 0.003, bookW)
    for (cx in listOf(-1.0, 1.0)) for (cy in listOf(-1.0, 1.0))
        sc.add("handR", Mat.GILD, Place(RBox(ORIGIN, V3(0.014, 0.014, 0.026), 0.004), bookC + bookRot.mul(V3(0.062 * cx, 0.084 * cy, 0.0)), bookRot), 0.003, bookW)
    Body.fist(sc, "handR", v(-0.005, 0.72, 0.175), v(1.0, 0.1, 0.0), v(0.0, 0.3, 1.0), 1.1, Mat.SKIN)
    return sc
}

// =====================================================================================================

val QUEEN_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("pelvis", "root", 0.0, 0.68, 0.0),
    b("spine", "pelvis", 0.0, 0.8, -0.005),
    b("chest", "spine", 0.0, 0.94, -0.01),
    b("head", "chest", 0.0, 1.075, 0.0),
    b("armL", "chest", 0.118, 1.03, -0.015),
    b("foreL", "armL", 0.142, 0.83, 0.0),
    b("handL", "foreL", 0.2, 0.75, 0.13),
    b("armR", "chest", -0.118, 1.03, -0.015),
    b("foreR", "armR", -0.142, 0.83, 0.005),
    b("handR", "foreR", -0.13, 0.765, 0.16),
    b("thighL", "pelvis", 0.06, 0.66, 0.0),
    b("shinL", "thighL", 0.065, 0.36, 0.015),
    b("thighR", "pelvis", -0.06, 0.66, 0.0),
    b("shinR", "thighR", -0.065, 0.36, 0.015),
)

/** Sorceress queen: spiked crown, standing collar, trailing gown and cape, crystal sceptre. */
fun sculptQueen(): Sculpt {
    val sc = Sculpt("queen", QUEEN_RIG)
    sc.seed = 47
    sc.chipCount = 90

    // ---------------- gown skirt with heavy folds and a train
    val skirt = Revolve(v(0.0, 0.0, -0.01), prof(0.0, 0.0, 0.25, 0.0, 0.26, 0.012, 0.235, 0.1, 0.19, 0.32, 0.13, 0.58, 0.094, 0.72, 0.086, 0.76, 0.0, 0.76),
        radial = folds(12, 0.034, 9, 3.0), radialMax = 0.034, ex = 1.0, ez = 0.92)
    sc.add("pelvis", Mat.CLOTH, skirt, 0.02, skirtWeights(sc, 0.66, 0.1, 0.55))
    val train = Displace(ell(v(0.0, 0.03, -0.25), 0.2, 0.05, 0.22), 0.02, 0.03) { x, _, z -> 0.012 * sin(x * 60.0 + z * 8.0) }
    sc.add("pelvis", Mat.CLOTH, train.and(Field(v(-0.3, -0.01, -0.5), v(0.3, 0.1, 0.1)) { _, y, _ -> -y + 0.002 }, 0.004), 0.05, rigid(sc, "pelvis"))
    // girdle of gilded plaques at the hips
    for (i in 0 until 14) {
        val a = Math.toRadians(-130.0 + i * 20.0)
        val r = 0.098
        val y = 0.725 - 0.06 * cos(a).let { max(0.0, it) }
        sc.add("pelvis", Mat.GILD, box(v(r * sin(a), y, -0.01 + r * 0.92 * cos(a)), 0.011, 0.009, 0.006, 0.003, M3.ry(Math.toDegrees(a))), 0.003)
    }
    // ---------------- bodice
    sc.add("spine", Mat.CLOTH, ell(v(0.0, 0.8, 0.0), 0.088, 0.1, 0.068), 0.03)
    sc.add("chest", Mat.CLOTH, ell(v(0.0, 0.94, -0.012), 0.11, 0.1, 0.075), 0.03)
    sides { s, _ ->
        sc.add("chest", Mat.CLOTH, sph(v(0.045 * s, 0.925, 0.04), 0.042), 0.025)
        sc.add("chest", Mat.CLOTH, rc(v(0.03 * s, 1.035, -0.02), v(0.1 * s, 1.03, -0.018), 0.034, 0.034), 0.02)
    }
    // laced front panel
    // ---------------- neck, head, hair, crown
    sc.add("head", Mat.SKIN, rc(v(0.0, 1.0, -0.012), v(0.0, 1.1, 0.0), 0.034, 0.03), 0.018)
    val hc = v(0.0, 1.14, 0.004)
    sc.add("head", Mat.SKIN, ell(hc, 0.056, 0.07, 0.064), 0.012)
    Body.face(sc, "head", hc.add(0.0, 0.004, 0.06), 1.05, beard = false, stern = false, nose = 0.7)
    // lips
    sc.add("head", Mat.SKIN, ell(hc.add(0.0, -0.043, 0.06), 0.012, 0.0045, 0.006), 0.003)
    // hair: parted, swept back, with a long braid
    val hair = group(0.02,
        ell(hc.add(0.0, 0.016, -0.012), 0.062, 0.07, 0.068),
        ell(hc.add(0.0, -0.02, -0.045), 0.055, 0.07, 0.045),
    ).minus(ell(hc.add(0.0, -0.02, 0.06), 0.06, 0.08, 0.055), 0.015)
    sc.add("head", Mat.HAIR, strands(hair, v(0.0, -1.0, -0.6), 120.0, 0.0025, 4.0), 0.01)
    for (i in 0 until 9) {
        val y = 1.08 - i * 0.045
        val z = -0.07 - i * 0.004
        sc.add("head", Mat.HAIR, ell(v(0.008 * (if (i % 2 == 0) 1.0 else -1.0), y, z), 0.022 - i * 0.0012, 0.028, 0.02), 0.006,
            WeightFn { _, yy, _ -> Triple(sc.bone("head"), sc.bone("chest"), smoothstep(0.85, 1.05, yy)) })
    }
    // necklace
    sc.add("chest", Mat.GILD, tor(v(0.0, 1.02, 0.0), 0.05, 0.0045, M3.rx(18.0)), 0.003)
    sc.add("chest", Mat.EMBER, sph(v(0.0, 0.99, 0.052), 0.011), 0.003)
    // tall spiked crown
    val cy = 1.19
    sc.add("head", Mat.GILD, Revolve(v(0.0, 0.0, 0.002), prof(0.058, cy - 0.01, 0.068, cy - 0.012, 0.071, cy + 0.024, 0.064, cy + 0.026, 0.058, cy + 0.018), ex = 1.0, ez = 1.08), 0.004)
    for (i in 0 until 9) {
        val a = Math.toRadians(i * 40.0)
        val out = v(sin(a), 0.0, cos(a))
        val base = v(0.066 * sin(a), cy + 0.02, 0.002 + 0.066 * 1.08 * cos(a))
        val tall = if (i % 2 == 0) 0.12 else 0.075
        sc.add("head", Mat.GILD, Place(Blade(tall, 0.014, 0.004, { t -> 0.012 * (1 - t) }, { t -> 0.0045 * (1 - t * 0.5) }), base, M3.alongY(UP + out * 0.3, out cross UP)), 0.004)
        sc.add("head", Mat.EMBER, sph(base.add(0.0, -0.012, 0.0) + out * 0.004, 0.0055), 0.002)
    }
    // ---------------- Medici collar fanning up behind the head
    val collarCone = Revolve(v(0.0, 0.0, -0.01), prof(0.0, 1.0, 0.11, 1.0, 0.17, 1.27, 0.0, 1.27), ex = 1.0, ez = 0.85)
    val collar = Shell(collarCone, 0.0062).and(Field(v(-0.25, 0.98, -0.3), v(0.25, 1.32, 0.1)) { x, y, z ->
        max(z + 0.035, y - (1.25 - 0.025 * abs(sin(Math.atan2(x, -z) * 9.0))))
    }, 0.004)
    sc.add("chest", Mat.CLOTH, collar, 0.008, rigid(sc, "chest"))
    // ---------------- cape from the shoulders to the floor
    val capeOuter = Revolve(v(0.0, 0.0, -0.035), prof(0.0, 0.0, 0.27, 0.0, 0.23, 0.3, 0.18, 0.65, 0.135, 0.95, 0.115, 1.03, 0.0, 1.05),
        radial = folds(9, 0.04, 29, 5.0), radialMax = 0.04, ex = 1.05, ez = 0.85)
    // the front edge sits well behind the arms above the hips, so the arms can lift without dragging cloth
    val cape = Shell(capeOuter, 0.009).and(Field(v(-0.4, -0.01, -0.5), v(0.4, 1.1, 0.06)) { _, y, z -> z + 0.03 + 0.05 * smoothstep(0.35, 0.65, y) }, 0.01)
        .and(Field(v(-0.4, -0.01, -0.5), v(0.4, 1.1, 0.4)) { x, y, _ -> 0.008 - y + 0.008 * sin(x * 30.0) }, 0.004)
    sc.add("chest", Mat.CLOTH, cape, 0.008, hangWeights(sc, "chest", "pelvis", 0.95, 0.4))

    // ---------------- arms with long hanging cuffs
    sides { s, sd ->
        val sh = sc.p("arm$sd"); val el = sc.p("fore$sd"); val wr = sc.p("hand$sd")
        sc.add("arm$sd", Mat.CLOTH, ell(sh.add(0.006 * s, -0.008, 0.0), 0.045, 0.05, 0.045), 0.02)
        sc.add("arm$sd", Mat.CLOTH, rc(sh, el, 0.036, 0.029), 0.012)
        sc.add("fore$sd", Mat.CLOTH, rc(el, wr, 0.029, 0.021), 0.01)
        // bell cuff flaring towards the wrist; it rides on the forearm so it never stretches when she casts
        val dir = (wr - el).norm()
        val end = wr - dir * 0.012
        val outer = rc(el + dir * 0.025, end, 0.031, 0.058)
        val inner = rc(el + dir * 0.075, end + dir * 0.03, 0.021, 0.047)
        val bell = Displace(outer.minus(inner, 0.005), 0.007, 0.02) { x, y, z ->
            0.004 * sin(atan2c(x - el.x, z - el.z) * 7.0 + y * 12.0) + 0.003 * Noise.perlin(x * 40.0, y * 40.0, z * 40.0)
        }
        sc.add("fore$sd", Mat.CLOTH, bell, 0.01, rigid(sc, "fore$sd"))
        // short lappet hanging under the elbow, carved as part of the sleeve
        val drop = el.add(0.012 * s, -0.12, -0.02)
        val lappet = Displace(rc(el.add(0.0, -0.012, -0.004), drop, 0.026, 0.034), 0.008, 0.02) { x, y, z -> 0.005 * sin(atan2c(x - el.x, z - el.z) * 6.0 + y * 10.0) }
        sc.add("fore$sd", Mat.CLOTH, Shell(lappet, 0.006).and(Field(drop.add(-0.2, -0.05, -0.2), el.add(0.2, 0.05, 0.2)) { x, _, z ->
            -((x - el.x) * s * 0.6 - (z - el.z) * 0.8) - 0.01
        }, 0.006), 0.01, rigid(sc, "fore$sd"))
    }
    // right hand: sceptre
    val spx = -0.135; val spz = 0.19
    Body.fist(sc, "handR", v(spx, 0.75, spz), UP, v(-0.3, 0.0, 1.0), 0.95, Mat.SKIN)
    val scW = rigid(sc, "handR")
    sc.add("handR", Mat.GILD, cyl(v(spx, 0.55, spz), v(spx, 1.17, spz), 0.0095, 0.003), 0.003, scW)
    for (yy in listOf(0.62, 0.92, 1.12)) sc.add("handR", Mat.GILD, tor(v(spx, yy, spz), 0.0105, 0.004), 0.002, scW)
    sc.add("handR", Mat.GILD, sph(v(spx, 0.548, spz), 0.014), 0.003, scW)
    sc.add("handR", Mat.GILD, rc(v(spx, 1.16, spz), v(spx, 1.19, spz), 0.01, 0.022), 0.004, scW)
    sc.add("handR", Mat.EMBER, ell(v(spx, 1.225, spz), 0.026, 0.038, 0.026), 0.002, scW)
    for (i in 0 until 4) {
        val a = Math.toRadians(45.0 + i * 90.0)
        sc.add("handR", Mat.GILD, rc(v(spx + 0.02 * sin(a), 1.19, spz + 0.02 * cos(a)), v(spx + 0.014 * sin(a), 1.262, spz + 0.014 * cos(a)), 0.0045, 0.003), 0.002, scW)
    }
    sc.add("handR", Mat.GILD, sph(v(spx, 1.268, spz), 0.008), 0.002, scW)
    // left hand open, palm up, fingers curled
    val pal = v(0.215, 0.73, 0.16)
    val pr = M3.rz(-15.0) * M3.ry(20.0)
    sc.add("handL", Mat.SKIN, Place(RBox(ORIGIN, V3(0.022, 0.008, 0.026), 0.007), pal, pr), 0.006)
    for (i in 0 until 4) {
        val o = pr.mul(V3((i - 1.5) * 0.0105, 0.0, 0.024))
        val tip = pr.mul(V3((i - 1.5) * 0.012, 0.016, 0.046 - abs(i - 1.5) * 0.004))
        sc.add("handL", Mat.SKIN, rc(pal + o, pal + tip, 0.0055, 0.0045), 0.003)
    }
    sc.add("handL", Mat.SKIN, rc(pal + pr.mul(V3(-0.02, 0.0, 0.0)), pal + pr.mul(V3(-0.035, 0.012, 0.02)), 0.0065, 0.005), 0.003)
    return sc
}

fun atan2c(x: Double, z: Double) = kotlin.math.atan2(x, z)
