package com.magicchess.arena

import com.magicchess.engine.Piece

/**
 * Hand-authored key poses (degrees). Conventions: rx > 0 bends a spine forward and swings a hanging arm
 * back; ry > 0 turns toward the figure's left (+X); rz > 0 lifts the left arm outward. Weapons held in a
 * fist turn with the sum of the arm chain's rx, so the wrist angle is chosen to aim them.
 */
object Poses {
    private fun wrist(total: Float, vararg chain: Float) = total - chain.sum()

    // ---------------------------------------------------------------- pawn: spear and round shield

    private val pawnReady = key(at(0, -0.012, 0),
        "spine" to d(4), "chest" to d(2),
        "armR" to d(-8), "foreR" to d(-20), "handR" to d(48),
        "armL" to d(-18, 0, -6), "foreL" to d(-22),
        "thighL" to d(-16), "shinL" to d(22), "footL" to d(-6),
        "thighR" to d(8), "shinR" to d(12), "footR" to d(-20))

    private val pawnWindup = key(at(0, -0.03, -0.06),
        "spine" to d(-6, -16), "chest" to d(0, -10), "head" to d(4, 20),
        "armR" to d(22, 0, 8), "foreR" to d(-70), "handR" to d(wrist(90f, 22f, -70f)),
        "armL" to d(-38, 0, -10), "foreL" to d(-42),
        "thighL" to d(-28), "shinL" to d(34), "footL" to d(-6),
        "thighR" to d(16), "shinR" to d(18), "footR" to d(-34))

    private val pawnThrust = key(at(0, -0.045, 0.17),
        "spine" to d(14, 12), "chest" to d(6, 8), "head" to d(-10, -16),
        "armR" to d(-38, 0, 4), "foreR" to d(-22), "handR" to d(wrist(92f, -38f, -22f)),
        "armL" to d(-18, 0, 14), "foreL" to d(-30),
        "thighL" to d(-52), "shinL" to d(58), "footL" to d(-6),
        "thighR" to d(26), "shinR" to d(12), "footR" to d(-38))

    private val pawnBrace = key(at(0, -0.02, -0.03),
        "spine" to d(-4), "head" to d(6),
        "armL" to d(-55, 0, -14), "foreL" to d(-55),
        "armR" to d(10), "foreR" to d(-30), "handR" to d(70),
        "thighL" to d(-12), "shinL" to d(18), "thighR" to d(10), "shinR" to d(14), "footR" to d(-24))

    private val pawnCheer = key(at(0, 0, 0),
        "spine" to d(-6), "head" to d(-18),
        "armR" to d(-150, 0, 12), "foreR" to d(-14), "handR" to d(10),
        "armL" to d(-30, 0, 20), "foreL" to d(-30))

    // ---------------------------------------------------------------- king: two-handed greatsword

    private val kingReady = key(at(0, -0.015, 0),
        "spine" to d(3), "head" to d(4),
        "armR" to d(-25), "foreR" to d(-20), "handR" to d(wrist(-110f, -25f, -20f)),
        "armL" to d(-25), "foreL" to d(-20), "handL" to d(-20),
        "thighL" to d(-12), "shinL" to d(18), "footL" to d(-6), "thighR" to d(8), "shinR" to d(10), "footR" to d(-18))

    private val kingWindup = key(at(0, -0.02, -0.05),
        "spine" to d(-12, -6), "chest" to d(-6), "head" to d(8),
        "armR" to d(-128), "foreR" to d(-30), "handR" to d(wrist(-228f, -128f, -30f)),
        "armL" to d(-128), "foreL" to d(-30), "handL" to d(-60),
        "thighL" to d(-22), "shinL" to d(28), "footL" to d(-6), "thighR" to d(12), "shinR" to d(12), "footR" to d(-24))

    private val kingCleave = key(at(0, -0.06, 0.14),
        "spine" to d(22, 6), "chest" to d(8), "head" to d(-16),
        "armR" to d(-48), "foreR" to d(-8), "handR" to d(wrist(-50f, -48f, -8f)),
        "armL" to d(-48), "foreL" to d(-8), "handL" to d(6),
        "thighL" to d(-50), "shinL" to d(56), "footL" to d(-6), "thighR" to d(28), "shinR" to d(12), "footR" to d(-40))

    private val kingBrace = key(at(0, -0.02, -0.03),
        "spine" to d(-6), "head" to d(8),
        "armR" to d(-62), "foreR" to d(-22), "handR" to d(wrist(-200f, -62f, -22f)),
        "armL" to d(-62), "foreL" to d(-22), "handL" to d(-100),
        "thighL" to d(-10), "shinL" to d(16), "thighR" to d(12), "shinR" to d(12), "footR" to d(-24))

