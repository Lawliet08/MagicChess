# Magic Chess

A 3D chess game for Android. The pieces are **sculpted stone statues** standing in a moonlit, ruined hall,
and every capture is a fight. The attacker marches over and the two statues trade blows: weapons ring
off shields, a defender may dodge or hit back, and the loser takes the final blow and **bursts into
rubble** that tumbles across the board.

![Battle frames: the white army, two pawns clashing shields, a knight's hooves striking a shield, the queen's sword parried, the king's cleave, and the checkmated king crumbling](docs/screenshots.png)

## Download

Install **[`apk/MagicChess.apk`](apk/MagicChess.apk)** on an Android 8.0+ device with OpenGL ES 3.0
(practically every phone since 2014). You may need to allow "Install unknown apps". The APK is signed
with a debug key: it's for sideloading, not the Play Store.

## The armies

| Piece  | Statue                                                              | How it fights                                                 |
|--------|---------------------------------------------------------------------|---------------------------------------------------------------|
| Pawn   | Footman in a wide-brimmed kettle hat and mail, with spear and round shield | Spear thrusts and shield bashes                         |
| Knight | Rider in a plumed great helm on an armoured warhorse, with kite shield and sword | Rears up to strike with the hooves, then cuts down from the saddle |
| Bishop | Priest in a tall mitre, with a crozier and a heavy tome             | Jabs with the crozier, smashes it down two-handed, blocks with the tome |
| Rook   | Living siege tower of ashlar blocks, embers glowing in its slits     | Rocks back and slams its whole mass down, shaking the floor   |
| Queen  | Queen with a tall coronet and standing collar, armed with a sword   | Quick slashes and lunges                                      |
| King   | Bearded warrior king with an arched crown and cross, fur-collared cloak and greatsword | Overhead cleave and a wide sweep               |

Each piece has its own height and outline, so they can be told apart at a glance from any angle: the
king is tallest, then the queen, the bishops' mitres and the knights' plumes, with the rooks' squat
towers and the pawns' broad hats lowest.
White is pale, weathered marble with gold leaf and cold blue light in its cracks. Black is dark basalt
with bronze trim and ember-orange fire inside. At checkmate the losing king sinks to his knees and
crumbles while the winning army raises its weapons.

## How it's made

- **Sculpted statues.** Each piece is sculpted in code as a signed-distance field by
  [`tools/statue-baker`](tools/statue-baker): faces, beards, cloth folds, mail, masonry and chipped edges.
  The baker meshes each one at about half a million triangles, decimates it to 9–14k-triangle and
  3–4.5k-triangle levels of detail, and bakes in ambient occlusion, cavity, materials and bone weights.
  Every statue is also pre-fractured into a few dozen chunks for shattering. The baked models ship in
  `app/src/main/assets/models`.
- **Rendering** (OpenGL ES 3.0): GPU-skinned statues and weathered-stone shading, with veins, grime in
  the crevices, dust on top, pitting and worn gilding. Lighting uses soft shadow maps, moonlight
  through the hall and flickering braziers. The image is HDR with MSAA, bloom, filmic tone mapping,
  film grain, vignette and a touch of chromatic aberration.
- **Animation**: skeletal key poses for every piece, walk cycles with footfalls, a trotting horse and a
  hopping tower. Statues breathe while idle and turn to watch a fight. Every capture is a short duel:
  both fighters close in, wind up and swing; blocked blows throw sparks and push the fighters apart,
  defenders sometimes dodge or counter-attack, and stronger pieces fight back more often. The killing
  blow lands with hit-stop and camera shake, and cracks spread through the victim before it bursts
  into tumbling rubble, pebbles and dust.
- **Power and heat**: the 3D view draws only as often as the scene needs. It runs at 60 frames a
  second while statues move or fight or the camera travels, and at 30 while a selection or check marker
  pulses. When only the braziers and the dust drift, it drops to 20, and to 10 after 45 quiet seconds.
  The moonlight's shadow map is redrawn only when something moves, and 90–120 Hz screens are asked to
  run at 60 Hz. When Android reports that the phone is warming up (Android 10 and later), the game
  lowers those frame rates, then its multisampling, then its resolution. The computer player thinks at
  background priority. **Battery saver** in the menu goes further: fights run at 30 frames a second
  and idle scenes at 12, and the picture is drawn at about one megapixel with 2x multisampling
  instead of 1.7 megapixels with 4x.
- **Battle camera**: frames every duel over the fighter's shoulder. It picks the angle that keeps both
  statues on screen and not hidden behind the others, and brings the camera in close for promotions and
  checkmate.

## Features

- Drag to turn the board, pinch to zoom, **View** to reset.
- Full chess rules: castling (king and rook march together), en passant, promotion (the pawn cracks
  apart and a new statue rises from the dust), check, checkmate, stalemate, the fifty-move rule,
  threefold repetition and insufficient material.
- Play the computer at eight levels: Beginner, Novice, Casual, Club, Skilled, Expert, Master and
  Champion. The lowest levels miss recaptures and leave pieces hanging, as a new player does. The top
  levels search deep with a transposition table, null-move pruning and late-move reductions, and
  steer clear of repetitions when they're winning.
- Two players on one phone. The board either turns to face the side to move, or stays still in a top
  view with White at the bottom.
- Games are saved after every move. Leave the board with Back or **Menu**, or let Android close the
  app in the background, and **Continue** on the menu picks the game up where it was. Starting a new
  game asks first while one is in progress.
- A quiet HUD: each player's name lights up on their move, and only check and checkmate are announced.
  Undo, captured-piece trays with material balance, and a one-line move log.
- Sounds synthesized in code: grinding stone, footsteps, sword swings, clashing steel, impacts,
  cracking and crumbling rubble.

## Building

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. GitHub Actions
(`.github/workflows/build-apk.yml`) builds it on every push.

### Re-baking the statues

The baked models are committed, so this is only needed after changing a sculpt. Bake every statue and
the hall props, or name the ones to bake (`pawn rook knight bishop queen king board`):

```bash
./gradlew -p tools/statue-baker run --args="all"
```

Models are written to `app/src/main/assets/models`. Preview renders, bone-weight maps and fracture
maps go to `tools/statue-baker/out/`. Each statue takes around 15–30 seconds.

### Previewing the 3D scene without a phone

`tools/scene-preview` runs the game's actual `Scene` and renderer code on desktop OpenGL ES (Mesa and
LWJGL). It saves frames of scripted battles to `tools/scene-preview/out/`. On Linux, with Mesa's
EGL/GLES libraries installed:

