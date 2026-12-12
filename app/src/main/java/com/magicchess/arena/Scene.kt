package com.magicchess.arena

import android.opengl.GLES30
import com.magicchess.engine.Move
import com.magicchess.engine.Piece
import com.magicchess.engine.Position
import com.magicchess.engine.Square
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

enum class Sfx { MOVE, STOMP, SWING, SHATTER, BOLT, CHECK, VICTORY, SELECT, TRANSFORM }

interface SceneListener {
    fun onSound(s: Sfx) {}
    /** A statue has just been destroyed. */
    fun onImpact(attackerType: Int, victimType: Int) {}
}

/** A living chess statue. Model space faces +Z; yaw rotates it on the board. */
class Statue(var type: Int, val color: Int, var x: Float, var z: Float) {
    val homeYaw = if (color == Piece.WHITE) PI.toFloat() else 0f
    var y = 0f
    var yaw = homeYaw
    var lean = 0f
    var arm = 0f
    var scale = 1f
    var glow = 0f
    var lift = 0f
    val seed = Random.nextFloat() * 40f
}

// ---------------------------------------------------------------------- animation primitives

abstract class Anim {
    /** Advances the animation; returns true when finished. */
    abstract fun step(dt: Float): Boolean
}

class Tween(
    var dur: Float,
    private val onStart: (Tween) -> Unit = {},
    private val fn: (Float) -> Unit = {},
    private val onEnd: () -> Unit = {},
) : Anim() {
    private var started = false
    private var elapsed = 0f
    override fun step(dt: Float): Boolean {
        if (!started) { started = true; onStart(this) }
        elapsed += dt
        val t = if (dur <= 0f) 1f else min(1f, elapsed / dur)
        fn(t)
        if (t >= 1f) { onEnd(); return true }
        return false
    }
}

class Seq(private val items: List<Anim>) : Anim() {
    private var i = 0
    override fun step(dt: Float): Boolean {
        var d = dt
        while (i < items.size) {
            if (items[i].step(d)) { i++; d = 0f } else return false
        }
        return true
    }
}

class Par(private val items: List<Anim>) : Anim() {
    private val done = BooleanArray(items.size)
    override fun step(dt: Float): Boolean {
        var all = true
        for (k in items.indices) {
            if (!done[k]) done[k] = items[k].step(dt)
            if (!done[k]) all = false
        }
        return all
    }
}

fun call(f: () -> Unit) = Tween(0f, onStart = { f() })
fun wait(s: Float) = Tween(s)

private fun smooth(t: Float) = t * t * (3 - 2 * t)
private fun easeIn(t: Float) = t * t * t
private fun easeOut(t: Float) = 1 - (1 - t) * (1 - t)
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

// ---------------------------------------------------------------------- scene

class Scene(var listener: SceneListener) {

    private class Particle(
        var x: Float, var y: Float, var z: Float,
        var vx: Float, var vy: Float, var vz: Float,
        var life: Float, val maxLife: Float,
        val r: Float, val g: Float, val b: Float, val a: Float,
        var size: Float, val grow: Float, val gravity: Float, val drag: Float, val additive: Boolean,
    )

    private class Debris(
        var x: Float, var y: Float, var z: Float,
        var vx: Float, var vy: Float, var vz: Float,
        var rx: Float, var ry: Float, val wx: Float, val wy: Float,
        val size: Float, val color: Int, val shard: Boolean, var life: Float, var resting: Boolean = false,
    )

    private class Candle(val x: Float, val y: Float, val z: Float, val phase: Float)

    companion object {
        private const val DEFAULT_PITCH = 0.8f
        private const val STATUE_SCALE = 1.18f
        private val FOG = floatArrayOf(0.035f, 0.028f, 0.06f)
        private val WHITE_STONE = floatArrayOf(0.97f, 0.93f, 0.85f)
        private val WHITE_VEIN = floatArrayOf(0.55f, 0.5f, 0.46f)
        private val WHITE_TRIM = floatArrayOf(1.0f, 0.76f, 0.3f)
        private val BLACK_STONE = floatArrayOf(0.2f, 0.18f, 0.26f)
        private val BLACK_VEIN = floatArrayOf(0.5f, 0.42f, 0.62f)
        private val BLACK_TRIM = floatArrayOf(0.8f, 0.82f, 0.92f)
        private val GOLD_GLOW = floatArrayOf(1f, 0.78f, 0.35f)
        private val RED_GLOW = floatArrayOf(1f, 0.15f, 0.1f)
    }

    // ---- GL resources
    private var lit: Program? = null
    private lateinit var decalProg: Program
    private lateinit var particleProg: Program
    private val models = HashMap<Int, ModelGeom>()
    private val modelMeshes = HashMap<Int, List<Mesh>>()
    private lateinit var boardMesh: Mesh
    private lateinit var cubeMesh: Mesh
    private lateinit var shardMesh: Mesh
    private lateinit var candleMesh: Mesh
    private var quadVbo = 0
    private var particleVbo = 0
    private val maxParticles = 4000
    private val particleData = floatBuffer(maxParticles * 8)

