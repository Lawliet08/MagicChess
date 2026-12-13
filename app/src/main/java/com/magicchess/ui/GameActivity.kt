package com.magicchess.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.Button
import android.widget.TextView
import com.magicchess.R
import com.magicchess.arena.ArenaCallbacks
import com.magicchess.arena.ArenaView
import com.magicchess.arena.Sfx
import com.magicchess.engine.ChessAI
import com.magicchess.engine.Game
import com.magicchess.engine.GameStatus
import com.magicchess.engine.Move
import com.magicchess.engine.Piece
import java.util.concurrent.Executors

class GameActivity : Activity(), ArenaCallbacks {

    companion object {
        const val EXTRA_MODE_AI = "mode_ai"
        const val EXTRA_LEVEL = "level"
        const val EXTRA_HUMAN = "human"
        const val EXTRA_TOP_VIEW = "top_view"
        // pick up the saved game instead of starting a new one
        const val EXTRA_RESUME = "resume"
        private const val STATE_GAME = "game"
        // settings kept between games
        const val PREF_SAVER = "saver"
        const val PREF_TOP_VIEW = "top_view"
        private val GLYPH = arrayOf("", "♟︎", "♞︎", "♝︎", "♜︎", "♛︎", "♚︎")
        private val VALUE = intArrayOf(0, 1, 3, 3, 5, 9, 0)
        private const val WHITE_TRAY = 0xFFFFF4D6.toInt()
        private const val BLACK_TRAY = 0xFFA4ABB8.toInt()
    }

    private lateinit var arena: ArenaView
    private lateinit var topName: TextView
    private lateinit var topTray: TextView
    private lateinit var bottomName: TextView
    private lateinit var bottomTray: TextView
    private lateinit var moveLog: TextView
    private lateinit var banner: TextView
    private lateinit var soundBtn: Button
    private lateinit var prefs: SharedPreferences

