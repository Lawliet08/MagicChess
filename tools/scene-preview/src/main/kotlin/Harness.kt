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
    val surf = eglCreatePbufferSurface(display, cfg, BufferUtils.createIntBuffer(5).put(intArrayOf(EGL_WIDTH, 1920, EGL_HEIGHT, 1920, EGL_NONE)).flip())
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

fun shot(name: String) { scene.frame(0f); save(name) }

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
    initEgl()
    scene = Scene(object : SceneListener {
        override fun onSound(s: Sfx) { println("  %.2f sfx %s".format(clock, s)) }
        override fun onImpact(attackerType: Int, victimType: Int) { println("  impact $attackerType -> $victimType") }
    })
    scene.assets = AssetSource { File("../../app/src/main/assets/models/$it").inputStream() }
    val t0 = System.nanoTime()
    scene.initGl()
    println("initGl %.1f s".format((System.nanoTime() - t0) / 1e9))
    scene.resize(W, H)

    fun setup(p: Position, side: Int = Piece.WHITE) {
        scene.setBoard(p.board)
        scene.setCameraSide(side)
        step(0.5f)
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