    // ---- state
    private val statues = arrayOfNulls<Statue>(64)
    private val doomed = ArrayList<Statue>()
    private val anims = ArrayList<Anim>()
    private val particles = ArrayList<Particle>()
    private val debris = ArrayList<Debris>()
    private val candles = ArrayList<Candle>()
    private val motes = ArrayList<Particle>()
    private var time = 0f

    var selected = -1
    var targets: List<Int> = emptyList()
    var captureTargets: Set<Int> = emptySet()
    var lastFrom = -1
    var lastTo = -1
    var checkSq = -1

    // ---- camera
    private var width = 1
    private var height = 1
    var camYaw = 0f
    private var camYawTarget = 0f
    var camPitch = DEFAULT_PITCH
    private var pitchOffset = 0f
    var zoom = 1f
    private var focusX = 0f
    private var focusZ = 0f
    private var battleX = 0f
    private var battleZ = 0f
    private var battleZoom = 1f
    private var battleActive = false
    private var battleTargetZoom = 0.5f
    private var shake = 0f
    private var vp = M4.identity()
    private var proj = M4.identity()
    private val eye = FloatArray(3)

    val busy get() = anims.isNotEmpty()

    init {
        val rnd = Random(11)
        for (i in 0 until 12) {
            val ang = (i / 12f) * 2 * PI.toFloat() + rnd.nextFloat() * 0.3f
            val r = 9.5f + rnd.nextFloat() * 3f
            candles.add(Candle(cos(ang) * r, 4.5f + rnd.nextFloat() * 3f, sin(ang) * r, rnd.nextFloat() * 6.28f))
        }
        for (i in 0 until 60) {
            val l = 4f + rnd.nextFloat() * 6f
            motes.add(Particle((rnd.nextFloat() - 0.5f) * 14f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 14f,
                0f, 0.15f + rnd.nextFloat() * 0.2f, 0f, rnd.nextFloat() * l, l, 1f, 0.8f, 0.45f, 0.5f,
                0.05f + rnd.nextFloat() * 0.05f, 0f, 0f, 0f, true))
        }
    }

    // ------------------------------------------------------------------ GL lifecycle

    fun initGl() {
        lit = Program(Shaders.LIT_VS, Shaders.LIT_FS)
        decalProg = Program(Shaders.DECAL_VS, Shaders.DECAL_FS)
        particleProg = Program(Shaders.PARTICLE_VS, Shaders.PARTICLE_FS)
        for (t in Piece.PAWN..Piece.KING) {
            val g = models.getOrPut(t) { StatueModels.build(t) }
            modelMeshes[t] = g.parts.map { Mesh(it.data) }
        }
        boardMesh = Mesh(StatueModels.board())
        cubeMesh = Mesh(StatueModels.debrisCube())
        shardMesh = Mesh(StatueModels.debrisShard())
        candleMesh = Mesh(StatueModels.candle())
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        quadVbo = ids[0]
        particleVbo = ids[1]
        val q = floatBuffer(12)
        q.put(floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 48, q, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxParticles * 32, null, GLES30.GL_DYNAMIC_DRAW)
    }

    fun resize(w: Int, h: Int) {
        width = max(1, w)
        height = max(1, h)
        GLES30.glViewport(0, 0, width, height)
    }

    // ------------------------------------------------------------------ board state

    private fun sqX(sq: Int) = Square.file(sq) - 3.5f
    private fun sqZ(sq: Int) = 3.5f - Square.rank(sq)

    /** Instantly place statues for [board] (new game, undo). */
    fun setBoard(board: IntArray) {
        anims.clear()
        doomed.clear()
        debris.clear()
        battleActive = false
        for (sq in 0 until 64) {
            val p = board[sq]
            statues[sq] = if (p == 0) null else Statue(Piece.type(p), Piece.color(p), sqX(sq), sqZ(sq))
        }
    }

    fun setCameraSide(color: Int) {
        camYawTarget = if (color == Piece.WHITE) 0f else PI.toFloat()
        camYaw = camYawTarget
        camPitch = DEFAULT_PITCH
        zoom = 1f
    }

    fun resetCamera(color: Int) {
        camYawTarget = if (color == Piece.WHITE) 0f else PI.toFloat()
        camPitch = DEFAULT_PITCH
        zoom = 1f
    }

    fun orbit(dYaw: Float, dPitch: Float) {
        camYawTarget += dYaw
        camYaw += dYaw
        camPitch = (camPitch + dPitch).coerceIn(0.35f, 1.45f)
    }

    fun zoomBy(f: Float) {
        zoom = (zoom * f).coerceIn(0.45f, 1.25f)
    }

    // ------------------------------------------------------------------ choreography

    private fun model(s: Statue) = models.getOrPut(s.type) { StatueModels.build(s.type) }

    private fun yawTowards(s: Statue, tx: Float, tz: Float) = atan2(tx - s.x, tz - s.z)

    private fun turn(s: Statue, target: () -> Float): Anim {
        var from = 0f
        var delta = 0f
        return Tween(0.2f, onStart = { tw ->
            from = s.yaw
            val to = target()
            delta = atan2(sin(to - from), cos(to - from))
            tw.dur = 0.05f + abs(delta) / PI.toFloat() * 0.4f
        }, fn = { t -> s.yaw = from + delta * smooth(t) })
    }

    private fun face(s: Statue, tx: Float, tz: Float) = turn(s) { yawTowards(s, tx, tz) }

