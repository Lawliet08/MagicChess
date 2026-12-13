package baker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** Shared humanoid helpers. */
object Body {
    /** Leg from hip to ankle with thigh and calf muscles. Returns parts added. */
    fun leg(sc: Sculpt, s: Double, side: String, hip: V3, knee: V3, ankle: V3, thick: Double = 1.0, mat: Int = Mat.CLOTH) {
        val t = thick
        sc.add("thigh$side", mat, rc(hip, knee, 0.052 * t, 0.035 * t), 0.012)
        sc.add("thigh$side", mat, ellSeg(hip.lerp(knee, 0.2).add(0.0, 0.0, 0.012), hip.lerp(knee, 0.75).add(0.0, 0.0, 0.016), 0.042 * t, 0.04 * t), 0.02)
        // inner thigh mass
        sc.add("thigh$side", mat, ellSeg(hip.lerp(knee, 0.1).add(-0.018 * s, 0.0, 0.0), hip.lerp(knee, 0.6).add(-0.014 * s, 0.0, -0.004), 0.034 * t, 0.036 * t), 0.02)
        sc.add("shin$side", mat, sph(knee.add(0.0, 0.002, 0.018), 0.027 * t), 0.012)
        sc.add("shin$side", mat, rc(knee, ankle, 0.033 * t, 0.023 * t), 0.01)
        // calf
        sc.add("shin$side", mat, ellSeg(knee.lerp(ankle, 0.12).add(0.0, 0.0, -0.016), knee.lerp(ankle, 0.62).add(0.0, 0.0, -0.012), 0.032 * t, 0.033 * t), 0.018)
    }

    /** Boot or shoe whose sole sits on y = 0, toe pointing +Z. */
    fun foot(sc: Sculpt, side: String, ankle: V3, len: Double = 0.15, w: Double = 0.034, mat: Int = Mat.LEATHER) {
        val heel = V3(ankle.x, 0.026, ankle.z - 0.025)
        val toe = V3(ankle.x * 1.02, 0.02, ankle.z + len - 0.035)
        sc.add("foot$side", mat, rc(heel, toe, 0.027, 0.021), 0.012)
        sc.add("foot$side", mat, ellSeg(ankle.add(0.0, -0.01, 0.0), heel.lerp(toe, 0.45), w * 0.95, w * 0.8), 0.015)
        // sole slab
        sc.add("foot$side", mat, box(V3(ankle.x * 1.01, 0.008, ankle.z + len * 0.5 - 0.045), w * 0.95, 0.008, len * 0.5 + 0.004, 0.006), 0.006)
    }

    /** A clenched fist centred at [c], knuckles facing [front], fingers wrapping around axis [grip]. */
    fun fist(sc: Sculpt, bone: String, c: V3, grip: V3, front: V3, size: Double = 1.0, mat: Int = Mat.SKIN) {
        val g = grip.norm()
        val f = (front - g * (front dot g)).norm()
        val side = g cross f
        val rot = M3.cols(f, g, side)
        sc.add(bone, mat, box(c, 0.019 * size, 0.026 * size, 0.019 * size, 0.012 * size, rot), 0.006)
        // finger rolls
        for (i in 0 until 4) {
            val o = (i - 1.5) * 0.0125 * size
            val a = c + g * o + f * (0.012 * size)
            sc.add(bone, mat, sph(a + side * (0.006 * size), 0.0095 * size), 0.004)
        }
        // thumb over the fingers
        sc.add(bone, mat, rc(c + side * (-0.012 * size) + g * (0.02 * size), c + f * (0.014 * size) + g * (0.03 * size) + side * (0.004 * size), 0.009 * size, 0.0075 * size), 0.005)
    }

