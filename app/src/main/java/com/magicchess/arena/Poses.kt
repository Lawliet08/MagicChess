package com.magicchess.arena

import com.magicchess.engine.Piece

/** What strikes the defender in a blow. */
enum class Contact { WEAPON, SHIELD, HOOVES, BODY }

/** One attack: the wind-up, the blow, and where it lands. */
class Blow(
    val name: String,
    val windup: Key,
    val strike: Key,
    /** Seconds to wind up and to swing. */
    val windT: Float,
    val swingT: Float,
    /** How far apart the two fighters' centres stand for this blow to land on a defender of radius 0.2. */
    val reach: Float,
    /** Where it lands on the defender, as a fraction of the defender's body height. */
    val height: Float,
    /** Knock-back and shake; how hard a killing blow throws the pieces. */
    val power: Float,
    /** Whether this blow can end the fight; the others only drive the defender back. */
    val kills: Boolean = true,
    /** Hooves or the tower's weight coming down: a thud and dust from the floor. */
    val stomp: Boolean = false,
    val contact: Contact = Contact.WEAPON,
)

/**
 * Hand-authored key poses (degrees). Conventions: rx > 0 bends a spine forward and swings a hanging arm
 * back; ry > 0 turns toward the figure's left (+X); rz > 0 lifts the left arm outward. Weapons held in a
 * fist turn with the sum of the arm chain's rx, so the wrist angle is chosen to aim them.
 */
object Poses {
    /** Wrist angle that points a held weapon at [total] degrees, given every rx above it (spine, chest, arm...). */
    private fun wrist(total: Float, vararg chain: Float) = total - chain.sum()

    // ---------------------------------------------------------------- pawn: spear (right) and round shield (left)

    private val pawnReady = key(at(0, -0.012, 0),
        "spine" to d(4), "chest" to d(2),
        "armR" to d(-8), "foreR" to d(-20), "handR" to d(48),
        "armL" to d(-18, 0, -6), "foreL" to d(-22),
        "thighL" to d(-16), "shinL" to d(22), "footL" to d(-6),
        "thighR" to d(8), "shinR" to d(12), "footR" to d(-20))

    /** Shield up across the body, spear levelled at the enemy. */
    private val pawnGuard = key(at(0, -0.025, 0),
        "spine" to d(8), "chest" to d(2), "head" to d(-8),
        "armR" to d(10, 0, -4), "foreR" to d(-20), "handR" to d(wrist(80f, 8f, 2f, 10f, -20f)),
        "armL" to d(-40, -25, 0), "foreL" to d(10), "handL" to d(30),
        "thighL" to d(-26), "shinL" to d(32), "footL" to d(-6),
        "thighR" to d(14), "shinR" to d(16), "footR" to d(-30))

    private val pawnWindup = key(at(0, -0.03, -0.06),
        "spine" to d(-6, -16), "chest" to d(0, -10), "head" to d(4, 20),
        "armR" to d(22, 0, 8), "foreR" to d(-70), "handR" to d(wrist(86f, -6f, 22f, -70f)),
        "armL" to d(-38, 0, -10), "foreL" to d(-42),
        "thighL" to d(-28), "shinL" to d(34), "footL" to d(-6),
        "thighR" to d(16), "shinR" to d(18), "footR" to d(-34))

    private val pawnThrust = key(at(0, -0.045, 0.17),
        "spine" to d(14, 8), "chest" to d(6, 4), "head" to d(-10, -12),
        "armR" to d(-38, 0, 4), "foreR" to d(-22), "handR" to d(wrist(86f, 14f, 6f, -38f, -22f)),
        "armL" to d(-18, 0, 14), "foreL" to d(-30),
        "thighL" to d(-52), "shinL" to d(58), "footL" to d(-6),
        "thighR" to d(26), "shinR" to d(12), "footR" to d(-38))

    private val pawnBashWind = key(at(0, -0.03, -0.05),
        "spine" to d(-2, -22), "chest" to d(0, -10), "head" to d(0, 28),
        "armL" to d(-20, -15, 0), "foreL" to d(-40), "handL" to d(60),
        "armR" to d(14), "foreR" to d(-30), "handR" to d(60),
        "thighL" to d(-24), "shinL" to d(32), "footL" to d(-6),
        "thighR" to d(14), "shinR" to d(18), "footR" to d(-28))

