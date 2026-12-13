package com.magicchess.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    @Test
    fun perftInitialPosition() {
        val p = Position.initial()
        assertEquals(20L, p.perft(1))
        assertEquals(400L, p.perft(2))
        assertEquals(8902L, p.perft(3))
        assertEquals(197281L, p.perft(4))
    }

    @Test
    fun perftKiwipete() {
        // r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -
        val rows = listOf("r3k2r", "p1ppqpb1", "bn2pnp1", "3PN3", "1p2P3", "2N2Q1p", "PPPBBPPP", "R3K2R")
        val b = IntArray(64)
        val map = mapOf('p' to 1, 'n' to 2, 'b' to 3, 'r' to 4, 'q' to 5, 'k' to 6)
        rows.forEachIndexed { i, row ->
            val rank = 7 - i
            var f = 0
            for (ch in row) {
                if (ch.isDigit()) f += ch - '0'
                else { val v = map[ch.lowercaseChar()]!!; b[rank * 8 + f] = if (ch.isUpperCase()) v else -v; f++ }
            }
        }
        val p = Position(b, Piece.WHITE, 15, -1, 0, 1)
        assertEquals(48L, p.perft(1))
        assertEquals(2039L, p.perft(2))
        assertEquals(97862L, p.perft(3))
    }

    @Test
    fun foolsMateDetected() {
        val g = Game()
        fun mv(a: String, b: String) {
            val from = (a[0] - 'a') + (a[1] - '1') * 8
            val to = (b[0] - 'a') + (b[1] - '1') * 8
            g.play(g.pos.legalMoves().first { it.from == from && it.to == to })
        }
        mv("f2", "f3"); mv("e7", "e5"); mv("g2", "g4"); mv("d8", "h4")
        assertEquals(GameStatus.CHECKMATE, g.status())
        assertEquals("Qh4#", g.describe(3))
    }

    @Test
    fun aiFindsMateInOne() {
        val g = Game()
        fun mv(a: String, b: String) {
            val from = (a[0] - 'a') + (a[1] - '1') * 8
            val to = (b[0] - 'a') + (b[1] - '1') * 8
            g.play(g.pos.legalMoves().first { it.from == from && it.to == to })
        }
        mv("f2", "f3"); mv("e7", "e5"); mv("g2", "g4")
        val m = ChessAI.forLevel(2).bestMove(g.pos)
        assertNotNull(m)
        assertEquals("d8h4", m!!.uci())
        assertTrue(ChessAI.forLevel(0).bestMove(g.pos) != null)
    }

    @Test
    fun everyLevelPlaysALegalMove() {
        val p = Position.initial()
        val legal = p.legalMoves().map { it.uci() }.toSet()
        // the two strongest levels think for seconds, so their search settings are covered below
        for (level in 0..5) assertTrue(ChessAI.forLevel(level).bestMove(p)!!.uci() in legal)
    }

    @Test
    fun savedMovesReplay() {
        // en passant, under-promotion, a promotion with capture, and castling
        val uci = listOf(
            "e2e4", "a7a6", "e4e5", "d7d5", "e5d6", "a6a5", "d6c7", "a5a4",
            "c7b8n", "a4a3", "g1f3", "a3b2", "f1e2", "b2a1q", "e1g1",
        )
        val g = Game.fromUci(uci)
        assertEquals(uci, g.uciMoves())
        assertEquals(Piece.KNIGHT, g.pos.board[57]) // b8
        assertEquals(-Piece.QUEEN, g.pos.board[0]) // a1
        assertEquals(Piece.KING, g.pos.board[6]) // g1
        assertEquals(Piece.ROOK, g.pos.board[5]) // f1
        assertEquals(0, g.pos.board[35]) // d5: taken en passant
        assertEquals(3, g.capturedPieces(Piece.BLACK).size)
        assertEquals(2, g.capturedPieces(Piece.WHITE).size)
        assertEquals(Piece.BLACK, g.pos.side)
        // a damaged save loads up to the first move that is not legal
        assertEquals(2, Game.fromUci(listOf("e2e4", "e7e5", "e1e3", "d2d4")).moves.size)
    }

    @Test
    fun deepSearchFindsMateInTwo() {
        // White Kc8, Ra1, Pb6; Black Ka8, Bb8, Pa7, Pb7. 1. Ra6! bxa6 2. b7#, and any bishop move allows Rxa7#.
        val b = IntArray(64)
        b[58] = Piece.KING; b[0] = Piece.ROOK; b[41] = Piece.PAWN
        b[56] = -Piece.KING; b[57] = -Piece.BISHOP; b[48] = -Piece.PAWN; b[49] = -Piece.PAWN
        val p = Position(b, Piece.WHITE, 0, -1, 0, 1)
        assertEquals("a1a6", ChessAI.forLevel(5).bestMove(p)!!.uci())
        // the Master settings: null-move pruning, reductions and the hash table all in play
        assertEquals("a1a6", ChessAI(maxDepth = 8, timeMs = 3000, noise = 0).bestMove(p)!!.uci())
    }
}