    /** Simplified human face looking +Z with its centre (between the eyes) at [c]. */
    fun face(sc: Sculpt, bone: String, c: V3, scale: Double = 1.0, beard: Boolean = false, stern: Boolean = true, nose: Double = 1.0) {
        val s = scale
        val ns = scale * nose
        val sk = Mat.SKIN
        val soft = if (stern) 1.0 else 0.72
        // brow ridge
        sc.add(bone, sk, cap(c.add(-0.026 * s, 0.012 * s, -0.004 * s - (1 - soft) * 0.006 * s), c.add(0.026 * s, 0.012 * s, -0.004 * s - (1 - soft) * 0.006 * s), 0.0105 * s * soft), 0.008)
        // nose bridge and tip
        sc.add(bone, sk, rc(c.add(0.0, 0.006 * s, 0.002 * s), c.add(0.0, -0.022 * s, 0.014 * ns), 0.0065 * ns, 0.0085 * ns), 0.006)
        sc.add(bone, sk, sph(c.add(0.0, -0.024 * s, 0.011 * ns), 0.0085 * ns), 0.004)
        sides { sd, _ ->
            sc.add(bone, sk, sph(c.add(0.0085 * ns * sd, -0.026 * s, 0.006 * ns), 0.0068 * ns), 0.004)
            // cheekbones
            sc.add(bone, sk, ell(c.add(0.03 * s * sd, -0.012 * s, -0.01 * s), 0.017 * s, 0.013 * s, 0.014 * s), 0.012)
            // eyeballs under lids
            sc.add(bone, sk, sph(c.add(0.0175 * s * sd, -0.002 * s, -0.012 * s), 0.0095 * s), 0.004)
        }
        // eye sockets
        sides { sd, _ ->
            sc.carve(ell(c.add(0.0175 * s * sd, 0.001 * s, -0.001 * s), 0.0105 * s, 0.0072 * s, 0.006 * s), 0.004)
        }
        // mouth and chin
        sc.add(bone, sk, ell(c.add(0.0, -0.045 * s, -0.006 * s - (1 - soft) * 0.008 * s), 0.019 * s * soft, 0.012 * s, 0.014 * s * soft), 0.01)
        sc.carve(box(c.add(0.0, -0.043 * s, 0.009 * s), 0.011 * s, 0.0012 * s, 0.006 * s, 0.001), 0.002)
        if (stern) sides { sd, _ -> sc.carve(cap(c.add(0.011 * s * sd, -0.02 * s, 0.006 * s), c.add(0.017 * s * sd, -0.04 * s, 0.002 * s), 0.0018 * s), 0.003) }
        sc.add(bone, sk, ell(c.add(0.0, -0.062 * s - (1 - soft) * 0.004 * s, -0.008 * s - (1 - soft) * 0.01 * s), 0.016 * s * soft, 0.012 * s * soft, 0.013 * s * soft), 0.012)
        if (beard) {
            sc.add(bone, Mat.HAIR, strands(ell(c.add(0.0, -0.065 * s, -0.012 * s), 0.035 * s, 0.03 * s, 0.024 * s), UP, 140.0, 0.0022), 0.012)
        }
    }
}

val PAWN_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("pelvis", "root", 0.0, 0.53, 0.0),
    b("spine", "pelvis", 0.0, 0.62, -0.005),
    b("chest", "spine", 0.0, 0.73, -0.01),
    b("head", "chest", 0.0, 0.855, 0.0),
    b("armL", "chest", 0.112, 0.80, -0.012),
    b("foreL", "armL", 0.14, 0.62, 0.0),
    b("handL", "foreL", 0.165, 0.5, 0.09),
    b("armR", "chest", -0.112, 0.80, -0.012),
    b("foreR", "armR", -0.138, 0.615, 0.0),
    b("handR", "foreR", -0.152, 0.525, 0.105),
    b("thighL", "pelvis", 0.058, 0.505, 0.0),
    b("shinL", "thighL", 0.064, 0.275, 0.014),
    b("footL", "shinL", 0.07, 0.05, -0.008),
    b("thighR", "pelvis", -0.058, 0.505, 0.0),
    b("shinR", "thighR", -0.064, 0.275, 0.014),
    b("footR", "shinR", -0.07, 0.05, -0.008),
)