    private fun walk(s: Statue, jump: Boolean, target: () -> FloatArray): Anim {
        var sx = 0f; var sz = 0f; var tx = 0f; var tz = 0f; var steps = 1
        val heavy = s.type == Piece.ROOK
        return Tween(0.5f, onStart = { tw ->
            sx = s.x; sz = s.z
            val t = target(); tx = t[0]; tz = t[1]
            val d = sqrt((tx - sx) * (tx - sx) + (tz - sz) * (tz - sz))
            steps = max(1, (d * 2.2f).toInt())
            tw.dur = if (jump) 0.75f else (0.25f + d * 0.27f).coerceAtMost(1.7f)
            if (!jump) listener.onSound(Sfx.MOVE)
        }, fn = { t ->
            val e = smooth(t)
            s.x = lerp(sx, tx, e)
            s.z = lerp(sz, tz, e)
            if (jump) {
                s.y = sin(t * PI.toFloat()) * 1.0f
                s.lean = -0.4f * sin(t * PI.toFloat()) + 0.25f * sin(t * 2 * PI.toFloat()) * 0.3f
            } else {
                s.y = if (heavy) 0f else abs(sin(t * PI.toFloat() * steps)) * 0.05f
                s.lean = (if (heavy) 0.05f else 0.1f) * sin(t * PI.toFloat())
                if (Random.nextFloat() < (if (heavy) 0.9f else 0.35f)) dust(s.x, 0.05f, s.z, 1, 0.25f)
            }
        }, onEnd = {
            s.y = 0f; s.lean = 0f
            if (jump) {
                listener.onSound(Sfx.STOMP)
                shake = max(shake, 0.12f)
                dust(s.x, 0.05f, s.z, 18, 0.6f)
            }
        })
    }

    private fun armMatrix(g: ModelGeom, part: PartGeom, angle: Float): FloatArray =
        M4.mul(M4.translate(part.pivot[0], part.pivot[1], part.pivot[2]), M4.rotX(angle), M4.translate(-part.pivot[0], -part.pivot[1], -part.pivot[2]))

    private fun statueMatrix(s: Statue, g: ModelGeom): FloatArray {
        val lp = g.leanPivotZ
        return M4.mul(
            M4.translate(s.x, s.y + s.lift, s.z), M4.rotY(s.yaw),
            M4.translate(0f, 0f, lp), M4.rotX(s.lean), M4.translate(0f, 0f, -lp),
            M4.scale(s.scale * STATUE_SCALE),
        )
    }

    private fun weaponTip(s: Statue): FloatArray {
        val g = model(s)
        var m = statueMatrix(s, g)
        g.parts.firstOrNull { it.isArm }?.let { m = M4.mul(m, armMatrix(g, it, s.arm)) }
        return M4.transform(m, g.tip[0], g.tip[1], g.tip[2])
    }

    private fun brace(v: Statue, a: Statue, dur: Float): Anim {
        var from = 0f; var delta = 0f
        return Tween(dur, onStart = {
            from = v.yaw
            delta = atan2(sin(yawTowards(v, a.x, a.z) - from), cos(yawTowards(v, a.x, a.z) - from))
        }, fn = { t ->
            val e = smooth(t)
            v.yaw = from + delta * e
            v.arm = -0.5f * e
            v.lean = -0.06f * e
            v.glow = 0.25f * e
        })
    }

    private fun melee(a: Statue, v: Statue): Anim {
        val g = model(a)
        val (backLean, hitLean) = when (a.type) {
            Piece.ROOK -> -0.28f to 0.5f
            Piece.KNIGHT -> -0.42f to 0.12f
            else -> -0.12f to 0.2f
        }
        return Seq(listOf(
            Par(listOf(
                Tween(0.38f, fn = { t ->
                    val e = smooth(t)
                    a.arm = g.windup * e
                    a.lean = backLean * e
                }),
                brace(v, a, 0.38f),
            )),
            call { listener.onSound(Sfx.SWING) },
            Tween(0.13f, fn = { t ->
                val e = easeIn(t)
                a.arm = lerp(g.windup, g.strike, e)
                a.lean = lerp(backLean, hitLean, e)
            }),
            call { impact(a, v) },
            wait(0.3f),
            Tween(0.32f, onStart = {}, fn = { t ->
                val e = smooth(t)
                a.arm = lerp(g.strike, 0f, e)
                a.lean = lerp(hitLean, 0f, e)
            }),
        ))
    }