    private val kingCheer = key(at(0, 0, 0),
        "spine" to d(-8), "head" to d(-22),
        "armR" to d(-160, 0, -8), "foreR" to d(-12), "handR" to d(wrist(-180f, -160f, -12f)),
        "armL" to d(-150, 0, 14), "foreL" to d(-20), "handL" to d(-20))

    val kingKneel = key(at(0, -0.24, 0.02),
        "pelvis" to d(8), "spine" to d(22), "chest" to d(10), "head" to d(28),
        "armR" to d(-16), "foreR" to d(-24), "handR" to d(40),
        "armL" to d(-10, 0, 10), "foreL" to d(-30), "handL" to d(20),
        "thighL" to d(-88), "shinL" to d(96), "footL" to d(-8),
        "thighR" to d(-24), "shinR" to d(108), "footR" to d(-50))

    // ---------------------------------------------------------------- bishop: crozier (left) and book (right)

    private val bishopReady = key(at(0, -0.01, 0),
        "spine" to d(3), "head" to d(4),
        "armL" to d(-16, 0, 4), "foreL" to d(-12),
        "thighL" to d(-8), "shinL" to d(12), "thighR" to d(6), "shinR" to d(8))

    private val bishopWindup = key(at(0, 0.0, -0.03),
        "spine" to d(-10, 10), "chest" to d(-6, 6), "head" to d(-12),
        "armL" to d(-150, 0, 14), "foreL" to d(-10), "handL" to d(10),
        "armR" to d(-22, 0, -4), "foreR" to d(-12),
        "thighL" to d(-14), "shinL" to d(16), "thighR" to d(10), "shinR" to d(8))

    private val bishopSlam = key(at(0, -0.05, 0.08),
        "spine" to d(18, -4), "chest" to d(8), "head" to d(6),
        "armL" to d(-38, 0, 8), "foreL" to d(-24), "handL" to d(14),
        "armR" to d(-18), "foreR" to d(-16),
        "thighL" to d(-30), "shinL" to d(36), "thighR" to d(18), "shinR" to d(12))

    private val bishopBrace = key(at(0, -0.01, -0.03),
        "spine" to d(-6), "head" to d(8),
        "armL" to d(-60, 0, -10), "foreL" to d(-40), "handL" to d(40),
        "armR" to d(-30), "foreR" to d(-20))

    private val bishopCheer = key(at(0, 0, 0),
        "spine" to d(-8), "head" to d(-20),
        "armL" to d(-160, 0, 10), "foreL" to d(-6), "armR" to d(-40), "foreR" to d(-20))

    // ---------------------------------------------------------------- queen: sceptre (right), open left palm

    private val queenReady = key(at(0, 0.0, 0),
        "spine" to d(-3), "head" to d(-4),
        "armL" to d(-30, 0, 10), "foreL" to d(-20), "handL" to d(-10),
        "armR" to d(-8), "foreR" to d(-10))

    private val queenWindup = key(at(0, 0.05, -0.04),
        "spine" to d(-10, -12), "chest" to d(-6, -8), "head" to d(-8, 10),
        "armL" to d(-40, 0, 60), "foreL" to d(-50), "handL" to d(-20),
        "armR" to d(-120, 0, -10), "foreR" to d(-30), "handR" to d(20),
        "thighL" to d(-8), "shinL" to d(10), "thighR" to d(8), "shinR" to d(6))

    private val queenCast = key(at(0, 0.07, 0.05),
        "spine" to d(8, 14), "chest" to d(4, 8), "head" to d(-4, -12),
        "armL" to d(-88, 8, 4), "foreL" to d(-8), "handL" to d(-55),
        "armR" to d(-60, 0, -14), "foreR" to d(-30), "handR" to d(10),
        "thighL" to d(-14), "shinL" to d(16), "thighR" to d(10), "shinR" to d(6))

    private val queenBrace = key(at(0, 0.02, -0.03),
        "spine" to d(-8), "head" to d(6),
        "armL" to d(-70, 0, -6), "foreL" to d(-30), "handL" to d(-50),
        "armR" to d(-20), "foreR" to d(-20))

    private val queenCheer = key(at(0, 0.06, 0),
        "spine" to d(-10), "head" to d(-20),
        "armL" to d(-150, 0, 22), "foreL" to d(-10), "handL" to d(-30),
        "armR" to d(-150, 0, -16), "foreR" to d(-10))

    // ---------------------------------------------------------------- knight: horse and rider

    private val knightReady = key(at(0, 0, 0),
        "body" to d(-4), "neck" to d(-10), "head" to d(8),
        "flU" to d(-14), "flL" to d(26),
        "rPelvis" to d(4), "rArmR" to d(-30), "rForeR" to d(-10))