/** Footman: kettle hat, mail hauberk, cloak, round shield and a spear. */
fun sculptPawn(): Sculpt {
    val sc = Sculpt("pawn", PAWN_RIG)
    sc.seed = 11
    sc.chipCount = 70

    // ---------------- legs
    sides { s, sd ->
        val hip = sc.p("thigh$sd"); val knee = sc.p("shin$sd"); val ankle = sc.p("foot$sd")
        Body.leg(sc, s, sd, hip, knee, ankle, 1.1, Mat.CLOTH)
        // leg wraps from the ankle to below the knee
        sc.add("shin$sd", Mat.CLOTH, bands(rc(knee.lerp(ankle, 0.22), ankle.add(0.0, 0.01, 0.0), 0.032, 0.026), 0.016, 0.0024, 0.004), 0.006)
        Body.foot(sc, sd, ankle, 0.15, 0.034, Mat.LEATHER)
        // boot cuff
        sc.add("shin$sd", Mat.LEATHER, rc(ankle.add(0.0, -0.01, 0.0), ankle.add(0.0, 0.045, 0.004), 0.03, 0.03), 0.008)
        sc.add("shin$sd", Mat.LEATHER, tor(ankle.add(0.0, 0.05, 0.004), 0.029, 0.0065), 0.004)
    }

    // ---------------- hips and torso
    sc.add("pelvis", Mat.MAIL, ell(v(0.0, 0.535, -0.004), 0.1, 0.07, 0.07), 0.02)
    sides { s, _ -> sc.add("pelvis", Mat.MAIL, ell(v(0.046 * s, 0.505, -0.03), 0.055, 0.062, 0.05), 0.02) }
    sc.add("spine", Mat.MAIL, ell(v(0.0, 0.625, 0.002), 0.097, 0.08, 0.068), 0.025)
    sc.add("chest", Mat.MAIL, ell(v(0.0, 0.735, -0.008), 0.12, 0.1, 0.08), 0.025)
    sides { s, _ ->
        sc.add("chest", Mat.MAIL, ell(v(0.05 * s, 0.748, 0.036), 0.055, 0.044, 0.036, M3.rz(12.0 * s)), 0.02)
        // lats and shoulder mass
        sc.add("chest", Mat.MAIL, ell(v(0.075 * s, 0.73, -0.035), 0.06, 0.08, 0.045), 0.03)
        sc.add("chest", Mat.MAIL, rc(v(0.03 * s, 0.832, -0.02), v(0.1 * s, 0.808, -0.016), 0.036, 0.034), 0.02)
    }
    // belt and buckle
    sc.add("spine", Mat.LEATHER, Revolve(v(0.0, 0.567, 0.002), prof(0.0, 0.0, 0.104, 0.0, 0.108, 0.006, 0.108, 0.024, 0.104, 0.03, 0.0, 0.03), ex = 1.0, ez = 0.76), 0.004)
    sc.add("spine", Mat.GILD, box(v(0.0, 0.582, 0.082), 0.017, 0.016, 0.007, 0.004), 0.003)
    sc.add("spine", Mat.GILD, box(v(0.0, 0.582, 0.087), 0.009, 0.008, 0.004, 0.002), 0.0)
    // pouch on the right hip
    sc.add("pelvis", Mat.LEATHER, box(v(-0.085, 0.535, 0.05), 0.022, 0.03, 0.016, 0.01, M3.ry(-35.0)), 0.006)

    // hauberk skirt (split at front and back), follows the legs
    val skirtProf = prof(0.0, 0.0, 0.098, 0.0, 0.112, -0.06, 0.13, -0.15, 0.142, -0.235, 0.13, -0.235, 0.0, -0.2)
    val skirt = Revolve(v(0.0, 0.575, -0.002), skirtProf, radial = folds(9, 0.012, 3), radialMax = 0.01, ex = 1.0, ez = 0.8)
    val slits = group(0.0,
        box(v(0.0, 0.37, 0.12), 0.006, 0.07, 0.05, 0.003),
        box(v(0.0, 0.37, -0.12), 0.006, 0.07, 0.05, 0.003),
    )
    sc.add("pelvis", Mat.MAIL, skirt.minus(slits, 0.004), 0.012, skirtWeights(sc, 0.52, 0.34, 0.75))
    // mail hem
    sc.add("pelvis", Mat.MAIL, Revolve(v(0.0, 0.575, -0.002), prof(0.13, -0.22, 0.146, -0.24, 0.141, -0.247, 0.127, -0.235), radial = folds(9, 0.012, 3), radialMax = 0.01, ex = 1.0, ez = 0.8).minus(slits, 0.004), 0.004, skirtWeights(sc, 0.52, 0.34, 0.75))

    // ---------------- neck, coif, face, helm
    sc.add("head", Mat.SKIN, rc(v(0.0, 0.815, -0.008), v(0.0, 0.88, 0.004), 0.04, 0.036), 0.015)
    val hc = v(0.0, 0.918, 0.006)
    sc.add("head", Mat.SKIN, ell(hc, 0.055, 0.067, 0.061), 0.01)
    Body.face(sc, "head", hc.add(0.0, 0.006, 0.061), 1.15)
    sc.add("chest", Mat.MAIL, ell(v(0.0, 0.79, -0.004), 0.1, 0.05, 0.066), 0.03)
    // mustache
    sides { s, _ -> sc.add("head", Mat.HAIR, rc(v(0.003 * s, 0.892, 0.071), v(0.024 * s, 0.876, 0.062), 0.0055, 0.0035), 0.004) }
    // coif: mail hood with a face opening, flaring over the shoulders
    val coif = group(0.02,
        ell(hc.add(0.0, -0.002, -0.004), 0.068, 0.079, 0.073),
        Revolve(v(0.0, 0.0, -0.014), prof(0.0, 0.772, 0.088, 0.772, 0.1, 0.792, 0.072, 0.862, 0.0, 0.88), radial = folds(7, 0.006, 5), radialMax = 0.006, ex = 1.14, ez = 0.78),
    )
    val opening = group(0.01,
        ell(hc.add(0.0, 0.0, 0.07), 0.037, 0.044, 0.05),
        ell(hc.add(0.0, -0.045, 0.074), 0.028, 0.02, 0.04),
    )
    sc.add("head", Mat.MAIL, Subtract(coif, opening, 0.008), 0.01, WeightFn { _, y, _ ->
        Triple(sc.bone("head"), sc.bone("chest"), smoothstep(0.81, 0.86, y))
    })
    // helmet: a kettle hat, a round dome with a wide sloping brim and a riveted band
    val helm = Revolve(v(0.0, 0.0, 0.004), prof(0.0, 0.93, 0.07, 0.93, 0.121, 0.9, 0.128, 0.903, 0.127, 0.909, 0.078, 0.94,
        0.076, 0.962, 0.067, 0.985, 0.048, 1.002, 0.022, 1.011, 0.0, 1.013), ex = 0.95, ez = 1.0)
    sc.add("head", Mat.ARMOR, helm, 0.004)
    sc.add("head", Mat.ARMOR, Revolve(v(0.0, 0.0, 0.004), prof(0.072, 0.938, 0.081, 0.938, 0.0815, 0.95, 0.08, 0.956, 0.072, 0.956), ex = 0.95, ez = 1.0), 0.003)
    for (i in 0 until 10) {
        val a = Math.toRadians(i * 36.0)
        sc.add("head", Mat.IRON, sph(v(0.0815 * 0.95 * kotlin.math.sin(a), 0.947, 0.004 + 0.0815 * kotlin.math.cos(a)), 0.0042), 0.001)
    }
    // a ridge over the crown of the dome
    sc.add("head", Mat.ARMOR, Place(Torus(ORIGIN, 0.072, 0.0042), v(0.0, 0.94, 0.004), M3.rz(90.0)).and(
        Field(v(-0.1, 0.93, -0.1), v(0.1, 1.03, 0.1)) { _, y, _ -> 0.955 - y }, 0.0), 0.003)

    // ---------------- arms
    sides { s, sd ->
        val sh = sc.p("arm$sd"); val el = sc.p("fore$sd"); val wr = sc.p("hand$sd")
        // deltoid and upper arm (mail sleeve)
        sc.add("arm$sd", Mat.MAIL, ell(sh.add(0.008 * s, -0.012, 0.0), 0.047, 0.055, 0.048), 0.02)
        sc.add("arm$sd", Mat.MAIL, rc(sh, el, 0.042, 0.032), 0.012)
        sc.add("arm$sd", Mat.MAIL, ellSeg(sh.lerp(el, 0.25).add(0.0, 0.0, 0.01), sh.lerp(el, 0.8).add(0.0, 0.0, 0.008), 0.032, 0.034), 0.015)
        // sleeve hem at the elbow
        sc.add("fore$sd", Mat.MAIL, rc(el.add(0.0, 0.02, 0.0), el.lerp(wr, 0.2), 0.035, 0.032), 0.006)
        // forearm (cloth sleeve) and wrist
        sc.add("fore$sd", Mat.CLOTH, rc(el, wr, 0.032, 0.023), 0.01)
        sc.add("fore$sd", Mat.CLOTH, ellSeg(el.lerp(wr, 0.08), el.lerp(wr, 0.55), 0.03, 0.028), 0.015)
        sc.add("fore$sd", Mat.LEATHER, bands(rc(el.lerp(wr, 0.6), wr, 0.025, 0.022), 0.012, 0.0018, 0.003), 0.004)
    }
    // right fist around the vertical spear shaft
    val fistR = v(-0.155, 0.502, 0.131)
    Body.fist(sc, "handR", fistR, UP, v(0.2, 0.0, 1.0), 1.0, Mat.LEATHER)
    // left fist gripping the shield
    val fistL = v(0.172, 0.475, 0.112)
    Body.fist(sc, "handL", fistL, v(-0.8, 0.0, 0.6), v(0.6, 0.0, 0.8), 1.0, Mat.LEATHER)

    // ---------------- spear (follows the right hand)
    val sx = fistR.x; val sz = fistR.z
    val spearW = rigid(sc, "handR")
    val shaftTop = 1.0
    sc.add("handR", Mat.WOOD, cyl(v(sx, 0.012, sz), v(sx, shaftTop, sz), 0.0115, 0.003), 0.003, spearW)
    sc.add("handR", Mat.IRON, rc(v(sx, 0.008, sz), v(sx, 0.05, sz), 0.0105, 0.013), 0.003, spearW)
    sc.add("handR", Mat.LEATHER, bands(cyl(v(sx, 0.44, sz), v(sx, 0.56, sz), 0.0135, 0.003), 0.012, 0.0016), 0.003, spearW)
    sc.add("handR", Mat.IRON, rc(v(sx, shaftTop - 0.025, sz), v(sx, shaftTop + 0.035, sz), 0.0138, 0.0095), 0.004, spearW)
    sc.add("handR", Mat.IRON, tor(v(sx, shaftTop - 0.02, sz), 0.0135, 0.0035), 0.002, spearW)
    sc.add("handR", Mat.IRON, Blade(0.15, 0.03, 0.008, leaf(0.028, 0.3)) { t -> 0.0075 * (1 - t * 0.6) }.at(v(sx, shaftTop + 0.02, sz), M3.ry(25.0)), 0.004, spearW)

    // ---------------- round shield on the left side, facing front-left
    val sn = v(0.6, 0.0, 0.8).norm()
    val shRot = M3.alongY(sn, UP)
    val shC = fistL + sn * 0.028
    val shieldW = rigid(sc, "handL")
    sc.add("handL", Mat.WOOD, rev(shC, prof(0.0, -0.012, 0.162, -0.008, 0.165, 0.0, 0.162, 0.006, 0.11, 0.014, 0.0, 0.017), shRot), 0.003, shieldW)
    sc.add("handL", Mat.IRON, Place(Torus(ORIGIN, 0.162, 0.008), shC, shRot), 0.004, shieldW)
    sc.add("handL", Mat.IRON, Place(Torus(ORIGIN, 0.108, 0.0038), shC + sn * 0.0135, shRot), 0.003, shieldW)
    sc.add("handL", Mat.IRON, sph(shC + sn * 0.005, 0.042), 0.006, shieldW)
    sc.add("handL", Mat.IRON, Place(Torus(ORIGIN, 0.044, 0.006), shC + sn * 0.012, shRot), 0.004, shieldW)
    // battle damage: a bite out of the rim
    sc.carve(sph(shC + shRot.mul(V3(-0.11, 0.0, 0.12)) + sn * 0.01, 0.032), 0.004)

    // ---------------- cloak down the back, pinned on the right shoulder
    val cloakOuter = Revolve(v(0.0, 0.0, -0.014), prof(0.0, 0.26, 0.2, 0.26, 0.182, 0.45, 0.155, 0.62, 0.128, 0.78, 0.112, 0.835, 0.0, 0.85),
        radial = folds(7, 0.032, 21, 7.0), radialMax = 0.03, ex = 1.05, ez = 0.82)
    val cloak = Shell(cloakOuter, 0.0085).and(
        Field(v(-0.3, 0.25, -0.3), v(0.3, 0.9, 0.05)) { _, _, z -> z + 0.01 }, 0.006,
    ).and(Field(v(-0.3, 0.25, -0.3), v(0.3, 0.9, 0.3)) { x, y, _ -> 0.275 - y + 0.012 * sin(x * 40.0) }, 0.004)
    sc.add("chest", Mat.CLOTH, cloak, 0.006, hangWeights(sc, "chest", "pelvis", 0.7, 0.4))
    sc.add("chest", Mat.GILD, sph(v(-0.095, 0.815, 0.035), 0.014), 0.004)
    sc.add("chest", Mat.GILD, tor(v(-0.095, 0.815, 0.04), 0.016, 0.004, M3.rx(80.0)), 0.003)
    return sc
}
