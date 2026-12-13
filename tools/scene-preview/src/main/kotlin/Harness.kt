import com.magicchess.arena.*
import com.magicchess.engine.*
import org.lwjgl.BufferUtils
import org.lwjgl.egl.EGL
import org.lwjgl.egl.EGL10.*
import org.lwjgl.egl.EGL12.EGL_RENDERABLE_TYPE
import org.lwjgl.egl.EGL12.eglBindAPI
import org.lwjgl.egl.EGL14.EGL_OPENGL_ES_API
import org.lwjgl.egl.EGL15.EGL_OPENGL_ES3_BIT
import org.lwjgl.opengles.GLES
import org.lwjgl.opengles.GLES20
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

var W = 540
var H = 1170

fun initEgl() {
    val display = eglGetDisplay(0L)
    val maj = BufferUtils.createIntBuffer(1); val min = BufferUtils.createIntBuffer(1)
    check(eglInitialize(display, maj, min)) { "eglInitialize failed" }
    EGL.createDisplayCapabilities(display, maj[0], min[0])
    eglBindAPI(EGL_OPENGL_ES_API)
    val attribs = BufferUtils.createIntBuffer(32).put(intArrayOf(
        EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_NONE)).flip()
    val configs = BufferUtils.createPointerBuffer(1)
    val num = BufferUtils.createIntBuffer(1)
    check(eglChooseConfig(display, attribs, configs, num) && num[0] > 0) { "no config" }
    val cfg = configs[0]
    val surf = eglCreatePbufferSurface(display, cfg, BufferUtils.createIntBuffer(5).put(intArrayOf(EGL_WIDTH, maxOf(W, 1920), EGL_HEIGHT, maxOf(H, 1920), EGL_NONE)).flip())
    val ctx = eglCreateContext(display, cfg, EGL_NO_CONTEXT, BufferUtils.createIntBuffer(3).put(intArrayOf(0x3098, 3, EGL_NONE)).flip())
    check(ctx != EGL_NO_CONTEXT) { "no context" }
    check(eglMakeCurrent(display, surf, surf, ctx))
    GLES.createCapabilities()
    println("GL: " + GLES20.glGetString(GLES20.GL_RENDERER) + " / " + GLES20.glGetString(GLES20.GL_VERSION))
}

fun save(name: String) {
    val buf = BufferUtils.createByteBuffer(W * H * 4)
    GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
    val img = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until H) for (x in 0 until W) {
        val i = ((H - 1 - y) * W + x) * 4
        img.setRGB(x, y, ((buf[i].toInt() and 255) shl 16) or ((buf[i + 1].toInt() and 255) shl 8) or (buf[i + 2].toInt() and 255))
    }
    File("out").mkdirs()
    ImageIO.write(img, "png", File("out/$name.png"))
    val err = GLES20.glGetError()
    println("saved $name" + if (err != 0) "  (GL error 0x${err.toString(16)})" else "")
}

lateinit var scene: Scene
var clock = 0f

fun step(seconds: Float) {
    var t = 0f
    while (t < seconds - 1e-4f) { scene.simulate(1f / 30f); t += 1f / 30f; clock += 1f / 30f }
}

/** Renders and saves a frame. Waking the scene keeps the shadow map fresh for stills of hand-set poses. */
fun shot(name: String) { scene.wake(0.01f); scene.frame(0f); save(name) }

