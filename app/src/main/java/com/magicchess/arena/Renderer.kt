package com.magicchess.arena

import android.opengl.GLES30
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Per-frame camera, lighting and grading values handed to the [Renderer]. */
class FrameParams {
    val view = FloatArray(16)
    val proj = FloatArray(16)
    val vp = FloatArray(16)
    val eye = FloatArray(3)
    val camRight = FloatArray(3)
    val camUp = FloatArray(3)
    val lightVP = FloatArray(16)
    val sunDir = FloatArray(3)
    val sunCol = FloatArray(3)
    val sky = FloatArray(3)
    val ground = FloatArray(3)
    val ptPos = FloatArray(16)
    val ptCol = FloatArray(12)
    val fog = FloatArray(4)
    val fogH = FloatArray(4)
    var time = 0f
    val flash = FloatArray(4)
    var sat = 0.86f
    var vignette = 0.5f
    var aberr = 0.012f
    var exposure = 1f
    var bloomAmt = 0.1f
    var grain = 0.05f
}

/**
 * Owns the GL pipeline: moonlight shadow map, multisampled HDR scene, bloom and the final grade.
 * The [Scene] draws its objects between the begin/finish calls.
 */
class Renderer {
    lateinit var stoneSkin: Program
    lateinit var stoneRigid: Program
    lateinit var stoneInst: Program
    lateinit var depthSkin: Program
    lateinit var depthRigid: Program
    lateinit var depthInst: Program
    private lateinit var floorProg: Program
    private lateinit var spriteProg: Program
    private lateinit var prefilter: Program
    private lateinit var down: Program
    private lateinit var up: Program
    private lateinit var composite: Program

    var noise = 0
    lateinit var shadow: ShadowMap
    var shadowOn = true
    var outScale = 1f
        private set

    private var hdrInternal = GLES30.GL_RGBA16F
    private var hdrFormat = GLES30.GL_RGBA
    private var hdrType = GLES30.GL_HALF_FLOAT
    private var floatTargets = true
    private var maxSamples = 4

    /** Fraction of the screen resolution the scene renders at, and the MSAA sample count. */
    var renderScale = 1f
    var samples = 4
    private var msaa: MsaaTarget? = null
    private var sceneTarget: Target? = null
    private val bloom = ArrayList<Target>()
    var screenW = 1
        private set
    var screenH = 1
        private set
    var w = 1
        private set
    var h = 1
        private set

    private var floorVao = 0
    private var spriteVao = 0
    private var spriteInst = 0
    private var emptyVao = 0
    var pebbleVbo = 0
        private set
    val spriteBuf = floatBuffer(MAX_SPRITES * Sprite.FLOATS)
    val pebbleBuf = floatBuffer(1000 * 12)

    companion object {
        const val MAX_SPRITES = 6000
        const val SHADOW_SIZE = 2048
        private val DEPTH_ONLY = intArrayOf(GLES30.GL_DEPTH_ATTACHMENT)
        private val COLOR_ONLY = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
        private val WINDOW_COLOR = intArrayOf(GLES30.GL_COLOR)
    }

    fun init() {
        val defs = "#define MAX_BONES ${Shaders.MAX_BONES}\n#define MAX_SEEDS ${Shaders.MAX_SEEDS}\n"
        stoneSkin = Program(Shaders.STONE_VS, Shaders.STONE_FS, defs + "#define SKINNED\n")
        stoneRigid = Program(Shaders.STONE_VS, Shaders.STONE_FS, defs + "#define RIGID\n")
        stoneInst = Program(Shaders.STONE_VS, Shaders.STONE_FS, defs + "#define INSTANCED\n")
        depthSkin = Program(Shaders.STONE_VS, Shaders.DEPTH_FS, defs + "#define SKINNED\n")
        depthRigid = Program(Shaders.STONE_VS, Shaders.DEPTH_FS, defs + "#define RIGID\n")
        depthInst = Program(Shaders.STONE_VS, Shaders.DEPTH_FS, defs + "#define INSTANCED\n")
        floorProg = Program(Shaders.FLOOR_VS, Shaders.FLOOR_FS)
        spriteProg = Program(Shaders.SPRITE_VS, Shaders.SPRITE_FS)
        prefilter = Program(Shaders.FULLSCREEN_VS, Shaders.PREFILTER_FS)
        down = Program(Shaders.FULLSCREEN_VS, Shaders.DOWN_FS)
        up = Program(Shaders.FULLSCREEN_VS, Shaders.UP_FS)
        composite = Program(Shaders.FULLSCREEN_VS, Shaders.COMPOSITE_FS)
        noise = NoiseVolume.create()
        shadow = ShadowMap(SHADOW_SIZE)
        shadowOn = shadow.complete

        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        floatTargets = ext.contains("GL_EXT_color_buffer_float") || ext.contains("GL_EXT_color_buffer_half_float")
        val ms = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_SAMPLES, ms, 0)
        maxSamples = ms[0]
        chooseFormat(floatTargets)

