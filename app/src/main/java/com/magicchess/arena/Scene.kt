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
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

enum class Sfx { MOVE, STOMP, SWING, SHATTER, CLANG, CHECK, VICTORY, SELECT, TRANSFORM, STEP, IMPACT, CRACK, CRUMBLE }

interface SceneListener {
    fun onSound(s: Sfx) {}
    /** A statue was destroyed in combat. */
    fun onImpact(attackerType: Int, victimType: Int) {}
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
private fun easeOut(t: Float) = 1 - (1 - t) * (1 - t) * (1 - t)
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun wrapAngle(a: Float) = atan2(sin(a), cos(a))
private fun rnd(a: Float, b: Float) = a + Random.nextFloat() * (b - a)
private const val PIF = PI.toFloat()

/** Position along a trapezoidal velocity profile (accelerate, cruise, brake) for t in 0..1. */
private fun travelCurve(t: Float, r: Float): Float {
    val vmax = 1f / (1f - r)
    return when {
        t < r -> 0.5f * vmax * t * t / r
        t > 1 - r -> 1f - 0.5f * vmax * (1 - t) * (1 - t) / r
        else -> 0.5f * vmax * r + vmax * (t - r)
    }
}

// ---------------------------------------------------------------------- statues

/** A baked statue type: skeleton, fracture pieces and GPU buffers. */
class StatueModel(val type: Int, val data: ModelData) {
    val skel = Skeleton(data.bones)
    val rig = RigMap(skel)
    var gpu: GpuModel? = null
    val height = data.meshes[0].hi[1]
    val seedCount = min(data.seeds.size / 3, Shaders.MAX_SEEDS)
    val seeds = data.seeds.copyOf(Shaders.MAX_SEEDS * 3)
    val radius = when (type) {
        Piece.PAWN -> 0.17f; Piece.KNIGHT -> 0.27f; Piece.ROOK -> 0.27f
        Piece.BISHOP -> 0.2f; Piece.QUEEN -> 0.22f; else -> 0.24f
    }
    /** Height of the figure itself, leaving out a spear or staff raised above it (measured on the baked meshes). */
    val body = height * when (type) {
        Piece.PAWN -> 0.87f; Piece.KNIGHT -> 0.92f; Piece.BISHOP -> 0.9f
        else -> 1f
    }
}

/** Stone finish of one army. */
class TeamLook(
    val albedo: FloatArray, val vein: FloatArray, val grime: FloatArray, val dust: FloatArray,
    val fresh: FloatArray, val gild: FloatArray, val ember: FloatArray,
    val speck: Float, val wrap: Float, val roughK: Float,
)

private const val KNIGHT_TURN = 1.1f

class Statue(val model: StatueModel, val color: Int, var x: Float, var z: Float) {
    val type: Int get() = model.type
    val n = model.skel.n
    private val baseYaw = if (color == Piece.WHITE) PIF else 0f
    /**
     * Heading at rest: facing the enemy. Knights stand side-on, turned toward the middle of the board, so the
     * horse shows its profile to both players.
     */
    val homeYaw: Float
        get() = if (type != Piece.KNIGHT) baseYaw
            else baseYaw + (if ((x < 0f) == (color == Piece.WHITE)) -KNIGHT_TURN else KNIGHT_TURN)
    var yaw = homeYaw
    var y = 0f
    /** The queen is carved a little larger so she stands clearly above the bishops. */
    var scale = if (model.type == Piece.QUEEN) 1.07f else 1f
    /** Action layer (attacks, braces, cheers); gait, idle and looking are layered on top each frame. */
    val act = Pose(n)
    val pose = Pose(n)
    val bones = FloatArray(n * 16)
    val world = FloatArray(16)
    var gait = 0f
    var gaitTarget = 0f
    var phase = 0f
    var lastStep = 0
    var ready = 0f
    var lookYaw = 0f
    var acting = false
    var crack = 0f
    val crackOrigin = FloatArray(3)
    var ember = 1f
    var glow = 0f
    var dissolve = 0f
    var tremble = 0f
    var wobble = 0f
    val seed = Random.nextFloat() * 50f
    val wear = rnd(0.8f, 1.1f)
    val noiseOfs = floatArrayOf(rnd(0f, 20f), rnd(0f, 20f), rnd(0f, 20f))
    val height: Float get() = model.height * scale
    val body: Float get() = model.body * scale

    /** Rest-space coordinates of a world point, ignoring the pose. */
    fun restPoint(wx: Float, wy: Float, wz: Float, out: FloatArray) {
        val dx = wx - x; val dz = wz - z
        val c = cos(yaw); val s = sin(yaw)
        out[0] = (c * dx - s * dz) / scale
        out[1] = (wy - y) / scale
        out[2] = (s * dx + c * dz) / scale
    }
}

// ---------------------------------------------------------------------- scene

class Scene(var listener: SceneListener) {

    /** Where baked models are read from; must be set before [initGl]. */
    var assets: AssetSource? = null

    companion object {
        private const val DEFAULT_PITCH = 0.8f
        private const val TOP_PITCH = 1.38f
        /** Fractions of a statue's body height the battle camera wants to see: legs and chest. */
        private val AIMS = floatArrayOf(0.3f, 0.65f)
        private val FILES = mapOf(
            Piece.PAWN to "pawn.mcm", Piece.KNIGHT to "knight.mcm", Piece.BISHOP to "bishop.mcm",
            Piece.ROOK to "rook.mcm", Piece.QUEEN to "queen.mcm", Piece.KING to "king.mcm",
        )
        val WHITE_LOOK = TeamLook(
            albedo = floatArrayOf(0.5f, 0.49f, 0.47f), vein = floatArrayOf(0.26f, 0.255f, 0.25f, 0.4f),
            grime = floatArrayOf(0.07f, 0.065f, 0.058f), dust = floatArrayOf(0.44f, 0.43f, 0.41f),
            fresh = floatArrayOf(0.68f, 0.67f, 0.65f), gild = floatArrayOf(1.0f, 0.7f, 0.3f),
            ember = floatArrayOf(0.55f, 0.95f, 2.6f), speck = 0.12f, wrap = 0.3f, roughK = 1f,
        )
        val BLACK_LOOK = TeamLook(
            albedo = floatArrayOf(0.052f, 0.05f, 0.056f), vein = floatArrayOf(0.13f, 0.12f, 0.125f, 0.22f),
            grime = floatArrayOf(0.15f, 0.14f, 0.13f), dust = floatArrayOf(0.17f, 0.16f, 0.15f),
            fresh = floatArrayOf(0.115f, 0.11f, 0.115f), gild = floatArrayOf(0.62f, 0.36f, 0.17f),
            ember = floatArrayOf(2.8f, 0.7f, 0.14f), speck = 0.4f, wrap = 0.05f, roughK = 0.7f,
        )
        private val HALL_EMBER = floatArrayOf(2.6f, 0.9f, 0.25f)
        private val FLOOR_COL = floatArrayOf(0.11f, 0.105f, 0.1f)
        private val SPARK_HOT = floatArrayOf(3f, 2.3f, 1.6f)
        private val TRAIL = floatArrayOf(0.55f, 0.55f, 0.58f)
    }

    // ---- assets and GL
    private val models = HashMap<Int, StatueModel>()
    private var boardData: ModelData? = null
    private var world: World? = null
    private val r = Renderer()
    private var glReady = false
    private var pebbleVao = 0
    private val fp = FrameParams()

    // ---- state
    private val statues = arrayOfNulls<Statue>(64)
    private val doomed = ArrayList<Statue>()
    private val anims = ArrayList<Anim>()
    private val pending = ArrayList<Anim>()
    private val particles = Particles(5000)
    private val rubble = Rubble()
    private val colliders = ArrayList<Collider>()
    private var time = 0f
    private var realTime = 0f
    private var hitStop = 0f
    private var flash = 0f
    private val flashCol = floatArrayOf(1f, 0.8f, 0.6f)
    private var aberrKick = 0f

    var selected = -1
    var targets: List<Int> = emptyList()
    var captureTargets: Set<Int> = emptySet()
    var lastFrom = -1
    var lastTo = -1
    var checkSq = -1

    // ---- camera
    private var viewW = 1
    private var viewH = 1
    private var camYaw = 0f
    private var camYawTarget = 0f
    private var camPitch = DEFAULT_PITCH
    private var zoom = 1f
    private var focusX = 0f
    private var focusY = 0.3f
    private var focusZ = 0f
    private var battle = false
    private var battleX = 0f
    private var battleY = 0.5f
    private var battleZ = 0f
    private var battleDist = 4f
    private var battleYaw = 0f
    private var battlePitch = 0.5f
    private var battleMix = 0f
    private var trauma = 0f
    private var lookFocusOn = false
    private var lookFocusX = 0f
    private var lookFocusZ = 0f

    // ---- frame pacing
    private var slowTime = 0f
    private var paceTime = 0f
    private var holdLively = 1f
    private var shadowStale = true
    private var shadowAge = 0f
    private var cooled = 0
    private var coolTarget = 0

    val busy get() = anims.isNotEmpty() || pending.isNotEmpty()

    /**
     * How often the view needs a new frame, read by its pacer: 2 while statues move or fight, rubble
     * tumbles or the camera travels; 1 while a selection or check marker pulses; 0 when only the
     * braziers and the dust drift.
     */
    @Volatile var tier = 2
        private set

    /** Set by the view while a warm phone holds full-rate frames to 30 a second. */
    @Volatile var halfRate = false

    /** Something outside changed the board or the camera: draw at full rate for a moment. */
    fun wake(seconds: Float = 1.2f) {
        holdLively = max(holdLively, seconds)
        tier = 2
    }

    /**
     * Lowers the rendering cost when the phone reports heat ([level] is the platform's thermal
     * status): moderate drops to 2x multisampling, severe also lowers the resolution.
     */
    fun coolDown(level: Int) {
        coolTarget = max(coolTarget, if (level >= 3) 2 else if (level >= 2) 1 else 0)
    }

    /** Debug switches for the desktop preview: 1 sprites, 2 floor, 4 hall, 8 statues off. */
    var debugOff = 0

    init {
        rubble.onCrumble = { c -> crumbleDust(c) }
        rubble.onThud = { x, y, z, s -> if (s > 2.5f) dust(x, y, z, 2, 0.25f, 0.1f) }
    }

    // ------------------------------------------------------------------ GL lifecycle

    /**
     * Reads the baked models (plain CPU data, no GL). Android runs events queued by the game screen before the
     * GL surface exists, so the board can be set up before [initGl]; whichever comes first loads them.
     */
    private fun ensureModels() {
        if (models.size == FILES.size && boardData != null) return
        val src = assets ?: throw IllegalStateException("no asset source")
        for ((t, f) in FILES) if (t !in models) models[t] = StatueModel(t, src.open(f).use { ModelData.load(it) })
        if (boardData == null) boardData = src.open("board.mcm").use { ModelData.load(it) }
    }

    /** Loads models (once) and creates all GL objects; call again after the context is lost. */
    fun initGl() {
        glReady = false
        ensureModels()
        r.init()
        for (m in models.values) m.gpu = GpuModel(m.data.meshes)
        val w = World(boardData!!)
        world = w
        Ground.frameHalf = w.frameHalf
        pebbleVao = w.pieces.instancedVao(r.pebbleVbo, 3)
        shadowStale = true
        glReady = true
    }