/** Reads the raw HDR scene target and reports NaN / Inf pixels; writes a mask and a plain tone-mapped image. */
fun probe(name: String) {
    scene.frame(0f)
    val rf = Scene::class.java.getDeclaredField("r").apply { isAccessible = true }.get(scene) as Renderer
    val st = Renderer::class.java.getDeclaredField("sceneTarget").apply { isAccessible = true }.get(rf) as com.magicchess.arena.Target
    val w = st.w; val h = st.h
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, st.fbo)
    val fb = BufferUtils.createFloatBuffer(w * h * 4)
    GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_FLOAT, fb)
    println("probe read err=0x" + GLES20.glGetError().toString(16))
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    var nan = 0; var inf = 0; var neg = 0; var maxV = 0f
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val mask = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until h) for (x in 0 until w) {
        val i = ((h - 1 - y) * w + x) * 4
        val r: Float = fb.get(i); val g: Float = fb.get(i + 1); val b: Float = fb.get(i + 2)
        var m = 0
        if (r.isNaN() || g.isNaN() || b.isNaN()) { nan++; m = 0xff0000 }
        else if (r.isInfinite() || g.isInfinite() || b.isInfinite()) { inf++; m = 0x00ff00 }
        else {
            if (r < 0f || g < 0f || b < 0f) { neg++; m = 0x0000ff; if (neg < 12) println("  neg at $x,$y = $r $g $b a=${fb.get(i + 3)}") }
            maxV = Math.max(maxV, Math.max(r, Math.max(g, b)))
        }
        fun tm(v: Float) = if (v.isNaN()) 0 else (255f * Math.pow((v / (1f + v)).toDouble().coerceIn(0.0, 1.0), 1 / 2.2).toFloat()).toInt()
        img.setRGB(x, y, (tm(r) shl 16) or (tm(g) shl 8) or tm(b))
        mask.setRGB(x, y, m)
    }
    ImageIO.write(img, "png", File("out/${name}_raw.png"))
    ImageIO.write(mask, "png", File("out/${name}_mask.png"))
    println("probe $name ${w}x$h nan=$nan inf=$inf neg=$neg max=$maxV")
}

/** Minimal FEN: piece placement and side to move. */
fun fen(f: String): Position {
    val parts = f.split(" ")
    val b = IntArray(64)
    var rank = 7; var file = 0
    for (c in parts[0]) {
        when {
            c == '/' -> { rank--; file = 0 }
            c.isDigit() -> file += c - '0'
            else -> {
                val t = when (c.lowercaseChar()) { 'p' -> Piece.PAWN; 'n' -> Piece.KNIGHT; 'b' -> Piece.BISHOP; 'r' -> Piece.ROOK; 'q' -> Piece.QUEEN; else -> Piece.KING }
                b[rank * 8 + file] = if (c.isUpperCase()) t else -t
                file++
            }
        }
    }
    val side = if (parts.getOrNull(1) == "b") Piece.BLACK else Piece.WHITE
    return Position(b, side, 0, -1, 0, 1)
}

fun sq(s: String) = (s[0] - 'a') + (s[1] - '1') * 8

fun find(p: Position, u: String): Move {
    val from = sq(u.substring(0, 2)); val to = sq(u.substring(2, 4))
    return p.legalMoves().first { it.from == from && it.to == to && (u.length < 5 || it.promo == Piece.QUEEN) }
}

/** Plays [u] from [p], saving a frame every [every] seconds. */
fun record(tag: String, p: Position, u: String, every: Float = 0.25f, max: Int = 40, first: Float = 0f): Position {
    val m = find(p, u)
    var done = false
    scene.playMove(p, m) { done = true }
    var k = 0
    step(first)
    while (!done && k < max) {
        shot("${tag}_%02d".format(k)); k++
        step(every)
    }
    var guard = 0
    while (!done && guard++ < 900) step(1f / 30f)
    step(0.6f)
    shot("${tag}_end")
    println("$tag: $u done=$done")
    return p.make(m)
}