    private val pawnBash = key(at(0, -0.04, 0.16),
        "spine" to d(14, 18), "chest" to d(4, 10), "head" to d(-10, -26),
        "armL" to d(-78, -30, 0), "foreL" to d(18), "handL" to d(60),
        "armR" to d(20), "foreR" to d(-30), "handR" to d(55),
        "thighL" to d(-50), "shinL" to d(54), "footL" to d(-6),
        "thighR" to d(28), "shinR" to d(10), "footR" to d(-38))

    private val pawnBlock = key(at(0, -0.035, -0.02),
        "spine" to d(10), "chest" to d(4), "head" to d(-4),
        "armL" to d(-68, -30, 0), "foreL" to d(16), "handL" to d(52),
        "armR" to d(12), "foreR" to d(-30), "handR" to d(70),
        "thighL" to d(-30), "shinL" to d(38), "footL" to d(-6),
        "thighR" to d(18), "shinR" to d(14), "footR" to d(-32))

    private val pawnCheer = key(at(0, 0, 0),
        "spine" to d(-6), "head" to d(-18),
        "armR" to d(-150, 0, 12), "foreR" to d(-14), "handR" to d(10),
        "armL" to d(-30, 0, 20), "foreL" to d(-30))

    private val pawnBlows = listOf(
        Blow("thrust", pawnWindup, pawnThrust, 0.36f, 0.12f, 1.14f, 0.55f, 1f),
        Blow("bash", pawnBashWind, pawnBash, 0.3f, 0.12f, 0.75f, 0.5f, 0.8f, kills = false, contact = Contact.SHIELD),
    )

    // ---------------------------------------------------------------- king: two-handed greatsword

    private val kingReady = key(at(0, -0.015, 0),
        "spine" to d(3), "head" to d(4),
        "armR" to d(-25), "foreR" to d(-20), "handR" to d(wrist(-110f, -25f, -20f)),
        "armL" to d(-25), "foreL" to d(-20), "handL" to d(-20),
        "thighL" to d(-12), "shinL" to d(18), "footL" to d(-6), "thighR" to d(8), "shinR" to d(10), "footR" to d(-18))

    private val kingGuard = key(at(0, -0.03, 0),
        "spine" to d(6), "head" to d(-2),
        "armR" to d(-30), "foreR" to d(-28), "handR" to d(wrist(-120f, 6f, -30f, -28f)),
        "armL" to d(-30), "foreL" to d(-28), "handL" to d(-40),
        "thighL" to d(-22), "shinL" to d(28), "footL" to d(-6), "thighR" to d(14), "shinR" to d(14), "footR" to d(-28))

    private val kingWindup = key(at(0, -0.02, -0.05),
        "spine" to d(-12, -6), "chest" to d(-6), "head" to d(8),
        "armR" to d(-128), "foreR" to d(-30), "handR" to d(wrist(-228f, -128f, -30f)),
        "armL" to d(-128), "foreL" to d(-30), "handL" to d(-60),
        "thighL" to d(-22), "shinL" to d(28), "footL" to d(-6), "thighR" to d(12), "shinR" to d(12), "footR" to d(-24))

    private val kingCleave = key(at(0, -0.06, 0.14),
        "spine" to d(22, 6), "chest" to d(8), "head" to d(-16),
        "armR" to d(-48), "foreR" to d(-8), "handR" to d(wrist(-62f, 22f, 8f, -48f, -8f)),
        "armL" to d(-48), "foreL" to d(-8), "handL" to d(6),
        "thighL" to d(-50), "shinL" to d(56), "footL" to d(-6), "thighR" to d(28), "shinR" to d(12), "footR" to d(-40))

    private val kingSweepWind = key(at(0, -0.03, -0.04),
        "spine" to d(-4, -26), "chest" to d(-2, -18), "head" to d(4, 34),
        "armR" to d(-112, 0, -16), "foreR" to d(-36), "handR" to d(wrist(-210f, -4f, -2f, -112f, -36f)),
        "armL" to d(-112, 0, -16), "foreL" to d(-36), "handL" to d(-50),
        "thighL" to d(-20), "shinL" to d(26), "footL" to d(-6), "thighR" to d(14), "shinR" to d(16), "footR" to d(-26))

