package com.magicchess.engine

/**
 * Board representation: 64 squares, index = rank * 8 + file (a1 = 0, h8 = 63).
 * Pieces are signed ints: positive = white, negative = black.
 */
object Piece {
    const val EMPTY = 0
    const val PAWN = 1
    const val KNIGHT = 2
    const val BISHOP = 3
    const val ROOK = 4
    const val QUEEN = 5
    const val KING = 6

    const val WHITE = 1
    const val BLACK = -1

    fun type(p: Int) = if (p < 0) -p else p
    fun color(p: Int) = if (p > 0) WHITE else if (p < 0) BLACK else 0
}

data class Move(val from: Int, val to: Int, val promo: Int = 0, val flags: Int = 0) {
    companion object {
        const val CAPTURE = 1
        const val EN_PASSANT = 2
        const val CASTLE = 4
        const val DOUBLE_PUSH = 8
    }

    val isCapture get() = flags and CAPTURE != 0
    val isEnPassant get() = flags and EN_PASSANT != 0
    val isCastle get() = flags and CASTLE != 0

    fun uci(): String {
        val s = Square.name(from) + Square.name(to)
        return if (promo != 0) s + "nbrq"[promo - 2] else s
    }
}

object Square {
    fun file(sq: Int) = sq and 7
    fun rank(sq: Int) = sq shr 3
    fun of(file: Int, rank: Int) = rank * 8 + file
    fun name(sq: Int) = "${'a' + file(sq)}${rank(sq) + 1}"
}