    fun resize(w: Int, h: Int) {
        viewW = max(1, w)
        viewH = max(1, h)
        if (glReady) r.resize(viewW, viewH)
        cooled = 0 // the renderer starts again from full quality; frame() reapplies any cooling
    }

    // ------------------------------------------------------------------ board state

    private fun sqX(sq: Int) = Square.file(sq) - 3.5f
    private fun sqZ(sq: Int) = 3.5f - Square.rank(sq)

    private fun newStatue(type: Int, color: Int, x: Float, z: Float): Statue {
        ensureModels()
        return Statue(models.getValue(type), color, x, z)
    }

    /** Instantly place statues for [board] (new game, undo). */
    fun setBoard(board: IntArray) {
        anims.clear()
        pending.clear()
        doomed.clear()
        rubble.clear()
        battle = false
        lookFocusOn = false
        hitStop = 0f
        for (sq in 0 until 64) {
            val p = board[sq]
            statues[sq] = if (p == 0) null else newStatue(Piece.type(p), Piece.color(p), sqX(sq), sqZ(sq))
        }
        shadowStale = true
    }

    /**
     * A still board seen from above, White at the bottom, for two players sharing a phone. The game
     * keeps the camera on White's side; battle close-ups return to this view.
     */
    var overhead = false

    fun setCameraSide(color: Int) {
        resetCamera(color)
        camYaw = camYawTarget
    }

    fun resetCamera(color: Int) {
        camYawTarget = if (color == Piece.WHITE) 0f else PIF
        camPitch = if (overhead) TOP_PITCH else DEFAULT_PITCH
        zoom = 1f
    }

    /** Battery saver: renders about a megapixel with 2x multisampling instead of 1.7 with 4x. */
    fun setBatterySaver(on: Boolean) {
        if (r.lean == on) return
        r.lean = on
        if (glReady) resize(viewW, viewH)
    }

    fun orbit(dYaw: Float, dPitch: Float) {
        camYawTarget += dYaw
        camYaw += dYaw
        camPitch = (camPitch + dPitch).coerceIn(0.3f, 1.42f)
    }

    fun zoomBy(f: Float) {
        zoom = (zoom * f).coerceIn(0.4f, 1.25f)
    }

    // ------------------------------------------------------------------ small helpers

    private fun sound(s: Sfx) = listener.onSound(s)

    private fun shake(a: Float) { trauma = min(1f, trauma + a) }

    private fun flashOf(c: FloatArray, k: Float, amount: Float) {
        flashCol[0] = c[0] * k; flashCol[1] = c[1] * k; flashCol[2] = c[2] * k
        flash = max(flash, amount)
    }

    private fun look(s: Statue) = if (s.color == Piece.WHITE) WHITE_LOOK else BLACK_LOOK

    private val tmp3 = FloatArray(3)

    /** World position of a rest-space point carried by bone [bone] of [s]. */
    private fun bonePoint(s: Statue, bone: Int, x: Float, y: Float, z: Float): FloatArray {
        val out = FloatArray(3)
        if (bone < 0) { out[0] = s.x; out[1] = s.y + y * s.scale; out[2] = s.z; return out }
        Skin.point(s.bones, bone, x, y, z, out)
        return out
    }

    private fun bonePivot(s: Statue, bone: Int): FloatArray {
        val p = s.model.skel.pivot
        return bonePoint(s, bone, p[bone * 3], p[bone * 3 + 1], p[bone * 3 + 2])
    }

    /** Where the business end of each statue's weapon is, in world space. */
    private fun weaponTip(s: Statue): FloatArray {
        val rg = s.model.rig
        return when (s.type) {
            Piece.PAWN -> bonePoint(s, rg.handR, -0.155f, 1.16f, 0.131f)
            Piece.KING -> bonePoint(s, rg.handR, 0f, 0.02f, 0.2f)
            Piece.KNIGHT -> bonePoint(s, rg.rForeR, -0.162f, 1.286f, 0.225f)
            Piece.BISHOP -> bonePoint(s, rg.handL, 0.205f, 1.38f, 0.19f)
            Piece.QUEEN -> bonePoint(s, rg.handR, -0.135f, 0.215f, 0.19f)
            else -> bonePoint(s, rg.top, 0f, 0.95f, 0.22f)
        }
    }

    private fun yawTo(s: Statue, tx: Float, tz: Float) = atan2(tx - s.x, tz - s.z)

    // ------------------------------------------------------------------ motion building blocks

    private fun speedOf(t: Int) = when (t) {
        Piece.PAWN -> 1.25f; Piece.KING -> 1.0f; Piece.BISHOP -> 1.35f
        Piece.QUEEN -> 1.85f; Piece.ROOK -> 1.35f; else -> 1.4f
    }

    private fun strideOf(t: Int) = when (t) {
        Piece.PAWN -> 0.62f; Piece.KING -> 0.72f; Piece.BISHOP -> 0.66f
        Piece.QUEEN -> 0.9f; Piece.ROOK -> 0.92f; else -> 0.95f
    }

    /** Blend the action layer to [key] (null = rest) over [dur] seconds. */
    private fun poseTo(s: Statue, key: Key?, dur: Float, ease: (Float) -> Float = ::smooth): Anim {
        val from = Pose(s.n)
        val zero = Pose(s.n)
        return Tween(dur, onStart = { from.set(s.act) }, fn = { t ->
            s.act.lerp(from, key?.pose(s.model.skel) ?: zero, ease(t))
        })
    }

    private fun turnTo(s: Statue, yaw: () -> Float): Anim {
        var from = 0f
        var delta = 0f
        return Tween(0.3f, onStart = { tw ->
            from = s.yaw
            delta = wrapAngle(yaw() - from)
            tw.dur = 0.08f + abs(delta) * 0.3f
            if (abs(delta) > 0.25f) s.gaitTarget = 0.5f
        }, fn = { t ->
            val ny = from + delta * smooth(t)
            s.phase += abs(ny - s.yaw) * (if (s.type == Piece.ROOK) 2.2f else 1.7f)
            s.yaw = ny
        }, onEnd = { s.gaitTarget = 0f })
    }

    private fun face(s: Statue, tx: Float, tz: Float) = turnTo(s) { yawTo(s, tx, tz) }

    /** Walk / glide / hop to a point; the legs are driven by the distance covered. */
    private fun travel(s: Statue, target: () -> FloatArray): Anim {
        var sx = 0f; var sz = 0f; var tx = 0f; var tz = 0f; var ramp = 0.3f
        return Tween(1f, onStart = { tw ->
            sx = s.x; sz = s.z
            val t = target(); tx = t[0]; tz = t[1]
            val d = sqrt((tx - sx) * (tx - sx) + (tz - sz) * (tz - sz))
            tw.dur = max(0.2f, (d / speedOf(s.type) + 0.35f).coerceAtMost(3.0f))
            ramp = min(0.35f, 0.4f / tw.dur)
            if (d > 0.05f) {
                s.gaitTarget = 1f
                if (s.type == Piece.ROOK || s.type == Piece.KING || s.type == Piece.QUEEN) sound(Sfx.MOVE)
            }
        }, fn = { t ->
            val e = travelCurve(t, ramp)
            val nx = sx + (tx - sx) * e; val nz = sz + (tz - sz) * e
            val moved = sqrt((nx - s.x) * (nx - s.x) + (nz - s.z) * (nz - s.z))
            s.x = nx; s.z = nz
            s.phase += moved / strideOf(s.type) * 2f * PIF
        }, onEnd = { s.gaitTarget = 0f })
    }

    /** A point [stop] short of (tx, tz) on the way from the statue's position when evaluated. */
    private fun towards(s: Statue, tx: Float, tz: Float, stop: Float): () -> FloatArray = {
        var dx = tx - s.x; var dz = tz - s.z
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-4f)
        dx /= l; dz /= l
        val go = max(0f, l - stop)
        floatArrayOf(s.x + dx * go, s.z + dz * go)
    }

    private val knightCrouch = key(at(0, -0.035, 0),
        "body" to d(-5), "neck" to d(12), "head" to d(-6),
        "blU" to d(-20), "blL" to d(-26), "brU" to d(-20), "brL" to d(-26),
        "flU" to d(-8), "flL" to d(18), "frU" to d(-8), "frL" to d(18), "rPelvis" to d(6))
    private val knightAir = key(at(0, 0, 0),
        "body" to d(-8), "neck" to d(-12), "head" to d(8), "tail" to d(-28),
        "flU" to d(-62), "flL" to d(102), "frU" to d(-52), "frL" to d(92),
        "blU" to d(38), "blL" to d(-14), "brU" to d(32), "brL" to d(-12),
        "rPelvis" to d(14), "rChest" to d(6), "rArmR" to d(-40))
    private val knightLand = key(at(0, -0.03, 0),
        "body" to d(9), "neck" to d(16), "head" to d(-10), "tail" to d(12),
        "flU" to d(-24), "flL" to d(6), "frU" to d(-18), "frL" to d(4),
        "blU" to d(-12), "blL" to d(10), "brU" to d(-10), "brL" to d(8), "rPelvis" to d(-8))

    /** The knight's leap: gather, sail over the board, crash down. */
    private fun leap(s: Statue, target: () -> FloatArray, holdLanding: Boolean = false): Anim {
        var sx = 0f; var sz = 0f; var tx = 0f; var tz = 0f; var hgt = 0.6f
        val flight = Tween(0.62f, onStart = {
            sx = s.x; sz = s.z
            val t = target(); tx = t[0]; tz = t[1]
            val d = sqrt((tx - sx) * (tx - sx) + (tz - sz) * (tz - sz))
            hgt = 0.25f + d * 0.2f
            sound(Sfx.SWING)
            dust(s.x, 0.02f, s.z, 6, 0.6f, 0.16f)
        }, fn = { t ->
            val e = smooth(t)
            s.x = lerp(sx, tx, e); s.z = lerp(sz, tz, e)
            s.y = hgt * 4f * t * (1f - t)
        }, onEnd = {
            s.y = 0f
            sound(Sfx.STOMP)
            shake(0.22f)
            dust(s.x, 0.02f, s.z, 14, 1.1f, 0.2f)
            ring(s.x, s.z, 0.9f, floatArrayOf(0.5f, 0.45f, 0.4f), 0.25f)
            s.wobble = 1f
        })
        return Seq(listOf(
            poseTo(s, knightCrouch, 0.2f),
            Par(listOf(flight, Seq(listOf(poseTo(s, knightAir, 0.22f, ::easeOut), wait(0.12f), poseTo(s, knightLand, 0.28f))))),
            if (holdLanding) wait(0f) else poseTo(s, null, 0.3f),
        ))
    }

    // ------------------------------------------------------------------ effects

    private fun dust(x: Float, y: Float, z: Float, n: Int, speed: Float, size: Float, col: FloatArray? = null) {
        val c = col ?: floatArrayOf(0.2f, 0.19f, 0.17f)
        repeat(n) {
            val a = Random.nextFloat() * 6.283f
            val sp = speed * rnd(0.3f, 1f)
            particles.spawn(Sprite.SMOKE, x + cos(a) * 0.05f, y + 0.03f, z + sin(a) * 0.05f,
                cos(a) * sp, rnd(0.03f, 0.18f), sin(a) * sp, rnd(0.8f, 1.4f), size * rnd(0.7f, 1.3f),
                c[0], c[1], c[2], 0.4f, growRate = size * 0.8f, dragK = 2.8f, gravity = 0.02f, fade = 0.08f)
        }
    }

