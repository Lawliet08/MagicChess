package com.magicchess.engine

import kotlin.random.Random

/**
 * Negamax alpha-beta search with quiescence, iterative deepening, a transposition table,
 * killer/history move ordering, null-move pruning and late-move reductions.
 *
 * [maxDepth] and [timeMs] bound the search. [noise] adds randomness (centipawns) at the root so
 * weaker levels play varied, human-like moves. [qDepth] caps the capture search: the weakest
 * levels stop looking before the recapture, so they grab defended pieces and leave their own
 * hanging the way a beginner does.
 */
class ChessAI(
    private val maxDepth: Int,
    private val timeMs: Long,
    private val noise: Int,
    private val qDepth: Int = 8,
) {

    companion object {
        private const val MATE = 100_000
        private const val INF = MATE + 1
        private const val MATE_BOUND = MATE - 1000
        private const val MAX_PLY = 64
        private const val TT_BITS = 17
        private const val TT_SIZE = 1 shl TT_BITS
        private const val TT_MASK = (TT_SIZE - 1).toLong()
        private const val EXACT: Byte = 0
        private const val LOWER: Byte = 1
        private const val UPPER: Byte = 2
        private val VALUE = intArrayOf(0, 100, 320, 330, 500, 900, 0)

        // Piece-square tables written from White's view, rank 8 first.
        private val PAWN_T = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10,
            5, 5, 10, 25, 25, 10, 5, 5,
            0, 0, 0, 20, 20, 0, 0, 0,
            5, -5, -10, 0, 0, -10, -5, 5,
            5, 10, 10, -20, -20, 10, 10, 5,
            0, 0, 0, 0, 0, 0, 0, 0)
        private val KNIGHT_T = intArrayOf(
            -50, -40, -30, -30, -30, -30, -40, -50,
            -40, -20, 0, 0, 0, 0, -20, -40,
            -30, 0, 10, 15, 15, 10, 0, -30,
            -30, 5, 15, 20, 20, 15, 5, -30,
            -30, 0, 15, 20, 20, 15, 0, -30,
            -30, 5, 10, 15, 15, 10, 5, -30,
            -40, -20, 0, 5, 5, 0, -20, -40,
            -50, -40, -30, -30, -30, -30, -40, -50)
        private val BISHOP_T = intArrayOf(
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 10, 10, 5, 0, -10,
            -10, 5, 5, 10, 10, 5, 5, -10,
            -10, 0, 10, 10, 10, 10, 0, -10,
            -10, 10, 10, 10, 10, 10, 10, -10,
            -10, 5, 0, 0, 0, 0, 5, -10,
            -20, -10, -10, -10, -10, -10, -10, -20)
        private val ROOK_T = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            5, 10, 10, 10, 10, 10, 10, 5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            0, 0, 0, 5, 5, 0, 0, 0)
        private val QUEEN_T = intArrayOf(
            -20, -10, -10, -5, -5, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 5, 5, 5, 0, -10,
            -5, 0, 5, 5, 5, 5, 0, -5,
            0, 0, 5, 5, 5, 5, 0, -5,
            -10, 5, 5, 5, 5, 5, 0, -10,
            -10, 0, 5, 0, 0, 0, 0, -10,
            -20, -10, -10, -5, -5, -10, -10, -20)
        private val KING_MID_T = intArrayOf(
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -10, -20, -20, -20, -20, -20, -20, -10,
            20, 20, 0, 0, 0, 0, 20, 20,
            20, 30, 10, 0, 0, 10, 30, 20)
        private val KING_END_T = intArrayOf(
            -50, -40, -30, -20, -20, -30, -40, -50,
            -30, -20, -10, 0, 0, -10, -20, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -30, 0, 0, 0, 0, -30, -30,
            -50, -30, -30, -30, -30, -30, -30, -50)
        private val TABLES = arrayOf(PAWN_T, PAWN_T, KNIGHT_T, BISHOP_T, ROOK_T, QUEEN_T, KING_MID_T)

        /** Level names, weakest first; the index is what [forLevel] takes. */
        val LEVELS = arrayOf("Beginner", "Novice", "Casual", "Club", "Skilled", "Expert", "Master", "Champion")

        fun forLevel(level: Int): ChessAI = when (level.coerceIn(0, LEVELS.size - 1)) {
            0 -> ChessAI(maxDepth = 1, timeMs = 300, noise = 70, qDepth = 0) // never looks past its own move
            1 -> ChessAI(maxDepth = 1, timeMs = 400, noise = 45, qDepth = 1) // sees the reply, not the recapture
            2 -> ChessAI(maxDepth = 2, timeMs = 600, noise = 30, qDepth = 3)
            3 -> ChessAI(maxDepth = 3, timeMs = 900, noise = 20)
            4 -> ChessAI(maxDepth = 4, timeMs = 1300, noise = 10)
            5 -> ChessAI(maxDepth = 5, timeMs = 2000, noise = 4)
            6 -> ChessAI(maxDepth = 8, timeMs = 3000, noise = 0)
            else -> ChessAI(maxDepth = 30, timeMs = 5000, noise = 0)
        }

        // Zobrist keys: one per piece and square, the side to move, castling rights and the en-passant file.
        private val Z_PIECE = Array(13) { LongArray(64) }
        private val Z_CASTLE = LongArray(16)
        private val Z_EP = LongArray(8)
        private val Z_SIDE: Long

        init {
            val r = Random(0x6d61676963L)
            for (t in Z_PIECE) for (i in 0 until 64) t[i] = r.nextLong()
            for (i in 0 until 16) Z_CASTLE[i] = r.nextLong()
            for (i in 0 until 8) Z_EP[i] = r.nextLong()
            Z_SIDE = r.nextLong()
        }

        fun hash(pos: Position): Long {
            var h = if (pos.side == Piece.BLACK) Z_SIDE else 0L
            val b = pos.board
            for (sq in 0 until 64) {
                val p = b[sq]
                if (p != 0) h = h xor Z_PIECE[p + 6][sq]
            }
            h = h xor Z_CASTLE[pos.castling and 15]
            if (pos.ep >= 0) h = h xor Z_EP[pos.ep and 7]
            return h
        }

        private fun pack(m: Move) = 1 or (m.from shl 1) or (m.to shl 7) or (m.promo shl 13)
    }

    private var deadline = 0L
    private var aborted = false
    private var nodes = 0

    private val ttKey = LongArray(TT_SIZE)
    private val ttMove = IntArray(TT_SIZE)
    private val ttScore = IntArray(TT_SIZE)
    private val ttDepth = ByteArray(TT_SIZE)
    private val ttFlag = ByteArray(TT_SIZE)

    private val killers = IntArray(MAX_PLY * 2)
    private val history = IntArray(64 * 64)
    private val pathHash = LongArray(MAX_PLY + 1)
    private var gameHashes = LongArray(0)

    /** Deepest iteration the last [bestMove] call completed (for tests and tuning). */
    var lastDepth = 0
        private set

    fun evaluate(pos: Position): Int {
        var score = 0
        var nonPawnMaterial = 0
        for (sq in 0 until 64) {
            val p = pos.board[sq]
            if (p == 0) continue
            val t = Piece.type(p)
            if (t != Piece.PAWN && t != Piece.KING) nonPawnMaterial += VALUE[t]
        }
        val endgame = nonPawnMaterial <= 2600
        for (sq in 0 until 64) {
            val p = pos.board[sq]
            if (p == 0) continue
            val t = Piece.type(p)
            val r = Square.rank(sq)
            val f = Square.file(sq)
            val idx = if (p > 0) (7 - r) * 8 + f else r * 8 + f
            val table = if (t == Piece.KING && endgame) KING_END_T else TABLES[t]
            val v = VALUE[t] + table[idx]
            score += if (p > 0) v else -v
        }
        return score * pos.side
    }

    private fun captureScore(pos: Position, m: Move): Int {
        val victim = if (m.isEnPassant) Piece.PAWN else Piece.type(pos.board[m.to])
        val attacker = Piece.type(pos.board[m.from])
        return VALUE[victim] * 10 - VALUE[attacker]
    }

    /** Move-ordering scores: hash move, winning-first captures, promotions, killers, then history. */
    private fun scoreMoves(pos: Position, moves: List<Move>, hashMove: Int, ply: Int): IntArray {
        val k0 = killers[ply * 2]
        val k1 = killers[ply * 2 + 1]
        return IntArray(moves.size) { i ->
            val m = moves[i]
            val key = pack(m)
            when {
                key == hashMove -> 2_000_000
                m.isCapture -> 1_000_000 + captureScore(pos, m) + (if (m.promo != 0) VALUE[m.promo] else 0)
                m.promo != 0 -> 900_000 + VALUE[m.promo]
                key == k0 -> 800_000
                key == k1 -> 799_000
                else -> history[m.from * 64 + m.to]
            }
        }
    }

    /** Moves the best-scored move left in [from, end) to [from], so cut-offs skip sorting the rest. */
    private fun pickNext(moves: MutableList<Move>, scores: IntArray, from: Int) {
        var best = from
        for (j in from + 1 until moves.size) if (scores[j] > scores[best]) best = j
        if (best != from) {
            val m = moves[from]; moves[from] = moves[best]; moves[best] = m
            val s = scores[from]; scores[from] = scores[best]; scores[best] = s
        }
    }

    private fun checkTime() {
        if ((++nodes and 1023) == 0 && System.currentTimeMillis() > deadline) aborted = true
    }

    private fun isRepeat(h: Long, ply: Int, halfmove: Int): Boolean {
        var back = 2
        while (back <= halfmove) {
            val i = ply - back
            val prev = if (i >= 0) pathHash[i] else {
                val g = gameHashes.size + i
                if (g < 0) return false
                gameHashes[g]
            }
            if (prev == h) return true
            back += 2
        }
        return false
    }

    private fun quiesce(pos: Position, alphaIn: Int, beta: Int, qdepth: Int): Int {
        checkTime()
        var alpha = alphaIn
        val stand = evaluate(pos)
        if (stand >= beta) return beta
        if (stand > alpha) alpha = stand
        if (qdepth <= 0) return alpha
        val moves = pos.pseudoMoves(capturesOnly = true)
        val scores = IntArray(moves.size) { captureScore(pos, moves[it]) }
        for (i in moves.indices) {
            pickNext(moves, scores, i)
            val m = moves[i]
            val np = pos.make(m)
            if (np.inCheck(pos.side)) continue
            val score = -quiesce(np, -beta, -alpha, qdepth - 1)
            if (aborted) return 0
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    private fun toTT(score: Int, ply: Int) =
        if (score > MATE_BOUND) score + ply else if (score < -MATE_BOUND) score - ply else score

    private fun fromTT(score: Int, ply: Int) =
        if (score > MATE_BOUND) score - ply else if (score < -MATE_BOUND) score + ply else score

    private fun hasPieces(pos: Position): Boolean {
        for (p in pos.board) if (Piece.color(p) == pos.side && Piece.type(p) in Piece.KNIGHT..Piece.QUEEN) return true
        return false
    }

    private fun search(pos: Position, depthIn: Int, alphaIn: Int, beta: Int, ply: Int, allowNull: Boolean = true): Int {
        checkTime()
        if (aborted) return 0
        val h = hash(pos)
        pathHash[ply] = h
        if (ply > 0 && (pos.halfmove >= 100 || isRepeat(h, ply, pos.halfmove))) return 0
        val inCheck = pos.inCheck()
        val depth = if (inCheck && ply < MAX_PLY / 2) depthIn + 1 else depthIn
        if (depth <= 0 || ply >= MAX_PLY - 1) return quiesce(pos, alphaIn, beta, qDepth)

        var alpha = alphaIn
        val slot = (h and TT_MASK).toInt()
        var hashMove = 0
        if (ttKey[slot] == h) {
            hashMove = ttMove[slot]
            if (ttDepth[slot] >= depth) {
                val s = fromTT(ttScore[slot], ply)
                when (ttFlag[slot]) {
                    EXACT -> return s.coerceIn(alpha, beta)
                    LOWER -> if (s >= beta) return beta
                    UPPER -> if (s <= alpha) return alpha
                }
            }
        }

        // Null move: if passing still holds beta, the position is good enough to cut. Skipped in
        // check and with only pawns left, where zugzwang makes passing look better than it is.
        if (allowNull && !inCheck && depth >= 3 && beta < MATE_BOUND && hasPieces(pos) && evaluate(pos) >= beta) {
            val passed = Position(pos.board, -pos.side, pos.castling, -1, 0, pos.fullmove)
            val r = if (depth >= 6) 3 else 2
            val s = -search(passed, depth - 1 - r, -beta, -beta + 1, ply + 1, allowNull = false)
            if (aborted) return 0
            if (s >= beta) return beta
        }

        val moves = pos.pseudoMoves()
        val scores = scoreMoves(pos, moves, hashMove, ply)
        var legal = 0
        var bestMove = 0
        val alphaStart = alpha
        for (i in moves.indices) {
            pickNext(moves, scores, i)
            val m = moves[i]
            val np = pos.make(m)
            if (np.inCheck(pos.side)) continue
            legal++
            val quiet = !m.isCapture && m.promo == 0
            var score: Int
            if (legal == 1) {
                score = -search(np, depth - 1, -beta, -alpha, ply + 1)
            } else {
                // Late quiet moves are searched a ply shallower first; anything promising is re-searched.
                val reduce = if (depth >= 3 && legal > 4 && quiet && !inCheck && scores[i] < 799_000 && !np.inCheck()) 1 else 0
                score = -search(np, depth - 1 - reduce, -alpha - 1, -alpha, ply + 1)
                if (score > alpha && reduce > 0) score = -search(np, depth - 1, -alpha - 1, -alpha, ply + 1)
                if (score > alpha && score < beta) score = -search(np, depth - 1, -beta, -alpha, ply + 1)
            }
            if (aborted) return 0
            if (score >= beta) {
                if (quiet) {
                    val key = pack(m)
                    if (killers[ply * 2] != key) {
                        killers[ply * 2 + 1] = killers[ply * 2]
                        killers[ply * 2] = key
                    }
                    val hi = m.from * 64 + m.to
                    history[hi] += depth * depth
                    if (history[hi] > 400_000) for (j in history.indices) history[j] = history[j] shr 1
                }
                store(slot, h, pack(m), toTT(beta, ply), depth, LOWER)
                return beta
            }
            if (score > alpha) {
                alpha = score
                bestMove = pack(m)
            }
        }
        if (legal == 0) return if (inCheck) -MATE + ply else 0
        store(slot, h, bestMove, toTT(alpha, ply), depth, if (alpha > alphaStart) EXACT else UPPER)
        return alpha
    }

    private fun store(slot: Int, h: Long, move: Int, score: Int, depth: Int, flag: Byte) {
        val same = ttKey[slot] == h
        if (same && ttDepth[slot] > depth && flag != EXACT) return
        if (move != 0 || !same) ttMove[slot] = move
        ttKey[slot] = h
        ttScore[slot] = score
        ttDepth[slot] = depth.coerceAtMost(127).toByte()
        ttFlag[slot] = flag
    }

    /**
     * The move to play in [pos]. [before] lists the game's earlier positions, oldest first, so the
     * search can see repetitions: it steers into them when losing and away from them when winning.
     */
    fun bestMove(pos: Position, before: List<Position> = emptyList()): Move? {
        val legal = pos.legalMoves()
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal[0]
        deadline = System.currentTimeMillis() + timeMs
        aborted = false
        nodes = 0
        lastDepth = 0
        gameHashes = LongArray(before.size) { hash(before[it]) }
        killers.fill(0)
        for (i in history.indices) history[i] = history[i] shr 3
        pathHash[0] = hash(pos)
        var rootMoves = legal.sortedByDescending { if (it.isCapture) 1_000_000 + captureScore(pos, it) else 0 }
        var best: Move = rootMoves[0]
        for (depth in 1..maxDepth) {
            val scored = ArrayList<Pair<Move, Int>>()
            var alpha = -INF
            for (m in rootMoves) {
                val np = pos.make(m)
                var score: Int
                if (noise > 0 || scored.isEmpty()) {
                    score = -search(np, depth - 1, -INF, -alpha + noise, 1)
                } else {
                    score = -search(np, depth - 1, -alpha - 1, -alpha, 1)
                    if (score > alpha && !aborted) score = -search(np, depth - 1, -INF, -alpha, 1)
                }
                if (aborted) break
                val noisy = when {
                    noise == 0 -> score
                    // Failed low: its real score is lower still, so the dice must not lift it.
                    score <= alpha - noise -> score - noise
                    else -> score + Random.nextInt(-noise, noise + 1)
                }
                scored.add(m to noisy)
                if (score > alpha) alpha = score
            }
            if (aborted && scored.isEmpty()) break
            if (!aborted || scored.size == rootMoves.size) {
                scored.sortByDescending { it.second }
                best = scored[0].first
                rootMoves = scored.map { it.first } + rootMoves.filter { m -> scored.none { it.first == m } }
                lastDepth = depth
            } else {
                // Partial iteration: the previous best was searched first, so any move
                // that beat it at this depth is a safe improvement.
                val top = scored.maxByOrNull { it.second }!!
                if (top.second > scored[0].second) best = top.first
            }
            if (aborted || alpha >= MATE_BOUND) break
        }
        return best
    }
}