    private fun castBolt(a: Statue, v: Statue): Anim {
        var sx = 0f; var sy = 0f; var sz = 0f
        val tx = v.x; val tz = v.z
        val ty = model(v).height * 0.5f
        val col = if (a.color == Piece.WHITE) floatArrayOf(1f, 0.85f, 0.4f) else floatArrayOf(0.7f, 0.45f, 1f)
        return Seq(listOf(
            Par(listOf(
                Tween(0.42f, fn = { t ->
                    val e = smooth(t)
                    a.arm = 1.3f * e
                    a.lean = -0.05f * e
                    a.glow = 0.8f * e
                }),
                brace(v, a, 0.42f),
            )),
            call { listener.onSound(Sfx.BOLT) },
            Tween(0.42f, onStart = {
                val tip = weaponTip(a); sx = tip[0]; sy = tip[1]; sz = tip[2]
            }, fn = { t ->
                val x = lerp(sx, tx, t)
                val z = lerp(sz, tz, t)
                val y = lerp(sy, ty, t) + sin(t * PI.toFloat()) * 0.35f
                spark(x, y, z, col, 0.55f, 0f, 0.35f)
                repeat(5) {
                    spark(x, y, z, col, 0.09f + Random.nextFloat() * 0.06f, 0.6f, 0.5f)
                }
                spark(x, y, z, floatArrayOf(1f, 1f, 1f), 0.25f, 0f, 0.1f)
            }),
            call { impact(a, v) },
            wait(0.2f),
            Tween(0.35f, fn = { t ->
                val e = smooth(t)
                a.arm = 1.3f * (1 - e)
                a.lean = -0.05f * (1 - e)
                a.glow = 0.8f * (1 - e)
            }),
        ))
    }

    private fun impact(a: Statue?, v: Statue) {
        doomed.remove(v)
        val g = model(v)
        var dx = 0f; var dz = 0f
        if (a != null) {
            dx = v.x - a.x; dz = v.z - a.z
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
            dx /= l; dz /= l
        }
        shatter(v, g.height, dx, dz)
        listener.onSound(Sfx.SHATTER)
        listener.onImpact(a?.type ?: 0, v.type)
    }

    private fun shatter(v: Statue, h: Float, dx: Float, dz: Float) {
        shake = max(shake, 0.35f)
        val n = 44 + (h * 26).toInt()
        repeat(n) {
            val ang = Random.nextFloat() * 2 * PI.toFloat()
            val rr = Random.nextFloat() * 0.25f
            val y = Random.nextFloat() * h * STATUE_SCALE
            val out = 0.6f + Random.nextFloat() * 1.6f
            val push = 1.2f + Random.nextFloat() * 2.4f
            debris.add(Debris(
                v.x + cos(ang) * rr, y, v.z + sin(ang) * rr,
                cos(ang) * out + dx * push, 1.2f + Random.nextFloat() * 3.2f, sin(ang) * out + dz * push,
                Random.nextFloat() * 6f, Random.nextFloat() * 6f,
                (Random.nextFloat() - 0.5f) * 14f, (Random.nextFloat() - 0.5f) * 14f,
                0.06f + Random.nextFloat() * Random.nextFloat() * 0.2f, v.color, Random.nextBoolean(),
                4.5f + Random.nextFloat() * 1.5f,
            ))
        }
        val dustCol = if (v.color == Piece.WHITE) floatArrayOf(0.75f, 0.7f, 0.62f) else floatArrayOf(0.25f, 0.22f, 0.3f)
        repeat(34) {
            val ang = Random.nextFloat() * 2 * PI.toFloat()
            val sp = 0.3f + Random.nextFloat() * 1.1f
            val l = 1.2f + Random.nextFloat() * 1.3f
            particles.add(Particle(v.x, Random.nextFloat() * h * 0.8f, v.z,
                cos(ang) * sp + dx * 0.5f, 0.2f + Random.nextFloat() * 0.6f, sin(ang) * sp + dz * 0.5f,
                l, l, dustCol[0], dustCol[1], dustCol[2], 0.55f, 0.35f + Random.nextFloat() * 0.3f, 0.6f, -0.1f, 1.5f, false))
        }
        val sparkCol = if (v.color == Piece.WHITE) floatArrayOf(1f, 0.75f, 0.3f) else floatArrayOf(0.75f, 0.5f, 1f)
        repeat(40) {
            val ang = Random.nextFloat() * 2 * PI.toFloat()
            val sp = 1.5f + Random.nextFloat() * 4f
            val l = 0.4f + Random.nextFloat() * 0.6f
            particles.add(Particle(v.x, h * 0.55f, v.z,
                cos(ang) * sp, Random.nextFloat() * 4f, sin(ang) * sp,
                l, l, sparkCol[0], sparkCol[1], sparkCol[2], 1f, 0.07f, 0f, -5f, 1f, true))
        }
        // flash
        val l = 0.35f
        particles.add(Particle(v.x, h * 0.5f, v.z, 0f, 0f, 0f, l, l, 1f, 0.9f, 0.7f, 0.9f, 2.4f, 2f, 0f, 0f, true))
    }

    private fun dust(x: Float, y: Float, z: Float, n: Int, speed: Float) {
        repeat(n) {
            val ang = Random.nextFloat() * 2 * PI.toFloat()
            val sp = speed * (0.3f + Random.nextFloat())
            val l = 0.7f + Random.nextFloat() * 0.6f
            particles.add(Particle(x, y, z, cos(ang) * sp, 0.15f + Random.nextFloat() * 0.25f, sin(ang) * sp,
                l, l, 0.55f, 0.5f, 0.45f, 0.35f, 0.18f + Random.nextFloat() * 0.12f, 0.35f, 0f, 2f, false))
        }
    }

    private fun spark(x: Float, y: Float, z: Float, c: FloatArray, size: Float, speed: Float, life: Float) {
        val ang = Random.nextFloat() * 2 * PI.toFloat()
        val up = (Random.nextFloat() - 0.3f) * speed
        particles.add(Particle(x, y, z, cos(ang) * speed, up, sin(ang) * speed, life, life, c[0], c[1], c[2], 1f, size, -size * 0.8f, 0f, 1f, true))
    }

