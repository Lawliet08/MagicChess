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
    private var topView = false
    private var saver = false
    private lateinit var levelButtons: List<Button>
    private lateinit var sideButtons: List<Button>
    private lateinit var viewButtons: List<Button>
    private lateinit var gfxButtons: List<Button>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
        level = prefs.getInt("level", DEFAULT_LEVEL).coerceIn(0, ChessAI.LEVELS.size - 1)
        side = prefs.getInt("side", Piece.WHITE).let { if (it in SIDES) it else Piece.WHITE }
        topView = prefs.getBoolean(GameActivity.PREF_TOP_VIEW, false)
        saver = prefs.getBoolean(GameActivity.PREF_SAVER, false)

        levelButtons = LEVEL_IDS.map { findViewById(it) }
        sideButtons = listOf(R.id.sideWhite, R.id.sideRandom, R.id.sideBlack).map { findViewById(it) }
        levelButtons.forEachIndexed { i, b -> b.setOnClickListener { level = i; refresh() } }
        sideButtons.forEachIndexed { i, b -> b.setOnClickListener { side = SIDES[i]; refresh() } }
        viewButtons = listOf(R.id.viewTurn, R.id.viewTop).map { findViewById(it) }
        viewButtons.forEachIndexed { i, b ->
            b.setOnClickListener {
                topView = i == 1
                prefs.edit().putBoolean(GameActivity.PREF_TOP_VIEW, topView).apply()
                refresh()
            }
        }
        gfxButtons = listOf(R.id.gfxFull, R.id.gfxSaver).map { findViewById(it) }
        gfxButtons.forEachIndexed { i, b ->
            b.setOnClickListener {
                saver = i == 1
                prefs.edit().putBoolean(GameActivity.PREF_SAVER, saver).apply()
                refresh()
            }
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            prefs.edit().putInt("level", level).putInt("side", side).apply()
            val human = if (side == 0) (if (Random.nextBoolean()) Piece.WHITE else Piece.BLACK) else side
            startActivity(Intent(this, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_MODE_AI, true)
                .putExtra(GameActivity.EXTRA_LEVEL, level)
                .putExtra(GameActivity.EXTRA_HUMAN, human))
        }
        findViewById<Button>(R.id.btnTwoPlayers).setOnClickListener {
            startActivity(Intent(this, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_MODE_AI, false)
                .putExtra(GameActivity.EXTRA_TOP_VIEW, topView))
        }
        refresh()
    }

    private fun refresh() {
        levelButtons.forEachIndexed { i, b -> b.isSelected = i == level }
        sideButtons.forEachIndexed { i, b -> b.isSelected = SIDES[i] == side }
        viewButtons.forEachIndexed { i, b -> b.isSelected = (i == 1) == topView }
        gfxButtons.forEachIndexed { i, b -> b.isSelected = (i == 1) == saver }
    }

    private companion object {
        const val DEFAULT_LEVEL = 2
        val SIDES = intArrayOf(Piece.WHITE, 0, Piece.BLACK)
        val LEVEL_IDS = listOf(R.id.lvl0, R.id.lvl1, R.id.lvl2, R.id.lvl3, R.id.lvl4, R.id.lvl5, R.id.lvl6, R.id.lvl7)
    }
}