    private val sfx by lazy { SoundFx() }
    private val main = Handler(Looper.getMainLooper())
    // the computer thinks at background priority, so the board and the touch handling stay smooth
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "computer-player")
    }

    private var vsAi = true
    private var level = 2
    private var human = Piece.WHITE
    // two players: the board stays still, seen from above, instead of turning to the side to move
    private var fixedView = false
    private lateinit var ai: ChessAI

    private var game = Game()
    private var generation = 0
    private var thinking = false
    private var animating = false
    private var ended = false
    private var selected = -1
    private var targets: List<Move> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)
        prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
        // Android rebuilt this screen (it closed the app in the background, say): carry on where it was.
        // Continue on the menu: pick up the saved game.
        val saved = SavedGame.decode(savedInstanceState?.getString(STATE_GAME))
            ?: if (intent.getBooleanExtra(EXTRA_RESUME, false)) SavedGame.load(prefs) else null
        if (saved != null) {
            vsAi = saved.vsAi
            level = saved.level
            human = saved.human
            // the view is a viewing choice, not part of the game: take the one set on the menu now
            fixedView = !vsAi && prefs.getBoolean(PREF_TOP_VIEW, false)
        } else {
            vsAi = intent.getBooleanExtra(EXTRA_MODE_AI, true)
            level = intent.getIntExtra(EXTRA_LEVEL, 2).coerceIn(0, ChessAI.LEVELS.size - 1)
            human = intent.getIntExtra(EXTRA_HUMAN, Piece.WHITE)
            fixedView = !vsAi && intent.getBooleanExtra(EXTRA_TOP_VIEW, false)
        }
        ai = ChessAI.forLevel(level)

        arena = findViewById(R.id.arena)
        topName = findViewById(R.id.topName)
        topTray = findViewById(R.id.topTray)
        bottomName = findViewById(R.id.bottomName)
        bottomTray = findViewById(R.id.bottomTray)
        moveLog = findViewById(R.id.moveLog)
        banner = findViewById(R.id.banner)
        soundBtn = findViewById(R.id.btnSound)
        arena.callbacks = this

        arena.batterySaver = prefs.getBoolean(PREF_SAVER, false)
        sfx.enabled = prefs.getBoolean("sound", true)
        updateSoundLabel()

        findViewById<Button>(R.id.btnUndo).setOnClickListener { undo() }
        findViewById<Button>(R.id.btnNew).setOnClickListener { confirmNewGame() }
        findViewById<Button>(R.id.btnView).setOnClickListener {
            val side = viewerSide()
            arena.run { resetCamera(side) }
        }
        // leaving keeps the game (see saveGame): Continue on the menu picks it up again
        findViewById<Button>(R.id.btnMenu).setOnClickListener { finish() }
        soundBtn.setOnClickListener {
            sfx.enabled = !sfx.enabled
            prefs.edit().putBoolean("sound", sfx.enabled).apply()
            updateSoundLabel()
        }
        startGame(saved?.let { Game.fromUci(it.moves) } ?: Game())
    }

    override fun onResume() {
        super.onResume()
        arena.onResume()
    }

    override fun onPause() {
        super.onPause()
        arena.onPause()
        saveGame()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_GAME, snapshot().encode())
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        worker.shutdownNow()
        sfx.release()
    }

    private fun updateSoundLabel() {
        soundBtn.text = if (sfx.enabled) "Sound" else "Muted"
    }

    private fun viewerSide() = if (vsAi) human else if (fixedView) Piece.WHITE else game.pos.side

    // ----------------------------------------------------------------- arena callbacks

    override fun onSound(s: Sfx) {
        sfx.play(s)
    }

    // Captures are not announced in text: the fight on the board says it.
    override fun onImpact(attackerType: Int, victimType: Int) {}

    override fun onGlError(msg: String) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Can't show the board")
            .setMessage("The 3D board could not be started on this device (it needs OpenGL ES 3.0).\n\nDetails: $msg")
            .setCancelable(false)
            .setPositiveButton("Back to menu") { _, _ -> finish() }
            .show()
    }

    override fun onSquareTapped(sq: Int) {
        if (sq < 0) { clearSelection(); return }
        if (ended || thinking || animating) return
        val pos = game.pos
        if (vsAi && pos.side != human) return
        if (selected >= 0) {
            val ms = targets.filter { it.to == sq }
            if (ms.isNotEmpty()) {
                if (ms.size > 1) askPromotion(ms) { playMove(it) } else playMove(ms[0])
                return
            }
        }
        val p = pos.board[sq]
        if (p != 0 && Piece.color(p) == pos.side && sq != selected) {
            selected = sq
            targets = pos.legalMovesFrom(sq)
            sfx.play(Sfx.SELECT)
        } else {
            selected = -1
            targets = emptyList()
        }
        pushHighlights()
    }

    private fun clearSelection() {
        selected = -1
        targets = emptyList()
        pushHighlights()
    }

    private fun pushHighlights() {
        val sel = selected
        val ts = targets.map { it.to }.distinct()
        val caps = targets.filter { it.isCapture }.map { it.to }.toSet()
        val last = game.moves.lastOrNull()
        val check = if (game.pos.inCheck()) game.pos.kingSquare(game.pos.side) else -1
        arena.run {
            selected = sel
            targets = ts
            captureTargets = caps
            lastFrom = last?.from ?: -1
            lastTo = last?.to ?: -1
            checkSq = check
        }
    }

    private fun showBanner(text: String) {
        banner.text = text
        banner.animate().cancel()
        banner.alpha = 0f
        banner.scaleX = 0.7f
        banner.scaleY = 0.7f
        banner.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).withEndAction {
            banner.animate().alpha(0f).setStartDelay(900).setDuration(500).start()
        }.start()
    }

    // ----------------------------------------------------------------- game flow

    private fun newGame() = startGame(Game())

    /** Sets up the board for [g]: a new game, or a saved one picked up again. */
    private fun startGame(g: Game) {
        generation++
        thinking = false
        animating = false
        ended = false
        game = g
        selected = -1
        targets = emptyList()
        val board = g.pos.board.copyOf()
        val side = viewerSide()
        val top = fixedView
        arena.run {
            overhead = top
            setBoard(board)
            setCameraSide(side)
        }
        pushHighlights()
        refresh()
        saveGame()
        val st = g.status()
        if (st != GameStatus.ONGOING) gameOver(st) else maybeAiMove()
    }

    private fun snapshot() = SavedGame(vsAi, level, human, game.uciMoves())

    /** Keeps the game after every change, so leaving the board never loses it. A finished game is dropped. */
    private fun saveGame() {
        if (game.moves.isEmpty() || game.status() != GameStatus.ONGOING) SavedGame.clear(prefs)
        else snapshot().store(prefs)
    }

    private fun playerName(color: Int): String {
        val side = if (color == Piece.WHITE) "White" else "Black"
        return if (!vsAi) side
        else if (color == human) "You · $side"
        else "Computer · ${ChessAI.LEVELS[level]}"
    }

    private fun playMove(m: Move) {
        if (ended) return
        val before = game.pos
        game.play(m)
        saveGame()
        selected = -1
        targets = emptyList()
        animating = true
        refresh()
        arena.run {
            selected = -1
            targets = emptyList()
            captureTargets = emptySet()
            checkSq = -1
        }
        val gen = generation
        arena.run {
            playMove(before, m) { main.post { if (gen == generation) afterMove() } }
        }
    }

    private fun afterMove() {
        animating = false
        pushHighlights()
        refresh()
        val st = game.status()
        if (st != GameStatus.ONGOING) {
            gameOver(st)
            return
        }
        if (game.pos.inCheck()) {
            sfx.play(Sfx.CHECK)
            showBanner("Check")
        }
        if (!vsAi && !fixedView) {
            val side = game.pos.side
            arena.run { resetCamera(side) }
        }
        maybeAiMove()
    }

    private fun maybeAiMove() {
        if (!vsAi || ended || game.pos.side == human) return
        thinking = true
        refresh()
        val gen = generation
        val pos = game.pos
        val before = game.positions.dropLast(1)
        val started = System.currentTimeMillis()
        worker.execute {
            val m = try { ai.bestMove(pos, before) } catch (_: Throwable) { pos.legalMoves().firstOrNull() }
            val wait = (450 - (System.currentTimeMillis() - started)).coerceAtLeast(0)
            main.postDelayed({
                if (gen != generation || isFinishing) return@postDelayed
                thinking = false
                if (m != null) playMove(m) else refresh()
            }, wait)
        }
    }

    private fun undo() {
        if (animating || game.moves.isEmpty()) return
        generation++
        thinking = false
        ended = false
        if (vsAi) {
            game.undo()
            while (game.moves.isNotEmpty() && game.pos.side != human) game.undo()
        } else game.undo()
        saveGame()
        selected = -1
        targets = emptyList()
        val board = game.pos.board.copyOf()
        arena.run { setBoard(board) }
        if (!vsAi && !fixedView) {
            val side = game.pos.side
            arena.run { resetCamera(side) }
        }
        pushHighlights()
        refresh()
        maybeAiMove()
    }

    private fun confirmNewGame() {
        if (game.moves.isEmpty()) { newGame(); return }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Start a new game?")
            .setMessage("The current game will be lost.")
            .setPositiveButton("New game") { _, _ -> newGame() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askPromotion(options: List<Move>, choose: (Move) -> Unit) {
        val order = intArrayOf(Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT)
        val labels = arrayOf("Queen  ♛︎", "Rook  ♜︎", "Bishop  ♝︎", "Knight  ♞︎")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Promote pawn to")
            .setCancelable(false)
            .setItems(labels) { _, i -> options.firstOrNull { it.promo == order[i] }?.let(choose) }
            .show()
    }

    private fun gameOver(st: GameStatus) {
        ended = true
        saveGame()
        refresh()
        val (title, msg) = when (st) {
            GameStatus.CHECKMATE -> {
                val winner = -game.pos.side
                val text = when {
                    !vsAi -> "${if (winner == Piece.WHITE) "White" else "Black"} wins."
                    winner == human -> "You win!"
                    else -> "You lost. Try again?"
                }
                "Checkmate" to text
            }
            GameStatus.STALEMATE -> "Stalemate" to "No legal moves left. The game is a draw."
            GameStatus.DRAW_FIFTY -> "Draw" to "50 moves without a capture or a pawn move."
            GameStatus.DRAW_REPETITION -> "Draw" to "The same position occurred three times."
            GameStatus.DRAW_MATERIAL -> "Draw" to "Not enough pieces left to checkmate."
            else -> return
        }
        val show = {
            if (!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(title)
                    .setMessage(msg)
                    .setPositiveButton("New game") { _, _ -> newGame() }
                    .setNegativeButton("Close", null)
                    .show()
            }
        }
        if (st == GameStatus.CHECKMATE) {
            val kingSq = game.pos.kingSquare(game.pos.side)
            val winner = -game.pos.side
            val gen = generation
            animating = true
            showBanner("Checkmate")
            arena.run { playDefeat(kingSq, winner) { main.post { if (gen == generation) { animating = false; show() } } } }
        } else main.postDelayed(show, 500)
    }

    // ----------------------------------------------------------------- hud

    private fun refresh() {
        val bottom = if (vsAi) human else Piece.WHITE
        nameLabel(bottomName, bottom)
        nameLabel(topName, -bottom)
        bottomTray.text = tray(-bottom, bottom)
        topTray.text = tray(bottom, -bottom)
        bottomTray.setTextColor(if (-bottom == Piece.WHITE) WHITE_TRAY else BLACK_TRAY)
        topTray.setTextColor(if (bottom == Piece.WHITE) WHITE_TRAY else BLACK_TRAY)

        val sb = StringBuilder()
        val start = maxOf(0, (game.moves.size - 10) and 1.inv())
        for (i in start until game.moves.size) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ")
            sb.append(game.describe(i)).append(' ')
        }
        moveLog.text = if (sb.isEmpty()) "Tap a piece, then a square · drag to turn · pinch to zoom" else sb.toString().trim()
    }

    /** A player's name, lit with a gold dot while it is their move; no separate status line. */
    private fun nameLabel(view: TextView, color: Int) {
        val pos = game.pos
        val toMove = !ended && pos.side == color
        val sb = SpannableStringBuilder()
        if (toMove) {
            sb.append("●  ")
            sb.setSpan(ForegroundColorSpan(getColor(R.color.gold)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        sb.append(playerName(color))
        when {
            ended -> if (game.status() == GameStatus.CHECKMATE && pos.side == -color) sb.append(" · wins")
            !toMove -> {}
            thinking -> sb.append(" · thinking…")
            pos.inCheck() -> sb.append(" · check")
        }
        view.text = sb
        view.setTextColor(getColor(if (toMove) R.color.text else R.color.text_dim))
    }

    private fun tray(capturedColor: Int, ownerColor: Int): String {
        val list = game.capturedPieces(capturedColor)
        val mine = list.sumOf { VALUE[Piece.type(it)] }
        val theirs = game.capturedPieces(ownerColor).sumOf { VALUE[Piece.type(it)] }
        val sb = StringBuilder()
        for (p in list) sb.append(GLYPH[Piece.type(p)])
        if (mine > theirs) sb.append("  +").append(mine - theirs)
        return sb.toString()
    }
}