    /** Animate move [m] played from position [before]; [onDone] runs on the GL thread at the end. */
    fun playMove(before: Position, m: Move, onDone: () -> Unit) {
        val a = statues[m.from] ?: Statue(Piece.type(before.board[m.from]), before.side, sqX(m.from), sqZ(m.from))
        val victimSq = when {
            m.isEnPassant -> m.to - 8 * before.side
            m.isCapture -> m.to
            else -> -1
        }
        val victim = if (victimSq >= 0) statues[victimSq] else null
        statues[m.from] = null
        if (victimSq >= 0) statues[victimSq] = null
        statues[m.to] = a
        val tx = sqX(m.to); val tz = sqZ(m.to)
        val jump = a.type == Piece.KNIGHT
        val steps = ArrayList<Anim>()

        if (m.isCastle) {
            val (rf, rt) = when (m.to) { 6 -> 7 to 5; 2 -> 0 to 3; 62 -> 63 to 61; else -> 56 to 59 }
            val rook = statues[rf]
            statues[rf] = null
            statues[rt] = rook
            val par = ArrayList<Anim>()
            par.add(Seq(listOf(face(a, tx, tz), walk(a, false) { floatArrayOf(tx, tz) }, turn(a) { a.homeYaw })))
            if (rook != null) {
                val rx = sqX(rt); val rz = sqZ(rt)
                par.add(Seq(listOf(wait(0.15f), face(rook, rx, rz), walk(rook, false) { floatArrayOf(rx, rz) }, turn(rook) { rook.homeYaw })))
            }
            steps.add(Par(par))
        } else if (victim != null) {
            doomed.add(victim)
            val vx = victim.x; val vz = victim.z
            steps.add(call {
                battleActive = true
                battleX = (a.x + vx) / 2; battleZ = (a.z + vz) / 2; battleTargetZoom = if (model(a).style == AttackStyle.CAST) 0.62f else 0.5f
            })
            steps.add(face(a, vx, vz))
            if (model(a).style == AttackStyle.CAST) {
                steps.add(castBolt(a, victim))
                steps.add(walk(a, false) { floatArrayOf(tx, tz) })
            } else {
                val reach = when (a.type) { Piece.ROOK -> 0.66f; Piece.KNIGHT -> 0.8f; Piece.PAWN -> 0.78f; else -> 0.74f }
                steps.add(walk(a, jump) {
                    var dx = vx - a.x; var dz = vz - a.z
                    val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
                    dx /= l; dz /= l
                    floatArrayOf(vx - dx * reach, vz - dz * reach)
                })
                steps.add(melee(a, victim))
                steps.add(walk(a, false) { floatArrayOf(tx, tz) })
            }
            steps.add(call { battleActive = false })
            steps.add(turn(a) { a.homeYaw })
        } else {
            steps.add(face(a, tx, tz))
            steps.add(walk(a, jump) { floatArrayOf(tx, tz) })
            steps.add(turn(a) { a.homeYaw })
        }
        if (m.promo != 0) steps.add(transform(a, m.promo))
        steps.add(call(onDone))
        anims.add(Seq(steps))
    }

    private fun transform(s: Statue, newType: Int): Anim {
        val col = if (s.color == Piece.WHITE) floatArrayOf(1f, 0.85f, 0.4f) else floatArrayOf(0.7f, 0.5f, 1f)
        return Seq(listOf(
            Tween(0.45f, fn = { t ->
                s.glow = t
                s.scale = 1f - 0.85f * easeIn(t)
                repeat(3) { spark(s.x + (Random.nextFloat() - 0.5f) * 0.6f, Random.nextFloat() * 1.2f, s.z + (Random.nextFloat() - 0.5f) * 0.6f, col, 0.12f, 0.8f, 0.6f) }
            }),
            call {
                s.type = newType
                listener.onSound(Sfx.TRANSFORM)
                repeat(50) { spark(s.x, 0.6f, s.z, col, 0.1f, 3f, 0.8f) }
            },
            Tween(0.45f, fn = { t ->
                s.scale = 0.15f + 0.85f * easeOut(t) + 0.12f * sin(t * PI.toFloat())
                s.glow = 1f - t
            }, onEnd = { s.scale = 1f; s.glow = 0f }),
        ))
    }