fun main(args: Array<String>) {
    val which = if (args.isEmpty()) setOf("overview") else args.toSet()
    if ("land" in which) { W = 1280; H = 720 }
    if ("menu" in which) { W = (System.getenv("MENU_W") ?: "540").toInt(); H = W * 1400 / 1080 }
    System.getenv("SIZE")?.split("x")?.let { W = it[0].toInt(); H = it[1].toInt() }
    initEgl()
    scene = Scene(object : SceneListener {
        override fun onSound(s: Sfx) { println("  %.2f sfx %s".format(clock, s)) }
        override fun onImpact(attackerType: Int, victimType: Int) { println("  impact $attackerType -> $victimType") }
    })
    scene.assets = AssetSource { File("../../app/src/main/assets/models/$it").inputStream() }
    if ("android" in which) { androidOrder(); return }
    if ("pacing" in which) { pacingCheck(); return }
    if ("measure" in which) { measure(); return }
    val sheets = args.filter { it.startsWith("poses") || it.startsWith("pair") }
    if (sheets.isNotEmpty()) {
        scene.initGl()
        scene.resize(W, H)
        for (a in sheets) {
            val spec = a.substringAfter("=", "")
            if (a.startsWith("poses")) poseSheet(if (spec.isEmpty()) TYPE_NAMES.keys.toList() else spec.split(",").map { typeOf(it) })
            else spec.split(",").forEach { pr -> pairSheet(typeOf(pr.substringBefore("/")), typeOf(pr.substringAfter("/"))) }
        }
        return
    }
    val t0 = System.nanoTime()
    scene.initGl()
    println("initGl %.1f s".format((System.nanoTime() - t0) / 1e9))
    scene.resize(W, H)

    fun setup(p: Position, side: Int = Piece.WHITE) {
        scene.setBoard(p.board)
        scene.setCameraSide(side)
        step(0.5f)
    }

    if ("saver" in which) scene.setBatterySaver(true)
    if ("top" in which) {
        // the still view from above for two players; scenarios named with it start from it too
        scene.overhead = true
        setup(Position.initial()); shot("top_start")
        setup(fen("r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/3P1N2/PPP2PPP/RNBQK2R w")); shot("top_mid")
    }
    if ("overview" in which || "land" in which) {
        val p = Position.initial()
        setup(p)
        val t = System.nanoTime(); shot("ov_start"); println("frame %.2f s".format((System.nanoTime() - t) / 1e9))
        probe("ov_start")
        if ("probe" in which) {
            for (f in listOf(13, 7, 11)) { scene.debugOff = f; probe("ov_off$f") }
            scene.debugOff = 0
            return
        }
        scene.zoomBy(0.42f); scene.orbit(0.35f, -0.42f); step(2f); shot("ov_close_white")
        scene.resetCamera(Piece.BLACK); scene.zoomBy(0.45f); scene.orbit(-0.3f, -0.4f); step(3f); shot("ov_close_black")
        scene.resetCamera(Piece.WHITE); step(3f)
        scene.selected = sq("g1"); scene.targets = listOf(sq("f3"), sq("h3")); step(0.6f); shot("ov_select")
        scene.selected = -1; scene.targets = emptyList()
    }
    if ("menu" in which) {
        // stills for the main menu backdrop: the board sits high in the frame, the floor in front stays under the menu
        val p = Position.initial()
        setup(p)
        fun cam(yaw: Float, pitch: Float, zoom: Float, ahead: Float, fy: Float = 0.3f) {
            for ((k, v) in listOf("camYaw" to yaw, "camYawTarget" to yaw, "camPitch" to pitch, "zoom" to zoom,
                    "focusX" to ahead * kotlin.math.sin(yaw), "focusY" to fy, "focusZ" to ahead * kotlin.math.cos(yaw))) {
                val f = scene.javaClass.getDeclaredField(k); f.isAccessible = true; f.setFloat(scene, v)
            }
        }
        val shots = System.getenv("MENU_SHOTS") ?: "0.42,0.36,0.5,2.6;0.3,0.3,0.42,3.2;-0.45,0.42,0.48,2.2;0.6,0.33,0.4,3.0"
        // eye at distance r and height h on bearing yaw; the board centre lands at fraction frac from the top
        fun eyeCam(yaw: Float, r: Float, h: Float, frac: Float) {
            val tanY = kotlin.math.tan(0.46f)
            val tanX = tanY * W / H
            val pitch = kotlin.math.atan2(h - 0.5f, r) + kotlin.math.atan((1f - 2f * frac) * tanY)
            val zoom = 0.5f
            val dist = zoom * maxOf(4.55f / tanX + 4.1f * kotlin.math.cos(pitch), 6.3f / tanY)
            val cp = kotlin.math.cos(pitch)
            val ex = r * kotlin.math.sin(yaw); val ez = r * kotlin.math.cos(yaw)
            for ((k, v) in listOf("camYaw" to yaw, "camYawTarget" to yaw, "camPitch" to pitch, "zoom" to zoom,
                    "focusX" to ex - dist * kotlin.math.sin(yaw) * cp, "focusY" to h - dist * kotlin.math.sin(pitch),
                    "focusZ" to ez - dist * kotlin.math.cos(yaw) * cp)) {
                val f = scene.javaClass.getDeclaredField(k); f.isAccessible = true; f.setFloat(scene, v)
            }
        }
        for ((i, spec) in shots.split(";").withIndex()) {
            val e = spec.trim().startsWith("e")
            val v = spec.trim().removePrefix("e").split(",").filter { it.isNotBlank() }.map { it.trim().toFloat() }
            // the focus eases back to the board centre while time runs, so aim again before the still
            val aim = { if (e) eyeCam(v[0], v[1], v[2], v[3]) else cam(v[0], v[1], v[2], v[3], v.getOrElse(4) { 0.3f }) }
            aim(); step(3f); aim()
            repeat(4) { scene.frame(0f) }
            shot("menu_$i")
        }
    }
    if ("pawn" in which) {
        val p = fen("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w")
        setup(p)
        record("pawn", p, "e4d5")
    }
    if ("knight" in which) {
        val p = fen("r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w")
        setup(p)
        record("knight", p, "f3e5")
    }
    if ("bishop" in which) {
        val p = fen("rnbqkbnr/pppp1ppp/8/4p3/2B1P3/8/PPPP1PPP/RNBQK1NR w")
        setup(p)
        record("bishop", p, "c4f7")
    }
    if ("rook" in which) {
        val p2 = fen("rnbqkbnr/pppppppp/8/R7/8/8/1PPPPPPP/1NBQKBNR w")
        setup(p2)
        record("rook", p2, "a5a7")
    }
    if ("queen" in which) {
        val p = fen("rnbqkbnr/pppp1ppp/8/4p2Q/4P3/8/PPPP1PPP/RNB1KBNR w")
        setup(p)
        record("queen", p, "h5f7")
    }
    if ("king" in which) {
        val p = fen("rnbqkbnr/pppppppp/8/8/8/8/PPPPpPPP/RNBQKBNR w")
        setup(p)
        record("king", p, "e1e2")
    }
    if ("castle" in which) {
        val p = Position(fen("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w").board, Piece.WHITE, Position.WK or Position.WQ, -1, 0, 1)
        setup(p)
        record("castle", p, "e1g1", every = 0.4f)
    }
    if ("promo" in which) {
        val p = fen("4k3/1P6/8/8/8/8/8/4K3 w")
        setup(p)
        record("promo", p, "b7b8q", every = 0.3f)
    }
    if ("walk" in which) {
        val p = Position.initial()
        setup(p)
        scene.zoomBy(0.5f); scene.orbit(0.9f, -0.35f); step(2f)
        record("walk", p, "e2e4", every = 0.12f)
    }
    if ("defeat" in which) {
        val g2 = Game()
        for (u in listOf("f2f3", "e7e5", "g2g4")) g2.play(find(g2.pos, u))
        setup(g2.pos)
        val after = record("mate", g2.pos, "d8h4", every = 0.6f)
        var done = false
        scene.playDefeat(after.kingSquare(Piece.WHITE), Piece.BLACK) { done = true }
        var k = 0
        while (!done && k < 30) { shot("defeat_%02d".format(k)); k++; step(0.3f) }
        println("defeat done=$done")
    }
}