    private fun sparks(x: Float, y: Float, z: Float, n: Int, c: FloatArray, speed: Float, life: Float = 0.6f, up: Float = 1f) {
        repeat(n) {
            val a = Random.nextFloat() * 6.283f
            val el = rnd(-0.3f, 1f) * up
            val sp = speed * rnd(0.35f, 1f)
            particles.spawn(Sprite.SPARK, x, y, z, cos(a) * sp, el * sp + rnd(0f, 1f), sin(a) * sp,
                life * rnd(0.5f, 1.2f), rnd(0.006f, 0.014f), c[0], c[1], c[2], 1f,
                dragK = 0.6f, gravity = -7f, streak = 0.035f, fade = 0f)
        }
    }

    private fun glowAt(x: Float, y: Float, z: Float, size: Float, c: FloatArray, k: Float, life: Float) {
        particles.spawn(Sprite.GLOW, x, y, z, 0f, 0f, 0f, life, size, c[0] * k, c[1] * k, c[2] * k, 1f, fade = 0f)
    }

    private fun ring(x: Float, z: Float, size: Float, c: FloatArray, k: Float) {
        particles.spawn(Sprite.RING, x, Ground.y(x, z) + 0.012f, z, 0f, 0f, 0f, 0.55f, size * 0.25f,
            c[0] * k, c[1] * k, c[2] * k, 1f, growRate = size * 2.2f, fade = 0f)
    }

    private fun beam(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, width: Float, c: FloatArray, k: Float, life: Float) {
        particles.spawn(Sprite.BEAM, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2, 0f, 0f, 0f, life, width,
            c[0] * k, c[1] * k, c[2] * k, 1f, fade = 0f)
        particles.axisLast(x1 - x0, y1 - y0, z1 - z0)
    }

    /** Stone dust: pale grit whatever the statue's colour, tinted a little toward it. */
    private fun dustColor(l: TeamLook) = floatArrayOf(
        0.13f + l.dust[0] * 0.25f, 0.125f + l.dust[1] * 0.25f, 0.118f + l.dust[2] * 0.25f)

    private fun crumbleDust(c: Chunk) {
        val l = if (c.team == Piece.WHITE) WHITE_LOOK else BLACK_LOOK
        val dc = dustColor(l)
        repeat(2) {
            particles.spawn(Sprite.SMOKE, c.pos[0] + rnd(-0.03f, 0.03f), c.pos[1] + 0.02f, c.pos[2] + rnd(-0.03f, 0.03f),
                rnd(-0.1f, 0.1f), rnd(0.08f, 0.2f), rnd(-0.1f, 0.1f), rnd(1f, 1.6f), c.radius * 1.6f,
                dc[0], dc[1], dc[2], 0.3f, growRate = 0.12f, dragK = 1.5f, fade = 0.2f)
        }
        val e = l.ember
        particles.spawn(Sprite.SPARK, c.pos[0], c.pos[1] + 0.02f, c.pos[2], rnd(-0.2f, 0.2f), rnd(0.4f, 0.9f), rnd(-0.2f, 0.2f),
            rnd(0.5f, 0.9f), 0.008f, e[0], e[1], e[2], 1f, dragK = 0.5f, gravity = 0.5f, streak = 0.04f, fade = 0f)
    }

    private fun stepDust(s: Statue, side: Int) {
        val rg = s.model.rig
        when (s.type) {
            Piece.ROOK -> {
                dust(s.x, 0.02f, s.z, 8, 0.7f, 0.15f)
                shake(0.04f)
                sound(Sfx.STOMP)
            }
            Piece.KNIGHT -> {
                val legs = if (side == 0) intArrayOf(rg.flL, rg.brL) else intArrayOf(rg.frL, rg.blL)
                for (b in legs) {
                    if (b < 0) continue
                    val p = bonePivot(s, b)
                    dust(p[0], 0.02f, p[2], 2, 0.35f, 0.09f)
                }
                sound(Sfx.STEP)
            }
            Piece.QUEEN -> {}
            else -> {
                val b = if (side == 0) (if (rg.footL >= 0) rg.footL else rg.shinL) else (if (rg.footR >= 0) rg.footR else rg.shinR)
                if (b < 0) return
                val p = bonePivot(s, b)
                dust(p[0], 0.02f, p[2], if (s.type == Piece.KING) 4 else 2, 0.35f, 0.08f)
                if (s.type == Piece.KING) shake(0.02f)
                sound(Sfx.STEP)
            }
        }
    }

    // ------------------------------------------------------------------ combat

    /**
     * Over-the-shoulder shot of a duel: the camera stands behind whichever fighter is on the player's side,
     * a little off to one side, so the other fighter is seen across the board in depth (which suits a
     * portrait screen) and the view never flips around to the far side. Each candidate angle is framed so
     * both fighters fit on screen, and the angle that sees them best from closest wins.
     */
    private fun startCinematic(a: Statue, v: Statue, stop: Float) {
        battle = true
        var dx = v.x - a.x; var dz = v.z - a.z
        val full = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
        dx /= full; dz /= full
        // where the attacker will stand when the blow lands
        val ax = if (stop > 0f) v.x - dx * stop else a.x
        val az = if (stop > 0f) v.z - dz * stop else a.z
        val sep = (if (stop > 0f) stop else full).coerceAtLeast(0.6f)
        val behindA = atan2(-dx, -dz)
        val behindV = atan2(dx, dz)
        val nearIsA = abs(wrapAngle(behindA - camYawTarget)) <= abs(wrapAngle(behindV - camYawTarget))
        val base = if (nearIsA) behindA else behindV
        val pitch = 0.55f
        val portrait = viewW < viewH
        val near = (2.9f + sep * 0.45f) * (if (portrait) 1f else 0.88f)
        val targets = arrayOf(floatArrayOf(ax, az, a.model.radius, a.body), floatArrayOf(v.x, v.z, v.model.radius, v.body))
        val fighters = arrayOf(floatArrayOf(ax, az, a.height, a.model.radius), floatArrayOf(v.x, v.z, v.height, v.model.radius))
        var best = Float.MAX_VALUE
        var bestYaw = base; var bestDist = near; var bestX = (ax + v.x) * 0.5f; var bestZ = (az + v.z) * 0.5f
        val shot = FloatArray(3)
        for (off in floatArrayOf(0.62f, -0.62f, 0.9f, -0.9f, 1.15f, -1.15f, 0.32f, -0.32f)) {
            val yaw = base + off
            frameFighters(fighters, yaw, pitch, shot)
            val d = max(near, shot[0]).coerceAtMost(9f)
            // the fighters should stand apart on screen, not one behind the other
            val lat = abs((ax - v.x) * cos(yaw) - (az - v.z) * sin(yaw))
            val overlap = max(0f, a.model.radius + v.model.radius + 0.4f - lat)
            val score = occlusion(shot[1], shot[2], yaw, pitch, d, targets, a, v) + (d - near) * 0.22f +
                abs(wrapAngle(yaw - camYawTarget)) * 0.12f + abs(off) * 0.05f + overlap * 2.5f +
                clutter(shot[1], shot[2], yaw, pitch, d, a, v)
            if (score < best) { best = score; bestYaw = yaw; bestDist = d; bestX = shot[1]; bestZ = shot[2] }
        }
        battleYaw = camYawTarget + wrapAngle(bestYaw - camYawTarget)
        battleX = bestX; battleZ = bestZ; battleY = 0.5f
        battleDist = bestDist
        battlePitch = pitch
        lookFocusOn = true
        lookFocusX = bestX; lookFocusZ = bestZ
    }

    /**
     * Frames fighters (x, z, height, radius) for a camera at (yaw, pitch) aimed 0.5 above the floor:
     * centres them across the screen and finds how far back the camera must stand to keep them all
     * inside the frame with a margin. Writes (distance, focus x, focus z) into [out].
     */
    private fun frameFighters(f: Array<FloatArray>, yaw: Float, pitch: Float, out: FloatArray) {
        val aspect = viewW.toFloat() / viewH
        val tanY = tan((if (aspect < 1f) 0.92f else 0.68f) / 2)
        val tanX = tanY * aspect
        val sy = sin(yaw); val cy = cos(yaw); val sp = sin(pitch); val cp = cos(pitch)
        var cx = 0f; var cz = 0f
        for (q in f) { cx += q[0]; cz += q[1] }
        cx /= f.size; cz /= f.size
        // camera basis: right, up, and forward (from the eye into the scene)
        val rx = cy; val rz = -sy
        val ux = -sy * sp; val uy = cp; val uz = -cy * sp
        val fx = -sy * cp; val fy = -sp; val fz = -cy * cp
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (q in f) {
            val lat = (q[0] - cx) * rx + (q[1] - cz) * rz
            lo = min(lo, lat - q[3]); hi = max(hi, lat + q[3])
        }
        val shift = (lo + hi) * 0.5f
        cx += rx * shift; cz += rz * shift
        var need = 0f
        for (q in f) for (y in floatArrayOf(0f, q[2])) {
            val px = q[0] - cx; val py = y - 0.5f; val pz = q[1] - cz
            val lat = abs(px * rx + pz * rz) + q[3]
            val up = abs(px * ux + py * uy + pz * uz)
            val dep = px * fx + py * fy + pz * fz
            need = max(need, max(lat / (0.8f * tanX), up / (0.84f * tanY)) - dep)
        }
        out[0] = need; out[1] = cx; out[2] = cz
    }

    /** Bystanders standing between a camera (orbiting the focus at yaw, pitch, dist) and the fighters, in the middle of the shot. */
    private fun clutter(fx: Float, fz: Float, yaw: Float, pitch: Float, dist: Float, a: Statue, v: Statue): Float {
        val flat = dist * cos(pitch)
        val ex = fx + flat * sin(yaw); val ez = fz + flat * cos(yaw)
        val tanX = tan((if (viewW < viewH) 0.92f else 0.68f) / 2) * viewW / viewH
        var n = 0f
        for (s in statues) {
            if (s == null || s === a || s === v) continue
            val dx = s.x - ex; val dz = s.z - ez
            val ahead = -(dx * sin(yaw) + dz * cos(yaw))
            val side = dx * cos(yaw) - dz * sin(yaw)
            if (ahead > 0.8f && ahead < flat - 0.5f && abs(side) < tanX * ahead * 0.8f + s.model.radius) n += 0.2f
        }
        return n
    }

    /**
     * How much other statues would hide the targets (x, z, radius, body height) from a camera orbiting the
     * focus at (yaw, pitch, dist), sighting each target's legs and chest. The targets also hide each other.
     */
    private fun occlusion(fx: Float, fz: Float, yaw: Float, pitch: Float, dist: Float,
                          targets: Array<FloatArray>, a: Statue?, v: Statue?): Float {
        val cp = cos(pitch)
        val ex = fx + dist * sin(yaw) * cp; val ey = 0.5f + dist * sin(pitch); val ez = fz + dist * cos(yaw) * cp
        var score = 0f
        for ((k, tg) in targets.withIndex()) for (aim in AIMS) {
            val dx = tg[0] - ex; val dy = tg[3] * aim - ey; val dz = tg[1] - ez
            val hl2 = dx * dx + dz * dz
            fun test(ox: Float, oz: Float, r: Float, h: Float) {
                val t = (((ox - ex) * dx + (oz - ez) * dz) / hl2).coerceIn(0f, 0.97f)
                val cx = ex + dx * t - ox; val cz = ez + dz * t - oz
                val d = sqrt(cx * cx + cz * cz)
                val y = ey + dy * t
                if (d < r && y < h) score += (1f - d / r) + 0.3f
            }
            for (s in statues) {
                if (s == null || s === a || s === v) continue
                test(s.x, s.z, s.model.radius + 0.08f, s.body + 0.05f)
            }
            for ((j, o) in targets.withIndex()) if (j != k) test(o[0], o[1], o[2] + 0.06f, o[3] + 0.03f)
        }
        return score / AIMS.size
    }