    /** Checkmate: the fallen king topples and shatters while the victors raise their weapons. */
    fun playDefeat(kingSq: Int, winner: Int, onDone: () -> Unit) {
        val k = statues[kingSq] ?: run { onDone(); return }
        val col = if (winner == Piece.WHITE) floatArrayOf(1f, 0.8f, 0.35f) else floatArrayOf(0.7f, 0.45f, 1f)
        val cheer = ArrayList<Anim>()
        for (s in statues) {
            if (s == null || s.color != winner) continue
            val delay = Random.nextFloat() * 0.4f
            cheer.add(Seq(listOf(
                wait(delay),
                Tween(0.5f, fn = { t -> s.arm = -1.6f * smooth(t); s.glow = 0.4f * t }),
                Tween(0.9f, fn = { t -> s.y = abs(sin(t * PI.toFloat() * 2)) * 0.18f }),
                Tween(0.5f, fn = { t -> s.arm = -1.6f * (1 - smooth(t)); s.glow = 0.4f * (1 - t) }),
            )))
        }
        anims.add(Seq(listOf(
            call { battleActive = true; battleX = k.x; battleZ = k.z; battleTargetZoom = 0.55f },
            Tween(1.4f, fn = { t ->
                k.glow = 0.6f * t
                k.lean = -1.35f * easeIn(t)
                k.arm = -0.7f * t
                k.x += (Random.nextFloat() - 0.5f) * 0.01f
            }),
            call {
                statues[kingSq] = null
                doomed.remove(k)
                shatter(k, 1.5f, 0f, 0f)
                listener.onSound(Sfx.SHATTER)
                listener.onSound(Sfx.VICTORY)
                battleActive = false
            },
            Par(cheer + listOf(Seq(List(6) { i ->
                Seq(listOf(wait(0.3f), call {
                    val x = (Random.nextFloat() - 0.5f) * 6f
                    val z = (Random.nextFloat() - 0.5f) * 6f
                    val y = 3f + Random.nextFloat() * 1.5f
                    repeat(70) { spark(x, y, z, if (it % 3 == 0) floatArrayOf(1f, 1f, 1f) else col, 0.12f, 3.5f, 1.3f) }
                }))
            }))),
            call(onDone),
        )))
    }

    // ------------------------------------------------------------------ picking

    /** Returns the square under screen point (px, py), or -1. */
    fun pick(px: Float, py: Float): Int {
        val inv = M4.invert(vp) ?: return -1
        val nx = 2f * px / width - 1f
        val ny = 1f - 2f * py / height
        val n = M4.transform(inv, nx, ny, -1f)
        val f = M4.transform(inv, nx, ny, 1f)
        val ox = n[0] / n[3]; val oy = n[1] / n[3]; val oz = n[2] / n[3]
        var dx = f[0] / f[3] - ox; var dy = f[1] / f[3] - oy; var dz = f[2] / f[3] - oz
        val l = sqrt(dx * dx + dy * dy + dz * dz); dx /= l; dy /= l; dz /= l
        // statues first (vertical cylinders)
        var best = -1
        var bestT = Float.MAX_VALUE
        val hl2 = dx * dx + dz * dz
        if (hl2 > 1e-6f) {
            for (sq in 0 until 64) {
                val s = statues[sq] ?: continue
                val h = model(s).height * STATUE_SCALE
                val t = ((s.x - ox) * dx + (s.z - oz) * dz) / hl2
                if (t < 0) continue
                val cx = ox + dx * t - s.x; val cz = oz + dz * t - s.z
                val y = oy + dy * t
                if (cx * cx + cz * cz < 0.3f * 0.3f && y > -0.05f && y < h && t < bestT) { bestT = t; best = sq }
            }
        }
        if (best >= 0) return best
        if (abs(dy) < 1e-6f) return -1
        val t = -oy / dy
        if (t < 0) return -1
        val x = ox + dx * t; val z = oz + dz * t
        val file = (x + 4f).toInt().let { if (x + 4f < 0) -1 else it }
        val rank = (4f - z).toInt().let { if (4f - z < 0) -1 else it }
        if (file !in 0..7 || rank !in 0..7) return -1
        return Square.of(file, rank)
    }

    // ------------------------------------------------------------------ update

    private fun update(dt: Float) {
        time += dt
        val snapshot = ArrayList(anims)
        anims.clear()
        for (a in snapshot) if (!a.step(dt)) anims.add(a)

        // selection lift and glow
        for (sq in 0 until 64) {
            val s = statues[sq] ?: continue
            val targetLift = if (sq == selected) 0.12f else 0f
            s.lift += (targetLift - s.lift) * min(1f, dt * 10f)
        }

        // particles
        val pi = particles.iterator()
        while (pi.hasNext()) {
            val p = pi.next()
            p.life -= dt
            if (p.life <= 0f) { pi.remove(); continue }
            p.vy += p.gravity * dt
            val d = 1f / (1f + p.drag * dt)
            p.vx *= d; p.vy *= d; p.vz *= d
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt
            p.size = max(0.01f, p.size + p.grow * dt)
            if (p.y < 0.01f && abs(p.x) < 4.7f && abs(p.z) < 4.7f) { p.y = 0.01f; p.vy = abs(p.vy) * 0.3f }
        }
        if (particles.size > maxParticles - 400) particles.subList(0, particles.size - (maxParticles - 400)).clear()

        for (m in motes) {
            m.life -= dt
            m.x += sin(time * 0.5f + m.maxLife) * dt * 0.1f
            m.y += m.vy * dt
            if (m.life <= 0f) {
                m.life = m.maxLife
                m.x = (Random.nextFloat() - 0.5f) * 14f; m.z = (Random.nextFloat() - 0.5f) * 14f; m.y = 0f
            }
        }

        // debris physics
        val di = debris.iterator()
        while (di.hasNext()) {
            val d = di.next()
            d.life -= dt
            if (d.life <= 0f) { di.remove(); continue }
            if (!d.resting) {
                d.vy -= 9.8f * dt
                d.x += d.vx * dt; d.y += d.vy * dt; d.z += d.vz * dt
                d.rx += d.wx * dt; d.ry += d.wy * dt
                val floor = if (abs(d.x) < 4.7f && abs(d.z) < 4.7f) 0f else -1.22f
                val r = d.size * 0.45f
                if (d.y < floor + r) {
                    d.y = floor + r
                    if (abs(d.vy) < 0.6f) {
                        d.resting = true
                    } else {
                        d.vy = -d.vy * 0.32f
                        d.vx *= 0.6f; d.vz *= 0.6f
                    }
                }
            } else if (d.life < 1.2f) {
                d.y -= dt * 0.12f
            }
        }

        // camera
        val k = 1f - exp(-dt * 3f)
        val bx = if (battleActive) battleX else 0f
        val bz = if (battleActive) battleZ else 0f
        focusX += (bx - focusX) * k
        focusZ += (bz - focusZ) * k
        battleZoom += ((if (battleActive) battleTargetZoom else 1f) - battleZoom) * k
        pitchOffset += ((if (battleActive) -0.2f else 0f) - pitchOffset) * k
        val dyaw = atan2(sin(camYawTarget - camYaw), cos(camYawTarget - camYaw))
        camYaw += dyaw * (1f - exp(-dt * 2.2f))
        shake *= exp(-dt * 5f)
    }

