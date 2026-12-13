package com.magicchess.ui

import android.content.SharedPreferences
import com.magicchess.engine.ChessAI
import com.magicchess.engine.Piece

/**
 * A game left on the board: who plays and the moves so far. It is kept after every move, so leaving
 * the board (or Android closing the app in the background) never loses a game. How the board is viewed
 * is not part of it: a game picked up again uses the view chosen on the menu.
 */
class SavedGame(
    val vsAi: Boolean,
    val level: Int,
    val human: Int,
    val moves: List<String>,
) {
    fun encode(): String =
        listOf(VERSION, if (vsAi) "ai" else "2p", level, human, moves.joinToString(" ")).joinToString("|")

    /** Two short lines for the menu: who the game is against, and how far it has got. */
    fun describe(): String {
        val who = if (vsAi) "vs Computer · ${ChessAI.LEVELS[level]}" else "Two players"
        return "$who\nMove ${moves.size / 2 + 1}"
    }

    fun store(prefs: SharedPreferences) {
        prefs.edit().putString(PREF_KEY, encode()).apply()
    }

    companion object {
        private const val PREF_KEY = "saved_game"
        private const val VERSION = "1"

        fun decode(s: String?): SavedGame? {
            val f = s?.split('|') ?: return null
            if (f.size != 5 || f[0] != VERSION || (f[1] != "ai" && f[1] != "2p")) return null
            val level = f[2].toIntOrNull()?.takeIf { it in ChessAI.LEVELS.indices } ?: return null
            val human = f[3].toIntOrNull()?.takeIf { it == Piece.WHITE || it == Piece.BLACK } ?: return null
            val moves = f[4].split(' ').filter { it.isNotEmpty() }
            return SavedGame(f[1] == "ai", level, human, moves)
        }

        fun load(prefs: SharedPreferences): SavedGame? = decode(prefs.getString(PREF_KEY, null))

        fun clear(prefs: SharedPreferences) {
            prefs.edit().remove(PREF_KEY).apply()
        }
    }
}
