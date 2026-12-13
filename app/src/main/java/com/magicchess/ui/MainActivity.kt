package com.magicchess.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import com.magicchess.R
import com.magicchess.engine.ChessAI
import com.magicchess.engine.Piece
import kotlin.random.Random

class MainActivity : Activity() {

    private var level = DEFAULT_LEVEL
    private var side = Piece.WHITE // or 0 for a random side
    private lateinit var levelButtons: List<Button>
    private lateinit var sideButtons: List<Button>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
        level = prefs.getInt("level", DEFAULT_LEVEL).coerceIn(0, ChessAI.LEVELS.size - 1)
        side = prefs.getInt("side", Piece.WHITE).let { if (it in SIDES) it else Piece.WHITE }

        levelButtons = LEVEL_IDS.map { findViewById(it) }
        sideButtons = listOf(R.id.sideWhite, R.id.sideRandom, R.id.sideBlack).map { findViewById(it) }
        levelButtons.forEachIndexed { i, b -> b.setOnClickListener { level = i; refresh() } }
        sideButtons.forEachIndexed { i, b -> b.setOnClickListener { side = SIDES[i]; refresh() } }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            prefs.edit().putInt("level", level).putInt("side", side).apply()
            val human = if (side == 0) (if (Random.nextBoolean()) Piece.WHITE else Piece.BLACK) else side
            startActivity(Intent(this, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_MODE_AI, true)
                .putExtra(GameActivity.EXTRA_LEVEL, level)
                .putExtra(GameActivity.EXTRA_HUMAN, human))
        }
        findViewById<Button>(R.id.btnTwoPlayers).setOnClickListener {
            startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_MODE_AI, false))
        }
        refresh()
    }

    private fun refresh() {
        levelButtons.forEachIndexed { i, b -> b.isSelected = i == level }
        sideButtons.forEachIndexed { i, b -> b.isSelected = SIDES[i] == side }
    }

    private companion object {
        const val DEFAULT_LEVEL = 2
        val SIDES = intArrayOf(Piece.WHITE, 0, Piece.BLACK)
        val LEVEL_IDS = listOf(R.id.lvl0, R.id.lvl1, R.id.lvl2, R.id.lvl3, R.id.lvl4, R.id.lvl5, R.id.lvl6, R.id.lvl7)
    }
}
