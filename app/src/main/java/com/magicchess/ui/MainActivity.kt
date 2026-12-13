package com.magicchess.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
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
    private lateinit var prefs: SharedPreferences
    private lateinit var continuePanel: View
    private lateinit var continueInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("magicchess", Context.MODE_PRIVATE)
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

        continuePanel = findViewById(R.id.continuePanel)
        continueInfo = findViewById(R.id.continueInfo)
        findViewById<Button>(R.id.btnContinue).setOnClickListener {
            startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_RESUME, true))
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener {
            prefs.edit().putInt("level", level).putInt("side", side).apply()
            startNew {
                val human = if (side == 0) (if (Random.nextBoolean()) Piece.WHITE else Piece.BLACK) else side
                startActivity(Intent(this, GameActivity::class.java)
                    .putExtra(GameActivity.EXTRA_MODE_AI, true)
                    .putExtra(GameActivity.EXTRA_LEVEL, level)
                    .putExtra(GameActivity.EXTRA_HUMAN, human))
            }
        }
        findViewById<Button>(R.id.btnTwoPlayers).setOnClickListener {
            startNew {
                startActivity(Intent(this, GameActivity::class.java)
                    .putExtra(GameActivity.EXTRA_MODE_AI, false)
                    .putExtra(GameActivity.EXTRA_TOP_VIEW, topView))
            }
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        showSavedGame()
    }

    /** The Continue panel shows only while there is a game to pick up. */
    private fun showSavedGame() {
        val saved = SavedGame.load(prefs)
        continuePanel.visibility = if (saved == null) View.GONE else View.VISIBLE
        continueInfo.text = saved?.describe() ?: ""
    }

    /** A new game replaces the saved one, so ask first. */
    private fun startNew(start: () -> Unit) {
        if (SavedGame.load(prefs) == null) {
            start()
            return
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Start a new game?")
            .setMessage("The game in progress will be lost.")
            .setPositiveButton("New game") { _, _ -> start() }
            .setNegativeButton("Cancel", null)
            .show()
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