/**
 * Replays the order Android's GLSurfaceView uses: events queued by the game screen in onCreate run on the GL
 * thread before the surface exists, so the board is set up (and, when the player takes Black, the computer's
 * first move starts) before initGl. Then the surface arrives, frames run, and the context is lost and rebuilt.
 */
fun androidOrder() {
    val start = Position.initial()
    fun phase(name: String, block: () -> Unit) {
        try { block(); println("android: $name ok") } catch (t: Throwable) {
            println("android: $name FAILED: $t"); t.printStackTrace(); throw t
        }
    }
    phase("queued events before the surface") {
        scene.setBoard(start.board)
        scene.setCameraSide(Piece.BLACK)
        scene.selected = -1; scene.targets = emptyList(); scene.captureTargets = emptySet()
        scene.lastFrom = -1; scene.lastTo = -1; scene.checkSq = -1
        scene.playMove(start, find(start, "e2e4")) { println("android: first move finished") }
    }
    phase("surface created") { scene.initGl() }
    phase("surface changed") { scene.resize(W, H) }
    phase("frames") { repeat(90) { scene.frame(1f / 30f) } }
    shot("android_first")
    phase("context lost and rebuilt") { scene.initGl(); scene.resize(W, H); repeat(30) { scene.frame(1f / 30f) } }
    shot("android_rebuilt")
    phase("new game and a capture") {
        val p = fen("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w")
        scene.setBoard(p.board)
        scene.setCameraSide(Piece.WHITE)
        var done = false
        scene.playMove(p, find(p, "e4d5")) { done = true }
        var guard = 0
        while (!done && guard++ < 900) scene.frame(1f / 30f)
        println("android: capture done=$done")
    }
    shot("android_capture")
}

