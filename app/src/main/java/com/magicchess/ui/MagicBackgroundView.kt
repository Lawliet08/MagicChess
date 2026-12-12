package com.magicchess.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/** Animated great-hall backdrop: enchanted night ceiling, twinkling stars and floating candles. */
class MagicBackgroundView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float)
    private class Candle(val x: Float, val y: Float, val h: Float, val phase: Float, val scale: Float)
    private class Mote(var x: Float, var y: Float, val vy: Float, val phase: Float, val r: Float)

    private val stars = ArrayList<Star>()
    private val candles = ArrayList<Candle>()
    private val motes = ArrayList<Mote>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sky: Shader? = null
    private var floor: Shader? = null
    private var running = true
    private var lastT = 0L

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        sky = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF070B1F.toInt(), 0xFF1A1036.toInt(), 0xFF2A1526.toInt(), 0xFF120A08.toInt()),
            floatArrayOf(0f, 0.45f, 0.8f, 1f), Shader.TileMode.CLAMP)
        floor = RadialGradient(w / 2f, h * 1.05f, h * 0.55f, 0x55FF9A3C, 0x00FF9A3C, Shader.TileMode.CLAMP)
        val rnd = Random(7)
        stars.clear()
        repeat(110) {
            stars.add(Star(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.85f, 0.6f + rnd.nextFloat() * 2.2f,
                rnd.nextFloat() * 6.28f, 0.6f + rnd.nextFloat() * 2f))
        }
        candles.clear()
        val n = 9
        for (i in 0 until n) {
            val s = 0.6f + rnd.nextFloat() * 0.6f
            candles.add(Candle((i + 0.5f) / n * w + (rnd.nextFloat() - 0.5f) * w / n * 0.6f,
                h * (0.005f + rnd.nextFloat() * 0.035f), w * 0.05f * s, rnd.nextFloat() * 6.28f, s))
        }
        motes.clear()
        repeat(28) {
            motes.add(Mote(rnd.nextFloat() * w, rnd.nextFloat() * h, h * (0.01f + rnd.nextFloat() * 0.03f),
                rnd.nextFloat() * 6.28f, 1.5f + rnd.nextFloat() * 2.5f))
        }
    }

    fun setRunning(r: Boolean) {
        running = r
        if (r) invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val now = System.currentTimeMillis()
        val t = (now % 1_000_000L) / 1000f
        val dt = if (lastT == 0L) 0.03f else ((now - lastT).coerceAtMost(100)) / 1000f
        lastT = now

        paint.shader = sky
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = floor
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        for (s in stars) {
            val a = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
            paint.color = 0xFFFFF6D8.toInt()
            paint.alpha = (a * 200).toInt()
            c.drawCircle(s.x, s.y, s.r, paint)
        }
        paint.alpha = 255

        for (m in motes) {
            m.y -= m.vy * dt
            if (m.y < -10) m.y = h + 10
            val x = m.x + sin(t * 0.8f + m.phase) * 12f
            val a = 0.4f + 0.4f * sin(t * 2f + m.phase)
            paint.color = 0xFFFFC870.toInt()
            paint.alpha = (a * 120).toInt()
            c.drawCircle(x, m.y, m.r * 2.5f, paint)
            paint.alpha = (a * 255).toInt()
            c.drawCircle(x, m.y, m.r * 0.8f, paint)
        }
        paint.alpha = 255

        for (cd in candles) drawCandle(c, cd, t)

        if (running) postInvalidateDelayed(33)
        else lastT = 0L
    }

    private fun drawCandle(c: Canvas, cd: Candle, t: Float) {
        val bob = sin(t * 0.9f + cd.phase) * cd.h * 0.12f
        val x = cd.x
        val top = cd.y + bob + cd.h * 0.4f
        val cw = cd.h * 0.22f
        // glow
        val flick = 0.85f + 0.15f * sin(t * 13f + cd.phase * 3) * sin(t * 7f + cd.phase)
        paint.shader = RadialGradient(x, top - cd.h * 0.15f, cd.h * 1.1f * flick,
            0x66FFB347, 0x00FFB347, Shader.TileMode.CLAMP)
        c.drawCircle(x, top - cd.h * 0.15f, cd.h * 1.1f * flick, paint)
        // wax body
        paint.shader = LinearGradient(x - cw / 2, 0f, x + cw / 2, 0f,
            intArrayOf(0xFFCFC2A6.toInt(), 0xFFFFF8E6.toInt(), 0xFFB8A888.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(x - cw / 2, top, x + cw / 2, top + cd.h, cw * 0.25f, cw * 0.25f, paint)
        paint.shader = null
        // wick
        paint.color = 0xFF2B1D10.toInt()
        c.drawRect(x - cw * 0.05f, top - cd.h * 0.06f, x + cw * 0.05f, top, paint)
        // flame
        val fh = cd.h * 0.3f * flick
        val fw = cw * 0.32f
        val path = Path()
        path.moveTo(x, top - cd.h * 0.04f - fh)
        path.quadTo(x + fw * 1.4f, top - cd.h * 0.04f - fh * 0.3f, x, top - cd.h * 0.02f)
        path.quadTo(x - fw * 1.4f, top - cd.h * 0.04f - fh * 0.3f, x, top - cd.h * 0.04f - fh)
        paint.shader = LinearGradient(0f, top - fh, 0f, top, 0xFFFFF7C0.toInt(), 0xFFFF8A1E.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, paint)
        paint.shader = null
    }
}
