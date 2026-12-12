package com.magicchess.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import com.magicchess.R
import com.magicchess.engine.ChessAI
import com.magicchess.engine.Game
import com.magicchess.engine.GameStatus
import com.magicchess.engine.Move
import com.magicchess.engine.Piece
import java.util.concurrent.Executors

class GameActivity : Activity() {

    companion object {
        const val EXTRA_MODE_AI = "mode_ai"
        const val EXTRA_LEVEL = "level"
        const val EXTRA_HUMAN = "human"
        private val LEVEL_NAMES = arrayOf("Apprentice", "Adept", "Archmage")
        private val GLYPH = arrayOf("", "♟︎", "♞︎", "♝︎", "♜︎", "♛︎", "♚︎")
        private val VALUE = intArrayOf(0, 1, 3, 3, 5, 9, 0)
    }

    private lateinit var board: ChessView
    private lateinit var background: MagicBackgroundView
    private lateinit var status: TextView
    private lateinit var topName: TextView
    private lateinit var topTray: TextView
    private lateinit var bottomName: TextView
    private lateinit var bottomTray: TextView
    private lateinit var moveLog: TextView
    private lateinit var soundBtn: Button

    private val sfx by lazy { SoundFx() }
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var vsAi = true
    private var level = 1
    private var human = Piece.WHITE
    private lateinit var ai: ChessAI