/** Prints each model's full height and the height of the figure without the weapon carried above it. */
fun measure() {
    val weapon = mapOf("pawn" to "handR", "bishop" to "handL", "knight" to "rForeR", "queen" to "handR", "king" to "handR")
    for (n in listOf("pawn", "knight", "bishop", "rook", "queen", "king")) {
        val d = File("../../app/src/main/assets/models/$n.mcm").inputStream().use { ModelData.load(it) }
        val m = d.meshes[0]
        val wb = weapon[n]?.let { w -> d.bones.indexOfFirst { it.name == w } } ?: -1
        var top = 0f; var topW = 0f
        for (i in 0 until m.vcount) {
            val y = m.y(i)
            val b0 = m.vertices.get(i * MeshData.STRIDE + 16).toInt() and 0xFF
            if (b0 == wb) topW = maxOf(topW, y) else top = maxOf(top, y)
        }
        println("%-7s height %.3f  figure %.3f (%.2f)  weapon top %.3f".format(n, m.hi[1], top, top / m.hi[1], topW))
    }
}

// ---------------------------------------------------------------------- pose sheets

val TYPE_NAMES = linkedMapOf(Piece.PAWN to "pawn", Piece.KNIGHT to "knight", Piece.BISHOP to "bishop",
    Piece.ROOK to "rook", Piece.QUEEN to "queen", Piece.KING to "king")

fun typeOf(n: String) = TYPE_NAMES.entries.first { it.value == n }.key

fun field(name: String): java.lang.reflect.Field = Scene::class.java.getDeclaredField(name).apply { isAccessible = true }

/** Points the battle camera at (fx, fy, fz) from bearing [yaw] and [pitch], [dist] away, with no easing. */
fun aim(fx: Float, fy: Float, fz: Float, yaw: Float, pitch: Float, dist: Float) {
    for ((k, v) in listOf("battleX" to fx, "battleY" to fy, "battleZ" to fz, "focusX" to fx, "focusY" to fy, "focusZ" to fz,
            "battleYaw" to yaw, "camYaw" to yaw, "camYawTarget" to yaw, "battlePitch" to pitch, "camPitch" to pitch,
            "battleDist" to dist, "battleMix" to 1f)) field(k).setFloat(scene, v)
    field("battle").setBoolean(scene, true)
}

@Suppress("UNCHECKED_CAST")
fun statueAt(s: Int) = (field("statues").get(scene) as Array<Statue?>)[s]!!

fun tipOf(s: Statue): FloatArray =
    Scene::class.java.getDeclaredMethod("weaponTip", Statue::class.java).apply { isAccessible = true }.invoke(scene, s) as FloatArray

fun contactOf(s: Statue, b: Blow): FloatArray =
    Scene::class.java.getDeclaredMethod("contactPoint", Statue::class.java, Blow::class.java).apply { isAccessible = true }.invoke(scene, s, b) as FloatArray

fun rangeOf(b: Blow, o: Statue): Float =
    Scene::class.java.getDeclaredMethod("range", Blow::class.java, Statue::class.java).apply { isAccessible = true }.invoke(scene, b, o) as Float

fun grab(): BufferedImage {
    val buf = BufferUtils.createByteBuffer(W * H * 4)
    GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
    val img = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until H) for (x in 0 until W) {
        val i = ((H - 1 - y) * W + x) * 4
        img.setRGB(x, y, ((buf[i].toInt() and 255) shl 16) or ((buf[i + 1].toInt() and 255) shl 8) or (buf[i + 2].toInt() and 255))
    }
    return img
}

