package baker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

val KNIGHT_RIG = Rig(
    b("root", null, 0.0, 0.0, 0.0),
    b("body", "root", 0.0, 0.47, -0.04),
    b("neck", "body", 0.0, 0.56, 0.2),
    b("head", "neck", 0.0, 0.79, 0.335),
    b("flU", "body", 0.075, 0.42, 0.17),
    b("flL", "flU", 0.075, 0.24, 0.2),
    b("frU", "body", -0.075, 0.42, 0.17),
    b("frL", "frU", -0.075, 0.24, 0.2),
    b("blU", "body", 0.085, 0.45, -0.22),
    b("blL", "blU", 0.085, 0.24, -0.31),
    b("brU", "body", -0.085, 0.45, -0.22),
    b("brL", "brU", -0.085, 0.24, -0.31),
    b("tail", "body", 0.0, 0.58, -0.35),
    b("rPelvis", "body", 0.0, 0.69, -0.05),
    b("rChest", "rPelvis", 0.0, 0.82, -0.045),
    b("rHead", "rChest", 0.0, 0.95, -0.04),
    b("rArmL", "rChest", 0.12, 0.9, -0.05),
    b("rForeL", "rArmL", 0.15, 0.73, -0.02),
    b("rArmR", "rChest", -0.12, 0.9, -0.05),
    b("rForeR", "rArmR", -0.15, 0.73, -0.01),
)

/** Kite shield in its own frame: face toward local +Z, point down local -Y, curved around Y. */
private class Kite(val h: Double, val w: Double, val t: Double, val curve: Double) : Shape() {
    private val outline = Poly2(buildList {
        val n = 14
        for (i in 0..n) {
            val a = Math.PI * i / n
            add(w * kotlin.math.cos(a) to h * 0.28 + w * 0.55 * sin(a))
        }
        add(-w * 0.92 to h * 0.05)
        add(-w * 0.55 to -h * 0.35)
        add(0.0 to -h * 0.72)
        add(w * 0.55 to -h * 0.35)
        add(w * 0.92 to h * 0.05)
    }.reversed())
    init { bounds(V3(-w - t, -h * 0.75, -t - curve), V3(w + t, h * 0.6, t + 0.01)) }
    override fun d(x: Double, y: Double, z: Double): Double {
        // bend the slab around a vertical cylinder
        val zz = z + curve * (x * x) / (w * w)
        val d2 = outline.d(x, y)
        val dz = abs(zz) - t
        return min(max(d2, dz), 0.0) + sqrt(max(d2, 0.0).let { it * it } + max(dz, 0.0).let { it * it })
    }
}

