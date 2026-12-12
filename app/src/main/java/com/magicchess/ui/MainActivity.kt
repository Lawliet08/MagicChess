package com.magicchess.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import com.magicchess.R
import com.magicchess.engine.Piece
import kotlin.random.Random

class MainActivity : Activity() {

    private var level = 1
    private var side = 0 // 1 = white, -1 = black, 0 = random
    private lateinit var background: MagicBackgroundView
    private lateinit var levelButtons: List<Button>
    private lateinit var sideButtons: List<Button>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        background = findViewById(R.id.background)

        levelButtons = listOf(R.id.lvlApprentice, R.id.lvlAdept, R.id.lvlArchmage).map { findViewById(it) }
        sideButtons = listOf(R.id.sideWhite, R.id.sideRandom, R.id.sideBlack).map { findViewById(it) }
        levelButtons.forEachIndexed { i, b -> b.setOnClickListener { level = i; refresh() } }
        val sides = intArrayOf(Piece.WHITE, 0, Piece.BLACK)
        sideButtons.forEachIndexed { i, b -> b.setOnClickListener { side = sides[i]; refresh() } }

        findViewById<Button>(R.id.btnDuelAi).setOnClickListener {
            val human = if (side == 0) (if (Random.nextBoolean()) Piece.WHITE else Piece.BLACK) else side
            startActivity(Intent(this, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_MODE_AI, true)
                .putExtra(GameActivity.EXTRA_LEVEL, level)
                .putExtra(GameActivity.EXTRA_HUMAN, human))
        }
        findViewById<Button>(R.id.btnDuelFriend).setOnClickListener {
            startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_MODE_AI, false))
        }
        refresh()
    }

    private fun refresh() {
        levelButtons.forEachIndexed { i, b -> b.isSelected = i == level }
        val sides = intArrayOf(Piece.WHITE, 0, Piece.BLACK)
        sideButtons.forEachIndexed { i, b -> b.isSelected = sides[i] == side }
    }

    override fun onResume() {
        super.onResume()
        background.setRunning(true)
    }

    override fun onPause() {
        super.onPause()
        background.setRunning(false)
    }
}
