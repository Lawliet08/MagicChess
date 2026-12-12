import com.magicchess.arena.*
import com.magicchess.engine.*
import org.lwjgl.BufferUtils
import org.lwjgl.PointerBuffer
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

const val W = 540
const val H = 1170

fun initEgl() {
    val display = eglGetDisplay(0L)
    val maj = BufferUtils.createIntBuffer(1); val min = BufferUtils.createIntBuffer(1)
    check(eglInitialize(display, maj, min)) { "eglInitialize failed" }
    EGL.createDisplayCapabilities(display, maj[0], min[0])
    eglBindAPI(EGL_OPENGL_ES_API)
    val attribs = BufferUtils.createIntBuffer(32).put(intArrayOf(
        EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_DEPTH_SIZE, 24, EGL_NONE)).flip()
    val configs = BufferUtils.createPointerBuffer(1)
    val num = BufferUtils.createIntBuffer(1)
    check(eglChooseConfig(display, attribs, configs, num) && num[0] > 0) { "no config" }
    val cfg = configs[0]
    val surf = eglCreatePbufferSurface(display, cfg, BufferUtils.createIntBuffer(5).put(intArrayOf(EGL_WIDTH, W, EGL_HEIGHT, H, EGL_NONE)).flip())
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
    println("saved $name")
}

lateinit var scene: Scene
fun step(seconds: Float) { var t = 0f; while (t < seconds) { scene.frame(1f / 30f); t += 1f / 30f } }

fun mv(g: Game, u: String): Move {
    val from = (u[0] - 'a') + (u[1] - '1') * 8; val to = (u[2] - 'a') + (u[3] - '1') * 8
    return g.pos.legalMoves().first { it.from == from && it.to == to && (u.length < 5 || it.promo == Piece.QUEEN) }
}

fun playAnimated(g: Game, u: String, shots: List<Pair<Float, String>>) {
    val m = mv(g, u); val before = g.pos; g.play(m)
    var done = false
    scene.playMove(before, m) { done = true }
    var t = 0f
    for ((at, name) in shots) { step(at - t); t = at; scene.frame(0f); save(name) }
    var guard = 0
    while (!done && guard++ < 600) scene.frame(1f / 30f)
    println("move $u done=$done")
}

fun main(args: Array<String>) {
    initEgl()
    scene = Scene(object : SceneListener {
        override fun onSound(s: Sfx) { println("  sfx $s") }
        override fun onImpact(attackerType: Int, victimType: Int) { println("  impact $attackerType -> $victimType") }
    })
    scene.initGl()
    scene.resize(W, H)
    val g = Game()
    scene.setBoard(g.pos.board)
    scene.setCameraSide(Piece.WHITE)
    step(1f); scene.frame(0f); save("01_start")

    for (u in listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "f3g5", "d7d5", "e4d5")) { val m = mv(g, u); g.play(m) }
    scene.setBoard(g.pos.board)
    // selection highlight on the f6 knight capturing d5
    scene.selected = 45; scene.targets = listOf(35, 28, 30, 39, 62); scene.captureTargets = setOf(35, 28)
    step(0.5f); scene.frame(0f); save("02_select")
    scene.selected = -1; scene.targets = emptyList(); scene.captureTargets = emptySet()
    playAnimated(g, "f6d5", listOf(0.9f to "03_knight_windup", 1.45f to "04_knight_impact", 1.75f to "05_debris"))
    playAnimated(g, "g5f7", listOf(1.3f to "06_knight2_strike", 1.6f to "07_knight2_debris"))
    step(1.0f); scene.frame(0f); save("08_after")
    // queen bolt: Qd8xf7?  use black queen... play e8f7 king capture instead to show king
    playAnimated(g, "e8f7", listOf(0.75f to "09_king_windup", 1.05f to "10_king_impact"))
    // close-up orbit view
    scene.orbit(0.9f, -0.35f); scene.zoomBy(0.6f)
    step(1.0f); scene.frame(0f); save("11_orbit_close")
    // queen cast: Qf3+ then ... make a position with queen capture
    scene.orbit(-0.9f, 0.35f); scene.zoomBy(1 / 0.6f)
    playAnimated(g, "d1f3", listOf())
    playAnimated(g, "f7g8", listOf())
    playAnimated(g, "f3d5", listOf(0.6f to "12_queen_cast", 0.85f to "13_queen_bolt", 1.2f to "14_queen_hit"))
    // fool's mate defeat
    val g2 = Game()
    for (u in listOf("f2f3", "e7e5", "g2g4")) g2.play(mv(g2, u))
    scene.setBoard(g2.pos.board)
    playAnimated(g2, "d8h4", listOf())
    var done = false
    scene.playDefeat(g2.pos.kingSquare(Piece.WHITE), Piece.BLACK) { done = true }
    step(1.0f); scene.frame(0f); save("15_topple")
    step(0.5f); scene.frame(0f); save("16_king_shatter")
    step(0.8f); scene.frame(0f); save("17_victory")
    var gd = 0; while (!done && gd++ < 600) scene.frame(1f / 30f)
    println("defeat done=$done; status=${g2.status()}")
}