```bash
EGL_PLATFORM=surfaceless ./gradlew -p tools/scene-preview run --args="overview knight queen defeat"
```

The scenarios are `overview`, `pawn`, `knight`, `bishop`, `rook`, `queen`, `king`, `castle`, `promo`,
`walk` and `defeat`. Add `land` to render in landscape, or set `SIZE=WIDTHxHEIGHT`. `poses` renders a
sheet of every key pose (`poses=queen,king` for some pieces), `pair=knight/rook,...` shows the attacker's
strikes against the defender's guard, and `measure` prints each statue's height. `android` replays the order the app starts a
game in (the board is set up before the 3D view exists, then the view is created and rebuilt), and
`menu` renders the still used as the menu backdrop (`app/src/main/res/drawable-nodpi/menu_backdrop.webp`).
`top` renders the still top view of two-player games, and scenarios named with it start from that
view. `saver` renders with the battery saver's lighter settings. `pacing` steps the scene at the
rates the app draws it and prints the frame-rate tier through an idle
spell, a selection and five moves, four of them captures. It checks that the cached idle shadow map
matches a fresh one, and that after each move the rubble comes to rest on the board and the scene
returns to the idle rate.

## Project layout

```
app/src/main/java/com/magicchess/
  engine/              chess rules, game history, alpha-beta AI with eight levels
  arena/Scene.kt       battle choreography, camera, effects and draw order
  arena/Renderer.kt    render targets, shadow, bloom and composite passes
  arena/Shaders.kt     GLSL: stone, floor, sprites and post-processing
  arena/Rig.kt         skeletons, pose blending and skinning
  arena/Poses.kt       hand-authored key poses and the blows each piece fights with
  arena/Assets.kt      loader for the baked .mcm models
  arena/World.kt       the hall: board tiles, frame, braziers, columns and rocks
  arena/Fx.kt          particles, rubble and debris physics
  arena/Gl.kt, M4.kt   GL helpers and matrix math
  arena/ArenaView.kt   GLSurfaceView and touch (tap / orbit / pinch)
  ui/                  menu, game screen and HUD, synthesized sound
app/src/main/assets/models/  baked statues and hall props
tools/statue-baker/          offline sculpting, meshing, baking and fracturing
tools/scene-preview/         desktop renderer for checking visuals
```

Move generation is checked against standard perft counts in `app/src/test`.
