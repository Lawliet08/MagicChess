package com.magicchess.ui

import com.magicchess.engine.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedGameTest {
    @Test
    fun roundTrip() {
        val s = SavedGame.decode(SavedGame(true, 7, Piece.BLACK, listOf("e2e4", "c7c5", "g1f3")).encode())!!
        assertEquals(true, s.vsAi)
        assertEquals(7, s.level)
        assertEquals(Piece.BLACK, s.human)
        assertEquals(listOf("e2e4", "c7c5", "g1f3"), s.moves)
        assertEquals("vs Computer · Champion\nMove 2", s.describe())

        val t = SavedGame.decode(SavedGame(false, 2, Piece.WHITE, emptyList()).encode())!!
        assertEquals(false, t.vsAi)
        assertEquals(emptyList<String>(), t.moves)
        assertEquals("Two players\nMove 1", t.describe())
    }

    @Test
    fun rejectsDamagedSaves() {
        assertNull(SavedGame.decode(null))
        assertNull(SavedGame.decode(""))
        assertNull(SavedGame.decode("1|ai|2|1"))
        assertNull(SavedGame.decode("1|ai|99|1|e2e4"))
        assertNull(SavedGame.decode("1|ai|2|5|e2e4"))
        assertNull(SavedGame.decode("2|ai|2|1|e2e4"))
        assertNull(SavedGame.decode("1|xx|2|1|e2e4"))
    }
}