    private val kingSweep = key(at(0, -0.06, 0.12),
        "spine" to d(14, 8), "chest" to d(6, 4), "head" to d(-12, -14),
        "armR" to d(-60, 0, 4), "foreR" to d(-10), "handR" to d(wrist(-86f, 14f, 6f, -60f, -10f)),
        "armL" to d(-60, 0, 4), "foreL" to d(-10), "handL" to d(-10),
        "thighL" to d(-46), "shinL" to d(52), "footL" to d(-6), "thighR" to d(26), "shinR" to d(12), "footR" to d(-38))

    private val kingBlock = key(at(0, -0.02, -0.03),
        "spine" to d(-6), "head" to d(8),
        "armR" to d(-62), "foreR" to d(-22), "handR" to d(wrist(-190f, -6f, -62f, -22f)),
        "armL" to d(-62), "foreL" to d(-22), "handL" to d(-100),
        "thighL" to d(-10), "shinL" to d(16), "thighR" to d(12), "shinR" to d(12), "footR" to d(-24))

    private val kingCheer = key(at(0, 0, 0),
        "spine" to d(-8), "head" to d(-22),
        "armR" to d(-160, 0, -8), "foreR" to d(-12), "handR" to d(wrist(-180f, -8f, -160f, -12f)),
        "armL" to d(-150, 0, 14), "foreL" to d(-20), "handL" to d(-20))

    val kingKneel = key(at(0, -0.24, 0.02),
        "pelvis" to d(8), "spine" to d(22), "chest" to d(10), "head" to d(28),
        "armR" to d(-16), "foreR" to d(-24), "handR" to d(40),
        "armL" to d(-10, 0, 10), "foreL" to d(-30), "handL" to d(20),
        "thighL" to d(-88), "shinL" to d(96), "footL" to d(-8),
        "thighR" to d(-24), "shinR" to d(108), "footR" to d(-50))

    private val kingBlows = listOf(
        Blow("cleave", kingWindup, kingCleave, 0.45f, 0.15f, 1.12f, 0.6f, 1.35f),
        Blow("sweep", kingSweepWind, kingSweep, 0.42f, 0.16f, 1.15f, 0.5f, 1.25f),
    )

    // ---------------------------------------------------------------- bishop: crozier (left) and book (right)

    private val bishopReady = key(at(0, -0.01, 0),
        "spine" to d(3), "head" to d(4),
        "armL" to d(-16, 0, 4), "foreL" to d(-12),
        "thighL" to d(-8), "shinL" to d(12), "thighR" to d(6), "shinR" to d(8))

    private val bishopGuard = key(at(0, -0.02, 0),
        "spine" to d(6, -8), "chest" to d(2, -4), "head" to d(-4, 10),
        "armL" to d(-46, -6, 4), "foreL" to d(-26), "handL" to d(wrist(28f, 6f, 2f, -46f, -26f)),
        "armR" to d(-10), "foreR" to d(-8),
        "thighL" to d(-14), "shinL" to d(18), "thighR" to d(10), "shinR" to d(10))

    private val bishopWindup = key(at(0, 0.0, -0.04),
        "spine" to d(-10, 12), "chest" to d(-6, 8), "head" to d(-8, -14),
        "armL" to d(-160, 0, 14), "foreL" to d(-16), "handL" to d(wrist(-28f, -10f, -6f, -160f, -16f)),
        "armR" to d(-24, 0, -4), "foreR" to d(-12),
        "thighL" to d(-14), "shinL" to d(16), "thighR" to d(10), "shinR" to d(8))

    private val bishopSmash = key(at(0, -0.05, 0.1),
        "spine" to d(18, -8), "chest" to d(8, -4), "head" to d(-10, 10),
        "armL" to d(-82, -10, 4), "foreL" to d(-6), "handL" to d(wrist(100f, 18f, 8f, -82f, -6f)),
        "armR" to d(-16), "foreR" to d(-14),
        "thighL" to d(-32), "shinL" to d(38), "thighR" to d(18), "shinR" to d(12))

    private val bishopJabWind = key(at(0, -0.02, -0.05),
        "spine" to d(-4, 18), "chest" to d(-2, 8), "head" to d(0, -22),
        "armL" to d(10, 0, 8), "foreL" to d(-60), "handL" to d(wrist(82f, -4f, -2f, 10f, -60f)),
        "armR" to d(-20), "foreR" to d(-10),
        "thighL" to d(-14), "shinL" to d(18), "thighR" to d(10), "shinR" to d(10))

