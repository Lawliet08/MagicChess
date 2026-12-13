package baker

import kotlin.math.cos
import kotlin.math.sin

val KING_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("pelvis", "root", 0.0, 0.74, 0.0),
    b("spine", "pelvis", 0.0, 0.86, -0.005),
    b("chest", "spine", 0.0, 1.0, -0.01),
    b("head", "chest", 0.0, 1.165, 0.0),
    b("armL", "chest", 0.15, 1.1, -0.015),
    b("foreL", "armL", 0.165, 0.89, 0.05),
    b("handL", "foreL", 0.024, 0.809, 0.178),
    b("armR", "chest", -0.15, 1.1, -0.015),
    b("foreR", "armR", -0.165, 0.88, 0.05),
    b("handR", "foreR", -0.0205, 0.762, 0.177),
    b("thighL", "pelvis", 0.075, 0.71, 0.0),
    b("shinL", "thighL", 0.08, 0.39, 0.02),
    b("footL", "shinL", 0.088, 0.07, -0.01),
    b("thighR", "pelvis", -0.075, 0.71, 0.0),
    b("shinR", "thighR", -0.08, 0.39, 0.02),
    b("footR", "shinR", -0.088, 0.07, -0.01),
)

/** Warrior king: arched crown with orb and cross, long beard, fur-collared cloak, surcoat, greatsword resting point-down. */
fun sculptKing(): Sculpt {
    val sc = Sculpt("king", KING_RIG)
    sc.seed = 61
    sc.chipCount = 110
    sc.chipMax = 0.024

    // ---------------- armoured legs below the surcoat
    sides { s, sd ->
        val hip = sc.p("thigh$sd"); val knee = sc.p("shin$sd"); val ankle = sc.p("foot$sd")
        Body.leg(sc, s, sd, hip, knee, ankle, 1.3, Mat.MAIL)
        // greave and poleyn (knee cop)
        sc.add("shin$sd", Mat.ARMOR, rc(knee.lerp(ankle, 0.12).add(0.0, 0.0, 0.006), ankle.add(0.0, 0.03, 0.004), 0.041, 0.031), 0.006)
        sc.add("shin$sd", Mat.ARMOR, ell(knee.add(0.0, 0.004, 0.03), 0.04, 0.036, 0.026), 0.006)
        sc.add("shin$sd", Mat.ARMOR, tor(knee.add(0.0, 0.004, 0.034), 0.03, 0.006, M3.rx(80.0)), 0.004)
        Body.foot(sc, sd, ankle, 0.19, 0.04, Mat.ARMOR)
        // sabaton lames
        for (i in 0 until 3) sc.add("foot$sd", Mat.ARMOR, tor(v(ankle.x * 1.02, 0.03, ankle.z + 0.06 + i * 0.03), 0.03 - i * 0.003, 0.004, M3.rx(70.0)), 0.003)
    }

    // ---------------- torso under the surcoat
    sc.add("pelvis", Mat.CLOTH, ell(v(0.0, 0.75, -0.005), 0.13, 0.085, 0.09), 0.025)
    sc.add("spine", Mat.CLOTH, ell(v(0.0, 0.865, 0.004), 0.125, 0.1, 0.088), 0.03)
    sc.add("chest", Mat.CLOTH, ell(v(0.0, 1.0, -0.01), 0.155, 0.125, 0.1), 0.03)
    sides { s, _ ->
        sc.add("chest", Mat.CLOTH, ell(v(0.065 * s, 1.02, 0.045), 0.07, 0.055, 0.045, M3.rz(12.0 * s)), 0.025)
        sc.add("chest", Mat.CLOTH, ell(v(0.1 * s, 0.99, -0.045), 0.075, 0.1, 0.055), 0.035)
        sc.add("chest", Mat.CLOTH, rc(v(0.04 * s, 1.125, -0.025), v(0.13 * s, 1.1, -0.02), 0.048, 0.045), 0.025)
    }
    // heraldic cross on the chest
    sc.add("chest", Mat.GILD, box(v(0.0, 1.0, 0.088), 0.012, 0.06, 0.006, 0.004, M3.rx(-8.0)), 0.004)
    sc.add("chest", Mat.GILD, box(v(0.0, 1.015, 0.086), 0.045, 0.011, 0.006, 0.004, M3.rx(-8.0)), 0.004)
    // belt with buckle and studs
    sc.add("spine", Mat.LEATHER, Revolve(v(0.0, 0.79, 0.004), prof(0.0, 0.0, 0.132, 0.0, 0.136, 0.008, 0.136, 0.03, 0.132, 0.038, 0.0, 0.038), ex = 1.0, ez = 0.74), 0.005)
    sc.add("spine", Mat.GILD, box(v(0.0, 0.809, 0.1), 0.024, 0.022, 0.008, 0.006), 0.004)
    for (i in 0 until 10) {
        val a = Math.toRadians(-90.0 + i * 20.0 + 10.0)
        if (i == 4 || i == 5) continue
        sc.add("spine", Mat.GILD, sph(v(0.136 * sin(a), 0.809, 0.004 + 0.136 * 0.74 * cos(a)), 0.0065), 0.002)
    }
    // surcoat skirt with a front slit, to mid-shin
    val skirtProf = prof(0.0, 0.0, 0.128, 0.0, 0.145, -0.1, 0.175, -0.28, 0.205, -0.46, 0.215, -0.54, 0.2, -0.545, 0.0, -0.5)
    val slit = box(v(0.0, 0.38, 0.17), 0.007, 0.17, 0.08, 0.004)
    val skirt = Revolve(v(0.0, 0.79, -0.004), skirtProf, radial = folds(11, 0.02, 41, 3.0), radialMax = 0.02, ex = 1.0, ez = 0.8).minus(slit, 0.006)
    sc.add("pelvis", Mat.CLOTH, skirt, 0.012, skirtWeights(sc, 0.74, 0.4, 0.7))
    // gilded hem band
    sc.add("pelvis", Mat.GILD, Revolve(v(0.0, 0.79, -0.004), prof(0.196, -0.515, 0.219, -0.53, 0.218, -0.547, 0.2, -0.547), radial = folds(11, 0.02, 41, 3.0), radialMax = 0.02, ex = 1.0, ez = 0.8).minus(slit, 0.006), 0.004, skirtWeights(sc, 0.74, 0.4, 0.7))

    // ---------------- head: face, beard, hair, crown
    sc.add("head", Mat.SKIN, rc(v(0.0, 1.12, -0.01), v(0.0, 1.2, 0.004), 0.052, 0.047), 0.018)
    val hc = v(0.0, 1.245, 0.006)
    sc.add("head", Mat.SKIN, ell(hc, 0.07, 0.085, 0.078), 0.012)
    Body.face(sc, "head", hc.add(0.0, 0.004, 0.073), 1.35, beard = false)
    // ears
    sides { s, _ -> sc.add("head", Mat.SKIN, ell(hc.add(0.071 * s, -0.006, -0.004), 0.012, 0.022, 0.014), 0.006) }
    // long beard: from the cheeks down onto the chest
    val beard = group(0.025,
        ell(hc.add(0.0, -0.075, 0.045), 0.06, 0.055, 0.045),
        rc(hc.add(0.0, -0.085, 0.05), hc.add(0.0, -0.215, 0.075), 0.05, 0.026),
        ell(hc.add(0.0, -0.03, 0.035), 0.072, 0.05, 0.045),
    )
    val mouth = ell(hc.add(0.0, -0.05, 0.088), 0.022, 0.008, 0.02)
    sc.add("head", Mat.HAIR, strands(beard, v(0.0, -1.0, 0.25), 120.0, 0.0035, 1.0).minus(group(0.0,
        ell(hc.add(0.0, 0.03, 0.09), 0.06, 0.055, 0.05), mouth), 0.006), 0.012, WeightFn { _, y, _ ->
        Triple(sc.bone("head"), sc.bone("chest"), smoothstep(1.06, 1.17, y))
    })
    // mustache
    sides { s, _ -> sc.add("head", Mat.HAIR, strands(rc(hc.add(0.004 * s, -0.035, 0.092), hc.add(0.04 * s, -0.062, 0.075), 0.011, 0.006), v(s, -0.4, 0.0), 160.0, 0.002), 0.006) }
    // hair to the shoulders behind
    val hair = group(0.03,
        ell(hc.add(0.0, 0.012, -0.012), 0.078, 0.088, 0.08),
        rc(hc.add(0.0, -0.02, -0.04), v(0.0, 1.11, -0.07), 0.07, 0.07),
    ).minus(group(0.02,
        ell(hc.add(0.0, -0.01, 0.07), 0.065, 0.09, 0.06),
        box(hc.add(0.0, -0.16, 0.06), 0.1, 0.08, 0.07, 0.02),
    ), 0.012)
    sc.add("head", Mat.HAIR, strands(hair, v(0.0, -1.0, -0.3), 110.0, 0.003, 2.0), 0.01, WeightFn { _, y, _ ->
        Triple(sc.bone("head"), sc.bone("chest"), smoothstep(1.12, 1.2, y))
    })
    // imperial crown: a circlet with crosses and fleurons, two arches over a velvet cap, an orb and a cross
    val crownY = 1.3
    val cz = 0.004
    sc.add("head", Mat.GILD, Revolve(v(0.0, 0.0, cz), prof(0.074, crownY - 0.012, 0.086, crownY - 0.014, 0.089, crownY + 0.038, 0.082, crownY + 0.042, 0.074, crownY + 0.03), ex = 1.0, ez = 1.05), 0.004)
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        val r = 0.085
        val base = v(r * sin(a), crownY + 0.036, cz + r * 1.05 * cos(a))
        val out = v(sin(a), 0.0, cos(a))
        if (i % 2 == 0) {
            // cross pattee standing on the band
            val rot = M3.alongY(UP + out * 0.12, out cross UP)
            sc.add("head", Mat.GILD, Place(RBox(ORIGIN, V3(0.0075, 0.03, 0.0045), 0.002), base + rot.mul(V3(0.0, 0.03, 0.0)), rot), 0.003)
            sc.add("head", Mat.GILD, Place(RBox(ORIGIN, V3(0.022, 0.0075, 0.0045), 0.002), base + rot.mul(V3(0.0, 0.034, 0.0)), rot), 0.003)
        } else {
            sc.add("head", Mat.GILD, Place(Blade(0.045, 0.016, 0.0045, { t -> 0.014 * (1 - t) + 0.008 * sin(t * 3.14) }, { 0.0042 }), base, M3.alongY(UP + out * 0.2, out cross UP)), 0.004)
        }
        sc.add("head", Mat.EMBER, sph(v(0.09 * sin(a + 0.39), crownY + 0.012, cz + 0.09 * 1.05 * cos(a + 0.39)), 0.0062), 0.002)
    }
    // velvet cap filling the arches
    sc.add("head", Mat.CLOTH, ell(hc.add(0.0, 0.085, -0.002), 0.074, 0.088, 0.076), 0.012)
    // two arches crossing over the top, beaded with pearls
    val archTop = crownY + 0.17
    for (axis in 0 until 2) {
        var prev: V3? = null
        for (k in 0..16) {
            val th = Math.PI * k / 16
            val rr = 0.083 * cos(th)
            val p = if (axis == 0) v(rr, crownY + 0.038 + (archTop - crownY - 0.038) * sin(th), cz)
                    else v(0.0, crownY + 0.038 + (archTop - crownY - 0.038) * sin(th), cz + rr * 1.05)
            if (prev != null) sc.add("head", Mat.GILD, cap(prev, p, 0.0075), 0.003)
            if (k % 2 == 1) sc.add("head", Mat.GILD, sph(p, 0.0095), 0.002)
            prev = p
        }
    }
    // orb and cross on top
    val orbC = v(0.0, archTop + 0.026, cz)
    sc.add("head", Mat.GILD, sph(orbC, 0.026), 0.004)
    sc.add("head", Mat.GILD, tor(orbC, 0.026, 0.004), 0.002)
    sc.add("head", Mat.GILD, box(orbC.add(0.0, 0.07, 0.0), 0.0085, 0.05, 0.0085, 0.003), 0.003)
    sc.add("head", Mat.GILD, box(orbC.add(0.0, 0.086, 0.0), 0.033, 0.0085, 0.0085, 0.003), 0.003)
    for (e in listOf(v(0.0, 0.124, 0.0), v(0.036, 0.086, 0.0), v(-0.036, 0.086, 0.0))) sc.add("head", Mat.GILD, sph(orbC + e, 0.009), 0.002)

    // ---------------- arms in mail with gauntlets
    sides { s, sd ->
        val sh = sc.p("arm$sd"); val el = sc.p("fore$sd"); val wr = sc.p("hand$sd")
        sc.add("arm$sd", Mat.MAIL, ell(sh.add(0.008 * s, -0.02, 0.0), 0.054, 0.066, 0.054), 0.024)
        sc.add("arm$sd", Mat.MAIL, rc(sh, el, 0.054, 0.04), 0.014)
        sc.add("arm$sd", Mat.MAIL, ellSeg(sh.lerp(el, 0.2), sh.lerp(el, 0.8).add(0.0, 0.0, 0.01), 0.045, 0.047), 0.02)
        sc.add("fore$sd", Mat.MAIL, rc(el, wr, 0.04, 0.03), 0.012)
        sc.add("fore$sd", Mat.MAIL, ellSeg(el.lerp(wr, 0.05), el.lerp(wr, 0.55), 0.04, 0.038), 0.018)
        // gauntlet cuff
        sc.add("fore$sd", Mat.ARMOR, rc(el.lerp(wr, 0.62), wr.lerp(el, -0.05), 0.036, 0.04), 0.006)
    }
    // ---------------- greatsword point-down, hands on the grip
    val ax = 0.0; val az = 0.2
    val swordW = rigid(sc, "handR")
    Body.fist(sc, "handR", v(ax, 0.745, az), UP, v(-0.55, -0.2, 0.8), 1.25, Mat.ARMOR)
    Body.fist(sc, "handL", v(ax, 0.797, az), UP, v(0.55, -0.2, 0.8), 1.25, Mat.ARMOR)
    sc.add("handR", Mat.IRON, Blade(0.655, 0.032, 0.009, { t -> 0.027 * (1 - t * 0.55) * (if (t > 0.86) (1 - t) / 0.14 else 1.0) + 0.001 }, { t -> 0.0085 * (1 - t * 0.5) }).at(v(ax, 0.665, az), M3.rx(180.0)), 0.003, swordW)
    // fuller
    sc.carve(box(v(ax, 0.48, az + 0.0085), 0.0045, 0.16, 0.0035, 0.002), 0.002)
    sc.carve(box(v(ax, 0.48, az - 0.0085), 0.0045, 0.16, 0.0035, 0.002), 0.002)
    // crossguard with drooping quillons
    sc.add("handR", Mat.IRON, rc(v(ax - 0.006, 0.668, az), v(ax - 0.12, 0.65, az), 0.011, 0.008), 0.004, swordW)
    sc.add("handR", Mat.IRON, rc(v(ax + 0.006, 0.668, az), v(ax + 0.12, 0.65, az), 0.011, 0.008), 0.004, swordW)
    sc.add("handR", Mat.IRON, sph(v(ax - 0.124, 0.648, az), 0.012), 0.003, swordW)
    sc.add("handR", Mat.IRON, sph(v(ax + 0.124, 0.648, az), 0.012), 0.003, swordW)
    sc.add("handR", Mat.IRON, box(v(ax, 0.672, az), 0.022, 0.012, 0.014, 0.005), 0.004, swordW)
    sc.add("handR", Mat.LEATHER, bands(cyl(v(ax, 0.68, az), v(ax, 0.83, az), 0.0145, 0.003), 0.011, 0.0018), 0.003, swordW)
    // wheel pommel
    sc.add("handR", Mat.IRON, cyl(v(ax, 0.855, az - 0.012), v(ax, 0.855, az + 0.012), 0.03, 0.006), 0.004, swordW)
    sc.add("handR", Mat.EMBER, sph(v(ax, 0.855, az + 0.012), 0.011), 0.003, swordW)

    // ---------------- royal cloak with fur mantle
    val cloakOuter = Revolve(v(0.0, 0.0, -0.03), prof(0.0, 0.0, 0.3, 0.0, 0.27, 0.3, 0.22, 0.7, 0.18, 1.0, 0.165, 1.1, 0.0, 1.14),
        radial = folds(9, 0.045, 77, 6.0), radialMax = 0.045, ex = 1.05, ez = 0.85)
    val cloak = Shell(cloakOuter, 0.011).and(
        Field(v(-0.4, -0.01, -0.4), v(0.4, 1.2, 0.08)) { _, _, z -> z + 0.02 }, 0.01,
    ).and(Field(v(-0.4, -0.01, -0.4), v(0.4, 1.2, 0.4)) { x, y, _ -> 0.012 - y + 0.01 * sin(x * 30.0) }, 0.005)
    sc.add("chest", Mat.CLOTH, cloak, 0.008, hangWeights(sc, "chest", "spine", 1.05, 0.55))
    // fur collar mantle around the shoulders
    val fur = Displace(Revolve(v(0.0, 0.0, -0.02), prof(0.07, 1.065, 0.205, 1.045, 0.222, 1.085, 0.165, 1.165, 0.07, 1.165), ex = 1.0, ez = 0.78), 0.009, 0.03) { x, y, z ->
        0.009 * (Noise.fbm(x * 45.0, y * 70.0, z * 45.0, 3) + 0.25)
    }
    // open in front of the throat
    val throat = Field(v(-0.3, 1.0, -0.3), v(0.3, 1.2, 0.3)) { x, _, z -> kotlin.math.min(0.035 - kotlin.math.abs(x), z - 0.05) }
    sc.add("chest", Mat.FUR, fur.and(throat, 0.01), 0.014, rigid(sc, "chest"))
    // clasps and chain
    sides { s, _ -> sc.add("chest", Mat.GILD, Place(Cyl(ORIGIN, v(0.0, 0.012, 0.0), 0.022, 0.004), v(0.085 * s, 1.095, 0.085), M3.rx(70.0)), 0.004) }
    for (i in 0 until 9) {
        val t = i / 8.0
        val p = v(-0.08 + 0.16 * t, 1.09 - 0.04 * sin(t * Math.PI), 0.1)
        sc.add("chest", Mat.GILD, tor(p, 0.008, 0.0028, M3.rz(if (i % 2 == 0) 90.0 else 0.0) * M3.rx(90.0)), 0.0)
    }
    return sc
}
