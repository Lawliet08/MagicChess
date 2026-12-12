package com.magicchess.engine

import kotlin.random.Random

/**
 * Negamax alpha-beta search with quiescence and iterative deepening.
 * [maxDepth] and [timeMs] bound the search; [noise] adds randomness (centipawns) at the root
 * so weaker levels play more human-like, varied moves.
 */
class ChessAI(private val maxDepth: Int, private val timeMs: Long, private val noise: Int) {

    companion object {
        private const val MATE = 100_000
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

        fun forLevel(level: Int): ChessAI = when (level) {
            0 -> ChessAI(maxDepth = 1, timeMs = 400, noise = 90)    // Apprentice
            1 -> ChessAI(maxDepth = 3, timeMs = 1200, noise = 25)   // Adept
            else -> ChessAI(maxDepth = 5, timeMs = 2500, noise = 0) // Archmage
        }
    }

    private var deadline = 0L
    private var aborted = false
    private var nodes = 0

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

    private fun orderScore(pos: Position, m: Move): Int {
        var s = 0
        if (m.isCapture) {
            val victim = if (m.isEnPassant) Piece.PAWN else Piece.type(pos.board[m.to])
            val attacker = Piece.type(pos.board[m.from])
            s += 10_000 + VALUE[victim] * 10 - VALUE[attacker]
        }
        if (m.promo != 0) s += 9_000 + VALUE[m.promo]
        return s
    }

    private fun ordered(pos: Position, moves: MutableList<Move>): List<Move> =
        moves.sortedByDescending { orderScore(pos, it) }

    private fun checkTime() {
        if ((++nodes and 1023) == 0 && System.currentTimeMillis() > deadline) aborted = true
    }

    private fun quiesce(pos: Position, alphaIn: Int, beta: Int, qdepth: Int): Int {
        checkTime()
        var alpha = alphaIn
        val stand = evaluate(pos)
        if (stand >= beta) return beta
        if (stand > alpha) alpha = stand
        if (qdepth <= 0) return alpha
        for (m in ordered(pos, pos.pseudoMoves(capturesOnly = true))) {
            val np = pos.make(m)
            if (np.inCheck(pos.side)) continue
            val score = -quiesce(np, -beta, -alpha, qdepth - 1)
            if (aborted) return 0
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    private fun search(pos: Position, depth: Int, alphaIn: Int, beta: Int, ply: Int): Int {
        checkTime()
        if (aborted) return 0
        val inCheck = pos.inCheck()
        if (depth <= 0 && !inCheck) return quiesce(pos, alphaIn, beta, 6)
        if (pos.halfmove >= 100) return 0
        var alpha = alphaIn
        var legal = 0
        for (m in ordered(pos, pos.pseudoMoves())) {
            val np = pos.make(m)
            if (np.inCheck(pos.side)) continue
            legal++
            val score = -search(np, depth - 1, -beta, -alpha, ply + 1)
            if (aborted) return 0
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        if (legal == 0) return if (inCheck) -MATE + ply else 0
        return alpha
    }

    fun bestMove(pos: Position): Move? {
        val legal = pos.legalMoves()
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal[0]
        deadline = System.currentTimeMillis() + timeMs
        aborted = false
        nodes = 0
        var rootMoves = ordered(pos, legal.toMutableList())
        var best: Move = rootMoves[0]
        for (depth in 1..maxDepth) {
            val scored = ArrayList<Pair<Move, Int>>()
            var alpha = -MATE - 1
            for (m in rootMoves) {
                val score = -search(pos.make(m), depth - 1, -MATE - 1, -alpha + noise, 1)
                if (aborted) break
                val noisy = if (noise > 0) score + Random.nextInt(-noise, noise + 1) else score
                scored.add(m to noisy)
                if (score > alpha) alpha = score
            }
            if (aborted && scored.isEmpty()) break
            if (!aborted || scored.size == rootMoves.size) {
                scored.sortByDescending { it.second }
                best = scored[0].first
                rootMoves = scored.map { it.first } + rootMoves.filter { m -> scored.none { it.first == m } }
            } else {
                // Partial iteration: the previous best was searched first, so any move
                // that beat it at this depth is a safe improvement.
                val top = scored.maxByOrNull { it.second }!!
                if (top.second > scored[0].second) best = top.first
            }
            if (aborted || alpha >= MATE - 100) break
        }
        return best
    }
}