        // floor quad
        val fq = floatBuffer(8)
        fq.put(floatArrayOf(-60f, -60f, 60f, -60f, -60f, 60f, 60f, 60f)).position(0)
        floorVao = genVao()
        GLES30.glBindVertexArray(floorVao)
        val fvbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fvbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 32, fq, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

        // sprites: a corner strip plus per-instance data
        val cq = floatBuffer(8)
        cq.put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0)
        spriteVao = genVao()
        GLES30.glBindVertexArray(spriteVao)
        val cvbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cvbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 32, cq, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        spriteInst = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, spriteInst)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, MAX_SPRITES * Sprite.FLOATS * 4, null, GLES30.GL_DYNAMIC_DRAW)
        for (k in 0 until 4) {
            GLES30.glEnableVertexAttribArray(1 + k)
            GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, Sprite.FLOATS * 4, k * 16)
            GLES30.glVertexAttribDivisor(1 + k, 1)
        }
        emptyVao = genVao()
        pebbleVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pebbleVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 1000 * 48, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindVertexArray(0)
    }

    private fun chooseFormat(float: Boolean) {
        if (float) {
            hdrInternal = GLES30.GL_RGBA16F; hdrFormat = GLES30.GL_RGBA; hdrType = GLES30.GL_HALF_FLOAT; outScale = 1f
        } else {
            hdrInternal = GLES30.GL_RGB10_A2; hdrFormat = GLES30.GL_RGBA; hdrType = GLES30.GL_UNSIGNED_INT_2_10_10_10_REV; outScale = 0.25f
        }
    }

    /** Battery saver: about a megapixel inside with 2x multisampling, instead of 1.7 with 4x. */
    var lean = false

    fun resize(sw: Int, sh: Int) {
        screenW = max(1, sw); screenH = max(1, sh)
        // keep the internal resolution near 1.7 megapixels (1 in battery saver)
        val px = screenW.toFloat() * screenH
        renderScale = min(1f, sqrt((if (lean) 1.0e6f else 1.7e6f) / px))
        samples = min(if (lean) 2 else 4, maxSamples)
        allocate()
    }

    /** Steps quality down after sustained slow frames. Returns false when already at the bottom. */
    fun degrade(): Boolean {
        when {
            samples > 2 -> samples = 2
            renderScale > 0.62f -> renderScale = max(0.6f, renderScale * 0.85f)
            samples > 0 -> samples = 0
            else -> return false
        }
        allocate()
        return true
    }

    private fun allocate() {
        release()
        w = max(1, (screenW * renderScale).roundToInt())
        h = max(1, (screenH * renderScale).roundToInt())
        var st = Target(w, h, hdrInternal, hdrFormat, hdrType, depth = samples == 0)
        if (!st.complete && floatTargets) {
            st.release()
            floatTargets = false
            chooseFormat(false)
            st = Target(w, h, hdrInternal, hdrFormat, hdrType, depth = samples == 0)
        }
        if (!st.complete) {
            st.release()
            hdrInternal = GLES30.GL_RGBA8; hdrType = GLES30.GL_UNSIGNED_BYTE; outScale = 0.5f
            st = Target(w, h, hdrInternal, hdrFormat, hdrType, depth = samples == 0)
        }
        sceneTarget = st
        if (samples > 0) {
            var s = samples
            while (s > 0) {
                val m = MsaaTarget(w, h, hdrInternal, s)
                if (m.complete) { msaa = m; break }
                m.release()
                s /= 2
            }
            if (msaa == null) {
                // no multisampling: render straight into the scene texture
                st.release()
                samples = 0
                sceneTarget = Target(w, h, hdrInternal, hdrFormat, hdrType, depth = true)
            }
        }
        var bw = max(1, w / 2); var bh = max(1, h / 2)
        for (i in 0 until 6) {
            bloom.add(Target(bw, bh, hdrInternal, hdrFormat, hdrType))
            if (bw <= 4 || bh <= 4) break
            bw = max(1, bw / 2); bh = max(1, bh / 2)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun release() {
        msaa?.release(); msaa = null
        sceneTarget?.release(); sceneTarget = null
        for (b in bloom) b.release()
        bloom.clear()
    }

    // ------------------------------------------------------------------ uniforms shared by lit programs

    private fun frameUniforms(p: Program, fp: FrameParams) {
        p.mat4("uVP", fp.vp)
        p.mat4("uLightVP", fp.lightVP)
        p.vec3("uEye", fp.eye)
        p.vec3("uSunDir", fp.sunDir)
        p.vec3("uSunCol", fp.sunCol)
        p.vec3("uSkyCol", fp.sky)
        p.vec3("uGroundCol", fp.ground)
        p.vec4v("uPtPos", fp.ptPos, 4)
        p.vec3v("uPtCol", fp.ptCol, 4)
        p.vec4("uFog", fp.fog)
        p.vec4("uFogH", fp.fogH)
        p.f("uOutScale", outScale)
        p.f("uTime", fp.time)
        p.i("uNoise", 0)
        p.i("uShadowMap", 1)
        p.f("uShadowOn", if (shadowOn) 1f else 0f)
        p.vec2("uShadowTexel", 1f / SHADOW_SIZE, 1f / SHADOW_SIZE)
        p.f("uShadowBias", 0.012f)
        p.f("uBump", 1f)
    }

    private fun bindTextures() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, noise)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadow.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    // ------------------------------------------------------------------ passes

    fun beginShadow(fp: FrameParams): Boolean {
        if (!shadowOn) return false
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadow.fbo)
        GLES30.glViewport(0, 0, SHADOW_SIZE, SHADOW_SIZE)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(1.8f, 3f)
        for (p in listOf(depthSkin, depthRigid, depthInst)) {
            p.use()
            p.mat4("uVP", fp.lightVP)
            p.mat4("uLightVP", fp.lightVP)
            p.f("uShadowBias", 0f)
        }
        return true
    }

    fun endShadow() {
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
    }

    fun beginMain(fp: FrameParams) {
        val fbo = msaa?.fbo ?: sceneTarget!!.fbo
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glClearColor(fp.fog[0] * outScale, fp.fog[1] * outScale, fp.fog[2] * outScale, 1f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        bindTextures()
        for (p in listOf(stoneSkin, stoneRigid, stoneInst, floorProg)) {
            p.use()
            frameUniforms(p, fp)
        }
    }

    fun drawFloor(fp: FrameParams, floorCol: FloatArray, occluders: FloatArray, boardHalf: Float) {
        floorProg.use()
        floorProg.f("uFloorY", Ground.FLOOR)
        floorProg.vec3("uFloorCol", floorCol)
        floorProg.f("uBoardHalf", boardHalf)
        floorProg.vec4v("uOccluders", occluders, 12)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBindVertexArray(floorVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    /** Draws [count] sprites from [spriteBuf] (already filled, smoke first). */
    fun drawSprites(fp: FrameParams, count: Int, boardHalf: Float) {
        if (count <= 0) return
        spriteBuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, spriteInst)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, MAX_SPRITES * Sprite.FLOATS * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * Sprite.FLOATS * 4, spriteBuf)
        spriteProg.use()
        spriteProg.mat4("uVP", fp.vp)
        spriteProg.vec3("uCamRight", fp.camRight)
        spriteProg.vec3("uCamUp", fp.camUp)
        spriteProg.vec3("uEye", fp.eye)
        spriteProg.i("uNoise", 0)
        spriteProg.f("uTime", fp.time)
        spriteProg.f("uOutScale", outScale)
        spriteProg.f("uBoardHalf", boardHalf)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBindVertexArray(spriteVao)
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, count)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    fun uploadPebbles(count: Int) {
        pebbleBuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pebbleVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 1000 * 48, null, GLES30.GL_DYNAMIC_DRAW)
        if (count > 0) GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * 48, pebbleBuf)
    }

    fun finish(fp: FrameParams) {
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        val st = sceneTarget!!
        // The depth buffer is finished with. Discarding it here, while the main pass is still bound, keeps a
        // tiled mobile GPU from writing it out to memory, which costs power on every frame.
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, DEPTH_ONLY, 0)
        msaa?.let {
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, it.fbo)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, st.fbo)
            GLES30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
            GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 2,
                intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_DEPTH_ATTACHMENT), 0)
        }
        // bloom: threshold, blur down, accumulate up
        // Passes that overwrite a whole target discard its old contents first, so the GPU doesn't read
        // them back in. The upsampling passes add onto what is there, so they keep it.
        val b0 = bloom[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, b0.fbo)
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR_ONLY, 0)
        GLES30.glViewport(0, 0, b0.w, b0.h)
        prefilter.use()
        prefilter.i("uSrc", 0)
        prefilter.vec2("uTexel", 1f / st.w, 1f / st.h)
        prefilter.f("uThreshold", 1.0f)
        prefilter.f("uInvScale", 1f / outScale)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, st.tex)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        down.use()
        down.i("uSrc", 0)
        for (i in 1 until bloom.size) {
            val src = bloom[i - 1]; val dst = bloom[i]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fbo)
            GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR_ONLY, 0)
            GLES30.glViewport(0, 0, dst.w, dst.h)
            down.vec2("uTexel", 1f / src.w, 1f / src.h)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        up.use()
        up.i("uSrc", 0)
        up.f("uWeight", 1f)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        for (i in bloom.size - 2 downTo 0) {
            val src = bloom[i + 1]; val dst = bloom[i]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fbo)
            GLES30.glViewport(0, 0, dst.w, dst.h)
            up.vec2("uTexel", 1f / src.w, 1f / src.h)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        // final grade to the screen
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, WINDOW_COLOR, 0)
        GLES30.glViewport(0, 0, screenW, screenH)
        composite.use()
        composite.i("uScene", 0)
        composite.i("uBloom", 1)
        composite.f("uInvScale", 1f / outScale)
        composite.f("uExposure", fp.exposure)
        composite.f("uBloomAmt", fp.bloomAmt / max(1, bloom.size - 1))
        composite.vec4("uFlash", fp.flash)
        composite.f("uSat", fp.sat)
        composite.f("uVignette", fp.vignette)
        composite.f("uAberr", fp.aberr)
        composite.f("uGrain", fp.grain)
        composite.f("uTime", fp.time)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, b0.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, st.tex)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }
}
