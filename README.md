# ✦ Magic Chess ✦

A wizard-themed chess game for Android, set in a candle-lit enchanted hall. Pieces glide across the board
on trails of sparkles, and every capture shatters the taken piece in a burst of spellfire with an incantation.

![Screenshots](docs/screenshots.png)

## Download

Install **[`apk/MagicChess.apk`](apk/MagicChess.apk)** on an Android 8.0+ device. You may need to allow
"Install unknown apps" for your browser or file manager. The APK is signed with a debug key, so it's for
personal use and sideloading, not the Play Store.

## Features

- **Full chess rules:** castling, en passant, promotion (pick your piece), check, checkmate, stalemate,
  the fifty-move rule, threefold repetition, and insufficient material.
- **Enchanted Board AI** with three levels:
  - *Apprentice*: shallow search plus randomness, good for learning.
  - *Adept*: a solid club-level opponent.
  - *Archmage*: iterative-deepening alpha-beta with quiescence search.
- **Wizard vs Wizard**: pass-and-play for two players on one device.
- Play as White, Black, or let Fate decide (the board flips when you play Black).
- Undo, captured-piece trays with material balance, and a running move log.
- Magical presentation: floating candles, a twinkling enchanted ceiling, glowing move hints, a pulsing
  red aura on a king in check, victory fireworks, and sound effects synthesized in code (toggle with ♪).

## Building

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. A GitHub Actions workflow
(`.github/workflows/build-apk.yml`) builds and uploads it on every push.

## Project layout

```
app/src/main/java/com/magicchess/
  engine/Position.kt     board, move generation, rules
  engine/Game.kt         history, undo, game status, notation
  engine/ChessAI.kt      negamax alpha-beta AI
  ui/ChessView.kt        board rendering, animations, particles, spell effects
  ui/MagicBackgroundView.kt  animated candle-lit backdrop
  ui/SoundFx.kt          synthesized sound effects
  ui/MainActivity.kt     main menu
  ui/GameActivity.kt     game screen and game flow
```

Move generation is checked against standard perft counts in `app/src/test`.