/** Armoured warhorse in a caparison with a plumed, great-helmed rider: kite shield and raised sword. */
fun sculptKnight(): Sculpt {
    val sc = Sculpt("knight", KNIGHT_RIG)
    sc.seed = 23
    sc.chipCount = 100

    // ---------------- horse body under the caparison
    sc.add("body", Mat.CLOTH, ell(v(0.0, 0.47, -0.04), 0.118, 0.12, 0.26), 0.03)
    sc.add("body", Mat.CLOTH, ell(v(0.0, 0.45, 0.17), 0.108, 0.13, 0.1), 0.04)
    sides { s, _ -> sc.add("body", Mat.CLOTH, ell(v(0.055 * s, 0.5, -0.25), 0.074, 0.12, 0.11), 0.04) }

    // caparison: draped from the back to the knees, vertical folds, gilded hem, diamond relief
    val capFolds = folds(16, 0.035, 101, 2.0)
    val capar = Revolve(v(0.0, 0.0, -0.035), prof(0.0, 0.27, 0.0, 0.645, 0.5, 0.632, 0.8, 0.58, 0.93, 0.49, 0.98, 0.38, 1.02, 0.28, 1.0, 0.27),
        radial = { a, y -> capFolds(a, y) * smoothstep(0.55, 0.25, y) / 0.38 }, radialMax = 0.1, ex = 0.148, ez = 0.37)
    sc.add("body", Mat.CLOTH, capar.and(Field(v(-0.3, 0.2, -0.5), v(0.3, 0.7, 0.4)) { x, y, z -> 0.275 - y + 0.008 * sin(x * 50.0 + z * 30.0) }, 0.004), 0.025,
        WeightFn { x, y, z ->
            // the hem moves with whichever leg is closest
            val front = z > -0.04
            val leg = if (front) (if (x >= 0) "flU" else "frU") else (if (x >= 0) "blU" else "brU")
            val w = smoothstep(0.42, 0.25, y) * 0.55
            Triple(sc.bone("body"), sc.bone(leg), 1 - w)
        })
    sc.add("body", Mat.GILD, Revolve(v(0.0, 0.0, -0.035), prof(0.97, 0.28, 1.05, 0.28, 1.05, 0.3, 0.98, 0.315), radial = { a, y -> capFolds(a, y) * smoothstep(0.55, 0.25, y) / 0.38 }, radialMax = 0.1, ex = 0.148, ez = 0.37)
        .and(Field(v(-0.3, 0.2, -0.5), v(0.3, 0.7, 0.4)) { x, y, z -> 0.275 - y + 0.008 * sin(x * 50.0 + z * 30.0) }, 0.004), 0.004,
        WeightFn { x, _, z ->
            val front = z > -0.04
            val leg = if (front) (if (x >= 0) "flU" else "frU") else (if (x >= 0) "blU" else "brU")
            Triple(sc.bone("body"), sc.bone(leg), 0.45)
        })

    // ---------------- legs
    sides { s, sd ->
        val f = if (s > 0) "fl" else "fr"
        val bk = if (s > 0) "bl" else "br"
        val x = 0.075 * s
        // front: forearm, knee, cannon, fetlock, pastern, hoof
        sc.add("${f}U", Mat.STONE, rc(v(x, 0.42, 0.17), v(x, 0.245, 0.2), 0.048, 0.031), 0.015)
        sc.add("${f}U", Mat.STONE, ellSeg(v(x, 0.4, 0.17), v(x, 0.3, 0.19), 0.044, 0.046), 0.02)
        sc.add("${f}L", Mat.STONE, ell(v(x, 0.235, 0.205), 0.03, 0.032, 0.03), 0.01)
        sc.add("${f}L", Mat.STONE, rc(v(x, 0.23, 0.2), v(x, 0.08, 0.205), 0.025, 0.021), 0.008)
        sc.add("${f}L", Mat.STONE, sph(v(x, 0.075, 0.2), 0.027), 0.01)
        sc.add("${f}L", Mat.STONE, rc(v(x, 0.07, 0.205), v(x, 0.038, 0.226), 0.022, 0.022), 0.008)
        sc.add("${f}L", Mat.IRON, rc(v(x, 0.034, 0.228), v(x, 0.004, 0.232), 0.029, 0.035), 0.006)
        // feathering at the fetlock
        sc.add("${f}L", Mat.HAIR, strands(ell(v(x, 0.07, 0.19), 0.03, 0.035, 0.032), UP, 140.0, 0.003), 0.01)
        // hind: gaskin, hock, cannon, fetlock, hoof
        val hx = 0.085 * s
        sc.add("${bk}U", Mat.STONE, rc(v(hx, 0.44, -0.22), v(hx, 0.245, -0.31), 0.056, 0.03), 0.02)
        sc.add("${bk}U", Mat.STONE, ellSeg(v(hx, 0.42, -0.23), v(hx, 0.3, -0.29), 0.05, 0.052), 0.025)
        sc.add("${bk}L", Mat.STONE, ell(v(hx, 0.24, -0.318), 0.03, 0.033, 0.034), 0.01)
        sc.add("${bk}L", Mat.STONE, rc(v(hx, 0.23, -0.31), v(hx, 0.08, -0.295), 0.025, 0.021), 0.008)
        sc.add("${bk}L", Mat.STONE, sph(v(hx, 0.075, -0.3), 0.027), 0.01)
        sc.add("${bk}L", Mat.STONE, rc(v(hx, 0.07, -0.295), v(hx, 0.038, -0.276), 0.022, 0.022), 0.008)
        sc.add("${bk}L", Mat.IRON, rc(v(hx, 0.034, -0.274), v(hx, 0.004, -0.27), 0.029, 0.035), 0.006)
        sc.add("${bk}L", Mat.HAIR, strands(ell(v(hx, 0.07, -0.31), 0.03, 0.035, 0.032), UP, 140.0, 0.003), 0.01)
    }

    // ---------------- neck, head, mane, bridle and chanfron
    sc.add("neck", Mat.STONE, rc(v(0.0, 0.52, 0.2), v(0.0, 0.79, 0.33), 0.088, 0.05), 0.03)
    sc.add("neck", Mat.STONE, ellSeg(v(0.0, 0.58, 0.18), v(0.0, 0.8, 0.31), 0.05, 0.06, side = XA), 0.03)
    sc.add("neck", Mat.STONE, ellSeg(v(0.0, 0.5, 0.26), v(0.0, 0.68, 0.33), 0.06, 0.05), 0.03)
    // mane: a ridge of heavy locks
    for (i in 0 until 9) {
        val t = i / 8.0
        val p = v(0.0, 0.62, 0.16).lerp(v(0.0, 0.83, 0.315), t)
        val side = if (i % 2 == 0) 1.0 else -1.0
        sc.add("neck", Mat.HAIR, strands(rc(p.add(0.0, 0.03, 0.0), p.add(0.03 * side, -0.05, -0.02), 0.02, 0.008), v(side * 0.4, -1.0, -0.3), 150.0, 0.0025, i.toDouble()), 0.01)
    }
    val poll = v(0.0, 0.8, 0.34)
    val muzzle = v(0.0, 0.64, 0.465)
    sc.add("head", Mat.STONE, rc(poll, muzzle, 0.05, 0.036), 0.015)
    sc.add("head", Mat.STONE, ell(v(0.0, 0.755, 0.36), 0.042, 0.05, 0.052), 0.02)
    sc.add("head", Mat.STONE, ell(muzzle.add(0.0, -0.008, 0.0), 0.036, 0.035, 0.04), 0.012)
    sides { s, _ ->
        // ears
        sc.add("head", Mat.STONE, rc(v(0.024 * s, 0.825, 0.33), v(0.03 * s, 0.875, 0.345), 0.012, 0.004), 0.008)
        // eyes
        sc.add("head", Mat.STONE, sph(v(0.042 * s, 0.77, 0.385), 0.011), 0.006)
        // nostrils
        sc.carve(ell(v(0.018 * s, 0.645, 0.497), 0.007, 0.01, 0.008, M3.rz(-20.0 * s)), 0.004)
    }
    sc.carve(box(v(0.0, 0.615, 0.47), 0.034, 0.0025, 0.03, 0.002, M3.rx(-30.0)), 0.003)
    // chanfron plate with a ridge
    val chan = Shell(ellSeg(v(0.0, 0.82, 0.355), v(0.0, 0.67, 0.47), 0.047, 0.03, side = XA), 0.006)
        .and(Field(v(-0.1, 0.6, 0.3), v(0.1, 0.9, 0.6)) { _, y, z -> -((z - 0.36) * 0.9 + (y - 0.8) * 0.45) }, 0.006)
    sc.add("head", Mat.ARMOR, chan, 0.004)
    sc.add("head", Mat.ARMOR, cap(v(0.0, 0.83, 0.375), v(0.0, 0.69, 0.483), 0.0055), 0.003)
    // bridle straps and bit
    sc.add("head", Mat.LEATHER, Place(Torus(ORIGIN, 0.048, 0.0055), v(0.0, 0.715, 0.41), M3.rx(-62.0)), 0.003)
    sc.add("head", Mat.LEATHER, Place(Torus(ORIGIN, 0.054, 0.0055), v(0.0, 0.79, 0.335), M3.rx(28.0)), 0.003)
    sides { s, _ -> sc.add("head", Mat.IRON, Place(Torus(ORIGIN, 0.012, 0.004), v(0.04 * s, 0.63, 0.44), M3.rz(90.0)), 0.002) }

    // ---------------- tail
    val tailRoot = v(0.0, 0.58, -0.355)
    sc.add("tail", Mat.HAIR, strands(group(0.02,
        rc(tailRoot, v(0.0, 0.48, -0.42), 0.03, 0.035),
        rc(v(0.0, 0.48, -0.42), v(0.0, 0.25, -0.44), 0.035, 0.022),
    ), UP, 120.0, 0.0035, 7.0), 0.02)

    // ---------------- saddle
    sc.add("body", Mat.LEATHER, ell(v(0.0, 0.645, -0.05), 0.12, 0.03, 0.15), 0.02)
    sc.add("body", Mat.LEATHER, Place(RBox(ORIGIN, V3(0.075, 0.05, 0.016), 0.014), v(0.0, 0.69, -0.16), M3.rx(-12.0)), 0.012)
    sc.add("body", Mat.LEATHER, Place(RBox(ORIGIN, V3(0.055, 0.035, 0.016), 0.014), v(0.0, 0.675, 0.065), M3.rx(10.0)), 0.012)

    // ---------------- rider
    // legs astride, feet in stirrups
    sides { s, _ ->
        val hip = v(0.07 * s, 0.69, -0.05)
        val knee = v(0.15 * s, 0.6, 0.055)
        val ankle = v(0.158 * s, 0.4, 0.015)
        sc.add("rPelvis", Mat.MAIL, rc(hip, knee, 0.05, 0.035), 0.015)
        sc.add("rPelvis", Mat.MAIL, ellSeg(hip.lerp(knee, 0.15), hip.lerp(knee, 0.8), 0.042, 0.045), 0.02)
        sc.add("rPelvis", Mat.ARMOR, ell(knee.add(0.004 * s, 0.0, 0.018), 0.033, 0.03, 0.025), 0.006)
        sc.add("rPelvis", Mat.ARMOR, rc(knee, ankle, 0.034, 0.025), 0.01)
        sc.add("rPelvis", Mat.ARMOR, rc(ankle.add(0.0, -0.01, -0.025), ankle.add(0.0, -0.03, 0.1), 0.022, 0.017), 0.01)
        // stirrup and leather
        sc.add("rPelvis", Mat.IRON, Place(Torus(ORIGIN, 0.026, 0.0045), ankle.add(0.0, -0.025, 0.03), M3.rz(90.0)), 0.002)
        sc.add("rPelvis", Mat.LEATHER, cap(ankle.add(-0.012 * s, 0.0, 0.03), v(0.11 * s, 0.64, -0.02), 0.006), 0.003)
    }
    // surcoat skirt over the thighs
    val rskirt = Revolve(v(0.0, 0.0, -0.045), prof(0.0, 0.63, 0.135, 0.63, 0.125, 0.7, 0.095, 0.77, 0.0, 0.78), radial = folds(9, 0.014, 57, 2.0), radialMax = 0.014, ex = 1.0, ez = 1.0)
    sc.add("rPelvis", Mat.CLOTH, rskirt, 0.015)
    sc.add("rPelvis", Mat.MAIL, ell(v(0.0, 0.7, -0.05), 0.09, 0.06, 0.07), 0.02)
    sc.add("rChest", Mat.CLOTH, ell(v(0.0, 0.775, -0.046), 0.085, 0.07, 0.062), 0.025)
    sc.add("rChest", Mat.CLOTH, ell(v(0.0, 0.86, -0.05), 0.105, 0.085, 0.07), 0.025)
    sides { s, _ -> sc.add("rChest", Mat.MAIL, rc(v(0.03 * s, 0.92, -0.06), v(0.1 * s, 0.9, -0.055), 0.036, 0.034), 0.02) }
    sc.add("rChest", Mat.LEATHER, Revolve(v(0.0, 0.74, -0.046), prof(0.0, 0.0, 0.088, 0.0, 0.092, 0.01, 0.088, 0.02, 0.0, 0.02), ex = 1.0, ez = 0.78), 0.004)
    // great helm: flat top, eye slits, breaths, cross
    val hcp = v(0.0, 1.0, -0.035)
    sc.add("rHead", Mat.MAIL, rc(v(0.0, 0.9, -0.05), v(0.0, 0.96, -0.04), 0.045, 0.04), 0.015)
    val helm = Revolve(v(0.0, 0.0, -0.035), prof(0.0, 0.93, 0.064, 0.93, 0.066, 0.95, 0.065, 1.04, 0.058, 1.07, 0.0, 1.078), ex = 0.92, ez = 1.0)
    sc.add("rHead", Mat.ARMOR, helm, 0.004)
    sides { s, _ -> sc.carve(box(hcp.add(0.03 * s, 0.012, 0.062), 0.022, 0.0035, 0.02, 0.0015), 0.0015, Mat.EMBER) }
    for (i in 0 until 3) for (j in 0 until 2) {
        sc.carve(cyl(hcp.add(0.018 + i * 0.011, -0.022 - j * 0.013, 0.045), hcp.add(0.018 + i * 0.011, -0.022 - j * 0.013, 0.08), 0.0028), 0.0)
    }
    sc.add("rHead", Mat.ARMOR, box(hcp.add(0.0, -0.005, 0.066), 0.006, 0.06, 0.004, 0.003), 0.003)
    sc.add("rHead", Mat.ARMOR, box(hcp.add(0.0, 0.012, 0.066), 0.045, 0.005, 0.004, 0.003), 0.003)
    sc.add("rHead", Mat.GILD, Revolve(v(0.0, 0.0, -0.035), prof(0.063, 1.036, 0.069, 1.036, 0.07, 1.046, 0.069, 1.056, 0.063, 1.056), ex = 0.92, ez = 1.0), 0.003)
    // plume: a fan of feathers rising from a socket on the crown of the helm and sweeping back
    val sock = v(0.0, 1.078, -0.04)
    sc.add("rHead", Mat.GILD, rc(sock.add(0.0, -0.006, 0.0), sock.add(0.0, 0.022, -0.004), 0.013, 0.009), 0.004)
    for (i in 0 until 7) {
        val f = (i - 3) / 3.0
        val dir = v(0.42 * f, 1.0, -0.38 - 0.16 * (1 - f * f)).norm()
        val len = 0.23 - 0.04 * f * f
        val side = (dir cross v(0.0, 0.0, 1.0)).let { if (it.len() < 1e-3) XA else it.norm() }
        val feather = Blade(len, 0.032, 0.007, leaf(0.03, 0.35)) { t -> 0.0065 * (1 - t * 0.7) }
        sc.add("rHead", Mat.CLOTH, strands(Place(feather, sock.add(0.0, 0.016, -0.004), M3.alongY(dir, side)), dir, 220.0, 0.0018, i.toDouble()), 0.008)
    }
    // arms
    sides { s, sd ->
        val sh = sc.p("rArm$sd"); val el = sc.p("rFore$sd")
        sc.add("rArm$sd", Mat.MAIL, ell(sh.add(0.004 * s, -0.016, 0.0), 0.042, 0.05, 0.042), 0.02)
        sc.add("rArm$sd", Mat.MAIL, rc(sh, el, 0.04, 0.031), 0.012)
    }
    // left forearm forward holding reins, shield on the outside of the arm
    val elL = sc.p("rForeL")
    val wrL = v(0.12, 0.69, 0.11)
    sc.add("rForeL", Mat.MAIL, rc(elL, wrL, 0.031, 0.024), 0.01)
    Body.fist(sc, "rForeL", wrL + (wrL - elL).norm() * 0.03, v(1.0, 0.0, 0.0), v(0.0, 0.4, 1.0), 1.0, Mat.ARMOR)
    // reins from the fist to the bit
    sides { s, _ -> sc.add("rForeL", Mat.LEATHER, cap(wrL.add(-0.01, -0.01, 0.04), v(0.04 * s, 0.63, 0.44), 0.0045), 0.002, WeightFn { _, _, z ->
        Triple(sc.bone("rForeL"), sc.bone("head"), smoothstep(0.42, 0.18, z))
    }) }
    val kn = v(1.0, 0.0, 0.18).norm()
    val kiteRot = M3.alongZ(kn, UP)
    val kiteC = v(0.205, 0.68, 0.0)
    sc.add("rForeL", Mat.WOOD, Place(Kite(0.3, 0.1, 0.007, 0.03), kiteC, kiteRot), 0.006, rigid(sc, "rForeL"))
    // shield boss rim and heraldic chevron
    sc.add("rForeL", Mat.IRON, Place(Kite(0.3, 0.1, 0.0045, 0.03), kiteC + kn * 0.004, kiteRot).minus(Place(Kite(0.27, 0.088, 0.02, 0.03), kiteC + kn * 0.004, kiteRot), 0.002), 0.003, rigid(sc, "rForeL"))
    for (sgn in listOf(-1.0, 1.0)) {
        val a = kiteC + kiteRot.mul(V3(0.0, -0.02, 0.006))
        val b2 = kiteC + kiteRot.mul(V3(0.085 * sgn, -0.1, 0.004))
        sc.add("rForeL", Mat.GILD, cap(a, b2, 0.009), 0.003, rigid(sc, "rForeL"))
    }
    // right arm: sword raised upright
    val elR = sc.p("rForeR")
    val wrR = v(-0.16, 0.78, 0.115)
    sc.add("rForeR", Mat.MAIL, rc(elR, wrR, 0.031, 0.024), 0.01)
    val fistR = v(-0.162, 0.8, 0.138)
    val swordDir = v(0.0, 1.0, 0.18).norm()
    Body.fist(sc, "rForeR", fistR, swordDir, v(-0.6, 0.0, 0.8), 1.0, Mat.ARMOR)
    val swW = rigid(sc, "rForeR")
    val sRot = M3.alongY(swordDir, XA)
    sc.add("rForeR", Mat.LEATHER, cyl(fistR - swordDir * 0.045, fistR + swordDir * 0.04, 0.012, 0.003), 0.003, swW)
    sc.add("rForeR", Mat.IRON, sph(fistR - swordDir * 0.055, 0.017), 0.003, swW)
    sc.add("rForeR", Mat.IRON, Place(RBox(ORIGIN, V3(0.07, 0.009, 0.011), 0.005), fistR + swordDir * 0.047, sRot), 0.004, swW)
    sc.add("rForeR", Mat.IRON, Place(Blade(0.44, 0.026, 0.008, { t -> 0.022 * (1 - t * 0.5) * (if (t > 0.88) (1 - t) / 0.12 else 1.0) + 0.0008 }, { t -> 0.0065 * (1 - t * 0.5) }), fistR + swordDir * 0.054, sRot), 0.003, swW)
    return sc
}
