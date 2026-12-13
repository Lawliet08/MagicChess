package com.magicchess.arena

import android.annotation.TargetApi
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

interface ArenaCallbacks {
    fun onSquareTapped(sq: Int)
    fun onSound(s: Sfx)
    fun onImpact(attackerType: Int, victimType: Int)
    fun onGlError(msg: String)
}

/**
 * GLSurfaceView hosting the 3D [Scene]. All scene access happens on the GL thread via [run]. Anything that
 * goes wrong there is reported through [ArenaCallbacks.onGlError] instead of taking the app down.
 */
class ArenaView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : GLSurfaceView(ctx, attrs) {

    var callbacks: ArenaCallbacks? = null
    private val main = Handler(Looper.getMainLooper())

    // touched only on the GL thread
    private var failed = false
    private var reported = false

    /** Runs [block] on the GL thread, turning a failure into a message for the player. */
    private inline fun guard(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            failed = true
            Log.e("MagicChess", "3D view failed while $what", t)
            if (!reported) {
                reported = true
                val msg = "${t.javaClass.simpleName}: ${t.message ?: "no details"} (while $what)"
                main.post { callbacks?.onGlError(msg) }
            }
        }
    }

    val scene = Scene(object : SceneListener {
        override fun onSound(s: Sfx) { main.post { callbacks?.onSound(s) } }
        override fun onImpact(attackerType: Int, victimType: Int) { main.post { callbacks?.onImpact(attackerType, victimType) } }
    })

    private val renderer = object : Renderer {
        private var last = 0L
        private var wasLively = false
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // a new GL context (first start, or after the old one was lost): rebuild everything on it
            failed = false
            guard("starting the 3D view") { scene.initGl() }
            last = 0L
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            if (!failed) guard("sizing the 3D view") { scene.resize(width, height) }
        }

        override fun onDrawFrame(gl: GL10?) {
            if (failed) return
            val now = SystemClock.uptimeMillis()
            var dt = if (last == 0L) 0.016f else (now - last) / 1000f
            // Idle frames come far apart. The first full-rate frame after them is stepped like a normal
            // one, so a move starts smoothly instead of jumping ahead.
            val lively = scene.tier >= 2
            if (lively && !wasLively) dt = min(dt, 0.017f)
            wasLively = lively
            last = now
            guard("drawing") { scene.frame(dt) }
        }
    }

    init {
        scene.assets = AssetSource { ctx.assets.open("models/$it") }
        setEGLContextClientVersion(3)
        setEGLConfigChooser(Es3ConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Run [block] against the scene on the GL thread (possibly before the GL surface exists). */
    fun run(block: Scene.() -> Unit) {
        lastInput = SystemClock.uptimeMillis()
        queueEvent { if (!failed) guard("updating the board") { scene.block(); scene.wake() } }
    }

    // ------------------------------------------------------------------ frame pacing
    //
    // The view draws on demand. On each vsync the pacer decides whether a frame is due: 60 a second
    // while statues fight or the camera moves, 30 while a selection or check marker pulses, and 20
    // when only the braziers and dust drift (10 after a long idle). Redrawing the whole HDR scene at the
    // display's 90-120 Hz while nothing moves only heats the phone and drains the battery.

    private var pacing = false
    private var lastFrame = 0L
    private var lastInput = 0L
    private var thermalStatus = 0

    /**
     * Battery saver: the pacer keeps to the rates it uses on a warm phone (30, 20 and 12 frames a second),
     * and the scene renders a lighter image (see [Scene.setBatterySaver]).
     */
    var batterySaver = false
        set(on) {
            field = on
            scene.halfRate = on || thermalStatus >= 1
            queueEvent { scene.setBatterySaver(on) }
        }
    private val thermal = if (Build.VERSION.SDK_INT >= 29) ThermalWatch(ctx) { onThermal(it) } else null

    private val pacer = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!pacing) return
            Choreographer.getInstance().postFrameCallback(this)
            // due a little early (0.8 of the interval) so that vsync jitter never halves the rate
            if (frameTimeNanos - lastFrame >= 800_000_000L / targetFps()) {
                lastFrame = frameTimeNanos
                requestRender()
            }
        }
    }

    private fun targetFps(): Int {
        val quiet = SystemClock.uptimeMillis() - lastInput
        val slow = thermalStatus >= 1 || batterySaver // a warm phone (PowerManager.THERMAL_STATUS_LIGHT), or the saver
        return when {
            scene.tier >= 2 || quiet < 1200 -> if (slow) 30 else 60
            scene.tier == 1 -> if (slow) 20 else 30
            quiet > 45_000 -> 10
            else -> if (slow) 12 else 20
        }
    }

    private fun onThermal(status: Int) {
        thermalStatus = status
        scene.halfRate = status >= 1 || batterySaver
        if (status >= 2) queueEvent { scene.coolDown(status) } // THERMAL_STATUS_MODERATE and above
    }

    override fun onResume() {
        super.onResume()
        lastInput = SystemClock.uptimeMillis()
        thermal?.start()
        if (!pacing) {
            pacing = true
            Choreographer.getInstance().postFrameCallback(pacer)
        }
    }

    override fun onPause() {
        pacing = false
        Choreographer.getInstance().removeFrameCallback(pacer)
        thermal?.stop()
        super.onPause()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        super.surfaceCreated(holder)
        // The pacer never needs more than 60 frames a second, so let a 90-120 Hz panel drop to 60.
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                holder.surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            } catch (t: Throwable) {
                Log.w("MagicChess", "frame rate hint refused", t)
            }
        }
    }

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
                lastInput = SystemClock.uptimeMillis() // a finger is down: answer it at full rate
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

    /** Reports the platform's thermal status (none, light, moderate, severe...) as it changes. */
    @TargetApi(29)
    private class ThermalWatch(ctx: Context, private val onChange: (Int) -> Unit) : PowerManager.OnThermalStatusChangedListener {
        private val pm = ctx.getSystemService(PowerManager::class.java)
        private var on = false

        fun start() {
            if (on || pm == null) return
            on = true
            onChange(pm.currentThermalStatus)
            pm.addThermalStatusListener(this)
        }

        fun stop() {
            if (!on || pm == null) return
            on = false
            pm.removeThermalStatusListener(this)
        }

        override fun onThermalStatusChanged(status: Int) = onChange(status)
    }

    /**
     * The scene renders into its own multisampled HDR buffers, so the window only needs plain 8-bit RGB:
     * no depth, no stencil, no multisampling. Like the platform's default chooser this asks for exact 8-bit
     * channels, rather than taking EGL's first pick (which can be a 10-bit or multisampled config).
     */
    private class Es3ConfigChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val es3 = 0x40 // EGL_OPENGL_ES3_BIT_KHR
            val spec = intArrayOf(EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT, EGL10.EGL_NONE)
            val num = IntArray(1)
            if (!egl.eglChooseConfig(display, spec, null, 0, num) || num[0] <= 0) {
                throw IllegalStateException("No OpenGL ES 3 configuration available")
            }
            val configs = arrayOfNulls<EGLConfig>(num[0])
            egl.eglChooseConfig(display, spec, configs, num[0], num)
            val value = IntArray(1)
            fun attr(c: EGLConfig, a: Int) = if (egl.eglGetConfigAttrib(display, c, a, value)) value[0] else 99
            val all = configs.take(num[0]).filterNotNull()
            val rgb8 = all.filter {
                attr(it, EGL10.EGL_RED_SIZE) == 8 && attr(it, EGL10.EGL_GREEN_SIZE) == 8 && attr(it, EGL10.EGL_BLUE_SIZE) == 8
            }
            // hardware-accelerated first, then the fewest samples, the least depth and stencil, and no alpha
            return rgb8.minByOrNull {
                (if (attr(it, EGL10.EGL_CONFIG_CAVEAT) == EGL10.EGL_NONE) 0 else 1_000_000) +
                    attr(it, EGL10.EGL_SAMPLES) * 10000 + attr(it, EGL10.EGL_DEPTH_SIZE) * 100 +
                    attr(it, EGL10.EGL_STENCIL_SIZE) * 2 + (if (attr(it, EGL10.EGL_ALPHA_SIZE) == 0) 0 else 1)
            } ?: all.firstOrNull() ?: throw IllegalStateException("No OpenGL ES 3 configuration available")
        }
    }
}
