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
        private val LEVEL_NAMES = arrayOf("Apprentice", "Adept", "Archmage")
        private val GLYPH = arrayOf("", "♟︎", "♞︎", "♝︎", "♜︎", "♛︎", "♚︎")
        private val VALUE = intArrayOf(0, 1, 3, 3, 5, 9, 0)
        private val PIECE_NAMES = arrayOf("", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King")
        private val ATTACKS = mapOf(
            Piece.PAWN to listOf("Spear Thrust!", "Shield Bash!", "Pike Strike!"),
            Piece.KNIGHT to listOf("Galloping Cleave!", "Lance of Valor!", "Trampling Charge!"),
            Piece.BISHOP to listOf("Staff of Smiting!", "Holy Crush!", "Sanctum Strike!"),
            Piece.ROOK to listOf("Tower Slam!", "Rampart Crush!", "Avalanche!"),
            Piece.QUEEN to listOf("Arcane Bolt!", "Starfire Hex!", "Shattering Curse!"),
            Piece.KING to listOf("Royal Cleave!", "Crown's Judgment!", "Sovereign Blade!"),
        )
    }

    private lateinit var arena: ArenaView
    private lateinit var status: TextView
    private lateinit var topName: TextView
    private lateinit var topTray: TextView
    private lateinit var bottomName: TextView
    private lateinit var bottomTray: TextView
    private lateinit var moveLog: TextView
    private lateinit var banner: TextView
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
    private var animating = false
    private var ended = false
    private var selected = -1
    private var targets: List<Move> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)
        vsAi = intent.getBooleanExtra(EXTRA_MODE_AI, true)
        level = intent.getIntExtra(EXTRA_LEVEL, 1)
        human = intent.getIntExtra(EXTRA_HUMAN, Piece.WHITE)
        ai = ChessAI.forLevel(level)

        arena = findViewById(R.id.arena)
        status = findViewById(R.id.status)
        topName = findViewById(R.id.topName)
        topTray = findViewById(R.id.topTray)
        bottomName = findViewById(R.id.bottomName)
        bottomTray = findViewById(R.id.bottomTray)
        moveLog = findViewById(R.id.moveLog)
        banner = findViewById(R.id.banner)
        soundBtn = findViewById(R.id.btnSound)
        arena.callbacks = this

        val prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
        sfx.enabled = prefs.getBoolean("sound", true)
        updateSoundLabel()

        findViewById<Button>(R.id.btnUndo).setOnClickListener { undo() }
        findViewById<Button>(R.id.btnNew).setOnClickListener { confirmNewGame() }
        findViewById<Button>(R.id.btnView).setOnClickListener {
            val side = viewerSide()
            arena.run { resetCamera(side) }
        }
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
        arena.onResume()
    }

    override fun onPause() {
        super.onPause()
        arena.onPause()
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

    private fun viewerSide() = if (vsAi) human else game.pos.side

    // ----------------------------------------------------------------- arena callbacks

    override fun onSound(s: Sfx) {
        sfx.play(s)
    }

    override fun onImpact(attackerType: Int, victimType: Int) {
        val line = ATTACKS[attackerType]?.random() ?: "Shatter!"
        showBanner(line, "${PIECE_NAMES[victimType]} destroyed")
    }

    override fun onGlError(msg: String) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Graphics unavailable")
            .setMessage("This device could not start the 3D arena (OpenGL ES 3.0 is required).\n\n$msg")
            .setPositiveButton("OK") { _, _ -> finish() }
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

    private fun showBanner(title: String, sub: String) {
        banner.text = "$title\n$sub"
        banner.animate().cancel()
        banner.alpha = 0f
        banner.scaleX = 0.7f
        banner.scaleY = 0.7f
        banner.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).withEndAction {
            banner.animate().alpha(0f).setStartDelay(900).setDuration(500).start()
        }.start()
    }

    // ----------------------------------------------------------------- game flow

    private fun newGame() {
        generation++
        thinking = false
        animating = false
        ended = false
        game = Game()
        selected = -1
        targets = emptyList()
        val board = game.pos.board.copyOf()
        val side = if (vsAi) human else Piece.WHITE
        arena.run {
            setBoard(board)
            setCameraSide(side)
        }
        val bottom = if (vsAi) human else Piece.WHITE
        bottomName.text = playerName(bottom)
        topName.text = playerName(-bottom)
        pushHighlights()
        refresh()
        maybeAiMove()
    }

    private fun playerName(color: Int): String {
        val side = if (color == Piece.WHITE) "White" else "Black"
        return if (!vsAi) "$side Army"
        else if (color == human) "Your $side Army"
        else "Enchanted ${LEVEL_NAMES[level]} · $side"
    }

    private fun playMove(m: Move) {
        if (ended) return
        val before = game.pos
        game.play(m)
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
            showBanner("Check!", "The ${if (game.pos.side == Piece.WHITE) "White" else "Black"} King is in peril")
        }
        if (!vsAi) {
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
        val started = System.currentTimeMillis()
        worker.execute {
            val m = try { ai.bestMove(pos) } catch (_: Throwable) { pos.legalMoves().firstOrNull() }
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
        selected = -1
        targets = emptyList()
        val board = game.pos.board.copyOf()
        arena.run { setBoard(board) }
        if (!vsAi) {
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
            .setTitle("Begin a new battle?")
            .setMessage("The armies will be restored and the current game lost.")
            .setPositiveButton("New Battle") { _, _ -> newGame() }
            .setNegativeButton("Continue", null)
            .show()
    }

    private fun askPromotion(options: List<Move>, choose: (Move) -> Unit) {
        val order = intArrayOf(Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT)
        val labels = arrayOf("Queen  ♛︎", "Rook  ♜︎", "Bishop  ♝︎", "Knight  ♞︎")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Transfigure your pawn into…")
            .setCancelable(false)
            .setItems(labels) { _, i -> options.firstOrNull { it.promo == order[i] }?.let(choose) }
            .show()
    }

    private fun gameOver(st: GameStatus) {
        ended = true
        refresh()
        val (title, msg) = when (st) {
            GameStatus.CHECKMATE -> {
                val winner = -game.pos.side
                val text = when {
                    !vsAi -> "The ${if (winner == Piece.WHITE) "White" else "Black"} army is victorious!"
                    winner == human -> "Your army has crushed the Enchanted ${LEVEL_NAMES[level]}!"
                    else -> "Your king has fallen. Regroup your army and fight again."
                }
                "Checkmate!" to text
            }
            GameStatus.STALEMATE -> "Stalemate" to "No legal move remains. The battle ends in a draw."
            GameStatus.DRAW_FIFTY -> "Draw" to "Fifty moves without a capture or pawn move."
            GameStatus.DRAW_REPETITION -> "Draw" to "The same position appeared three times."
            GameStatus.DRAW_MATERIAL -> "Draw" to "Neither army has the strength left to deliver checkmate."
            else -> return
        }
        val show = {
            if (!isFinishing) {
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(title)
                    .setMessage(msg)
                    .setPositiveButton("New Battle") { _, _ -> newGame() }
                    .setNegativeButton("Survey the Field", null)
                    .show()
            }
        }
        if (st == GameStatus.CHECKMATE) {
            val kingSq = game.pos.kingSquare(game.pos.side)
            val winner = -game.pos.side
            val gen = generation
            animating = true
            showBanner("Checkmate!", "The King falls")
            arena.run { playDefeat(kingSq, winner) { main.post { if (gen == generation) { animating = false; show() } } } }
        } else main.postDelayed(show, 500)
    }

    // ----------------------------------------------------------------- hud

    private fun refresh() {
        val pos = game.pos
        val sideName = if (pos.side == Piece.WHITE) "White" else "Black"
        status.text = when {
            ended -> when (game.status()) {
                GameStatus.CHECKMATE -> "Checkmate — ${if (pos.side == Piece.WHITE) "Black" else "White"} triumphs!"
                else -> "The battle ends in a draw"
            }
            thinking -> "The enemy army plots its move…"
            animating -> "The battle rages…"
            vsAi && pos.inCheck() -> "Check! Defend your King"
            vsAi -> "Command your army"
            pos.inCheck() -> "$sideName to move — Check!"
            else -> "$sideName army to move"
        }
        val bottom = if (vsAi) human else Piece.WHITE
        bottomTray.text = tray(-bottom, bottom)
        topTray.text = tray(bottom, -bottom)
        bottomTray.setTextColor(if (-bottom == Piece.WHITE) 0xFFFFF4D6.toInt() else 0xFFB79CFF.toInt())
        topTray.setTextColor(if (bottom == Piece.WHITE) 0xFFFFF4D6.toInt() else 0xFFB79CFF.toInt())

        val sb = StringBuilder()
        val start = maxOf(0, (game.moves.size - 10) and 1.inv())
        for (i in start until game.moves.size) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ")
            sb.append(game.describe(i)).append(' ')
        }
        moveLog.text = if (sb.isEmpty()) "Tap a statue, then a glowing square. Drag to circle the field, pinch to zoom." else sb.toString().trim()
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