    private val bishopJab = key(at(0, -0.04, 0.14),
        "spine" to d(14, -6), "chest" to d(6, -3), "head" to d(-10, 8),
        "armL" to d(-78, -6, 0), "foreL" to d(-4), "handL" to d(wrist(90f, 14f, 6f, -78f, -4f)),
        "armR" to d(-14), "foreR" to d(-12),
        "thighL" to d(-34), "shinL" to d(40), "thighR" to d(20), "shinR" to d(12))

    /** The heavy book raised like a shield. */
    private val bishopBlock = key(at(0, -0.01, -0.04),
        "spine" to d(-6), "chest" to d(-2), "head" to d(6),
        "armR" to d(-62, 10, 0), "foreR" to d(-36), "handR" to d(wrist(-6f, -6f, -2f, -62f, -36f)),
        "armL" to d(-30, 0, 10), "foreL" to d(-20), "handL" to d(wrist(10f, -6f, -2f, -30f, -20f)),
        "thighL" to d(-10), "shinL" to d(14), "thighR" to d(12), "shinR" to d(12))

    private val bishopCheer = key(at(0, 0, 0),
        "spine" to d(-8), "head" to d(-20),
        "armL" to d(-160, 0, 10), "foreL" to d(-6), "handL" to d(wrist(-6f, -8f, -160f, -6f)),
        "armR" to d(-40), "foreR" to d(-20))

    private val bishopBlows = listOf(
        Blow("smash", bishopWindup, bishopSmash, 0.45f, 0.15f, 1.15f, 0.62f, 1.15f),
        Blow("jab", bishopJabWind, bishopJab, 0.32f, 0.12f, 1.3f, 0.55f, 0.85f, kills = false),
    )

    // ---------------------------------------------------------------- queen: arming sword (right)

    private val queenReady = key(at(0, 0, 0),
        "spine" to d(-2), "head" to d(-4),
        "armR" to d(-18, 0, -4), "foreR" to d(-26), "handR" to d(wrist(-100f, -2f, -18f, -26f)),
        "armL" to d(-24, 0, 12), "foreL" to d(-24), "handL" to d(-10))

    private val queenGuard = key(at(0, -0.01, 0),
        "spine" to d(4, -10), "chest" to d(2, -4), "head" to d(-4, 12),
        "armR" to d(-36, 0, -6), "foreR" to d(-30), "handR" to d(wrist(-115f, 4f, 2f, -36f, -30f)),
        "armL" to d(8, 0, 30), "foreL" to d(-40), "handL" to d(-10),
        "thighL" to d(-8), "shinL" to d(12), "thighR" to d(-14), "shinR" to d(16))

    private val queenSlashWind = key(at(0, 0.02, -0.04),
        "spine" to d(-8, -18), "chest" to d(-4, -10), "head" to d(6, 24),
        "armR" to d(-150, 0, -20), "foreR" to d(-40), "handR" to d(wrist(-215f, -8f, -4f, -150f, -40f)),
        "armL" to d(-50, 0, 22), "foreL" to d(-30), "handL" to d(-20),
        "thighL" to d(-10), "shinL" to d(12), "thighR" to d(8), "shinR" to d(6))

    private val queenSlash = key(at(0, -0.03, 0.12),
        "spine" to d(14, 8), "chest" to d(6, 4), "head" to d(-10, -12),
        "armR" to d(-76, 8, 10), "foreR" to d(-14), "handR" to d(wrist(-78f, 14f, 6f, -76f, -14f)),
        "armL" to d(22, 0, 32), "foreL" to d(-30), "handL" to d(-10),
        "thighL" to d(10), "shinL" to d(8), "thighR" to d(-34), "shinR" to d(38))

    private val queenLungeWind = key(at(0, -0.02, -0.06),
        "spine" to d(-4, -24), "chest" to d(-2, -10), "head" to d(2, 30),
        "armR" to d(26, 0, -10), "foreR" to d(-40), "handR" to d(wrist(-90f, -4f, -2f, 26f, -40f)),
        "armL" to d(-60, 0, 12), "foreL" to d(-20), "handL" to d(-20),
        "thighL" to d(-10), "shinL" to d(14), "thighR" to d(8), "shinR" to d(10))