    private fun endCinematic() {
        battle = false
        lookFocusOn = false
    }

    private fun hitStop(s: Float) { hitStop = max(hitStop, s) }

    /** The blow lands: freeze-frame, shock, and cracks race through the victim before it bursts. */
    private fun strike(a: Statue, v: Statue, hx: Float, hy: Float, hz: Float, power: Float) {
        hitStop(0.08f + 0.03f * power)
        shake(0.28f * power)
        aberrKick = 1f
        flashOf(SPARK_HOT, 0.1f, 0.22f)
        sound(Sfx.IMPACT)
        sound(Sfx.CRACK)
        sparks(hx, hy, hz, 28, SPARK_HOT, 3.2f, 0.45f)
        sparks(hx, hy, hz, 6, look(v).ember, 2.2f, 0.6f)
        glowAt(hx, hy, hz, 0.3f, SPARK_HOT, 0.6f, 0.1f)
        dust(hx, hy - 0.1f, hz, 6, 0.7f, 0.1f, dustColor(look(v)))
        v.restPoint(hx, hy, hz, v.crackOrigin)
        v.crackOrigin[1] = v.crackOrigin[1].coerceIn(0.05f, v.model.height)
        v.acting = true
        var dx = v.x - a.x; var dz = v.z - a.z
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
        dx /= l; dz /= l
        pending.add(Seq(listOf(
            Par(listOf(
                poseTo(v, Poses.recoil(), 0.3f, ::easeOut),
                Tween(0.34f, fn = { t -> v.crack = t; v.tremble = 1f; v.ember = 1f + 2f * t }),
            )),
            call { shatter(v, a.type, hx, hy, hz, dx, dz, power, collapse = false, notify = true) },
        )))
    }

    /** Breaks [v] into its baked fragments and hurls them away from the blow. */
    private fun shatter(
        v: Statue, attackerType: Int, hx: Float, hy: Float, hz: Float, dx: Float, dz: Float,
        power: Float, collapse: Boolean, notify: Boolean,
    ): List<Chunk> {
        doomed.remove(v)
        val m = v.model
        val sc = v.scale
        val look = look(v)
        val rot = FloatArray(9)
        val made = ArrayList<Chunk>()
        for ((i, f) in m.data.frags.withIndex()) {
            val c = Chunk(m, i, v.color, sc, v.noiseOfs)
            Skin.point(v.bones, f.bone, f.cx, f.cy, f.cz, tmp3)
            c.pos[0] = tmp3[0]; c.pos[1] = tmp3[1]; c.pos[2] = tmp3[2]
            val o = f.bone * 16
            for (col in 0 until 3) for (row in 0 until 3) rot[col * 3 + row] = v.bones[o + col * 4 + row] / sc
            quatFromMatrix(rot, c.q)
            // the baker stores hull points relative to the fragment's centroid already
            c.hull = FloatArray(f.hull.size) { k -> f.hull[k] * sc }
            c.radius = f.radius * sc
            val gyr = max(0.015f, c.radius * 0.6f)
            c.invMass = 1f
            c.invI = 1f / (0.4f * gyr * gyr)
            val rx = c.pos[0] - hx; val ry = c.pos[1] - hy; val rz = c.pos[2] - hz
            val dist = sqrt(rx * rx + ry * ry + rz * rz)
            var ox = c.pos[0] - v.x; var oz = c.pos[2] - v.z
            val ol = sqrt(ox * ox + oz * oz).coerceAtLeast(1e-3f)
            ox /= ol; oz /= ol
            if (collapse) {
                c.v[0] = ox * rnd(0.15f, 0.8f); c.v[1] = rnd(-0.3f, 0.5f); c.v[2] = oz * rnd(0.15f, 0.8f)
                for (k in 0 until 3) c.w[k] = rnd(-3f, 3f)
            } else {
                val blow = power * rnd(1.4f, 3.0f) * exp(-dist * 1.8f)
                val out = power * rnd(0.3f, 1.0f)
                c.v[0] = dx * blow + ox * out
                c.v[1] = power * rnd(0.4f, 2.0f) + (c.pos[1] - v.y) * 0.7f
                c.v[2] = dz * blow + oz * out
                for (k in 0 until 3) c.w[k] = rnd(-9f, 9f) * power
            }
            c.life = rnd(6f, 9f)
            c.updateRot(); c.buildMatrix()
            rubble.chunks.add(c)
            made.add(c)
        }
        // gravel and dust
        val h = v.height
        val pc = look.albedo
        repeat(if (collapse) 110 else 80) {
            val a = Random.nextFloat() * 6.283f
            val rr = rnd(0f, 0.16f)
            val py = rnd(0.05f, h * 0.9f)
            val sp = if (collapse) rnd(0.2f, 1.2f) else rnd(0.6f, 3f) * power
            val push = if (collapse) 0f else rnd(0f, 2f) * power
            val tint = rnd(0.8f, 1.15f)
            rubble.addPebble(v.x + cos(a) * rr, py, v.z + sin(a) * rr,
                cos(a) * sp + dx * push, rnd(0.2f, 2.5f), sin(a) * sp + dz * push,
                rnd(0.25f, 1.25f), pc[0] * tint, pc[1] * tint, pc[2] * tint, rnd(7f, 11f))
        }
        val dc = dustColor(look)
        repeat(if (collapse) 30 else 22) {
            val a = Random.nextFloat() * 6.283f
            val sp = rnd(0.3f, 1.2f)
            val k = rnd(0.75f, 1.2f)
            particles.spawn(Sprite.SMOKE, v.x + cos(a) * 0.12f, rnd(0.05f, h * 0.8f), v.z + sin(a) * 0.12f,
                cos(a) * sp + dx * 0.6f, rnd(0.0f, 0.3f), sin(a) * sp + dz * 0.6f,
                rnd(1.2f, 2.4f), rnd(0.12f, 0.26f), dc[0] * k, dc[1] * k, dc[2] * k, 0.32f,
                growRate = 0.28f, dragK = 2.2f, gravity = -0.04f, fade = 0.04f)
        }
        sparks(v.x, h * 0.5f, v.z, 14, look.ember, 3f, 0.8f)
        particles.spawn(Sprite.GROUND_GLOW, v.x, 0.012f, v.z, 0f, 0f, 0f, 0.6f, 0.8f,
            look.ember[0] * 0.2f, look.ember[1] * 0.2f, look.ember[2] * 0.2f, 1f, growRate = 0.5f, fade = 0f)
        shake(if (collapse) 0.45f else 0.3f)
        flashOf(look.ember, 0.1f, 0.15f)
        sound(Sfx.SHATTER)
        pending.add(Seq(listOf(wait(0.35f), call { sound(Sfx.CRUMBLE) })))
        if (notify) listener.onImpact(attackerType, v.type)
        return made
    }

    /** Unit quaternion (x, y, z, w) from a column-major 3x3 rotation. */
    private fun quatFromMatrix(m: FloatArray, q: FloatArray) {
        val m00 = m[0]; val m11 = m[4]; val m22 = m[8]
        val tr = m00 + m11 + m22
        if (tr > 0f) {
            val s = sqrt(tr + 1f) * 2f
            q[3] = 0.25f * s; q[0] = (m[5] - m[7]) / s; q[1] = (m[6] - m[2]) / s; q[2] = (m[1] - m[3]) / s
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            q[3] = (m[5] - m[7]) / s; q[0] = 0.25f * s; q[1] = (m[3] + m[1]) / s; q[2] = (m[6] + m[2]) / s
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            q[3] = (m[6] - m[2]) / s; q[0] = (m[3] + m[1]) / s; q[1] = 0.25f * s; q[2] = (m[7] + m[5]) / s
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            q[3] = (m[1] - m[3]) / s; q[0] = (m[6] + m[2]) / s; q[1] = (m[7] + m[5]) / s; q[2] = 0.25f * s
        }
        val l = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        for (k in 0 until 4) q[k] /= l
    }

    /** Pale streaks behind a weapon while it swings. */
    private fun trail(s: Statue, dur: Float): Anim {
        var last: FloatArray? = null
        return Tween(dur, onStart = { last = weaponTip(s) }, fn = {
            val p = weaponTip(s)
            val l = last
            if (l != null) beam(l[0], l[1], l[2], p[0], p[1], p[2], 0.011f, TRAIL, 0.3f, 0.12f)
            last = p
        })
    }

    /** Where a landing blow strikes [v]: on its surface facing [a], at [height]. */
    private fun meleeHitPoint(a: Statue, v: Statue, height: Float): FloatArray {
        var dx = a.x - v.x; var dz = a.z - v.z
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
        dx /= l; dz /= l
        return floatArrayOf(v.x + dx * v.model.radius * 0.8f, height, v.z + dz * v.model.radius * 0.8f)
    }

    /** Slides [s] along the line to [o] until they stand [want] apart, shuffling its feet. */
    private fun closeIn(s: Statue, o: Statue, want: Float, dur: Float): Anim {
        var sx = 0f; var sz = 0f; var ex = 0f; var ez = 0f
        return Tween(dur, onStart = {
            sx = s.x; sz = s.z
            var dx = o.x - s.x; var dz = o.z - s.z
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
            dx /= l; dz /= l
            val move = l - want
            ex = s.x + dx * move; ez = s.z + dz * move
            if (abs(move) > 0.05f) s.gaitTarget = 0.6f
        }, fn = { t ->
            val e = smooth(t)
            val nx = lerp(sx, ex, e); val nz = lerp(sz, ez, e)
            val moved = sqrt((nx - s.x) * (nx - s.x) + (nz - s.z) * (nz - s.z))
            s.x = nx; s.z = nz
            s.phase += moved / strideOf(s.type) * 2f * PIF
        }, onEnd = { s.gaitTarget = 0f })
    }

    /** Drives [s] [dist] straight away from [from]: staggering back from a blow, or stepping clear of one. */
    private fun shove(s: Statue, from: Statue, dist: Float, dur: Float): Anim {
        var dx = 0f; var dz = 0f; var sx = 0f; var sz = 0f
        return Tween(dur, onStart = {
            dx = s.x - from.x; dz = s.z - from.z
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
            dx /= l; dz /= l
            sx = s.x; sz = s.z
        }, fn = { t ->
            val e = easeOut(t)
            s.x = sx + dx * dist * e; s.z = sz + dz * dist * e
        })
    }

    /** Where two statues stand to trade [blow]: its reach, a little further from a bulky target. */
    private fun range(blow: Blow, o: Statue) = blow.reach + (o.model.radius - 0.2f) * 0.8f

