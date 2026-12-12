package com.magicchess.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.magicchess.engine.Game
import com.magicchess.engine.Move
import com.magicchess.engine.Piece
import com.magicchess.engine.Position
import com.magicchess.engine.Square
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class ChessView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    companion object {
        // Filled chess glyphs; U+FE0E forces text (not emoji) rendering.
        private val GLYPH = arrayOf("", "♟︎", "♞︎", "♝︎", "♜︎", "♛︎", "♚︎")
        private val SPELLS = arrayOf(
            "Shatterum!", "Fractis Maxima!", "Petra Ruptis!", "Ignis Flare!",
            "Vortexa!", "Crumblio!", "Fulminus!", "Disjecta!", "Stellaris Burst!", "Umbra Smite!"
        )
        private const val MOVE_MS = 420L
        private const val LIGHT_SQ = 0xFFE6D3A3.toInt()
        private const val DARK_SQ = 0xFF5E4033.toInt()
        private const val GOLD = 0xFFD4AF37.toInt()
    }

    var game: Game? = null
        set(value) { field = value; sync() }
    var flipped = false
        set(value) { field = value; invalidate() }
    /** Colors the human may move (Piece.WHITE / Piece.BLACK). */
    var humanSides: Set<Int> = setOf(Piece.WHITE, Piece.BLACK)
    var inputLocked = false
    var sfx: SoundFx? = null
    var onMoveChosen: ((Move) -> Unit)? = null
    var onPromotion: ((List<Move>, (Move) -> Unit) -> Unit)? = null
    var onSpell: ((String) -> Unit)? = null

    private var displayBoard = IntArray(64)
    private var lastMove: Move? = null
    private var selected = -1
    private var targets: List<Move> = emptyList()

    // ---- animation state ----
    private class Mover(val piece: Int, val from: Int, val to: Int)
    private var movers: List<Mover> = emptyList()
    private var animStart = 0L
    private var animCaptureSq = -1
    private var impactDone = true
    private var animEnd: (() -> Unit)? = null
    val isAnimating get() = movers.isNotEmpty()

    private class Dying(val piece: Int, val x: Float, val y: Float, val start: Long)
    private val dying = ArrayList<Dying>()

    private class Particle(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var life: Float, val maxLife: Float, val color: Int, val size: Float, val gravity: Float,
    )
    private val particles = ArrayList<Particle>()

    private class FloatText(val text: String, val x: Float, val y: Float, val start: Long, val color: Int, val sizeMul: Float)
    private val texts = ArrayList<FloatText>()

    private var lastFrame = 0L

    // ---- geometry ----
    private var ox = 0f
    private var oy = 0f
    private var size = 0f
    private var border = 0f
    private var cell = 0f

    // ---- paints ----
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glyphFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND
    }
    private val glyphShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = 0x99000000.toInt() }
    private val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = GOLD; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
    }
    private var whiteShader: Shader? = null
    private var blackShader: Shader? = null
    private val shaderMatrix = Matrix()
    private val rect = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        size = min(w, h).toFloat()
        ox = (w - size) / 2f
        oy = (h - size) / 2f
        border = size * 0.05f
        cell = (size - 2 * border) / 8f
        glyphFill.textSize = cell * 0.8f
        glyphStroke.textSize = cell * 0.8f
        glyphStroke.strokeWidth = cell * 0.035f
        glyphShadow.textSize = cell * 0.8f
        glyphShadow.maskFilter = BlurMaskFilter(cell * 0.06f, BlurMaskFilter.Blur.NORMAL)
        coordPaint.textSize = border * 0.62f
        whiteShader = LinearGradient(0f, 0f, 0f, cell, 0xFFFFFBEA.toInt(), 0xFFCDB27A.toInt(), Shader.TileMode.CLAMP)
        blackShader = LinearGradient(0f, 0f, 0f, cell, 0xFF4A3A63.toInt(), 0xFF0E0914.toInt(), Shader.TileMode.CLAMP)
    }

    // ------------------------------------------------------------------ state

    fun sync() {
        val g = game ?: return
        displayBoard = g.pos.board.copyOf()
        lastMove = g.moves.lastOrNull()
        clearSelection()
        invalidate()
    }

    fun clearSelection() {
        selected = -1
        targets = emptyList()
        invalidate()
    }

    /** Animate [m] being played from position [before]; [onEnd] runs once the board shows the new position. */
    fun animateMove(before: Position, m: Move, onEnd: () -> Unit) {
        displayBoard = before.board.copyOf()
        val list = ArrayList<Mover>()
        list.add(Mover(before.board[m.from], m.from, m.to))
        displayBoard[m.from] = 0
        if (m.isCastle) {
            val (rf, rt) = when (m.to) {
                6 -> 7 to 5; 2 -> 0 to 3; 62 -> 63 to 61; else -> 56 to 59
            }
            list.add(Mover(before.board[rf], rf, rt))
            displayBoard[rf] = 0
        }
        animCaptureSq = when {
            m.isEnPassant -> m.to - 8 * before.side
            m.isCapture -> m.to
            else -> -1
        }
        impactDone = animCaptureSq < 0
        movers = list
        animStart = SystemClock.uptimeMillis()
        animEnd = onEnd
        clearSelection()
        invalidate()
    }

    fun celebrate(color: Int) {
        val colors = if (color == Piece.WHITE) intArrayOf(GOLD, 0xFFFFF4C2.toInt(), 0xFFFF6B3D.toInt())
        else intArrayOf(0xFF9B6BFF.toInt(), 0xFF5CE1E6.toInt(), 0xFF2EE59D.toInt())
        repeat(6) { k ->
            postDelayed({
                val x = ox + size * (0.2f + Random.nextFloat() * 0.6f)
                val y = oy + size * (0.2f + Random.nextFloat() * 0.5f)
                burst(x, y, 70, colors, speed = cell * 5f, life = 1.6f, gravity = cell * 2f)
                invalidate()
            }, k * 320L)
        }
    }

    // ------------------------------------------------------------------ geometry helpers

    private fun colOf(sq: Int) = if (flipped) 7 - Square.file(sq) else Square.file(sq)
    private fun rowOf(sq: Int) = if (flipped) Square.rank(sq) else 7 - Square.rank(sq)
    private fun sqX(sq: Int) = ox + border + colOf(sq) * cell
    private fun sqY(sq: Int) = oy + border + rowOf(sq) * cell
    private fun cx(sq: Int) = sqX(sq) + cell / 2
    private fun cy(sq: Int) = sqY(sq) + cell / 2

    // ------------------------------------------------------------------ input

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) return true
        if (e.action != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (inputLocked || isAnimating) return true
        val col = ((e.x - ox - border) / cell).toInt()
        val row = ((e.y - oy - border) / cell).toInt()
        if (e.x < ox + border || e.y < oy + border || col !in 0..7 || row !in 0..7) {
            clearSelection(); return true
        }
        val file = if (flipped) 7 - col else col
        val rank = if (flipped) row else 7 - row
        val sq = Square.of(file, rank)
        val pos = g.pos
        if (pos.side !in humanSides) return true

        if (selected >= 0) {
            val ms = targets.filter { it.to == sq }
            if (ms.isNotEmpty()) {
                if (ms.size > 1) {
                    val cb = onPromotion
                    if (cb != null) cb(ms) { chosen -> commit(chosen) } else commit(ms.first { it.promo == Piece.QUEEN })
                } else commit(ms[0])
                return true
            }
        }
        val p = displayBoard[sq]
        if (p != 0 && Piece.color(p) == pos.side && sq != selected) {
            selected = sq
            targets = pos.legalMovesFrom(sq)
            sfx?.play(SoundFx.Fx.SELECT)
            burst(cx(sq), cy(sq), 10, intArrayOf(GOLD, 0xFFFFF4C2.toInt()), speed = cell * 1.2f, life = 0.5f, gravity = -cell * 0.5f)
        } else {
            selected = -1
            targets = emptyList()
        }
        invalidate()
        return true
    }

    private fun commit(m: Move) {
        clearSelection()
        onMoveChosen?.invoke(m)
    }

    // ------------------------------------------------------------------ effects

    private fun burst(x: Float, y: Float, n: Int, colors: IntArray, speed: Float, life: Float, gravity: Float) {
        repeat(n) {
            val a = Random.nextFloat() * 2 * PI.toFloat()
            val s = speed * (0.25f + Random.nextFloat() * 0.75f)
            val l = life * (0.5f + Random.nextFloat() * 0.5f)
            particles.add(Particle(x, y, cos(a) * s, sin(a) * s, l, l, colors[Random.nextInt(colors.size)],
                cell * (0.025f + Random.nextFloat() * 0.045f), gravity))
        }
    }

    private fun impact(sq: Int) {
        val piece = displayBoard[sq]
        if (piece != 0) {
            dying.add(Dying(piece, cx(sq), cy(sq), SystemClock.uptimeMillis()))
            displayBoard[sq] = 0
        }
        val stone = if (piece > 0) intArrayOf(0xFFF3E6C4.toInt(), 0xFFBFA77A.toInt()) else intArrayOf(0xFF3B2F4A.toInt(), 0xFF6E5A8A.toInt())
        burst(cx(sq), cy(sq), 26, stone, speed = cell * 3.2f, life = 0.9f, gravity = cell * 6f)
        burst(cx(sq), cy(sq), 40, intArrayOf(GOLD, 0xFFFF7A2E.toInt(), 0xFFFFF1A8.toInt(), 0xFF8FD3FF.toInt()),
            speed = cell * 4.5f, life = 0.8f, gravity = cell * 0.5f)
        val spell = SPELLS[Random.nextInt(SPELLS.size)]
        texts.add(FloatText(spell, cx(sq), cy(sq) - cell * 0.6f, SystemClock.uptimeMillis(), 0xFFFFD866.toInt(), 0.42f))
        onSpell?.invoke(spell)
        sfx?.play(SoundFx.Fx.CAPTURE)
    }

    fun floatText(text: String, sq: Int, color: Int) {
        texts.add(FloatText(text, cx(sq), cy(sq) - cell * 0.4f, SystemClock.uptimeMillis(), color, 0.5f))
        invalidate()
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame).coerceAtMost(50)) / 1000f
        lastFrame = now
        val t = now / 1000f

        drawFrame(c)
        drawSquares(c)
        drawHighlights(c, t)
        drawPieces(c)
        drawTargets(c, t)
        val animating = drawMovers(c, now)
        drawDying(c, now)
        drawParticles(c, dt)
        drawTexts(c, now)

        val pulse = selected >= 0 || (game?.pos?.inCheck() == true)
        if (animating || particles.isNotEmpty() || dying.isNotEmpty() || texts.isNotEmpty() || pulse) {
            postInvalidateOnAnimation()
        } else lastFrame = 0L
    }

    private fun drawFrame(c: Canvas) {
        rect.set(ox, oy, ox + size, oy + size)
        fill.shader = LinearGradient(ox, oy, ox + size, oy + size, 0xFF3D2414.toInt(), 0xFF1E1009.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, border * 0.5f, border * 0.5f, fill)
        fill.shader = null
        stroke.color = GOLD
        stroke.strokeWidth = border * 0.08f
        rect.inset(border * 0.15f, border * 0.15f)
        c.drawRoundRect(rect, border * 0.4f, border * 0.4f, stroke)
        stroke.strokeWidth = border * 0.06f
        rect.set(ox + border - border * 0.12f, oy + border - border * 0.12f, ox + size - border + border * 0.12f, oy + size - border + border * 0.12f)
        c.drawRect(rect, stroke)
        // corner runes
        fill.color = GOLD
        for ((x, y) in listOf(ox + border * 0.5f to oy + border * 0.5f, ox + size - border * 0.5f to oy + border * 0.5f,
            ox + border * 0.5f to oy + size - border * 0.5f, ox + size - border * 0.5f to oy + size - border * 0.5f)) {
            drawStar(c, x, y, border * 0.28f, fill)
        }
        // coordinates
        val fm = coordPaint.fontMetrics
        val dy = -(fm.ascent + fm.descent) / 2
        for (i in 0 until 8) {
            val file = if (flipped) 7 - i else i
            val rank = if (flipped) i else 7 - i
            val x = ox + border + i * cell + cell / 2
            c.drawText(('a' + file).toString(), x, oy + size - border / 2 + dy, coordPaint)
            val y = oy + border + i * cell + cell / 2
            c.drawText((rank + 1).toString(), ox + border / 2, y + dy, coordPaint)
        }
    }

    private fun drawStar(c: Canvas, x: Float, y: Float, r: Float, p: Paint) {
        val path = android.graphics.Path()
        for (i in 0 until 8) {
            val a = (i * PI / 4 - PI / 2).toFloat()
            val rr = if (i % 2 == 0) r else r * 0.4f
            val px = x + cos(a) * rr
            val py = y + sin(a) * rr
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        c.drawPath(path, p)
    }

    private fun drawSquares(c: Canvas) {
        for (sq in 0 until 64) {
            val light = (Square.file(sq) + Square.rank(sq)) % 2 == 1
            fill.color = if (light) LIGHT_SQ else DARK_SQ
            val x = sqX(sq); val y = sqY(sq)
            c.drawRect(x, y, x + cell + 0.5f, y + cell + 0.5f, fill)
        }
        // vignette for an aged, candle-lit look
        val bx = ox + border; val by = oy + border; val bs = cell * 8
        fill.shader = RadialGradient(bx + bs / 2, by + bs / 2, bs * 0.72f,
            intArrayOf(0x00000000, 0x00000000, 0x66000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(bx, by, bx + bs, by + bs, fill)
        fill.shader = null
    }

    private fun drawHighlights(c: Canvas, t: Float) {
        lastMove?.let { m ->
            if (!isAnimating) {
                fill.color = 0x55F5C542
                for (sq in intArrayOf(m.from, m.to)) c.drawRect(sqX(sq), sqY(sq), sqX(sq) + cell, sqY(sq) + cell, fill)
            }
        }
        val g = game ?: return
        if (!isAnimating && g.pos.inCheck()) {
            val k = g.pos.kingSquare(g.pos.side)
            if (k >= 0) {
                val a = 0.55f + 0.35f * sin(t * 6f)
                fill.shader = RadialGradient(cx(k), cy(k), cell * 0.75f,
                    intArrayOf(Color.argb((a * 255).toInt(), 255, 40, 30), 0x00FF2010), null, Shader.TileMode.CLAMP)
                c.drawRect(sqX(k), sqY(k), sqX(k) + cell, sqY(k) + cell, fill)
                fill.shader = null
            }
        }
        if (selected >= 0) {
            val a = 0.5f + 0.25f * sin(t * 5f)
            fill.shader = RadialGradient(cx(selected), cy(selected), cell * 0.7f,
                intArrayOf(Color.argb((a * 255).toInt(), 255, 220, 110), 0x00FFDC6E), null, Shader.TileMode.CLAMP)
            c.drawRect(sqX(selected), sqY(selected), sqX(selected) + cell, sqY(selected) + cell, fill)
            fill.shader = null
        }
    }

    private fun drawTargets(c: Canvas, t: Float) {
        if (targets.isEmpty()) return
        val pulse = 1f + 0.12f * sin(t * 4f)
        val seen = HashSet<Int>()
        for (m in targets) {
            if (!seen.add(m.to)) continue
            val x = cx(m.to); val y = cy(m.to)
            if (m.isCapture) {
                stroke.color = 0xDDFF5A3C.toInt()
                stroke.strokeWidth = cell * 0.07f
                c.drawCircle(x, y, cell * 0.44f * pulse, stroke)
            } else {
                fill.shader = RadialGradient(x, y, cell * 0.22f * pulse,
                    intArrayOf(0xEEBFF3FF.toInt(), 0x9944B8FF.toInt(), 0x0044B8FF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(x, y, cell * 0.22f * pulse, fill)
                fill.shader = null
            }
        }
    }

    private fun drawPiece(c: Canvas, piece: Int, x: Float, y: Float, scale: Float = 1f, alpha: Int = 255) {
        if (piece == 0) return
        val glyph = GLYPH[Piece.type(piece)]
        val fm = glyphFill.fontMetrics
        c.save()
        c.translate(x, y)
        if (scale != 1f) c.scale(scale, scale)
        val baseline = -(fm.ascent + fm.descent) / 2
        glyphShadow.alpha = (alpha * 0.6f).toInt()
        c.drawText(glyph, cell * 0.04f, baseline + cell * 0.06f, glyphShadow)
        val white = piece > 0
        shaderMatrix.setTranslate(0f, -cell / 2)
        val sh = if (white) whiteShader else blackShader
        sh?.setLocalMatrix(shaderMatrix)
        glyphFill.shader = sh
        glyphFill.alpha = alpha
        c.drawText(glyph, 0f, baseline, glyphFill)
        glyphFill.shader = null
        glyphStroke.color = if (white) 0xFF5A3A12.toInt() else GOLD
        glyphStroke.alpha = alpha
        c.drawText(glyph, 0f, baseline, glyphStroke)
        c.restore()
    }

    private fun drawPieces(c: Canvas) {
        for (sq in 0 until 64) {
            val p = displayBoard[sq]
            if (p != 0) drawPiece(c, p, cx(sq), cy(sq))
        }
    }

    private fun ease(x: Float) = if (x < 0.5f) 4 * x * x * x else 1 - Math.pow((-2.0 * x + 2), 3.0).toFloat() / 2

    private fun drawMovers(c: Canvas, now: Long): Boolean {
        if (movers.isEmpty()) return false
        val raw = ((now - animStart).toFloat() / MOVE_MS).coerceIn(0f, 1f)
        val e = ease(raw)
        if (!impactDone && raw >= 0.78f) {
            impactDone = true
            impact(animCaptureSq)
        }
        for (mv in movers) {
            val x = cx(mv.from) + (cx(mv.to) - cx(mv.from)) * e
            val lift = sin(raw * PI).toFloat() * cell * 0.35f
            val y = cy(mv.from) + (cy(mv.to) - cy(mv.from)) * e - lift
            // sparkle trail
            if (raw < 0.95f) {
                repeat(2) {
                    particles.add(Particle(x + (Random.nextFloat() - 0.5f) * cell * 0.4f, y + cell * 0.25f,
                        (Random.nextFloat() - 0.5f) * cell * 0.6f, -cell * (0.3f + Random.nextFloat() * 0.6f),
                        0.6f, 0.6f, if (Random.nextBoolean()) GOLD else 0xFF9FE6FF.toInt(), cell * 0.035f, 0f))
                }
            }
            drawPiece(c, mv.piece, x, y, 1f + 0.12f * sin(raw * PI).toFloat())
        }
        if (raw >= 1f) {
            val wasCapture = animCaptureSq >= 0
            movers = emptyList()
            sync()
            if (!wasCapture) sfx?.play(SoundFx.Fx.MOVE)
            val cb = animEnd
            animEnd = null
            cb?.invoke()
            return false
        }
        return true
    }

    private fun drawDying(c: Canvas, now: Long) {
        val it = dying.iterator()
        while (it.hasNext()) {
            val d = it.next()
            val k = (now - d.start) / 550f
            if (k >= 1f) { it.remove(); continue }
            c.save()
            c.rotate(k * 25f, d.x, d.y)
            drawPiece(c, d.piece, d.x, d.y, 1f + k * 0.6f, ((1f - k) * 255).toInt())
            c.restore()
        }
    }

    private fun drawParticles(c: Canvas, dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0) { it.remove(); continue }
            p.vy += p.gravity * dt
            p.vx *= (1f - 1.2f * dt)
            p.x += p.vx * dt
            p.y += p.vy * dt
            val a = (p.life / p.maxLife).coerceIn(0f, 1f)
            fill.color = p.color
            fill.alpha = (a * 70).toInt()
            c.drawCircle(p.x, p.y, p.size * 2.6f, fill)
            fill.alpha = (a * 255).toInt()
            c.drawCircle(p.x, p.y, p.size, fill)
        }
        fill.alpha = 255
    }

    private fun drawTexts(c: Canvas, now: Long) {
        val it = texts.iterator()
        while (it.hasNext()) {
            val ft = it.next()
            val k = (now - ft.start) / 1500f
            if (k >= 1f) { it.remove(); continue }
            val a = if (k < 0.15f) k / 0.15f else 1f - (k - 0.15f) / 0.85f
            textPaint.textSize = cell * ft.sizeMul * (1f + 0.15f * k)
            val x = ft.x.coerceIn(ox + size * 0.22f, ox + size * 0.78f)
            val y = ft.y - k * cell * 0.9f
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = cell * 0.05f
            textPaint.color = 0xFF1A0E05.toInt()
            textPaint.alpha = (a * 220).toInt()
            c.drawText(ft.text, x, y, textPaint)
            textPaint.style = Paint.Style.FILL
            textPaint.color = ft.color
            textPaint.alpha = (a * 255).toInt()
            c.drawText(ft.text, x, y, textPaint)
        }
    }
}
