package com.magicchess.engine

enum class GameStatus { ONGOING, CHECKMATE, STALEMATE, DRAW_FIFTY, DRAW_REPETITION, DRAW_MATERIAL }

/** Game history with undo support. */
class Game {
    val positions = mutableListOf(Position.initial())
    val moves = mutableListOf<Move>()
    /** Piece captured on each move (0 if none), parallel to [moves]. */
    val capturedOnMove = mutableListOf<Int>()

    val pos: Position get() = positions.last()

    companion object {
        /** Replays a saved game. Stops at the first move that is not legal, so a damaged save still loads. */
        fun fromUci(moves: List<String>): Game {
            val g = Game()
            for (u in moves) {
                val m = g.pos.legalMoves().firstOrNull { it.uci() == u } ?: break
                g.play(m)
            }
            return g
        }
    }

    /** The moves so far in UCI form (e2e4, e7e8q), for saving. */
    fun uciMoves(): List<String> = moves.map { it.uci() }

    fun play(m: Move) {
        val p = pos
        val captured = when {
            m.isEnPassant -> -Piece.PAWN * p.side
            else -> p.board[m.to]
        }
        moves.add(m)
        capturedOnMove.add(captured)
        positions.add(p.make(m))
    }

    fun undo(): Boolean {
        if (moves.isEmpty()) return false
        moves.removeAt(moves.size - 1)
        capturedOnMove.removeAt(capturedOnMove.size - 1)
        positions.removeAt(positions.size - 1)
        return true
    }

    /** Pieces of [color] that have been taken by the opponent. */
    fun capturedPieces(color: Int): List<Int> =
        capturedOnMove.filter { it != 0 && Piece.color(it) == color }.sortedByDescending { Piece.type(it) }

    fun status(): GameStatus {
        val p = pos
        if (p.legalMoves().isEmpty()) return if (p.inCheck()) GameStatus.CHECKMATE else GameStatus.STALEMATE
        if (p.halfmove >= 100) return GameStatus.DRAW_FIFTY
        if (p.insufficientMaterial()) return GameStatus.DRAW_MATERIAL
        val k = p.key()
        if (positions.count { it.key() == k } >= 3) return GameStatus.DRAW_REPETITION
        return GameStatus.ONGOING
    }

    /** Short algebraic-ish notation of the last move, for the log. */
    fun describe(index: Int): String {
        val m = moves[index]
        val before = positions[index]
        val after = positions[index + 1]
        val piece = Piece.type(before.board[m.from])
        val sb = StringBuilder()
        if (m.isCastle) sb.append(if (Square.file(m.to) == 6) "O-O" else "O-O-O")
        else {
            if (piece != Piece.PAWN) sb.append(" NBRQK"[piece - 1])
            else if (m.isCapture) sb.append('a' + Square.file(m.from))
            if (m.isCapture) sb.append('x')
            sb.append(Square.name(m.to))
            if (m.promo != 0) sb.append('=').append(" NBRQ"[m.promo - 1])
        }
        if (after.inCheck()) sb.append(if (after.legalMoves().isEmpty()) "#" else "+")
        return sb.toString()
    }
}