    /** What of [s] meets the defender in [blow], in world space. */
    private fun contactPoint(s: Statue, blow: Blow): FloatArray {
        val rg = s.model.rig
        return when (blow.contact) {
            Contact.SHIELD -> bonePoint(s, rg.handL, 0.2f, 0.475f, 0.15f)
            Contact.HOOVES -> {
                val l = bonePoint(s, rg.flL, 0.075f, 0.03f, 0.21f); val r = bonePoint(s, rg.frL, -0.075f, 0.03f, 0.21f)
                floatArrayOf((l[0] + r[0]) / 2, (l[1] + r[1]) / 2, (l[2] + r[2]) / 2)
            }
            else -> weaponTip(s)
        }
    }

    /** A blow meets a guard: sparks and grit fly where they meet and both fighters are jolted. */
    private fun clash(s: Statue, o: Statue, blow: Blow) {
        val tip = contactPoint(s, blow)
        // the contact point, held out at the defender's guard if the weapon has reached past it
        var dx = tip[0] - o.x; var dz = tip[2] - o.z
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-3f)
        val k = max(l, o.model.radius * 1.05f) / l
        dx *= k; dz *= k
        val cx = o.x + dx; val cy = tip[1].coerceIn(0.15f, o.body * 0.95f); val cz = o.z + dz
        hitStop(0.05f)
        shake(0.07f * blow.power)
        aberrKick = max(aberrKick, 0.4f)
        sound(if (blow.stomp) Sfx.STOMP else Sfx.CLANG)
        sparks(cx, cy, cz, 18, SPARK_HOT, 2.4f, 0.35f)
        glowAt(cx, cy, cz, 0.2f, SPARK_HOT, 0.5f, 0.07f)
        dust(cx, cy - 0.05f, cz, 3, 0.35f, 0.06f, dustColor(look(o)))
        if (blow.stomp) dust(o.x + (s.x - o.x) * 0.45f, 0.02f, o.z + (s.z - o.z) * 0.45f, 8, 0.8f, 0.15f)
    }

    private enum class Hit { BLOCKED, EVADED, LANDS }

    /** One blow from [s] at [o]: [s] winds up while closing to the blow's range, swings, and [hit] decides the rest. */
    private fun exchange(s: Statue, o: Statue, blow: Blow, hit: Hit): Anim {
        val steps = ArrayList<Anim>()
        val swing = { dur: Float, ease: (Float) -> Float ->
            if (blow.stomp || s.type == Piece.ROOK) poseTo(s, blow.strike, dur, ease)
            else Par(listOf(poseTo(s, blow.strike, dur, ease), trail(s, dur)))
        }
        steps.add(Par(listOf(
            poseTo(s, blow.windup, blow.windT, ::easeOut),
            closeIn(s, o, range(blow, o), blow.windT),
            turnTo(s) { yawTo(s, o.x, o.z) },
            turnTo(o) { yawTo(o, s.x, s.z) },
            poseTo(o, Poses.guard(o.type), blow.windT * 0.8f),
        )))
        steps.add(call { sound(Sfx.SWING) })
        when (hit) {
            Hit.BLOCKED -> {
                // the swing stops short on the guard and rebounds
                steps.add(Par(listOf(
                    swing(blow.swingT) { t -> 0.82f * easeIn(t) },
                    Seq(listOf(wait(blow.swingT * 0.3f), poseTo(o, Poses.block(o.type), blow.swingT * 0.7f, ::easeOut))),
                )))
                steps.add(call { clash(s, o, blow) })
                steps.add(Par(listOf(
                    poseTo(s, Poses.guard(s.type), 0.32f, ::easeOut),
                    shove(o, s, 0.04f + 0.04f * blow.power, 0.25f),
                    shove(s, o, 0.03f, 0.2f),
                    Seq(listOf(wait(0.1f), poseTo(o, Poses.guard(o.type), 0.3f))),
                )))
            }
            Hit.EVADED -> {
                steps.add(Par(listOf(
                    swing(blow.swingT, ::easeIn),
                    poseTo(o, Poses.evade(), blow.swingT * 1.4f, ::easeOut),
                    shove(o, s, 0.14f, blow.swingT * 1.6f),
                )))
                steps.add(Par(listOf(poseTo(s, Poses.guard(s.type), 0.35f), poseTo(o, Poses.guard(o.type), 0.4f))))
            }
            Hit.LANDS -> {
                // the defender's guard comes up a moment too late
                steps.add(Par(listOf(
                    swing(blow.swingT, ::easeIn),
                    Seq(listOf(wait(blow.swingT * 0.45f), poseTo(o, Poses.block(o.type), blow.swingT * 0.55f))),
                )))
                steps.add(call {
                    val p = meleeHitPoint(s, o, o.body * blow.height)
                    strike(s, o, p[0], p[1], p[2], blow.power)
                    if (blow.stomp) {
                        sound(Sfx.STOMP)
                        dust(o.x + (s.x - o.x) * 0.4f, 0.02f, o.z + (s.z - o.z) * 0.4f, 10, 1f, 0.18f)
                    }
                })
            }
        }
        return Seq(steps)
    }

    /**
     * A capture fought out in melee: the attacker closes in while the defender turns and takes guard, the
     * first blow is blocked, a defender of equal or greater worth (and sometimes a lesser one) strikes back,
     * and the attacker's killing blow breaks it. Then the attacker walks onto the square.
     */
    private fun duel(a: Statue, v: Statue, tx: Float, tz: Float): Anim {
        val mine = Poses.blows(a.type)
        val opener = mine.random()
        val killers = mine.filter { it.kills }
        val finisher = (if (killers.size > 1) killers.filter { it !== opener } else killers).random()
        val counters = worth(v.type) >= worth(a.type) || Random.nextFloat() < 0.45f
        val gap = range(opener, v)
        val steps = ArrayList<Anim>()
        steps.add(call { a.acting = true; v.acting = true; startCinematic(a, v, gap) })
        steps.add(Par(listOf(
            face(a, v.x, v.z),
            Seq(listOf(wait(0.12f), face(v, a.x, a.z))),
            Seq(listOf(wait(0.15f), poseTo(v, Poses.guard(v.type), 0.4f))),
        )))
        steps.add(if (a.type == Piece.KNIGHT) leap(a, towards(a, v.x, v.z, gap), holdLanding = true)
            else travel(a, towards(a, v.x, v.z, gap)))
        steps.add(Par(listOf(turnTo(a) { yawTo(a, v.x, v.z) }, turnTo(v) { yawTo(v, a.x, a.z) },
            poseTo(a, Poses.guard(a.type), 0.25f))))
        steps.add(exchange(a, v, opener, Hit.BLOCKED))
        if (counters) steps.add(exchange(v, a, Poses.blows(v.type).random(), if (Random.nextFloat() < 0.35f) Hit.EVADED else Hit.BLOCKED))
        steps.add(exchange(a, v, finisher, Hit.LANDS))
        steps.add(wait(0.35f))
        steps.add(poseTo(a, null, 0.45f))
        steps.add(call { endCinematic() })
        steps.add(face(a, tx, tz))
        steps.add(travel(a) { floatArrayOf(tx, tz) })
        steps.add(turnTo(a) { a.homeYaw })
        steps.add(call { a.acting = false })
        return Seq(steps)
    }

    /** Rough fighting worth: stronger defenders always strike back. */
    private fun worth(t: Int) = when (t) {
        Piece.PAWN -> 1; Piece.KNIGHT -> 3; Piece.BISHOP -> 3; Piece.ROOK -> 5; Piece.QUEEN -> 9; else -> 10
    }

    // ------------------------------------------------------------------ moves

    /** Animate move [m] played from position [before]; [onDone] runs on the GL thread at the end. */
    fun playMove(before: Position, m: Move, onDone: () -> Unit) {
        val a = statues[m.from] ?: newStatue(Piece.type(before.board[m.from]), before.side, sqX(m.from), sqZ(m.from))
        val victimSq = when {
            m.isEnPassant -> m.to - 8 * before.side
            m.isCapture -> m.to
            else -> -1
        }
        val victim = if (victimSq >= 0) statues[victimSq] else null
        statues[m.from] = null
        if (victimSq >= 0) statues[victimSq] = null
        statues[m.to] = a
        if (victim != null) doomed.add(victim)
        val tx = sqX(m.to); val tz = sqZ(m.to)
        val steps = ArrayList<Anim>()

        if (m.isCastle) {
            val (rf, rt) = when (m.to) { 6 -> 7 to 5; 2 -> 0 to 3; 62 -> 63 to 61; else -> 56 to 59 }
            val rook = statues[rf]
            statues[rf] = null
            statues[rt] = rook
            val par = ArrayList<Anim>()
            par.add(Seq(listOf(face(a, tx, tz), travel(a) { floatArrayOf(tx, tz) }, turnTo(a) { a.homeYaw })))
            if (rook != null) {
                val rx = sqX(rt); val rz = sqZ(rt)
                // the rook swings out toward the centre so it never walks through its king
                val side = if (rook.color == Piece.WHITE) -0.45f else 0.45f
                val mx = (rook.x + rx) / 2; val mz = (rook.z + rz) / 2 + side
                par.add(Seq(listOf(
                    wait(0.2f), face(rook, mx, mz), travel(rook) { floatArrayOf(mx, mz) },
                    face(rook, rx, rz), travel(rook) { floatArrayOf(rx, rz) }, turnTo(rook) { rook.homeYaw },
                )))
            }
            steps.add(Par(par))
        } else if (victim != null) {
            steps.add(duel(a, victim, tx, tz))
        } else if (a.type == Piece.KNIGHT) {
            steps.add(face(a, tx, tz))
            steps.add(leap(a, { floatArrayOf(tx, tz) }))
            steps.add(turnTo(a) { a.homeYaw })
        } else {
            steps.add(face(a, tx, tz))
            steps.add(travel(a) { floatArrayOf(tx, tz) })
            steps.add(turnTo(a) { a.homeYaw })
        }
        if (m.promo != 0) steps.add(transform(m.to, m.promo))
        steps.add(call(onDone))
        anims.add(Seq(steps))
    }

    /** Promotion: the pawn bursts in light and the new piece forms out of embers. */
    private fun transform(sq: Int, newType: Int): Anim {
        var next: Statue? = null
        return Seq(listOf(
            Tween(0.7f, onStart = {
                statues[sq]?.let { s ->
                    s.crackOrigin[0] = 0f; s.crackOrigin[1] = s.model.height * 0.5f; s.crackOrigin[2] = 0f
                    s.acting = true
                    closeUp(s, s.yaw, 0.42f, 3.2f)
                }
            }, fn = { t ->
                statues[sq]?.let { s ->
                    s.crack = t * 1.2f; s.tremble = t; s.ember = 1f + 3f * t
                    if (Random.nextFloat() < 0.6f) sparks(s.x, rnd(0.1f, s.height), s.z, 1, look(s).ember, 1f, 0.6f)
                }
            }),
            call {
                val s = statues[sq] ?: return@call
                sound(Sfx.TRANSFORM)
                val bits = shatter(s, 0, s.x, s.height * 0.5f, s.z, 0f, 0f, 0.5f, collapse = true, notify = false)
                for (c in bits) c.life = rnd(0.3f, 0.9f)
                val n = newStatue(newType, s.color, s.x, s.z)
                n.yaw = s.yaw
                n.dissolve = 1f
                n.acting = true
                statues[sq] = n
                next = n
            },
            Tween(1.1f, fn = { t ->
                next?.let { n ->
                    n.dissolve = 1f - smooth(t)
                    n.glow = 1f - t
                    n.ember = 1f + 2f * (1f - t)
                    if (Random.nextFloat() < 0.7f) sparks(n.x, rnd(0f, n.height), n.z, 1, look(n).ember, 0.6f, 0.8f)
                }
            }, onEnd = { next?.let { it.dissolve = 0f; it.glow = 0f; it.ember = 1f; it.acting = false } }),
            wait(0.35f),
            call { endCinematic() },
        ))
    }

    /**
     * Brings the camera in close on one statue, seen from around [base] (a yaw; the statue's own yaw looks
     * it in the face), picking the angle the other statues hide least.
     */
    private fun closeUp(s: Statue, base: Float, pitch: Float, dist: Float) {
        battle = true
        battleX = s.x; battleY = 0.55f; battleZ = s.z; battlePitch = pitch
        battleDist = if (viewW < viewH) dist else dist * 0.85f
        val tg = arrayOf(floatArrayOf(s.x, s.z, s.model.radius, s.body))
        var best = Float.MAX_VALUE
        for (off in floatArrayOf(0.55f, -0.55f, 0.9f, -0.9f, 0.2f, -0.2f)) {
            val yaw = base + off
            val sc = occlusion(s.x, s.z, yaw, pitch, battleDist, tg, s, null) + abs(off) * 0.05f +
                abs(wrapAngle(yaw - camYawTarget)) * 0.03f
            if (sc < best) { best = sc; battleYaw = camYawTarget + wrapAngle(yaw - camYawTarget) }
        }
        lookFocusOn = true; lookFocusX = s.x; lookFocusZ = s.z
    }

    /** Checkmate: the fallen king sinks to his knees and crumbles while the victors raise their weapons. */
    fun playDefeat(kingSq: Int, winner: Int, onDone: () -> Unit) {
        val k = statues[kingSq] ?: run { onDone(); return }
        val cheer = ArrayList<Anim>()
        for (s in statues) {
            if (s == null || s.color != winner) continue
            cheer.add(Seq(listOf(
                wait(rnd(0f, 0.35f)),
                call { s.acting = true },
                poseTo(s, Poses.cheer(s.type), 0.5f, ::easeOut),
                Tween(1.4f, fn = { t -> s.ember = 1f + 1.5f * sin(t * PIF) }),
                poseTo(s, null, 0.7f),
                call { s.acting = false; s.ember = 1f },
            )))
        }
        anims.add(Seq(listOf(
            call {
                closeUp(k, k.yaw, 0.4f, 3.3f)
                k.acting = true
                k.crackOrigin[0] = 0f; k.crackOrigin[1] = k.model.height * 0.85f; k.crackOrigin[2] = 0.05f
            },
            Par(listOf(
                poseTo(k, Poses.kingKneel, 1.1f, ::easeIn),
                Tween(1.9f, fn = { t ->
                    k.crack = t * 1.3f
                    k.tremble = t
                    k.ember = 1f + 3f * t
                    if (Random.nextFloat() < 0.4f) sparks(k.x, rnd(0.2f, k.height), k.z, 1, look(k).ember, 0.8f, 0.6f)
                }),
                Seq(listOf(wait(1.05f), call { sound(Sfx.STOMP); shake(0.2f); dust(k.x, 0.02f, k.z, 14, 0.9f, 0.2f) })),
            )),
            call {
                statues[kingSq] = null
                doomed.add(k)
                shatter(k, 0, k.x, k.height * 0.6f, k.z, 0f, 0f, 0.6f, collapse = true, notify = false)
                sound(Sfx.VICTORY)
                pending.add(Seq(listOf(wait(1.6f), call { battle = false })))
            },
            Par(cheer + listOf(wait(1.2f))),
            call { lookFocusOn = false },
            call(onDone),
        )))
    }

    // ------------------------------------------------------------------ picking

    /** Returns the square under screen point (px, py), or -1. */
    fun pick(px: Float, py: Float): Int {
        val inv = M4.invert(fp.vp) ?: return -1
        val nx = 2f * px / viewW - 1f
        val ny = 1f - 2f * py / viewH
        val n = M4.transform(inv, nx, ny, -1f)
        val f = M4.transform(inv, nx, ny, 1f)
        val ox = n[0] / n[3]; val oy = n[1] / n[3]; val oz = n[2] / n[3]
        var dx = f[0] / f[3] - ox; var dy = f[1] / f[3] - oy; var dz = f[2] / f[3] - oz
        val l = sqrt(dx * dx + dy * dy + dz * dz); dx /= l; dy /= l; dz /= l
        // statues first: a vertical cylinder per statue
        var best = -1
        var bestT = Float.MAX_VALUE
        val hl2 = dx * dx + dz * dz
        if (hl2 > 1e-6f) {
            for (sq in 0 until 64) {
                val s = statues[sq] ?: continue
                val t = ((s.x - ox) * dx + (s.z - oz) * dz) / hl2
                if (t < 0) continue
                val cx = ox + dx * t - s.x; val cz = oz + dz * t - s.z
                val y = oy + dy * t
                val rr = max(0.26f, s.model.radius + 0.06f)
                if (cx * cx + cz * cz < rr * rr && y > -0.05f && y < s.height && t < bestT) { bestT = t; best = sq }
            }
        }
        if (best >= 0) return best
        if (abs(dy) < 1e-6f) return -1
        val t = -oy / dy
        if (t < 0) return -1
        val x = ox + dx * t; val z = oz + dz * t
        if (x < -4f || x >= 4f || z <= -4f || z > 4f) return -1
        val file = (x + 4f).toInt().coerceIn(0, 7)
        val rank = (4f - z).toInt().coerceIn(0, 7)
        return Square.of(file, rank)
    }

    // ------------------------------------------------------------------ update

    fun frame(dt: Float) {
        if (!glReady) return
        while (cooled < coolTarget) {
            if (!r.degrade()) { coolTarget = cooled; break }
            cooled++
        }
        // idle frames come slowly, so a step can be up to a tenth of a second
        val real = min(max(dt, 0f), 0.1f)
        simulate(real)
        render()
        pace(real)
    }

    /** Advances the world by [real] seconds without drawing (hit-stop slows game time). */
    fun simulate(real: Float) {
        realTime += real
        val scale = if (hitStop > 0f) { hitStop -= real; 0.06f } else 1f
        update(real * scale, real)
    }

    /** Steps rendering quality down if frames stay slow. Only full-rate frames count: idle ones are slow on purpose. */
    private fun pace(dt: Float) {
        paceTime += dt
        if (paceTime < 4f || tier < 2) return
        // a frame counts as slow when it misses the pacer's rate by a whole display refresh or more
        val slow = if (halfRate) 0.045f else 0.034f
        if (dt > slow) slowTime += dt else slowTime = max(0f, slowTime - dt * 0.5f)
        if (slowTime > 2.5f) {
            slowTime = 0f
            r.degrade()
        }
    }

    private fun update(dt: Float, real: Float) {
        time += dt
        // animations; ones created while stepping start next frame
        val snapshot = ArrayList(anims)
        anims.clear()
        for (a in snapshot) if (!a.step(dt)) anims.add(a)
        if (pending.isNotEmpty()) {
            val p = ArrayList(pending)
            pending.clear()
            for (a in p) if (!a.step(dt)) anims.add(a)
        }

        colliders.clear()
        val idle = !busy
        for (sq in 0 until 64) {
            val s = statues[sq] ?: continue
            s.ready += ((if (sq == selected && idle) 1f else 0f) - s.ready) * min(1f, dt * 6f)
            updateStatue(s, dt)
            colliders.add(Collider(s.x, s.z, s.model.radius, s.height))
        }
        for (s in doomed) updateStatue(s, dt)

        val chunksBefore = rubble.chunks.size
        val pebblesBefore = rubble.pebbles
        rubble.update(dt, colliders)
        if (rubble.chunks.size != chunksBefore || rubble.pebbles != pebblesBefore) shadowStale = true
        ambient(dt)
        particles.update(dt)

        // camera
        val k = 1f - exp(-real * 2.6f)
        battleMix += ((if (battle) 1f else 0f) - battleMix) * k
        focusX += ((if (battle) battleX else 0f) - focusX) * k
        focusZ += ((if (battle) battleZ else 0f) - focusZ) * k
        focusY += ((if (battle) battleY else 0.3f) - focusY) * k
        camYaw += wrapAngle(camYawTarget - camYaw) * (1f - exp(-real * 2.2f))
        trauma = max(0f, trauma - real * 1.4f)
        flash = max(0f, flash - real * 3.5f)
        aberrKick = max(0f, aberrKick - real * 3f)

        shadowAge += real
        holdLively = max(0f, holdLively - real)
        tier = when {
            needsFullRate() -> 2
            selected >= 0 || checkSq >= 0 -> 1
            else -> 0
        }
    }

    private fun needsFullRate(): Boolean {
        if (holdLively > 0f || busy || hitStop > 0f || doomed.isNotEmpty() || rubble.moving) return true
        if (trauma > 0.002f || flash > 0.002f || aberrKick > 0.002f) return true
        if (abs(battleMix - (if (battle) 1f else 0f)) > 0.002f) return true
        if (abs(focusX - (if (battle) battleX else 0f)) > 0.004f || abs(focusZ - (if (battle) battleZ else 0f)) > 0.004f ||
            abs(focusY - (if (battle) battleY else 0.3f)) > 0.004f) return true
        if (abs(wrapAngle(camYawTarget - camYaw)) > 0.003f) return true
        for (s in statues) {
            if (s == null) continue
            if (abs(s.gait - s.gaitTarget) > 0.02f || abs(s.lookYaw) > 0.02f || s.wobble > 0f) return true
        }
        return false
    }

    private fun updateStatue(s: Statue, dt: Float) {
        // gait blend; when stopping, finish the current stride so the feet come together
        s.gait += (s.gaitTarget - s.gait) * min(1f, dt * 7f)
        if (s.gaitTarget == 0f && s.gait > 0.02f) {
            val nextStop = (floor(s.phase / PIF) + 1f) * PIF
            s.phase = min(nextStop - 1e-3f, s.phase + dt * 6f)
        }
        val step = floor(s.phase / PIF).toInt()
        if (step != s.lastStep) {
            if (s.gait > 0.3f) stepDust(s, step and 1)
            s.lastStep = step
        }
        // where to look
        var ty = 0f
        if (lookFocusOn && !s.acting) {
            val dx = lookFocusX - s.x; val dz = lookFocusZ - s.z
            val d2 = dx * dx + dz * dz
            if (d2 < 3.4f * 3.4f && d2 > 0.04f) ty = wrapAngle(atan2(dx, dz) - s.yaw).coerceIn(-1.1f, 1.1f)
        }
        s.lookYaw += (ty - s.lookYaw) * min(1f, dt * 4f)
        s.wobble = max(0f, s.wobble - dt * 2.2f)
        if (s.crack <= 0f) s.tremble = max(0f, s.tremble - dt * 3f)

        // compose the pose
        val p = s.pose
        p.set(s.act)
        val rg = s.model.rig
        if (s.ready > 0.002f) p.add(Poses.ready(s.type).pose(s.model.skel), smooth(s.ready))
        val t = time + s.seed
        p.rot(rg.chest, 0.9f * sin(t * 1.25f))
        p.rot(rg.rChest, 0.7f * sin(t * 1.1f))
        p.rot(rg.lookHead, 0.8f * sin(t * 0.61f), 1.5f * sin(t * 0.37f))
        p.rot(rg.neck, 1.2f * sin(t * 0.8f), 1.5f * sin(t * 0.43f))
        if (s.gait > 0.002f) gait(s, p)
        val lk = s.lookYaw / Pose.DEG
        p.rot(rg.lookChest, 0f, lk * 0.35f)
        p.rot(rg.lookHead, 0f, lk * 0.6f)
        if (s.tremble > 0f) {
            val a = 1.6f * s.tremble
            p.rot(0, rnd(-a, a) * 0.4f, 0f, rnd(-a, a) * 0.4f)
            p.rot(rg.chest, rnd(-a, a), rnd(-a, a), 0f)
            p.rot(rg.head, rnd(-a, a), rnd(-a, a), 0f)
        }
        if (s.wobble > 0f) {
            val w = s.wobble * s.wobble * 6f * sin(time * 22f)
            p.rot(rg.spine, w); p.rot(rg.neck, w * 1.5f); p.rot(rg.mid, w * 0.3f); p.rot(rg.top, w * 0.5f); p.rot(rg.rChest, w)
        }
        // world transform (yaw about Y, uniform scale) and skinning
        val c = cos(s.yaw); val sn = sin(s.yaw); val sc = s.scale
        val wm = s.world
        wm[0] = c * sc; wm[1] = 0f; wm[2] = -sn * sc; wm[3] = 0f
        wm[4] = 0f; wm[5] = sc; wm[6] = 0f; wm[7] = 0f
        wm[8] = sn * sc; wm[9] = 0f; wm[10] = c * sc; wm[11] = 0f
        wm[12] = s.x; wm[13] = s.y; wm[14] = s.z; wm[15] = 1f
        Skin.compute(s.model.skel, p, wm, s.bones)
    }

    /** Procedural locomotion layered over the action pose. */
    private fun gait(s: Statue, p: Pose) {
        val rg = s.model.rig
        val w = s.gait
        val ph = s.phase
        val sn = sin(ph); val cs = cos(ph)
        fun biped(a: Float, b: Float, legLen: Float, arms: Float) {
            p.rot(rg.thighL, -a * sn * w); p.rot(rg.thighR, a * sn * w)
            val kl = b * max(0f, cs) + 6f; val kr = b * max(0f, -cs) + 6f
            p.rot(rg.shinL, kl * w); p.rot(rg.shinR, kr * w)
            p.rot(rg.footL, -(-a * sn + kl) * 0.6f * w); p.rot(rg.footR, -(a * sn + kr) * 0.6f * w)
            p.t[1] -= legLen * (1f - cos(a * Pose.DEG * abs(sn) * w))
            p.rot(rg.pelvis, 0f, 6f * sn * w, 2.5f * sn * w)
            p.rot(rg.spine, 4f * w, -5f * sn * w)
            p.rot(rg.armL, arms * sn * w); p.rot(rg.armR, -arms * sn * w)
            p.rot(rg.head, -2f * w, 2f * sn * w)
        }
        when (s.type) {
            Piece.PAWN -> biped(26f, 46f, 0.5f, 7f)
            Piece.KING -> biped(22f, 40f, 0.7f, 0f)
            Piece.BISHOP -> biped(15f, 24f, 0.58f, 4f)
            Piece.QUEEN -> {
                p.t[1] += (0.05f + 0.01f * sin(ph * 2f)) * w
                p.rot(rg.thighL, -6f * sn * w); p.rot(rg.thighR, 6f * sn * w)
                p.rot(rg.spine, 4f * w)
                p.rot(rg.armL, 4f * sn * w, 0f, 6f * w); p.rot(rg.armR, -4f * sn * w, 0f, -6f * w)
            }
            Piece.KNIGHT -> {
                fun leg(u: Int, l: Int, phs: Float, front: Boolean) {
                    p.rot(u, -24f * sin(phs) * w)
                    p.rot(l, (if (front) 42f else -36f) * max(0f, cos(phs)) * w)
                }
                leg(rg.flU, rg.flL, ph, true); leg(rg.brU, rg.brL, ph, false)
                leg(rg.frU, rg.frL, ph + PIF, true); leg(rg.blU, rg.blL, ph + PIF, false)
                p.t[1] += 0.012f * abs(sn) * w
                p.rot(rg.body, 1.5f * sin(ph * 2f) * w)
                p.rot(rg.neck, 4f * sin(ph * 2f + 0.6f) * w)
                p.rot(rg.tail, 0f, 8f * sn * w)
                p.rot(rg.rPelvis, 3f * sin(ph * 2f + 1f) * w)
            }
            else -> { // the tower hops
                p.t[1] += 0.075f * abs(sn) * w
                p.rot(0, 5f * sin(ph * 2f) * w)
                p.rot(rg.top, -3f * sin(ph * 2f) * w)
            }
        }
    }

    // ------------------------------------------------------------------ ambience: fire, embers, dust in the air

    private var moteTimer = 0f

    private fun ambient(dt: Float) {
        val w = world ?: return
        for (b in w.braziers) {
            val n = (dt * 70f + Random.nextFloat()).toInt()
            repeat(n) {
                val a = Random.nextFloat() * 6.283f; val rr = sqrt(Random.nextFloat()) * 0.32f
                particles.spawn(Sprite.FIRE, b[0] + cos(a) * rr, b[1] - 0.06f, b[2] + sin(a) * rr,
                    rnd(-0.08f, 0.08f), rnd(0.55f, 1.05f), rnd(-0.08f, 0.08f), rnd(0.45f, 0.85f), rnd(0.12f, 0.22f) * (1.1f - rr),
                    1f, 1f, 1f, 0.75f, growRate = -0.12f, dragK = 0.6f, gravity = 0.3f, fade = 0.12f)
            }
            if (Random.nextFloat() < dt * 6f) {
                particles.spawn(Sprite.SPARK, b[0] + rnd(-0.2f, 0.2f), b[1] + 0.05f, b[2] + rnd(-0.2f, 0.2f),
                    rnd(-0.3f, 0.3f), rnd(0.8f, 1.8f), rnd(-0.3f, 0.3f), rnd(1.2f, 2.4f), rnd(0.005f, 0.009f),
                    2.5f, 0.9f, 0.25f, 1f, dragK = 0.8f, gravity = 0.25f, streak = 0.03f, fade = 0.05f)
            }
            if (Random.nextFloat() < dt * 3f) {
                particles.spawn(Sprite.SMOKE, b[0] + rnd(-0.1f, 0.1f), b[1] + 0.45f, b[2] + rnd(-0.1f, 0.1f),
                    rnd(-0.05f, 0.05f), rnd(0.3f, 0.5f), rnd(-0.05f, 0.05f), rnd(3f, 4.5f), 0.25f,
                    0.02f, 0.018f, 0.017f, 0.5f, growRate = 0.35f, dragK = 0.2f, fade = 0.15f)
            }
        }
        moteTimer += dt
        while (moteTimer > 0.06f) {
            moteTimer -= 0.06f
            particles.spawn(Sprite.MOTE, rnd(-6f, 6f), rnd(0.1f, 3.2f), rnd(-6f, 6f), rnd(-0.03f, 0.03f), rnd(-0.02f, 0.03f), rnd(-0.03f, 0.03f),
                rnd(5f, 9f), rnd(0.006f, 0.013f), 0.5f, 0.55f, 0.65f, 0.6f, fade = 0.3f)
        }
    }

    // ------------------------------------------------------------------ render

    private fun setupFrame() {
        val aspect = viewW.toFloat() / viewH
        val fovY = if (aspect < 1f) 0.92f else 0.68f
        val tanY = tan(fovY / 2)
        val tanX = tanY * aspect
        val pitch = lerp(camPitch, battlePitch, battleMix).coerceIn(0.2f, 1.45f)
        val fit = max(4.55f / tanX + 4.1f * cos(camPitch), 6.3f / tanY)
        val dist = lerp(fit * zoom, battleDist, battleMix)
        val yaw = camYaw + wrapAngle(battleYaw - camYaw) * battleMix
        // handheld drift and impact shake
        val tr = trauma * trauma
        val hx = 0.004f * sin(realTime * 0.53f) + tr * 0.05f * sin(realTime * 41f)
        val hy = 0.003f * sin(realTime * 0.71f + 1f) + tr * 0.05f * sin(realTime * 37f + 2f)
        val cp = cos(pitch + hy); val sp = sin(pitch + hy)
        val ex = focusX + dist * sin(yaw + hx) * cp
        val ey = focusY + dist * sp
        val ez = focusZ + dist * cos(yaw + hx) * cp
        fp.eye[0] = ex; fp.eye[1] = ey; fp.eye[2] = ez
        val view = M4.lookAt(ex, ey, ez, focusX, focusY, focusZ)
        val proj = M4.perspective(fovY, aspect, 0.15f, 90f)
        System.arraycopy(view, 0, fp.view, 0, 16)
        System.arraycopy(proj, 0, fp.proj, 0, 16)
        System.arraycopy(M4.mul(proj, view), 0, fp.vp, 0, 16)
        fp.camRight[0] = view[0]; fp.camRight[1] = view[4]; fp.camRight[2] = view[8]
        fp.camUp[0] = view[1]; fp.camUp[1] = view[5]; fp.camUp[2] = view[9]

        // moonlight from a high window
        val sx = 0.52f; val sy = 0.74f; val sz = 0.42f
        val sl = sqrt(sx * sx + sy * sy + sz * sz)
        fp.sunDir[0] = sx / sl; fp.sunDir[1] = sy / sl; fp.sunDir[2] = sz / sl
        fp.sunCol[0] = 1.25f; fp.sunCol[1] = 1.45f; fp.sunCol[2] = 2.0f
        val lv = M4.lookAt(fp.sunDir[0] * 20f, fp.sunDir[1] * 20f, fp.sunDir[2] * 20f, 0f, 0f, 0f)
        val lp = M4.ortho(-7.6f, 7.6f, -7.6f, 7.6f, 4f, 40f)
        System.arraycopy(M4.mul(lp, lv), 0, fp.lightVP, 0, 16)
        fp.sky[0] = 0.064f; fp.sky[1] = 0.08f; fp.sky[2] = 0.124f
        fp.ground[0] = 0.03f; fp.ground[1] = 0.024f; fp.ground[2] = 0.02f

        // brazier fire
        val w = world!!
        for (i in 0 until 4) {
            val b = w.braziers[i]
            val fl = 0.82f + 0.12f * sin(realTime * 9.1f + i * 2f) + 0.08f * sin(realTime * 23.7f + i * 5f)
            fp.ptPos[i * 4] = b[0]; fp.ptPos[i * 4 + 1] = b[1] + 0.25f; fp.ptPos[i * 4 + 2] = b[2]; fp.ptPos[i * 4 + 3] = 0.22f
            fp.ptCol[i * 3] = 3.0f * fl; fp.ptCol[i * 3 + 1] = 1.5f * fl; fp.ptCol[i * 3 + 2] = 0.68f * fl
        }
        fp.fog[0] = 0.016f; fp.fog[1] = 0.02f; fp.fog[2] = 0.031f; fp.fog[3] = 0.04f
        fp.fogH[0] = Ground.FLOOR; fp.fogH[1] = 1.4f; fp.fogH[2] = 0.22f; fp.fogH[3] = 0.035f
        fp.time = time
        fp.flash[0] = flashCol[0]; fp.flash[1] = flashCol[1]; fp.flash[2] = flashCol[2]; fp.flash[3] = flash
        fp.aberr = 0.012f + 0.05f * aberrKick
        fp.exposure = 1.15f
        fp.bloomAmt = 0.14f
        fp.sat = 0.84f
        fp.vignette = 0.55f
        fp.grain = 0.045f
    }

    private fun teamUniforms(p: Program, l: TeamLook) {
        p.vec3("uAlbedo", l.albedo)
        p.vec4("uVein", l.vein)
        p.vec3("uGrimeCol", l.grime)
        p.vec3("uDustCol", l.dust)
        p.vec3("uFreshCol", l.fresh)
        p.vec3("uGildCol", l.gild)
        p.vec3("uEmberCol", l.ember)
        p.f("uSpeck", l.speck)
        p.f("uWrap", l.wrap)
        p.f("uRoughK", l.roughK)
    }

    private fun drawHall(p: Program, depth: Boolean) {
        val w = world ?: return
        p.use()
        p.mat4("uModel", IDENTITY)
        if (!depth) {
            p.f("uStatue", 0f)
            p.vec3("uAlbedo", 0.5f, 0.5f, 0.5f)
            p.vec4("uVein", 0f, 0f, 0f, 0f)
            p.vec3("uGrimeCol", 0.035f, 0.03f, 0.026f)
            p.vec3("uDustCol", 0.22f, 0.2f, 0.18f)
            p.vec3("uFreshCol", 0.3f, 0.3f, 0.3f)
            p.vec3("uGildCol", 0.6f, 0.45f, 0.2f)
            p.vec3("uEmberCol", HALL_EMBER)
            p.f("uEmber", 1f)
            p.f("uSpeck", 0f); p.f("uWrap", 0.05f); p.f("uRoughK", 1f)
            p.f("uWear", 0.9f)
            p.vec3("uNoiseOfs", 0f, 0f, 0f)
            p.f("uDissolve", 0f)
            p.vec4("uCrack", 0f, 0f, 0f, 0f)
            p.vec4("uGlow", 0f, 0f, 0f, 0f)
            p.f("uFreshGlow", 0f)
        }
        w.pieces.bind()
        if (!depth) w.pieces.draw(p, 0)
        w.pieces.draw(p, 1)
    }

    private val IDENTITY = M4.identity()
    private val GLOW_SEL = floatArrayOf(1f, 0.75f, 0.35f)
    private val GLOW_CHECK = floatArrayOf(1.6f, 0.15f, 0.08f)

    private fun drawStatue(p: Program, s: Statue, sq: Int, depth: Boolean) {
        val m = s.model
        val gpu = m.gpu ?: return
        p.mat4v("uBones", s.bones, s.n)
        var lod = 1
        if (!depth) {
            val dx = s.x - fp.eye[0]; val dy = s.y + 0.5f - fp.eye[1]; val dz = s.z - fp.eye[2]
            lod = if (dx * dx + dy * dy + dz * dz < 12f * 12f) 0 else 1
            teamUniforms(p, look(s))
            p.vec3("uNoiseOfs", s.noiseOfs)
            p.f("uWear", s.wear)
            p.f("uEmber", s.ember)
            p.f("uDissolve", s.dissolve)
            if (s.crack > 0f) {
                p.vec4("uCrack", s.crackOrigin[0], s.crackOrigin[1], s.crackOrigin[2], s.crack)
                p.vec3v("uSeeds", m.seeds, Shaders.MAX_SEEDS)
                p.i("uSeedCount", m.seedCount)
            } else p.vec4("uCrack", 0f, 0f, 0f, 0f)
            var g = s.glow
            var gc = GLOW_SEL
            val idle = !busy
            if (sq >= 0 && sq == checkSq && idle) { g = max(g, 0.5f + 0.35f * sin(time * 6f)); gc = GLOW_CHECK }
            else if (sq >= 0 && sq == selected) g = max(g, 0.35f + 0.12f * sin(time * 5f))
            p.vec4("uGlow", gc[0], gc[1], gc[2], g)
        }
        gpu.bind()
        gpu.draw(p, lod)
    }

    private fun drawStatues(p: Program, depth: Boolean) {
        p.use()
        if (!depth) { p.f("uStatue", 1f); p.f("uFreshGlow", 0f) }
        for (sq in 0 until 64) statues[sq]?.let { drawStatue(p, it, sq, depth) }
        for (s in doomed) drawStatue(p, s, -1, depth)
    }

    private fun drawChunks(p: Program, depth: Boolean) {
        if (rubble.chunks.isEmpty()) return
        p.use()
        if (!depth) {
            p.f("uStatue", 1f)
            p.vec4("uCrack", 0f, 0f, 0f, 0f)
            p.vec4("uGlow", 0f, 0f, 0f, 0f)
            p.f("uEmber", 1f)
            p.f("uWear", 1f)
        }
        var team = 0
        for (c in rubble.chunks) {
            val gpu = c.model.gpu ?: continue
            p.mat4("uModel", c.matrix)
            if (!depth) {
                if (c.team != team) { team = c.team; teamUniforms(p, if (team == Piece.WHITE) WHITE_LOOK else BLACK_LOOK) }
                p.vec3("uNoiseOfs", c.noiseOfs)
                p.f("uDissolve", c.dissolve)
                p.f("uFreshGlow", max(0f, 1.6f - c.age * 1.1f))
            }
            gpu.bind()
            gpu.draw(p, c.model.data.frags[c.frag].mesh)
        }
    }

    private fun drawPebbles(p: Program, depth: Boolean, count: Int) {
        if (count == 0) return
        val w = world ?: return
        p.use()
        if (!depth) {
            p.f("uStatue", 1f)
            teamUniforms(p, WHITE_LOOK)
            p.vec3("uNoiseOfs", 0f, 0f, 0f)
            p.f("uWear", 0.6f)
            p.f("uDissolve", 0f)
            p.vec4("uCrack", 0f, 0f, 0f, 0f)
            p.vec4("uGlow", 0f, 0f, 0f, 0f)
            p.f("uFreshGlow", 0f)
            p.f("uEmber", 0f)
        }
        GLES30.glBindVertexArray(pebbleVao)
        w.pieces.drawInstanced(p, w.pebbleIndex, count)
    }

    private fun writeSprites(): Int {
        val buf = r.spriteBuf
        buf.clear()
        var n = 0
        fun put(t: Int, x: Float, y: Float, z: Float, size: Float, cr: Float, cg: Float, cb: Float, a: Float,
                ax: Float = 0f, ay: Float = 0f, az: Float = 0f, rot: Float = 0f, seed: Float = 0f) {
            if (buf.remaining() < Sprite.FLOATS) return
            buf.put(x).put(y).put(z).put(size).put(cr).put(cg).put(cb).put(a)
            buf.put(ax).put(ay).put(az).put(t.toFloat()).put(seed).put(0f).put(0f).put(rot)
            n++
        }
        // contact shadows first: they darken what is already drawn
        for (s in statues) if (s != null) put(Sprite.SHADOW, s.x, 0.006f, s.z, s.model.radius * 2.1f, 0f, 0f, 0f, 0.5f * (1f - s.dissolve))
        for (s in doomed) put(Sprite.SHADOW, s.x, 0.006f, s.z, s.model.radius * 2.1f, 0f, 0f, 0f, 0.5f)
        n += particles.write(buf, true)
        // board marks
        if (!busy) {
            if (lastFrom >= 0 && lastTo >= 0) {
                for (sq in intArrayOf(lastFrom, lastTo)) put(Sprite.SQUARE, sqX(sq), 0.007f, sqZ(sq), 0.5f, 0.9f, 0.55f, 0.2f, 0.35f)
            }
            if (checkSq >= 0) {
                val pulse = 0.6f + 0.4f * sin(time * 6f)
                put(Sprite.GROUND_GLOW, sqX(checkSq), 0.008f, sqZ(checkSq), 0.85f, 2.2f, 0.25f, 0.1f, pulse)
                put(Sprite.RUNE, sqX(checkSq), 0.009f, sqZ(checkSq), 0.55f, 2.4f, 0.3f, 0.1f, pulse, rot = -time * 0.8f)
            }
            if (selected >= 0) {
                put(Sprite.GROUND_GLOW, sqX(selected), 0.008f, sqZ(selected), 0.7f, 1.6f, 1.0f, 0.45f, 0.55f)
                put(Sprite.RUNE, sqX(selected), 0.009f, sqZ(selected), 0.52f, 2.2f, 1.5f, 0.7f, 0.95f, rot = time * 0.5f)
            }
            val pulse = 1f + 0.1f * sin(time * 4f)
            for (t in targets) {
                if (t in captureTargets) put(Sprite.RUNE, sqX(t), 0.009f, sqZ(t), 0.5f * pulse, 2.6f, 0.55f, 0.18f, 0.95f, rot = -time * 0.6f)
                else put(Sprite.DOT, sqX(t), 0.009f, sqZ(t), 0.2f * pulse, 0.9f, 1.4f, 2.2f, 0.95f)
            }
        }
        n += particles.write(buf, false)
        // brazier halos in the haze
        world?.let { w ->
            for ((i, b) in w.braziers.withIndex()) {
                val fl = 0.85f + 0.15f * sin(realTime * 9.1f + i * 2f)
                put(Sprite.GLOW, b[0], b[1] + 0.25f, b[2], 1.5f, 0.5f * fl, 0.2f * fl, 0.06f * fl, 1f)
            }
        }
        // pale shafts of moonlight
        for (k in 0 until 3) {
            val ox = -2.6f + k * 2.7f; val oz = 1.5f - k * 1.6f
            val l = 9f
            val cx = ox + fp.sunDir[0] * l * 0.5f; val cy = fp.sunDir[1] * l * 0.5f; val cz = oz + fp.sunDir[2] * l * 0.5f
            put(Sprite.BEAM, cx, cy, cz, 0.55f + 0.2f * k, 0.022f, 0.028f, 0.042f, 1f,
                fp.sunDir[0] * l, fp.sunDir[1] * l, fp.sunDir[2] * l, seed = k * 3.7f)
        }
        return n
    }

    private fun render() {
        setupFrame()
        val w = world ?: return
        r.pebbleBuf.clear()
        val pebbles = rubble.writePebbles(r.pebbleBuf)
        r.uploadPebbles(pebbles)
        // The moonlight never moves, so its 2048x2048 shadow map only needs redrawing while statues
        // or rubble move; idle statues only breathe, which a refresh every two seconds keeps up with.
        if ((shadowStale || tier >= 2 || shadowAge > 2f) && r.beginShadow(fp)) {
            drawHall(r.depthRigid, true)
            drawStatues(r.depthSkin, true)
            drawChunks(r.depthRigid, true)
            drawPebbles(r.depthInst, true, pebbles)
            r.endShadow()
            shadowStale = false
            shadowAge = 0f
        }
        r.beginMain(fp)
        if (debugOff and 8 == 0) drawStatues(r.stoneSkin, false)
        drawChunks(r.stoneRigid, false)
        if (debugOff and 4 == 0) drawHall(r.stoneRigid, false)
        drawPebbles(r.stoneInst, false, pebbles)
        if (debugOff and 2 == 0) r.drawFloor(fp, FLOOR_COL, w.occluders, w.frameHalf)
        if (debugOff and 1 == 0) r.drawSprites(fp, writeSprites(), w.frameHalf)
        r.finish(fp)
    }
}