    private var game = Game()
    private var generation = 0
    private var thinking = false
    private var ended = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)
        vsAi = intent.getBooleanExtra(EXTRA_MODE_AI, true)
        level = intent.getIntExtra(EXTRA_LEVEL, 1)
        human = intent.getIntExtra(EXTRA_HUMAN, Piece.WHITE)
        ai = ChessAI.forLevel(level)

        board = findViewById(R.id.board)
        background = findViewById(R.id.background)
        status = findViewById(R.id.status)
        topName = findViewById(R.id.topName)
        topTray = findViewById(R.id.topTray)
        bottomName = findViewById(R.id.bottomName)
        bottomTray = findViewById(R.id.bottomTray)
        moveLog = findViewById(R.id.moveLog)
        soundBtn = findViewById(R.id.btnSound)

        val prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
        sfx.enabled = prefs.getBoolean("sound", true)
        updateSoundLabel()

        board.sfx = sfx
        board.onMoveChosen = { playMove(it) }
        board.onPromotion = { options, choose -> askPromotion(options, choose) }

        findViewById<Button>(R.id.btnUndo).setOnClickListener { undo() }
        findViewById<Button>(R.id.btnNew).setOnClickListener { confirmNewGame() }
        findViewById<Button>(R.id.btnMenu).setOnClickListener { finish() }
        soundBtn.setOnClickListener {
            sfx.enabled = !sfx.enabled
            prefs.edit().putBoolean("sound", sfx.enabled).apply()
            updateSoundLabel()
        }
        newGame()
    }

    override fun onResume() {
        super.onResume()
        background.setRunning(true)
    }

    override fun onPause() {
        super.onPause()
        background.setRunning(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        worker.shutdownNow()
        sfx.release()
    }

    private fun updateSoundLabel() {
        soundBtn.text = if (sfx.enabled) "♪ On" else "♪ Off"
    }

    // ----------------------------------------------------------------- game flow

    private fun newGame() {
        generation++
        thinking = false
        ended = false
        game = Game()
        board.humanSides = if (vsAi) setOf(human) else setOf(Piece.WHITE, Piece.BLACK)
        board.flipped = vsAi && human == Piece.BLACK
        board.inputLocked = false
        board.game = game
        val bottom = if (board.flipped) Piece.BLACK else Piece.WHITE
        bottomName.text = playerName(bottom)
        topName.text = playerName(-bottom)
        refresh()
        maybeAiMove()
    }

    private fun playerName(color: Int): String {
        val side = if (color == Piece.WHITE) "White" else "Black"
        return if (!vsAi) "$side Wizard"
        else if (color == human) "You · $side"
        else "Enchanted Board · ${LEVEL_NAMES[level]} · $side"
    }

    private fun playMove(m: Move) {
        if (ended) return
        val before = game.pos
        game.play(m)
        board.inputLocked = true
        val gen = generation
        board.animateMove(before, m) {
            if (gen == generation) afterMove()
        }
    }

    private fun afterMove() {
        board.inputLocked = false
        refresh()
        val st = game.status()
        if (st != GameStatus.ONGOING) {
            gameOver(st)
            return
        }
        if (game.pos.inCheck()) {
            sfx.play(SoundFx.Fx.CHECK)
            board.floatText("Check!", game.pos.kingSquare(game.pos.side), 0xFFFF5A4A.toInt())
        }
        maybeAiMove()
    }

    private fun maybeAiMove() {
        if (!vsAi || ended || game.pos.side == human) return
        thinking = true
        board.inputLocked = true
        refresh()
        val gen = generation
        val pos = game.pos
        val started = System.currentTimeMillis()
        worker.execute {
            val m = try { ai.bestMove(pos) } catch (_: Throwable) { pos.legalMoves().firstOrNull() }
            // A brief pause so the board feels like it is "thinking".
            val wait = (550 - (System.currentTimeMillis() - started)).coerceAtLeast(0)
            main.postDelayed({
                if (gen != generation || isFinishing) return@postDelayed
                thinking = false
                if (m != null) playMove(m) else refresh()
            }, wait)
        }
    }

    private fun undo() {
        if (board.isAnimating || game.moves.isEmpty()) return
        generation++
        thinking = false
        ended = false
        if (vsAi) {
            game.undo()
            while (game.moves.isNotEmpty() && game.pos.side != human) game.undo()
        } else game.undo()
        board.inputLocked = false
        board.sync()
        refresh()
        maybeAiMove()
    }

    private fun confirmNewGame() {
        if (game.moves.isEmpty()) { newGame(); return }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Begin a new duel?")
            .setMessage("The current game will be lost to the mists.")
            .setPositiveButton("New Duel") { _, _ -> newGame() }
            .setNegativeButton("Continue", null)
            .show()
    }

    private fun askPromotion(options: List<Move>, choose: (Move) -> Unit) {
        val order = intArrayOf(Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT)
        val labels = arrayOf("Queen  ♛︎", "Rook  ♜︎", "Bishop  ♝︎", "Knight  ♞︎")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Transfigure your pawn into…")
            .setCancelable(false)
            .setItems(labels) { _, i ->
                options.firstOrNull { it.promo == order[i] }?.let(choose)
            }
            .show()
    }

    private fun gameOver(st: GameStatus) {
        ended = true
        board.inputLocked = true
        refresh()
        val (title, msg) = when (st) {
            GameStatus.CHECKMATE -> {
                val winner = -game.pos.side
                board.celebrate(winner)
                sfx.play(SoundFx.Fx.VICTORY)
                val text = when {
                    !vsAi -> "${if (winner == Piece.WHITE) "White" else "Black"} wizard wins the duel!"
                    winner == human -> "Brilliant spellwork! You have defeated the ${LEVEL_NAMES[level]}."
                    else -> "The enchanted board has bested you. Practice your charms and try again."
                }
                "Checkmate!" to text
            }
            GameStatus.STALEMATE -> "Stalemate" to "No legal move remains. The duel ends in a draw."
            GameStatus.DRAW_FIFTY -> "Draw" to "Fifty moves without a capture or pawn move."
            GameStatus.DRAW_REPETITION -> "Draw" to "The same position appeared three times."
            GameStatus.DRAW_MATERIAL -> "Draw" to "Neither side has the magic left to deliver checkmate."
            else -> return
        }
        main.postDelayed({
            if (isFinishing) return@postDelayed
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("New Duel") { _, _ -> newGame() }
                .setNegativeButton("Admire Board", null)
                .show()
        }, if (st == GameStatus.CHECKMATE) 1600 else 500)
    }

    // ----------------------------------------------------------------- ui

    private fun refresh() {
        val pos = game.pos
        val sideName = if (pos.side == Piece.WHITE) "White" else "Black"
        status.text = when {
            ended -> when (game.status()) {
                GameStatus.CHECKMATE -> "Checkmate — ${if (pos.side == Piece.WHITE) "Black" else "White"} triumphs!"
                else -> "The duel ends in a draw"
            }
            thinking -> "The enchanted board ponders…"
            vsAi && pos.inCheck() -> "Check! Protect your king"
            vsAi -> "Your move, wizard"
            pos.inCheck() -> "$sideName to move — Check!"
            else -> "$sideName to move"
        }

        val bottom = if (board.flipped) Piece.BLACK else Piece.WHITE
        // Each tray shows the opponent pieces that player has captured.
        bottomTray.text = tray(-bottom, bottom)
        topTray.text = tray(bottom, -bottom)
        bottomTray.setTextColor(if (-bottom == Piece.WHITE) 0xFFFFF4D6.toInt() else 0xFFB79CFF.toInt())
        topTray.setTextColor(if (bottom == Piece.WHITE) 0xFFFFF4D6.toInt() else 0xFFB79CFF.toInt())

        val sb = StringBuilder()
        val start = maxOf(0, (game.moves.size - 12) and 1.inv())
        for (i in start until game.moves.size) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ")
            sb.append(game.describe(i)).append(' ')
        }
        moveLog.text = if (sb.isEmpty()) "The pieces await your command…" else sb.toString().trim()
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
