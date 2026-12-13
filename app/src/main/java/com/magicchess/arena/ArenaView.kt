package com.magicchess.arena

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs

interface ArenaCallbacks {
    fun onSquareTapped(sq: Int)
    fun onSound(s: Sfx)
    fun onImpact(attackerType: Int, victimType: Int)
    fun onGlError(msg: String)
}

/** GLSurfaceView hosting the 3D [Scene]. All scene access happens on the GL thread via [run]. */
class ArenaView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : GLSurfaceView(ctx, attrs) {

    var callbacks: ArenaCallbacks? = null
    private val main = Handler(Looper.getMainLooper())

    val scene = Scene(object : SceneListener {
        override fun onSound(s: Sfx) { main.post { callbacks?.onSound(s) } }
        override fun onImpact(attackerType: Int, victimType: Int) { main.post { callbacks?.onImpact(attackerType, victimType) } }
    })

    private val renderer = object : Renderer {
        private var last = 0L
        private var failed = false
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            try {
                scene.initGl()
                failed = false
            } catch (t: Throwable) {
                failed = true
                main.post { callbacks?.onGlError(t.message ?: t.toString()) }
            }
            last = 0L
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = scene.resize(width, height)

        override fun onDrawFrame(gl: GL10?) {
            if (failed) return
            val now = SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0.016f else (now - last) / 1000f
            last = now
            scene.frame(dt)
        }
    }

    init {
        scene.assets = AssetSource { ctx.assets.open("models/$it") }
        setEGLContextClientVersion(3)
        setEGLConfigChooser(Es3ConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /** Run [block] against the scene on the GL thread. */
    fun run(block: Scene.() -> Unit) = queueEvent { scene.block() }

    // ------------------------------------------------------------------ touch: tap, orbit, pinch

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var multi = false

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val f = 1f / d.scaleFactor
            this@ArenaView.run { zoomBy(f) }
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                dragging = false; multi = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> multi = true
            MotionEvent.ACTION_MOVE -> {
                if (!multi) {
                    if (!dragging && (abs(e.x - downX) > slop * 1.5f || abs(e.y - downY) > slop * 1.5f)) dragging = true
                    if (dragging) {
                        val dYaw = -(e.x - lastX) / width * PI.toFloat() * 1.2f
                        val dPitch = (e.y - lastY) / height * 2f
                        run { orbit(dYaw, dPitch) }
                    }
                }
                lastX = e.x; lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging && !multi) {
                    val x = e.x; val y = e.y
                    run {
                        val sq = pick(x, y)
                        main.post { callbacks?.onSquareTapped(sq) }
                    }
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    /**
     * The scene renders into its own multisampled HDR buffers, so the window only needs plain RGB:
     * no depth, no multisampling.
     */
    private class Es3ConfigChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val es3 = 0x40 // EGL_OPENGL_ES3_BIT_KHR
            val attempts = listOf(
                intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 0,
                    EGL10.EGL_SAMPLE_BUFFERS, 0, EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_NONE),
                intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_NONE),
                intArrayOf(EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_NONE),
            )
            for (attr in attempts) {
                val num = IntArray(1)
                val configs = arrayOfNulls<EGLConfig>(1)
                if (egl.eglChooseConfig(display, attr, configs, 1, num) && num[0] > 0 && configs[0] != null) return configs[0]!!
            }
            throw IllegalStateException("No OpenGL ES 3 configuration available")
        }
    }
}