    private val queenLunge = key(at(0, -0.06, 0.22),
        "spine" to d(16, 8), "chest" to d(6, 6), "head" to d(-14, -12),
        "armR" to d(-66, 8, 0), "foreR" to d(0), "handR" to d(wrist(-80f, 16f, 6f, -66f, 0f)),
        "armL" to d(36, 0, 36), "foreL" to d(-20), "handL" to d(-10),
        "thighL" to d(24), "shinL" to d(10), "thighR" to d(-46), "shinR" to d(50))

    private val queenBlock = key(at(0, 0.0, -0.04),
        "spine" to d(-8, -6), "chest" to d(-2), "head" to d(6, 6),
        "armR" to d(-78, 14, 0), "foreR" to d(-50), "handR" to d(wrist(-170f, -8f, -2f, -78f, -50f)),
        "armL" to d(-30, 0, 30), "foreL" to d(-40), "handL" to d(-20),
        "thighL" to d(-8), "shinL" to d(10), "thighR" to d(10), "shinR" to d(8))

    private val queenCheer = key(at(0, 0.04, 0),
        "spine" to d(-10), "head" to d(-20),
        "armR" to d(-168, 0, -10), "foreR" to d(-10), "handR" to d(wrist(-182f, -10f, -168f, -10f)),
        "armL" to d(-40, 0, 50), "foreL" to d(-30), "handL" to d(-20))

    private val queenBlows = listOf(
        Blow("slash", queenSlashWind, queenSlash, 0.36f, 0.13f, 0.95f, 0.62f, 1.2f),
        Blow("lunge", queenLungeWind, queenLunge, 0.34f, 0.11f, 1.22f, 0.55f, 1.1f),
    )

    // ---------------------------------------------------------------- knight: horse and rider

    private val knightReady = key(at(0, 0, 0),
        "body" to d(-4), "neck" to d(-10), "head" to d(8),
        "flU" to d(-14), "flL" to d(26),
        "rPelvis" to d(4), "rArmR" to d(-30), "rForeR" to d(-10))

    private val knightGuard = key(at(0, 0, 0),
        "body" to d(-5), "neck" to d(-12), "head" to d(10),
        "flU" to d(-10), "flL" to d(16),
        "rPelvis" to d(4), "rChest" to d(4),
        "rArmR" to d(-40, 0, -8), "rForeR" to d(-10),
        "rArmL" to d(-30, -40, 0), "rForeL" to d(-10))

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

    private val knightChopWind = key(at(0, 0.02, -0.03),
        "body" to d(-8), "neck" to d(-10), "head" to d(10), "tail" to d(-10),
        "flU" to d(-16), "flL" to d(30),
        "rPelvis" to d(-6), "rChest" to d(-8, -10), "rHead" to d(4, 10),
        "rArmR" to d(-150, 0, -12), "rForeR" to d(-20),
        "rArmL" to d(-36, -50, 0), "rForeL" to d(-10))

    private val knightChop = key(at(0, -0.02, 0.12),
        "body" to d(8), "neck" to d(18), "head" to d(-10), "tail" to d(14),
        "flU" to d(-26), "flL" to d(8), "frU" to d(-18), "frL" to d(6),
        "blU" to d(-6), "blL" to d(-6), "brU" to d(-4), "brL" to d(-4),
        "rPelvis" to d(14), "rChest" to d(18, -4), "rHead" to d(-14, 6),
        "rArmR" to d(-46, 0, -8), "rForeR" to d(92),
        "rArmL" to d(-20, -30, 0), "rForeL" to d(-10))

    /** The rider covers himself with the kite shield while the horse shies. */
    private val knightBlock = key(at(0, 0.02, -0.05),
        "body" to d(-12), "neck" to d(-18), "head" to d(14), "tail" to d(-14),
        "flU" to d(-30), "flL" to d(50),
        "rPelvis" to d(6), "rChest" to d(-8), "rHead" to d(6),
        "rArmL" to d(-52, -72, 0), "rForeL" to d(-20),
        "rArmR" to d(-20, 0, -10), "rForeR" to d(10))