fun label(g: java.awt.Graphics2D, text: String, x: Int, y: Int) {
    g.font = Font("SansSerif", Font.BOLD, 20)
    g.color = Color.BLACK; g.drawString(text, x + 9, y + 25)
    g.color = Color.WHITE; g.drawString(text, x + 8, y + 24)
}

/** Every pose of each type, seen from the front-right and from the side. */
fun poseSheet(types: List<Int>) {
    for (t in types) {
        val name = TYPE_NAMES.getValue(t)
        val cat = Poses.catalog(t)
        val b = IntArray(64); b[sq("d4")] = t
        scene.setBoard(b)
        val s = statueAt(sq("d4"))
        val views = floatArrayOf(-0.8f, 1.5708f)
        val sheet = BufferedImage(W * cat.size, H * views.size, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        for ((i, pr) in cat.withIndex()) {
            s.yaw = 0f
            s.act.set(pr.second.pose(s.model.skel))
            for ((j, vy) in views.withIndex()) {
                aim(s.x, s.height * 0.5f, s.z, vy, 0.15f, s.height * 2.3f)
                scene.frame(0f)
                g.drawImage(grab(), i * W, j * H, null)
            }
            label(g, pr.first, i * W, 0)
            val tip = tipOf(s)
            println("%-7s %-12s tip ahead %5.2f  up %5.2f  left %5.2f".format(name, pr.first, tip[2] - s.z, tip[1], tip[0] - s.x))
        }
        g.dispose()
        ImageIO.write(sheet, "png", File("out/poses_$name.png"))
        println("saved poses_$name")
    }
}

/** The moment of contact for each of [att]'s blows against [def]: blocked, and landing. */
fun pairSheet(att: Int, def: Int) {
    val an = TYPE_NAMES.getValue(att); val dn = TYPE_NAMES.getValue(def)
    val blows = Poses.blows(att)
    val b = IntArray(64); b[sq("d4")] = att; b[sq("d5")] = -def
    scene.setBoard(b)
    val a = statueAt(sq("d4")); val v = statueAt(sq("d5"))
    val views = floatArrayOf(1.5708f, 0.75f)
    val sheet = BufferedImage(W * blows.size * 2, H * views.size, BufferedImage.TYPE_INT_RGB)
    val g = sheet.createGraphics()
    for ((i, blow) in blows.withIndex()) {
        val gap = rangeOf(blow, v)
        for ((k, blocked) in listOf(true, false).withIndex()) {
            a.x = 0f; a.z = gap / 2; a.yaw = Math.PI.toFloat()
            v.x = 0f; v.z = -gap / 2; v.yaw = 0f
            a.act.set(blow.strike.pose(a.model.skel))
            v.act.set((if (blocked) Poses.block(def) else Poses.guard(def)).pose(v.model.skel))
            val col = i * 2 + k
            for ((j, vy) in views.withIndex()) {
                aim(0f, 0.6f, 0f, vy, 0.18f, 3.1f)
                scene.frame(0f)
                g.drawImage(grab(), col * W, j * H, null)
            }
            label(g, "${blow.name} ${if (blocked) "blocked" else "lands"}", col * W, 0)
            val tip = contactOf(a, blow)
            val dx = tip[0] - v.x; val dz = tip[2] - v.z
            println("%s/%s %-7s gap %.2f  tip from defender %.2f (ahead of it %.2f)  height %.2f of %.2f".format(
                an, dn, blow.name, gap, kotlin.math.sqrt(dx * dx + dz * dz), dz, tip[1], v.body))
        }
    }
    g.dispose()
    ImageIO.write(sheet, "png", File("out/pair_${an}_$dn.png"))
    println("saved pair_${an}_$dn")
}

/**
 * Checks the signals the app paces its frames by: the scene's liveliness tier (2 full rate, 1 markers,
 * 0 ambient) through idling, a selection and a capture, and that the cached idle shadow map matches a fresh one.
 */
fun pacingCheck() {
    scene.initGl()
    scene.resize(W, H)
    val p = fen("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w")
    scene.setBoard(p.board)
    scene.setCameraSide(Piece.WHITE)
    var t = 0f
    var last = -1
    val spent = FloatArray(3)
    var frames = 0
    var shadows = 0
    val shadowAge = field("shadowAge")
    // steps the scene the way the app's pacer draws it: 60, 30 or 20 frames a second by tier
    fun run(seconds: Float) {
        var s = 0f
        while (s < seconds - 1e-4f) {
            val dt = when (scene.tier) { 2 -> 1f / 60f; 1 -> 1f / 30f; else -> 1f / 20f }
            spent[scene.tier] += dt
            scene.frame(dt); s += dt; t += dt
            frames++
            if (shadowAge.getFloat(scene) == 0f) shadows++
            if (scene.tier != last) { println("pacing: %6.2fs tier %d".format(t, scene.tier)); last = scene.tier }
        }
    }
    run(3.5f)
    // an idle frame reuses the shadow map drawn up to two seconds ago; it should match a fresh one
    scene.frame(0f); val cached = grab(); save("pacing_cached")
    scene.wake(0.01f); scene.frame(0f); val fresh = grab(); save("pacing_fresh")
    var sum = 0L
    var off = 0
    for (y in 0 until H) for (x in 0 until W) {
        val a = cached.getRGB(x, y); val b = fresh.getRGB(x, y)
        for (k in 0 until 3) {
            val d = kotlin.math.abs(((a shr (k * 8)) and 255) - ((b shr (k * 8)) and 255))
            sum += d
            if (d > 8) off++
        }
    }
    println("pacing: cached shadow vs fresh: mean difference %.3f of 255, %d of %d values off by more than 8".format(
        sum / (3.0 * W * H), off, 3 * W * H))
    println("pacing: selecting e4")
    scene.selected = sq("e4"); scene.targets = listOf(sq("d5")); scene.captureTargets = setOf(sq("d5")); scene.wake()
    run(2.5f)
    scene.selected = -1; scene.targets = emptyList(); scene.captureTargets = emptySet()
    // Captures in a row: a pawn takes a pawn, the queen takes two pawns and a bishop takes the queen. After
    // each, the rubble should come to rest on the board and the scene drop back to the ambient rate.
    val rub = field("rubble").get(scene) as com.magicchess.arena.Rubble
    fun sunk() = rub.chunks.count { c ->
        val m = c.rotM
        var deepest = 0f
        for (k in 0 until c.hull.size / 3) {
            val hx = c.hull[k * 3]; val hy = c.hull[k * 3 + 1]; val hz = c.hull[k * 3 + 2]
            val px = c.pos[0] + m[0] * hx + m[3] * hy + m[6] * hz
            val py = c.pos[1] + m[1] * hx + m[4] * hy + m[7] * hz
            val pz = c.pos[2] + m[2] * hx + m[5] * hy + m[8] * hz
            deepest = maxOf(deepest, com.magicchess.arena.Ground.y(px, pz) - py)
        }
        deepest > 0.01f
    }
    var pos = p
    for (u in listOf("e4d5", "d8d5", "b1c3", "d5g2", "f1g2")) {
        var done = false
        val m = find(pos, u)
        scene.playMove(pos, m) { done = true }
        scene.wake()
        var guard = 0
        while (!done && guard++ < 400) run(0.05f)
        pos = pos.make(m)
        val finished = t
        while (scene.tier == 2 && t - finished < 6f) run(0.05f)
        println("pacing: %s finished at %.2fs, ambient rate %s; rubble %d fragments, %d moving, %d sunk into the board".format(
            u, finished, if (scene.tier < 2) "after %.2fs".format(t - finished) else "not reached in 6 s",
            rub.chunks.size, rub.chunks.count { !it.sleeping }, sunk()))
        run(1f)
    }
    println("pacing: seconds at tier 0/1/2 = %.1f / %.1f / %.1f".format(spent[0], spent[1], spent[2]))
    println("pacing: %d frames and %d shadow passes in %.1f s, where a steady 60 a second draws %d of each".format(
        frames, shadows, t, kotlin.math.round(t * 60f).toInt()))
}
