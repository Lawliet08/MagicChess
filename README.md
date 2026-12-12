# ✦ Magic Chess ✦

Wizard's-chess for Android: the pieces are **living stone statues** that march across a candle-lit hall
and fight each other. Every capture is a battle: the attacker advances and strikes, and its victim
**shatters into rubble** that tumbles across the board.

![Battle frames: opening, knight cleaving a pawn, queen's arcane bolt, checkmate](docs/screenshots.png)

## Download

Install **[`apk/MagicChess.apk`](apk/MagicChess.apk)** on an Android 8.0+ device with OpenGL ES 3.0
(practically every phone since 2014). You may need to allow "Install unknown apps". The APK is signed
with a debug key: it's for sideloading, not the Play Store.

## The armies

| Piece  | Statue                                | How it fights                                   |
|--------|---------------------------------------|-------------------------------------------------|
| Pawn   | Helmeted soldier with spear and shield | Spear thrust                                    |
| Knight | Horse with a sword-wielding rider     | Leaps over the board, rears up and cleaves      |
| Bishop | Robed sage with a staff and tome      | Overhead staff smite                            |
| Rook   | Living tower with glowing eyes        | Lumbers forward and slams its whole body down   |
| Queen  | Sorceress with crown and scepter      | Casts an arcane bolt from range                 |
| King   | Crowned warlord with a greatsword     | Royal cleave                                    |

White statues are ivory marble with gold; Black are veined obsidian with silver. The defender turns to
face its attacker and raises its guard before the blow lands. At checkmate the losing king topples
and shatters while the winning army raises its weapons under fireworks.

## Features

- Real-time 3D (OpenGL ES 3.0): procedural statues, marble shading, flickering floating candles,
  dust, sparks and debris physics, and a battle camera that swoops in on every fight.
- Drag to circle the battlefield, pinch to zoom, **⟲ View** to reset.
- Full chess rules: castling (king and rook march together), en passant, promotion (the pawn
  transfigures in a burst of magic), check, checkmate, stalemate, the fifty-move rule, threefold
  repetition and insufficient material.
- Enchanted-army AI at three levels (Apprentice, Adept, Archmage), or Army vs Army pass-and-play,
  where the camera swings to the side to move.
- Undo, captured-piece trays with material balance, a move log, and battle cries on every capture.
- Battle sounds synthesized in code: grinding stone, sword swings, shattering rubble, spell bolts.

## Building

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. GitHub Actions
(`.github/workflows/build-apk.yml`) builds it on every push.

### Previewing the 3D scene without a phone

`tools/scene-preview` runs the game's actual `Scene` code on desktop OpenGL ES (Mesa + LWJGL) and saves
frames of scripted battles to `tools/scene-preview/out/`. On Linux, with Mesa's EGL/GLES libraries
installed:

```bash
EGL_PLATFORM=surfaceless ./gradlew -p tools/scene-preview run
```

## Project layout

```
app/src/main/java/com/magicchess/
  engine/            chess rules, game history, alpha-beta AI
  arena/Scene.kt     3D scene: statues, battle choreography, debris, particles, camera
  arena/StatueModels.kt  procedurally sculpted statues, board and candles
  arena/MeshBuilder.kt   lathe/sphere/box/tube geometry builder
  arena/Gl.kt        shaders and GL helpers
  arena/ArenaView.kt GLSurfaceView, touch (tap / orbit / pinch)
  ui/                menu, game screen and HUD, synthesized sound
tools/scene-preview/ desktop renderer for checking visuals
```

Move generation is checked against standard perft counts in `app/src/test`.
