package com.magicchess.arena

import com.magicchess.engine.Piece
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Geometry for one animated part of a statue. Arm parts rotate about [pivot] around the X axis. */
class PartGeom(val isArm: Boolean, val pivot: FloatArray, val data: FloatArray)

enum class AttackStyle { MELEE, SLAM, CAST }

class ModelGeom(
    val parts: List<PartGeom>,
    val height: Float,
    val windup: Float,      // arm angle (radians) at the top of the backswing
    val strike: Float,      // arm angle at the end of the blow
    val leanPivotZ: Float,  // where the statue pivots when it leans/rears
    val style: AttackStyle,
    /** Weapon tip in model space (rest pose), used for spell bolts and sparks. */
    val tip: FloatArray,
)

/** Procedurally sculpted chess statues. Every model faces +Z. */
object StatueModels {
    private fun rad(d: Float) = (d * PI / 180f).toFloat()

    fun build(type: Int): ModelGeom = when (type) {
        Piece.PAWN -> pawn()
        Piece.KNIGHT -> knight()
        Piece.BISHOP -> bishop()
        Piece.ROOK -> rook()
        Piece.QUEEN -> queen()
        else -> king()
    }

    private fun pedestal(b: MeshBuilder, r: Float = 0.34f) {
        b.color(Mat.STONE_SHADE) {
            b.lathe(floatArrayOf(0f, 0f, r, 0f, r, 0.045f, r - 0.025f, 0.07f, r - 0.05f, 0.1f, r - 0.06f, 0.125f, 0f, 0.125f), 28)
        }
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(r + 0.004f, 0.012f, r + 0.008f, 0.024f, r + 0.004f, 0.036f), 28)
        }
    }

    // ------------------------------------------------------------------ pawn: spear soldier
    private fun pawn(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.31f)
        b.lathe(floatArrayOf(0.17f, 0.12f, 0.19f, 0.15f, 0.16f, 0.33f, 0.135f, 0.46f, 0f, 0.47f))
        b.color(Mat.TRIM) { b.lathe(floatArrayOf(0.14f, 0.43f, 0.145f, 0.45f, 0.14f, 0.47f)) }
        b.ellipsoid(0f, 0.56f, 0f, 0.13f, 0.13f, 0.095f)
        b.ellipsoid(0f, 0.65f, 0f, 0.165f, 0.055f, 0.1f)
        b.tube(0f, 0.66f, 0f, 0f, 0.74f, 0f, 0.045f, 0.04f)
        b.sphere(0f, 0.8f, 0f, 0.074f)
        // helmet
        b.lathe(floatArrayOf(0.084f, 0.79f, 0.088f, 0.83f, 0.072f, 0.885f, 0.035f, 0.925f, 0f, 0.935f))
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.09f, 0.783f, 0.094f, 0.797f, 0.09f, 0.81f))
            b.box(0f, 0.925f, -0.01f, 0.012f, 0.035f, 0.075f)
        }
        // shield arm
        b.tube(-0.155f, 0.65f, 0f, -0.2f, 0.52f, 0.07f, 0.04f, 0.035f)
        b.with(M4.translate(-0.215f, 0.5f, 0.11f)) {
            b.with(M4.rotY(rad(-15f))) {
                b.tube(0f, 0f, -0.02f, 0f, 0f, 0.02f, 0.135f, 0.135f, 20)
                b.color(Mat.TRIM) {
                    b.sphere(0f, 0f, 0.025f, 0.035f)
                    b.lathe(floatArrayOf(0.13f, 0f, 0.142f, 0f), 20)
                }
            }
        }
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())

        val a = MeshBuilder()
        val px = 0.155f; val py = 0.65f
        a.tube(px, py, 0f, 0.2f, 0.52f, 0.1f, 0.04f, 0.035f)
        a.sphere(0.2f, 0.52f, 0.1f, 0.042f)
        a.color(Mat.WOOD) { a.tube(0.2f, 0.16f, 0.1f, 0.2f, 1.08f, 0.1f, 0.018f, 0.018f, 8) }
        a.color(Mat.STEEL) { a.tube(0.2f, 1.08f, 0.1f, 0.2f, 1.25f, 0.1f, 0.036f, 0f, 8) }
        a.color(Mat.TRIM) { a.tube(0.2f, 1.06f, 0.1f, 0.2f, 1.09f, 0.1f, 0.026f, 0.026f, 8) }
        val arm = PartGeom(true, floatArrayOf(px, py, 0f), a.toArray())
        return ModelGeom(listOf(body, arm), 1.0f, rad(-35f), rad(80f), 0f, AttackStyle.MELEE, floatArrayOf(0.2f, 1.25f, 0.1f))
    }

    // ------------------------------------------------------------------ rook: living tower
    private fun rook(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.36f)
        b.lathe(floatArrayOf(0.31f, 0.12f, 0.28f, 0.2f, 0.255f, 0.5f, 0.25f, 0.8f, 0.29f, 0.85f, 0.315f, 0.9f, 0.315f, 0.97f, 0.24f, 0.97f, 0.24f, 0.93f, 0f, 0.93f), 28)
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.262f, 0.37f, 0.268f, 0.395f, 0.262f, 0.42f), 28)
            b.lathe(floatArrayOf(0.255f, 0.76f, 0.262f, 0.78f, 0.255f, 0.8f), 28)
        }
        // crenellations
        for (i in 0 until 8) {
            b.with(M4.rotY((i * PI / 4).toFloat())) { b.box(0f, 1.035f, 0.275f, 0.06f, 0.065f, 0.04f) }
        }
        // stone masonry lines
        b.color(Mat.STONE_SHADE) {
            for (y in floatArrayOf(0.25f, 0.5f, 0.65f)) b.lathe(floatArrayOf(0.262f, y - 0.006f, 0.266f, y, 0.262f, y + 0.006f), 28)
        }
        // door and windows
        b.color(Mat.DARK) {
            b.box(0f, 0.25f, 0.27f, 0.07f, 0.1f, 0.02f)
            b.with(M4.translate(0f, 0.35f, 0.268f)) { b.tube(0f, 0f, -0.02f, 0f, 0f, 0.02f, 0.07f, 0.07f, 16) }
            for (ang in floatArrayOf(90f, -90f, 180f)) {
                b.with(M4.rotY(rad(ang))) { b.box(0f, 0.6f, 0.255f, 0.025f, 0.055f, 0.02f) }
            }
        }
        // glowing eyes
        b.color(Mat.TRIM) {
            b.sphere(-0.075f, 0.66f, 0.245f, 0.03f)
            b.sphere(0.075f, 0.66f, 0.245f, 0.03f)
            b.box(0f, 0.25f, 0.29f, 0.075f, 0.105f, 0.004f)
        }
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())
        return ModelGeom(listOf(body), 1.1f, 0f, 0f, 0.15f, AttackStyle.SLAM, floatArrayOf(0f, 1.0f, 0.3f))
    }

    // ------------------------------------------------------------------ knight: mounted swordsman
    private fun knight(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.34f)
        // horse
        b.ellipsoid(0f, 0.5f, -0.02f, 0.12f, 0.13f, 0.24f)
        for (sx in floatArrayOf(-0.07f, 0.07f)) {
            b.tube(sx, 0.44f, 0.14f, sx, 0.12f, 0.17f, 0.04f, 0.027f, 10)
            b.tube(sx, 0.44f, -0.16f, sx * 1.1f, 0.12f, -0.19f, 0.045f, 0.027f, 10)
        }
        b.tube(0f, 0.53f, 0.13f, 0f, 0.82f, 0.27f, 0.085f, 0.06f)
        b.with(M4.mul(M4.translate(0f, 0.82f, 0.34f), M4.rotX(rad(40f)))) {
            b.ellipsoid(0f, 0f, 0.02f, 0.055f, 0.065f, 0.13f)
        }
        b.tube(-0.03f, 0.86f, 0.27f, -0.04f, 0.94f, 0.25f, 0.022f, 0f, 8)
        b.tube(0.03f, 0.86f, 0.27f, 0.04f, 0.94f, 0.25f, 0.022f, 0f, 8)
        b.color(Mat.TRIM) {
            // mane, saddle, bridle
            b.with(M4.mul(M4.translate(0f, 0.72f, 0.18f), M4.rotX(rad(-30f)))) { b.ellipsoid(0f, 0f, 0f, 0.022f, 0.13f, 0.045f) }
            b.ellipsoid(0f, 0.6f, -0.03f, 0.128f, 0.035f, 0.11f)
            b.tube(-0.05f, 0.8f, 0.36f, 0.05f, 0.8f, 0.36f, 0.012f, 0.012f, 6)
            b.tube(0f, 0.53f, -0.24f, 0f, 0.28f, -0.32f, 0.04f, 0.012f, 10)
        }
        // rider
        for (sx in floatArrayOf(-0.12f, 0.12f)) b.tube(sx, 0.62f, -0.01f, sx * 1.05f, 0.42f, 0.06f, 0.036f, 0.03f, 10)
        b.ellipsoid(0f, 0.78f, -0.05f, 0.1f, 0.13f, 0.08f)
        b.sphere(0f, 0.96f, -0.05f, 0.064f)
        b.with(M4.translate(0f, 0f, -0.05f)) {
            b.lathe(floatArrayOf(0.071f, 0.94f, 0.074f, 0.99f, 0.045f, 1.04f, 0f, 1.05f))
        }
        b.color(Mat.TRIM) { b.with(M4.mul(M4.translate(0f, 1.06f, -0.08f), M4.rotX(rad(-25f)))) { b.ellipsoid(0f, 0f, 0f, 0.016f, 0.04f, 0.08f) } }
        b.tube(-0.1f, 0.85f, -0.05f, -0.07f, 0.7f, 0.12f, 0.035f, 0.03f, 10)
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())

        val a = MeshBuilder()
        val px = 0.105f; val py = 0.86f; val pz = -0.05f
        a.tube(px, py, pz, 0.16f, 0.72f, 0.07f, 0.036f, 0.03f, 10)
        a.sphere(0.16f, 0.72f, 0.07f, 0.038f)
        a.color(Mat.TRIM) {
            a.box(0.16f, 0.765f, 0.07f, 0.07f, 0.012f, 0.016f)
            a.sphere(0.16f, 0.655f, 0.07f, 0.022f)
        }
        a.color(Mat.WOOD) { a.tube(0.16f, 0.665f, 0.07f, 0.16f, 0.76f, 0.07f, 0.015f, 0.015f, 6) }
        a.color(Mat.STEEL) {
            a.box(0.16f, 0.99f, 0.07f, 0.022f, 0.22f, 0.006f)
            a.tube(0.16f, 1.21f, 0.07f, 0.16f, 1.27f, 0.07f, 0.022f, 0f, 4)
        }
        val arm = PartGeom(true, floatArrayOf(px, py, pz), a.toArray())
        return ModelGeom(listOf(body, arm), 1.2f, rad(-70f), rad(105f), -0.2f, AttackStyle.MELEE, floatArrayOf(0.16f, 1.27f, 0.07f))
    }

    // ------------------------------------------------------------------ bishop: robed sage with staff
    private fun bishop(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.33f)
        b.lathe(floatArrayOf(0.23f, 0.12f, 0.225f, 0.18f, 0.18f, 0.45f, 0.135f, 0.68f, 0.13f, 0.74f, 0f, 0.75f))
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.225f, 0.14f, 0.232f, 0.16f, 0.222f, 0.19f))
            b.lathe(floatArrayOf(0.14f, 0.6f, 0.147f, 0.62f, 0.14f, 0.64f))
            b.box(0f, 0.38f, 0.175f, 0.025f, 0.2f, 0.01f)
        }
        b.ellipsoid(0f, 0.8f, 0f, 0.14f, 0.12f, 0.1f)
        b.ellipsoid(0f, 0.87f, 0f, 0.155f, 0.05f, 0.1f)
        b.sphere(0f, 0.95f, 0f, 0.072f)
        b.ellipsoid(0f, 0.9f, 0.05f, 0.05f, 0.065f, 0.035f)
        // mitre
        b.lathe(floatArrayOf(0.068f, 0.99f, 0.083f, 1.05f, 0.08f, 1.14f, 0.05f, 1.23f, 0f, 1.28f))
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.072f, 0.985f, 0.078f, 1.0f, 0.075f, 1.02f))
            b.sphere(0f, 1.29f, 0f, 0.022f)
            b.box(0f, 1.12f, 0.078f, 0.01f, 0.09f, 0.006f)
        }
        // book arm
        b.tube(-0.14f, 0.84f, 0f, -0.06f, 0.66f, 0.1f, 0.04f, 0.035f, 10)
        b.box(-0.03f, 0.64f, 0.13f, 0.065f, 0.045f, 0.03f)
        b.color(Mat.TRIM) { b.box(-0.03f, 0.64f, 0.162f, 0.05f, 0.032f, 0.003f) }
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())

        val a = MeshBuilder()
        val px = 0.14f; val py = 0.84f
        a.tube(px, py, 0f, 0.2f, 0.66f, 0.1f, 0.04f, 0.035f, 10)
        a.sphere(0.2f, 0.66f, 0.1f, 0.04f)
        a.color(Mat.WOOD) { a.tube(0.2f, 0.14f, 0.1f, 0.2f, 1.28f, 0.1f, 0.02f, 0.017f, 8) }
        a.color(Mat.TRIM) {
            a.sphere(0.2f, 1.33f, 0.1f, 0.05f)
            for (i in 0 until 4) {
                val ang = (i * PI / 2).toFloat()
                a.tube(0.2f, 1.28f, 0.1f, 0.2f + cos(ang) * 0.06f, 1.36f, 0.1f + sin(ang) * 0.06f, 0.008f, 0.004f, 5)
            }
        }
        val arm = PartGeom(true, floatArrayOf(px, py, 0f), a.toArray())
        return ModelGeom(listOf(body, arm), 1.3f, rad(-60f), rad(95f), 0f, AttackStyle.MELEE, floatArrayOf(0.2f, 1.33f, 0.1f))
    }

    // ------------------------------------------------------------------ queen: sorceress with scepter
    private fun queen(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.35f)
        b.lathe(floatArrayOf(0.27f, 0.12f, 0.265f, 0.17f, 0.2f, 0.4f, 0.14f, 0.6f, 0.1f, 0.72f, 0.105f, 0.76f, 0f, 0.77f), 28)
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.265f, 0.14f, 0.272f, 0.16f, 0.26f, 0.19f), 28)
            b.lathe(floatArrayOf(0.106f, 0.7f, 0.112f, 0.72f, 0.106f, 0.74f))
        }
        b.ellipsoid(0f, 0.84f, 0f, 0.105f, 0.12f, 0.08f)
        b.ellipsoid(0f, 0.92f, 0f, 0.135f, 0.045f, 0.08f)
        // high collar
        b.with(M4.translate(0f, 0f, -0.03f)) {
            b.lathe(floatArrayOf(0.08f, 0.93f, 0.13f, 1.04f, 0.125f, 1.06f, 0.075f, 0.95f), 20)
        }
        b.tube(0f, 0.93f, 0f, 0f, 1.0f, 0f, 0.034f, 0.03f, 10)
        b.sphere(0f, 1.06f, 0f, 0.07f)
        b.sphere(0f, 1.07f, -0.02f, 0.074f)
        b.sphere(0f, 1.08f, -0.08f, 0.045f)
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.066f, 1.1f, 0.07f, 1.13f, 0.066f, 1.145f), 20)
            for (i in 0 until 7) {
                val ang = (i * 2 * PI / 7).toFloat()
                b.tube(cos(ang) * 0.064f, 1.13f, sin(ang) * 0.064f, cos(ang) * 0.072f, 1.21f, sin(ang) * 0.072f, 0.018f, 0f, 6)
            }
            b.sphere(0f, 1.2f, 0f, 0.025f)
        }
        b.tube(-0.12f, 0.9f, 0f, -0.17f, 0.72f, 0.06f, 0.034f, 0.03f, 10)
        b.sphere(-0.17f, 0.72f, 0.06f, 0.035f)
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())

        val a = MeshBuilder()
        val px = 0.12f; val py = 0.9f
        a.tube(px, py, 0f, 0.18f, 0.74f, 0.08f, 0.034f, 0.03f, 10)
        a.sphere(0.18f, 0.74f, 0.08f, 0.035f)
        a.color(Mat.TRIM) { a.tube(0.18f, 0.6f, 0.08f, 0.18f, 1.05f, 0.08f, 0.016f, 0.014f, 8) }
        a.with(M4.translate(0.18f, 0f, 0.08f)) {
            a.color(Mat.TRIM) { a.lathe(floatArrayOf(0f, 1.03f, 0.035f, 1.055f, 0.02f, 1.08f, 0f, 1.08f), 12) }
            a.color(Mat.STEEL) { a.sphere(0f, 1.11f, 0f, 0.042f) }
        }
        val arm = PartGeom(true, floatArrayOf(px, py, 0f), a.toArray())
        return ModelGeom(listOf(body, arm), 1.4f, rad(-40f), rad(80f), 0f, AttackStyle.CAST, floatArrayOf(0.18f, 1.11f, 0.08f))
    }

    // ------------------------------------------------------------------ king: crowned warlord with greatsword
    private fun king(): ModelGeom {
        val b = MeshBuilder()
        pedestal(b, 0.36f)
        b.lathe(floatArrayOf(0.285f, 0.12f, 0.275f, 0.18f, 0.215f, 0.45f, 0.165f, 0.7f, 0.145f, 0.8f, 0f, 0.81f), 28)
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.275f, 0.14f, 0.283f, 0.16f, 0.27f, 0.19f), 28)
            b.lathe(floatArrayOf(0.15f, 0.74f, 0.158f, 0.76f, 0.15f, 0.78f))
            b.box(0f, 0.43f, 0.205f, 0.03f, 0.25f, 0.01f)
        }
        b.ellipsoid(0f, 0.9f, 0f, 0.14f, 0.15f, 0.1f)
        b.ellipsoid(0f, 0.98f, 0f, 0.18f, 0.06f, 0.11f)
        // cloak draping behind
        b.color(Mat.STONE_SHADE) {
            b.with(M4.translate(0f, 0f, -0.06f)) {
                b.lathe(floatArrayOf(0.25f, 0.13f, 0.2f, 0.5f, 0.17f, 0.85f, 0.15f, 0.98f, 0f, 1.0f), 20)
            }
        }
        b.color(Mat.TRIM) {
            b.sphere(-0.16f, 0.99f, 0f, 0.06f)
            b.sphere(0.16f, 0.99f, 0f, 0.06f)
        }
        b.tube(0f, 1.0f, 0f, 0f, 1.06f, 0f, 0.04f, 0.036f, 10)
        b.sphere(0f, 1.12f, 0f, 0.078f)
        b.ellipsoid(0f, 1.06f, 0.05f, 0.056f, 0.075f, 0.04f)
        b.sphere(0f, 1.19f, 0f, 0.07f)
        b.color(Mat.TRIM) {
            b.lathe(floatArrayOf(0.078f, 1.16f, 0.082f, 1.2f, 0.078f, 1.215f), 20)
            for (i in 0 until 8) {
                val ang = (i * PI / 4).toFloat()
                b.tube(cos(ang) * 0.075f, 1.2f, sin(ang) * 0.075f, cos(ang) * 0.08f, 1.27f, sin(ang) * 0.08f, 0.016f, 0f, 6)
            }
            b.box(0f, 1.33f, 0f, 0.012f, 0.06f, 0.012f)
            b.box(0f, 1.35f, 0f, 0.04f, 0.012f, 0.012f)
            // orb in the left hand
            b.sphere(-0.2f, 0.83f, 0.1f, 0.045f)
            b.box(-0.2f, 0.89f, 0.1f, 0.006f, 0.02f, 0.006f)
        }
        b.tube(-0.15f, 0.97f, 0f, -0.2f, 0.79f, 0.08f, 0.04f, 0.035f, 10)
        val body = PartGeom(false, floatArrayOf(0f, 0f, 0f), b.toArray())

        val a = MeshBuilder()
        val px = 0.15f; val py = 0.97f
        a.tube(px, py, 0f, 0.22f, 0.79f, 0.08f, 0.04f, 0.035f, 10)
        a.sphere(0.22f, 0.79f, 0.08f, 0.04f)
        a.color(Mat.TRIM) {
            a.box(0.22f, 0.84f, 0.08f, 0.09f, 0.015f, 0.02f)
            a.sphere(0.22f, 0.7f, 0.08f, 0.026f)
        }
        a.color(Mat.WOOD) { a.tube(0.22f, 0.71f, 0.08f, 0.22f, 0.83f, 0.08f, 0.018f, 0.018f, 6) }
        a.color(Mat.STEEL) {
            a.box(0.22f, 1.12f, 0.08f, 0.028f, 0.28f, 0.007f)
            a.tube(0.22f, 1.4f, 0.08f, 0.22f, 1.47f, 0.08f, 0.028f, 0f, 4)
        }
        val arm = PartGeom(true, floatArrayOf(px, py, 0f), a.toArray())
        return ModelGeom(listOf(body, arm), 1.5f, rad(-80f), rad(110f), 0f, AttackStyle.MELEE, floatArrayOf(0.22f, 1.47f, 0.08f))
    }

    // ------------------------------------------------------------------ board, debris, candles

    fun board(): FloatArray {
        val b = MeshBuilder()
        val light = Mat.marble(0.8f, 0.75f, 0.66f)
        val dark = Mat.marble(0.17f, 0.2f, 0.22f)
        for (r in 0 until 8) for (f in 0 until 8) {
            b.color(if ((r + f) % 2 == 1) light else dark) {
                b.box(f - 3.5f, -0.1f, 3.5f - r, 0.5f, 0.1f, 0.5f)
            }
        }
        // carved frame
        val frame = Mat.marble(0.34f, 0.25f, 0.22f)
        b.color(frame) {
            b.box(0f, -0.15f, -4.35f, 4.7f, 0.17f, 0.35f)
            b.box(0f, -0.15f, 4.35f, 4.7f, 0.17f, 0.35f)
            b.box(-4.35f, -0.15f, 0f, 0.35f, 0.17f, 4.0f)
            b.box(4.35f, -0.15f, 0f, 0.35f, 0.17f, 4.0f)
        }
        b.color(Mat.TRIM) {
            b.box(0f, 0.025f, -4.03f, 4.06f, 0.012f, 0.03f)
            b.box(0f, 0.025f, 4.03f, 4.06f, 0.012f, 0.03f)
            b.box(-4.03f, 0.025f, 0f, 0.03f, 0.012f, 4.06f)
            b.box(4.03f, 0.025f, 0f, 0.03f, 0.012f, 4.06f)
            b.box(0f, 0.025f, -4.67f, 4.7f, 0.012f, 0.03f)
            b.box(0f, 0.025f, 4.67f, 4.7f, 0.012f, 0.03f)
            b.box(-4.67f, 0.025f, 0f, 0.03f, 0.012f, 4.7f)
            b.box(4.67f, 0.025f, 0f, 0.03f, 0.012f, 4.7f)
            for (sx in floatArrayOf(-4.35f, 4.35f)) for (sz in floatArrayOf(-4.35f, 4.35f)) {
                b.with(M4.mul(M4.translate(sx, 0.03f, sz), M4.rotY(rad(45f)))) { b.box(0f, 0f, 0f, 0.14f, 0.02f, 0.14f) }
            }
        }
        // plinth under the board
        b.color(Mat.marble(0.22f, 0.18f, 0.2f)) {
            b.box(0f, -0.65f, 0f, 4.4f, 0.35f, 4.4f)
            b.box(0f, -1.1f, 0f, 5.0f, 0.12f, 5.0f)
        }
        // hall floor
        b.color(Mat.plain(0.12f, 0.1f, 0.11f)) { b.box(0f, -1.25f, 0f, 40f, 0.03f, 40f) }
        return b.toArray()
    }

    fun debrisCube(): FloatArray = MeshBuilder().apply { box(0f, 0f, 0f, 0.5f, 0.5f, 0.5f) }.toArray()

    fun debrisShard(): FloatArray = MeshBuilder().apply {
        // squashed octahedron-ish shard
        ellipsoid(0f, 0f, 0f, 0.6f, 0.4f, 0.5f, 5, 3)
    }.toArray()

    fun candle(): FloatArray = MeshBuilder().apply {
        color(Mat.WAX) {
            lathe(floatArrayOf(0f, 0f, 0.07f, 0f, 0.07f, 0.5f, 0.06f, 0.52f, 0.04f, 0.5f, 0f, 0.5f), 12)
            // drips
            ellipsoid(0.06f, 0.42f, 0.02f, 0.02f, 0.07f, 0.02f, 6, 5)
            ellipsoid(-0.04f, 0.38f, -0.05f, 0.018f, 0.09f, 0.018f, 6, 5)
        }
        color(Mat.DARK) { tube(0f, 0.5f, 0f, 0f, 0.56f, 0f, 0.007f, 0.007f, 4) }
    }.toArray()
}