    // ------------------------------------------------------------------ render

    fun frame(dt: Float) {
        update(min(dt, 0.05f))
        render()
    }

    private fun setupCamera() {
        val aspect = width.toFloat() / height
        val fovY = if (aspect < 1f) 1.0f else 0.72f
        val tanY = tan(fovY / 2)
        val tanX = tanY * aspect
        val pitch = (camPitch + pitchOffset).coerceIn(0.3f, 1.45f)
        // fit the near edge of the board (which is closer to the camera) across the screen width
        val fit = max(4.35f / tanX + 4.0f * cos(pitch), 6.2f / tanY)
        val dist = fit * zoom * battleZoom
        val cp = cos(pitch); val spitch = sin(pitch)
        val sx = (Random.nextFloat() - 0.5f) * shake * 0.25f
        val sy = (Random.nextFloat() - 0.5f) * shake * 0.25f
        eye[0] = focusX + dist * sin(camYaw) * cp + sx
        eye[1] = 0.4f + dist * spitch + sy
        eye[2] = focusZ + dist * cos(camYaw) * cp
        // aim slightly toward the far side so the statues are centred on screen
        val view = M4.lookAt(eye[0], eye[1], eye[2], focusX + sx, 0.4f + sy, focusZ)
        proj = M4.perspective(fovY, aspect, 0.5f, 120f)
        vp = M4.mul(proj, view)
    }

    private fun render() {
        val lit = lit ?: return
        setupCamera()
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(FOG[0], FOG[1], FOG[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)

        lit.use()
        lit.mat4("uVP", vp)
        lit.vec3("uEye", eye)
        lit.vec3("uFogColor", FOG)

        // board and hall
        lit.mat4("uModel", M4.identity())
        lit.vec3("uStoneTint", 1f, 1f, 1f)
        lit.vec3("uVeinColor", 0.62f, 0.6f, 0.58f)
        lit.vec3("uTrimTint", WHITE_TRIM)
        lit.vec3("uGlowColor", 0f, 0f, 0f)
        lit.f("uGlow", 0f)
        lit.f("uSeed", 3f)
        lit.f("uWorldNoise", 1f)
        lit.f("uNoiseScale", 1.1f)
        boardMesh.draw()

        for (c in candles) {
            lit.mat4("uModel", M4.mul(M4.translate(c.x, c.y + sin(time * 0.8f + c.phase) * 0.15f, c.z), M4.scale(1.3f)))
            candleMesh.draw()
        }

        // statues
        lit.f("uWorldNoise", 0f)
        lit.f("uNoiseScale", 3.2f)
        val checkPulse = 0.55f + 0.45f * sin(time * 6f)
        for (sq in 0 until 64) statues[sq]?.let { drawStatue(lit, it, sq) }
        for (s in doomed) drawStatue(lit, s, -1)

        // debris
        for (d in debris) {
            val white = d.color == Piece.WHITE
            lit.vec3("uStoneTint", if (white) WHITE_STONE else BLACK_STONE)
            lit.vec3("uVeinColor", if (white) WHITE_VEIN else BLACK_VEIN)
            lit.f("uGlow", 0f)
            lit.f("uSeed", d.size * 100f)
            lit.mat4("uModel", M4.mul(M4.translate(d.x, d.y, d.z), M4.rotY(d.ry), M4.rotX(d.rx), M4.scale(d.size)))
            if (d.shard) shardMesh.draw() else cubeMesh.draw()
        }

        drawDecals(checkPulse)
        drawParticles()
    }

    private fun drawStatue(lit: Program, s: Statue, sq: Int) {
        val g = model(s)
        val meshes = modelMeshes[s.type] ?: return
        val white = s.color == Piece.WHITE
        lit.vec3("uStoneTint", if (white) WHITE_STONE else BLACK_STONE)
        lit.vec3("uVeinColor", if (white) WHITE_VEIN else BLACK_VEIN)
        lit.vec3("uTrimTint", if (white) WHITE_TRIM else BLACK_TRIM)
        lit.f("uSeed", s.seed)
        var glow = s.glow
        var glowCol = GOLD_GLOW
        if (sq >= 0 && sq == checkSq && !busy) { glow = max(glow, 0.35f + 0.3f * sin(time * 6f)); glowCol = RED_GLOW }
        if (sq >= 0 && sq == selected) glow = max(glow, 0.35f + 0.15f * sin(time * 5f))
        if (s.type == Piece.QUEEN && s.color == Piece.BLACK && glow > 0f && glowCol === GOLD_GLOW) glowCol = floatArrayOf(0.7f, 0.45f, 1f)
        lit.vec3("uGlowColor", glowCol)
        lit.f("uGlow", glow)
        val base = statueMatrix(s, g)
        for ((i, part) in g.parts.withIndex()) {
            val m = if (part.isArm) M4.mul(base, armMatrix(g, part, s.arm)) else base
            lit.mat4("uModel", m)
            meshes[i].draw()
        }
    }

    private fun decal(x: Float, z: Float, hx: Float, hz: Float, shape: Int, r: Float, g: Float, b: Float, a: Float, y: Float = 0.004f) {
        decalProg.vec3("uCenter", x, y, z)
        decalProg.vec2("uHalf", hx, hz)
        decalProg.i("uShape", shape)
        decalProg.vec4("uColor", r, g, b, a)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
    }

    private fun drawDecals(checkPulse: Float) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(-2f, -2f)
        decalProg.use()
        decalProg.mat4("uVP", vp)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)