    private val knightCheer = key(at(0, 0.05, -0.04),
        "body" to d(-26), "neck" to d(-8), "head" to d(16),
        "flU" to d(-50), "flL" to d(90), "frU" to d(-30), "frL" to d(70),
        "blU" to d(22), "blL" to d(-26), "brU" to d(20), "brL" to d(-24),
        "rPelvis" to d(24), "rArmR" to d(-160), "rForeR" to d(-10))

    private val knightBlows = listOf(
        Blow("hooves", knightRear, knightStomp, 0.4f, 0.16f, 0.93f, 0.6f, 1.25f, stomp = true, contact = Contact.HOOVES),
        Blow("chop", knightChopWind, knightChop, 0.4f, 0.14f, 0.9f, 0.62f, 1.15f),
    )

    // ---------------------------------------------------------------- rook: living tower

    private val rookReady = key(at(0, 0, 0), "root" to d(2), "mid" to d(1), "top" to d(1))
    private val rookGuard = key(at(0, -0.01, 0), "root" to d(4), "mid" to d(2), "top" to d(2))
    private val rookWindup = key(at(0, 0.0, -0.08), "root" to d(-11), "mid" to d(-6), "top" to d(-5))
    private val rookSlam = key(at(0, 0.0, 0.26), "root" to d(24), "mid" to d(10), "top" to d(8))
    private val rookBlock = key(at(0, 0, -0.03), "root" to d(-5), "mid" to d(-2), "top" to d(-2))
    private val rookCheer = key(at(0, 0.08, 0), "root" to d(-6), "mid" to d(-3), "top" to d(-3))

    private val rookBlows = listOf(
        Blow("slam", rookWindup, rookSlam, 0.38f, 0.14f, 1.0f, 0.62f, 1.4f, stomp = true, contact = Contact.BODY),
    )

    // ---------------------------------------------------------------- shared

    private val recoil = key(at(0, 0, -0.05),
        "root" to d(-6), "spine" to d(-14), "chest" to d(-8), "head" to d(-16),
        "armL" to d(-30, 0, 20), "armR" to d(-20, 0, -20), "body" to d(-12), "neck" to d(-20),
        "rChest" to d(-20), "mid" to d(-6), "top" to d(-8))

    /** Leaning away from a blow. */
    private val evade = key(at(0.05, -0.02, -0.1),
        "root" to d(-6, 0, 4), "spine" to d(-12, 14), "chest" to d(-6, 6), "head" to d(-6, -12),
        "armL" to d(-26, 0, 22), "armR" to d(-18, 0, -22),
        "thighL" to d(-6), "shinL" to d(10), "thighR" to d(14), "shinR" to d(18),
        "body" to d(-10), "neck" to d(-16), "rChest" to d(-14, 10), "mid" to d(-5), "top" to d(-6))

    fun ready(type: Int) = when (type) {
        Piece.PAWN -> pawnReady
        Piece.KING -> kingReady
        Piece.BISHOP -> bishopReady
        Piece.QUEEN -> queenReady
        Piece.KNIGHT -> knightReady
        else -> rookReady
    }

    fun guard(type: Int) = when (type) {
        Piece.PAWN -> pawnGuard
        Piece.KING -> kingGuard
        Piece.BISHOP -> bishopGuard
        Piece.QUEEN -> queenGuard
        Piece.KNIGHT -> knightGuard
        else -> rookGuard
    }

    fun block(type: Int) = when (type) {
        Piece.PAWN -> pawnBlock
        Piece.KING -> kingBlock
        Piece.BISHOP -> bishopBlock
        Piece.QUEEN -> queenBlock
        Piece.KNIGHT -> knightBlock
        else -> rookBlock
    }

    fun blows(type: Int) = when (type) {
        Piece.PAWN -> pawnBlows
        Piece.KING -> kingBlows
        Piece.BISHOP -> bishopBlows
        Piece.QUEEN -> queenBlows
        Piece.KNIGHT -> knightBlows
        else -> rookBlows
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
    fun evade() = evade

    /** Every pose of a piece by name, for the desktop preview's pose sheets. */
    fun catalog(type: Int): List<Pair<String, Key>> = buildList {
        add("ready" to ready(type))
        add("guard" to guard(type))
        add("block" to block(type))
        for (b in blows(type)) { add("${b.name} wind" to b.windup); add(b.name to b.strike) }
        add("cheer" to cheer(type))
        add("evade" to evade)
    }
}