class Position(
    val board: IntArray,
    val side: Int,
    val castling: Int,
    val ep: Int,
    val halfmove: Int,
    val fullmove: Int,
) {
    companion object {
        const val WK = 1
        const val WQ = 2
        const val BK = 4
        const val BQ = 8

        private val KNIGHT_D = arrayOf(intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(2, -1), intArrayOf(1, -2),
            intArrayOf(-1, -2), intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, 2))
        private val KING_D = arrayOf(intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(0, 1), intArrayOf(-1, 1),
            intArrayOf(-1, 0), intArrayOf(-1, -1), intArrayOf(0, -1), intArrayOf(1, -1))
        private val ROOK_D = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
        private val BISHOP_D = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))

        fun initial(): Position {
            val b = IntArray(64)
            val back = intArrayOf(Piece.ROOK, Piece.KNIGHT, Piece.BISHOP, Piece.QUEEN, Piece.KING, Piece.BISHOP, Piece.KNIGHT, Piece.ROOK)
            for (f in 0 until 8) {
                b[f] = back[f]
                b[8 + f] = Piece.PAWN
                b[48 + f] = -Piece.PAWN
                b[56 + f] = -back[f]
            }
            return Position(b, Piece.WHITE, WK or WQ or BK or BQ, -1, 0, 1)
        }
    }

    fun kingSquare(color: Int): Int {
        val k = Piece.KING * color
        for (i in 0 until 64) if (board[i] == k) return i
        return -1
    }

    /** Is [sq] attacked by any piece of color [by]? */
    fun isAttacked(sq: Int, by: Int): Boolean {
        val r = Square.rank(sq)
        val f = Square.file(sq)
        // Pawns: a white pawn attacks diagonally upward, so it sits one rank below.
        val pr = r - by
        if (pr in 0..7) {
            if (f > 0 && board[pr * 8 + f - 1] == Piece.PAWN * by) return true
            if (f < 7 && board[pr * 8 + f + 1] == Piece.PAWN * by) return true
        }
        for (d in KNIGHT_D) {
            val nf = f + d[0]; val nr = r + d[1]
            if (nf in 0..7 && nr in 0..7 && board[nr * 8 + nf] == Piece.KNIGHT * by) return true
        }
        for (d in KING_D) {
            val nf = f + d[0]; val nr = r + d[1]
            if (nf in 0..7 && nr in 0..7 && board[nr * 8 + nf] == Piece.KING * by) return true
        }
        for (d in ROOK_D) {
            var nf = f + d[0]; var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[nr * 8 + nf]
                if (p != 0) {
                    if (p == Piece.ROOK * by || p == Piece.QUEEN * by) return true
                    break
                }
                nf += d[0]; nr += d[1]
            }
        }
        for (d in BISHOP_D) {
            var nf = f + d[0]; var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val p = board[nr * 8 + nf]
                if (p != 0) {
                    if (p == Piece.BISHOP * by || p == Piece.QUEEN * by) return true
                    break
                }
                nf += d[0]; nr += d[1]
            }
        }
        return false
    }

    fun inCheck(color: Int = side): Boolean {
        val k = kingSquare(color)
        return k >= 0 && isAttacked(k, -color)
    }

    fun pseudoMoves(capturesOnly: Boolean = false): MutableList<Move> {
        val moves = ArrayList<Move>(48)
        val us = side
        for (sq in 0 until 64) {
            val p = board[sq]
            if (p == 0 || Piece.color(p) != us) continue
            val f = Square.file(sq)
            val r = Square.rank(sq)
            when (Piece.type(p)) {
                Piece.PAWN -> genPawn(sq, f, r, us, moves, capturesOnly)
                Piece.KNIGHT -> genStep(sq, f, r, KNIGHT_D, us, moves, capturesOnly)
                Piece.BISHOP -> genSlide(sq, f, r, BISHOP_D, us, moves, capturesOnly)
                Piece.ROOK -> genSlide(sq, f, r, ROOK_D, us, moves, capturesOnly)
                Piece.QUEEN -> {
                    genSlide(sq, f, r, ROOK_D, us, moves, capturesOnly)
                    genSlide(sq, f, r, BISHOP_D, us, moves, capturesOnly)
                }
                Piece.KING -> {
                    genStep(sq, f, r, KING_D, us, moves, capturesOnly)
                    if (!capturesOnly) genCastles(us, moves)
                }
            }
        }
        return moves
    }

    private fun addPawnMove(from: Int, to: Int, flags: Int, moves: MutableList<Move>) {
        val tr = Square.rank(to)
        if (tr == 7 || tr == 0) {
            for (pr in intArrayOf(Piece.QUEEN, Piece.KNIGHT, Piece.ROOK, Piece.BISHOP)) moves.add(Move(from, to, pr, flags))
        } else moves.add(Move(from, to, 0, flags))
    }

    private fun genPawn(sq: Int, f: Int, r: Int, us: Int, moves: MutableList<Move>, capturesOnly: Boolean) {
        val nr = r + us
        if (nr !in 0..7) return
        val start = if (us == Piece.WHITE) 1 else 6
        val one = nr * 8 + f
        if (board[one] == 0 && (!capturesOnly || nr == 0 || nr == 7)) {
            addPawnMove(sq, one, 0, moves)
            if (!capturesOnly && r == start) {
                val two = (r + 2 * us) * 8 + f
                if (board[two] == 0) moves.add(Move(sq, two, 0, Move.DOUBLE_PUSH))
            }
        }
        for (df in intArrayOf(-1, 1)) {
            val nf = f + df
            if (nf !in 0..7) continue
            val t = nr * 8 + nf
            val target = board[t]
            if (target != 0 && Piece.color(target) == -us) addPawnMove(sq, t, Move.CAPTURE, moves)
            else if (t == ep) moves.add(Move(sq, t, 0, Move.CAPTURE or Move.EN_PASSANT))
        }
    }

    private fun genStep(sq: Int, f: Int, r: Int, dirs: Array<IntArray>, us: Int, moves: MutableList<Move>, capturesOnly: Boolean) {
        for (d in dirs) {
            val nf = f + d[0]; val nr = r + d[1]
            if (nf !in 0..7 || nr !in 0..7) continue
            val t = nr * 8 + nf
            val target = board[t]
            if (target == 0) {
                if (!capturesOnly) moves.add(Move(sq, t))
            } else if (Piece.color(target) == -us) moves.add(Move(sq, t, 0, Move.CAPTURE))
        }
    }

    private fun genSlide(sq: Int, f: Int, r: Int, dirs: Array<IntArray>, us: Int, moves: MutableList<Move>, capturesOnly: Boolean) {
        for (d in dirs) {
            var nf = f + d[0]; var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val t = nr * 8 + nf
                val target = board[t]
                if (target == 0) {
                    if (!capturesOnly) moves.add(Move(sq, t))
                } else {
                    if (Piece.color(target) == -us) moves.add(Move(sq, t, 0, Move.CAPTURE))
                    break
                }
                nf += d[0]; nr += d[1]
            }
        }
    }

    private fun genCastles(us: Int, moves: MutableList<Move>) {
        if (us == Piece.WHITE) {
            if (board[4] != Piece.KING) return
            if (castling and WK != 0 && board[5] == 0 && board[6] == 0 && board[7] == Piece.ROOK &&
                !isAttacked(4, -us) && !isAttacked(5, -us) && !isAttacked(6, -us)) moves.add(Move(4, 6, 0, Move.CASTLE))
            if (castling and WQ != 0 && board[3] == 0 && board[2] == 0 && board[1] == 0 && board[0] == Piece.ROOK &&
                !isAttacked(4, -us) && !isAttacked(3, -us) && !isAttacked(2, -us)) moves.add(Move(4, 2, 0, Move.CASTLE))
        } else {
            if (board[60] != -Piece.KING) return
            if (castling and BK != 0 && board[61] == 0 && board[62] == 0 && board[63] == -Piece.ROOK &&
                !isAttacked(60, -us) && !isAttacked(61, -us) && !isAttacked(62, -us)) moves.add(Move(60, 62, 0, Move.CASTLE))
            if (castling and BQ != 0 && board[59] == 0 && board[58] == 0 && board[57] == 0 && board[56] == -Piece.ROOK &&
                !isAttacked(60, -us) && !isAttacked(59, -us) && !isAttacked(58, -us)) moves.add(Move(60, 58, 0, Move.CASTLE))
        }
    }

    fun make(m: Move): Position {
        val b = board.copyOf()
        val p = b[m.from]
        val captured = b[m.to]
        b[m.to] = if (m.promo != 0) m.promo * side else p
        b[m.from] = 0
        if (m.isEnPassant) b[m.to - 8 * side] = 0
        if (m.isCastle) {
            when (m.to) {
                6 -> { b[5] = b[7]; b[7] = 0 }
                2 -> { b[3] = b[0]; b[0] = 0 }
                62 -> { b[61] = b[63]; b[63] = 0 }
                58 -> { b[59] = b[56]; b[56] = 0 }
            }
        }
        var c = castling
        if (p == Piece.KING) c = c and (WK or WQ).inv()
        if (p == -Piece.KING) c = c and (BK or BQ).inv()
        for (s in intArrayOf(m.from, m.to)) {
            when (s) {
                0 -> c = c and WQ.inv()
                7 -> c = c and WK.inv()
                56 -> c = c and BQ.inv()
                63 -> c = c and BK.inv()
            }
        }
        val newEp = if (m.flags and Move.DOUBLE_PUSH != 0) (m.from + m.to) / 2 else -1
        val hm = if (Piece.type(p) == Piece.PAWN || captured != 0 || m.isEnPassant) 0 else halfmove + 1
        val fm = if (side == Piece.BLACK) fullmove + 1 else fullmove
        return Position(b, -side, c, newEp, hm, fm)
    }

    fun legalMoves(): List<Move> = pseudoMoves().filter { !make(it).inCheck(side) }

    fun legalMovesFrom(sq: Int): List<Move> = legalMoves().filter { it.from == sq }

    /** Key used for repetition detection (board + side + castling + ep). */
    fun key(): String {
        val sb = StringBuilder(70)
        for (v in board) sb.append(('a' + v + 6))
        sb.append(if (side == 1) 'w' else 'b').append(castling).append(':').append(ep)
        return sb.toString()
    }

    fun insufficientMaterial(): Boolean {
        var minors = 0
        for (p in board) {
            when (Piece.type(p)) {
                Piece.PAWN, Piece.ROOK, Piece.QUEEN -> return false
                Piece.KNIGHT, Piece.BISHOP -> minors++
            }
        }
        return minors <= 1
    }

    /** Perft for engine self-test. */
    fun perft(depth: Int): Long {
        if (depth == 0) return 1
        var n = 0L
        for (m in pseudoMoves()) {
            val np = make(m)
            if (np.inCheck(side)) continue
            n += np.perft(depth - 1)
        }
        return n
    }
}