        if (!busy && lastFrom >= 0) {
            for (sq in intArrayOf(lastFrom, lastTo)) decal(sqX(sq), sqZ(sq), 0.5f, 0.5f, 2, 1f, 0.75f, 0.25f, 0.28f)
        }
        // contact shadows
        fun shadow(s: Statue) {
            val f = (1f - s.y * 0.4f).coerceIn(0.3f, 1f)
            decal(s.x, s.z, 0.46f * f * s.scale, 0.46f * f * s.scale, 3, 0f, 0f, 0f, 0.6f * f)
        }
        for (s in statues) if (s != null) shadow(s)
        for (s in doomed) shadow(s)

        if (!busy) {
            if (checkSq >= 0) decal(sqX(checkSq), sqZ(checkSq), 0.75f, 0.75f, 0, 1f, 0.1f, 0.05f, 0.85f * checkPulse)
            if (selected >= 0) {
                val p = 0.8f + 0.2f * sin(time * 5f)
                decal(sqX(selected), sqZ(selected), 0.62f, 0.62f, 0, 1f, 0.8f, 0.35f, 0.5f * p)
                decal(sqX(selected), sqZ(selected), 0.5f, 0.5f, 1, 1f, 0.85f, 0.4f, 0.95f)
            }
            val pulse = 1f + 0.12f * sin(time * 4f)
            for (t in targets) {
                if (t in captureTargets) decal(sqX(t), sqZ(t), 0.52f * pulse, 0.52f * pulse, 1, 1f, 0.25f, 0.15f, 0.95f)
                else decal(sqX(t), sqZ(t), 0.24f * pulse, 0.24f * pulse, 0, 0.45f, 0.85f, 1f, 0.95f)
            }
        }
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
    }

    private fun drawParticles() {
        val fb = particleData
        fb.clear()
        var dustCount = 0
        fun put(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, a: Float, s: Float) {
            if (fb.position() >= maxParticles * 8) return
            fb.put(x).put(y).put(z).put(r).put(g).put(b).put(a).put(s)
        }
        // alpha-blended dust first
        for (p in particles) if (!p.additive) {
            val f = p.life / p.maxLife
            put(p.x, p.y, p.z, p.r, p.g, p.b, p.a * f, p.size); dustCount++
        }
        var glowCount = 0
        for (p in particles) if (p.additive) {
            val f = p.life / p.maxLife
            put(p.x, p.y, p.z, p.r, p.g, p.b, p.a * f, p.size); glowCount++
        }
        for (m in motes) {
            val f = sin(m.life / m.maxLife * PI.toFloat())
            put(m.x, m.y, m.z, m.r, m.g, m.b, m.a * f, m.size); glowCount++
        }
        for (c in candles) {
            val y = c.y + sin(time * 0.8f + c.phase) * 0.15f + 0.78f
            val flick = 0.85f + 0.15f * sin(time * 13f + c.phase * 3f) * sin(time * 7f + c.phase)
            put(c.x, y, c.z, 1f, 0.55f, 0.2f, 0.35f, 1.6f * flick)
            put(c.x, y, c.z, 1f, 0.8f, 0.45f, 0.9f, 0.32f * flick)
            put(c.x, y + 0.03f, c.z, 1f, 0.97f, 0.85f, 1f, 0.14f)
            glowCount += 3
        }
        val total = fb.position() / 8
        if (total == 0) { GLES30.glDepthMask(true); return }
        fb.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, total * 32, fb)
        particleProg.use()
        particleProg.mat4("uVP", vp)
        particleProg.f("uScale", height * proj[5] / 2f)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 32, 28)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        if (dustCount > 0) GLES30.glDrawArrays(GLES30.GL_POINTS, 0, dustCount)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        if (total - dustCount > 0) GLES30.glDrawArrays(GLES30.GL_POINTS, dustCount, total - dustCount)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }
}