    private val knightRear = key(at(0, 0.06, -0.06),
        "body" to d(-34), "neck" to d(-6), "head" to d(18), "tail" to d(-20),
        "flU" to d(-62), "flL" to d(98), "frU" to d(-42), "frL" to d(84),
        "blU" to d(28), "blL" to d(-34), "brU" to d(24), "brL" to d(-30),
        "rPelvis" to d(30), "rChest" to d(-4), "rHead" to d(-6),
        "rArmR" to d(-150, 0, -10), "rForeR" to d(-20),
        "rArmL" to d(-30, 0, 10), "rForeL" to d(-20))

    private val knightStomp = key(at(0, -0.02, 0.18),
        "body" to d(12), "neck" to d(22), "head" to d(-14), "tail" to d(18),
        "flU" to d(-34), "flL" to d(4), "frU" to d(-22), "frL" to d(10),
        "blU" to d(-6), "blL" to d(-8), "brU" to d(-4), "brL" to d(-6),
        "rPelvis" to d(-4), "rChest" to d(16), "rHead" to d(-8),
        "rArmR" to d(-40, 0, 6), "rForeR" to d(40),
        "rArmL" to d(-10, 0, 12), "rForeL" to d(-30))

    private val knightBrace = key(at(0, 0.02, -0.04),
        "body" to d(-10), "neck" to d(-14), "head" to d(12),
        "flU" to d(-20), "flL" to d(34),
        "rPelvis" to d(8), "rArmL" to d(-40, 0, -10), "rForeL" to d(-30), "rArmR" to d(-60), "rForeR" to d(-20))

    private val knightCheer = key(at(0, 0.05, -0.04),
        "body" to d(-26), "neck" to d(-8), "head" to d(16),
        "flU" to d(-50), "flL" to d(90), "frU" to d(-30), "frL" to d(70),
        "blU" to d(22), "blL" to d(-26), "brU" to d(20), "brL" to d(-24),
        "rPelvis" to d(24), "rArmR" to d(-160), "rForeR" to d(-10))

    // ---------------------------------------------------------------- rook: living tower

    private val rookReady = key(at(0, 0, 0), "root" to d(2), "mid" to d(1), "top" to d(1))
    private val rookWindup = key(at(0, 0.0, -0.08), "root" to d(-11), "mid" to d(-6), "top" to d(-5))
    private val rookSlam = key(at(0, 0.0, 0.26), "root" to d(24), "mid" to d(10), "top" to d(8))
    private val rookBrace = key(at(0, 0, -0.03), "root" to d(-5), "mid" to d(-2), "top" to d(-2))
    private val rookCheer = key(at(0, 0.08, 0), "root" to d(-6), "mid" to d(-3), "top" to d(-3))

    // ---------------------------------------------------------------- shared

    private val recoil = key(at(0, 0, -0.05),
        "root" to d(-6), "spine" to d(-14), "chest" to d(-8), "head" to d(-16),
        "armL" to d(-30, 0, 20), "armR" to d(-20, 0, -20), "body" to d(-12), "neck" to d(-20),
        "rChest" to d(-20), "mid" to d(-6), "top" to d(-8))

    fun ready(type: Int) = when (type) {
        Piece.PAWN -> pawnReady
        Piece.KING -> kingReady
        Piece.BISHOP -> bishopReady
        Piece.QUEEN -> queenReady
        Piece.KNIGHT -> knightReady
        else -> rookReady
    }

    fun windup(type: Int) = when (type) {
        Piece.PAWN -> pawnWindup
        Piece.KING -> kingWindup
        Piece.BISHOP -> bishopWindup
        Piece.QUEEN -> queenWindup
        Piece.KNIGHT -> knightRear
        else -> rookWindup
    }

    fun strike(type: Int) = when (type) {
        Piece.PAWN -> pawnThrust
        Piece.KING -> kingCleave
        Piece.BISHOP -> bishopSlam
        Piece.QUEEN -> queenCast
        Piece.KNIGHT -> knightStomp
        else -> rookSlam
    }

    fun brace(type: Int) = when (type) {
        Piece.PAWN -> pawnBrace
        Piece.KING -> kingBrace
        Piece.BISHOP -> bishopBrace
        Piece.QUEEN -> queenBrace
        Piece.KNIGHT -> knightBrace
        else -> rookBrace
    }

    fun cheer(type: Int) = when (type) {
        Piece.PAWN -> pawnCheer
        Piece.KING -> kingCheer
        Piece.BISHOP -> bishopCheer
        Piece.QUEEN -> queenCheer
        Piece.KNIGHT -> knightCheer
        else -> rookCheer
    }

    fun recoil() = recoil
}
