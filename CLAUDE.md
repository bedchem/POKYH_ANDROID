# POKYH for Android

The native app (Kotlin, Jetpack Compose). What it does and how to build it: `README.md`.
Package root: `app/src/main/java/dev/plattnericus/pokyh/`; paths below start there.

# Drawing in POKYH's clean art style

Read this before you draw or animate anything: an icon, a scene, the mascot, something it wears.
Every drawing is code, built from the same few parts, so a new one looks as if it had always been
there. **Never** use generated pictures, emoji, icon fonts, Lottie or a new drawing helper.

The app has two art styles, `Pixel` and `Clean` (`core/art/ArtStyle.kt`). The backend sets the
default (`GET /site`), an account can choose its own. Every drawing exists in both and shows the same
thing in both. The website (`pokyh-frontend`, `components/stylized/`) is the original of the clean
style: draw it there first, then copy its path data and numbers here unchanged. Its `CLAUDE.md` has
the same guide with the website's code.

## The look

1. **One thing, one silhouette, one outline.** A thing is one closed shape with a thick outline in a
   darker tone of *its own* colour. Never black, never a second outline around details inside it. Only
   something that is a thing of its own (the seal on an envelope) gets its own.
2. **Three tones, flat.** Main tone, one light edge along the top, the outline: that is `solid()`.
   White things are shaded along the bottom instead: `pale()`. No gradients, no blur, no gloss, no
   texture, no shadow inside.
3. **Light comes from above.** On the ground a thing throws one flat `ground()` shadow.
   **Things stand on their ground, not behind it:** meadow, sand or snow is drawn first, then a flat
   shadow where the thing touches it, then the thing, its foot *inside* the ground (y 85 to 90) and a
   little wider or rounded. What stands further back comes first and has its foot higher up. What rolls
   or lands does so at that height too (`WINTER`, `SPRING`, `EMPTY`).
4. **True colours, slightly muted**, from the palette in `ui/clean/Kit.kt`: `RED INK GREEN WOOD GOLD
   BLUE ORANGE STEEL SAND WATER ROSE CARROT CORAL LILAC`, and `PAGE PAGE_LOW FOLD LINE PALE WHITE
   CLOUD` for white things. Two or three colours per drawing, `BLUE` (POKYH's own) in most. A new
   colour is a last resort and gets its three tones in `Kit.kt`.
5. **Large, plain, round.** Scenes are shown as small as 80 dp. Two to five big shapes, corners
   always rounded, nothing thinner than its outline. If it needs a label to be understood, draw
   something else.
6. **Dark theme**: `PAGE`, `PALE`, `INK`, `SHADOW` and the like change by themselves. Never write a
   plain white or black for paper or ink: `WHITE` is only for signs on a colour (a tick, a light).
7. **One calm motion.** In a scene exactly one thing moves, slowly. Icons keep still, only a light
   passes over them (`sweep()`). Nothing blinks, bounces or spins to get attention.

| | Icon | Scene | Worn by the mascot |
| --- | --- | --- | --- |
| Size | 48 × 48 | 160 × 100 | 12 × 12 |
| `line` of the main thing | 4.8 | 7.6 | 1.3 (`EDGE_LINE`) |
| `line` of a smaller one | 3.6 – 4.4 | 4 – 6.4 | 0.8 – 1.1 |
| `edge`, the light | 1.2 – 1.6 | 1.7 – 2.6 | 0.55 (`EDGE`) |
| Signs on it (`stroke`) | 2.5 – 4.6 | 4 | 0.55 |
| Kept free at the border | 3 | 4 | – |

Half of `line` lies outside the path: a thing with `line = 7.6f` is 3.8 larger on every side.

## Where everything goes

One place per kind. Don't start a new file for a single drawing.

| What | Where | Made known in |
| --- | --- | --- |
| Icon | `ui/clean/CleanIcons.kt` | `cleanIcon()` there, `PixelIconName` + `iconScene()` in `ui/pixel/PixelIcons.kt` |
| Scene: nothing there, something wrong | `ui/clean/StateScenes.kt` | `ui/clean/Scenes.kt`, `PixelSprite` + `stateScene()` in `ui/pixel/PixelStates.kt` |
| Scene: school | `ui/clean/SchoolScenes.kt` | the same |
| Scene: seasons, weather | `ui/clean/SeasonScenes.kt` | the same |
| Motion of a scene | `Cl` in `ui/clean/Motions.kt` | – |
| Mascot: what it does once or always | `ui/clean/CleanMascot.kt` | `MascotMotion` + `mascotLayers()` in `ui/pixel/Mascot.kt` |
| Mascot: hands, eyes, mouth, signs | `ui/clean/MascotParts.kt` | `Mascot.Arms`, `Eyes`, `Mouth` in `ui/pixel/Mascot.kt` |
| Mascot: hats, glasses | `ui/clean/CleanWear.kt` | `Worn` there |
| Colours and shapes | `ui/clean/Kit.kt` | – |

The parts to build with (`Kit.kt`, `Drawing.kt`): `solid` a coloured thing, `pale` a white one, `rod`
a stick or a cable, `ground` its shadow, `fill` and `stroke` signs on a thing, `group` to place, turn,
cut out or move, and the paths `circle`, `oval`, `box`, `polygon`. Back to front, as in an SVG. In a
page they are shown with `PixelIcon(name)`, `PixelSpriteArt(sprite)` and `LoginMascotBadge` or
`rememberCleanMascot`, which follow the chosen style.

## Templates

Copy one, keep its order and its numbers, change the shapes.

### An icon

In `ui/clean/CleanIcons.kt`:

```kotlin icon
/** A clock: how much time is left. */
private val CLOCK by lazy {
    icon {
        solid(circle(24f, 24f, 18f), BLUE, line = 4.8f, edge = 1.6f) {
            fill(circle(24f, 24f, 12.5f), PAGE)
            stroke("M24 16.5V24L29 27.5", INK.tone, 3.2f)
            // Always last, in the largest body.
            sweep()
        }
    }
}
```

Then `Clock` in `PixelIconName`, `PixelIconName.Clock -> CLOCK` in `cleanIcon()`, and the same thing on
16 × 16 pixels in `iconScene()`.

### A scene

The motion, in `Cl` (`ui/clean/Motions.kt`):

```kotlin scene-motion
    /** The balloon sways about the hand that holds it. */
    val balloon = Motion(5.2f, listOf(Key(0f, turn = -5f), Key(1f, turn = 5f)), ox = 80f, oy = 84f, alternate = true)
```

The drawing, in the file of its kind:

```kotlin scene
/** A balloon tied to a present: a birthday. */
internal val BALLOON by lazy {
    scene {
        ground(80f, 94f, 42f)
        group(motion = Cl.balloon) {
            stroke("M80 60C75 68 85 76 80 86", INK.tone, 2.6f)
            solid("M80 56L85 63H75Z", RED, line = 5.2f, edge = 1f)
            solid("M80 58C65 53 56 42 56 30A24 23 0 0 1 104 30C104 42 95 53 80 58Z", RED, line = 7.6f, edge = 2.6f)
        }
        solid(box(68f, 78f, 24f, 15f, 3f), GOLD, line = 6.4f) { fill("M77.5 76H82.5V95H77.5Z", BLUE.tone) }
    }
}
```

Then `Balloon` in `PixelSprite`, `PixelSprite.Balloon -> BALLOON` in `cleanScene()`, and its pixel
version in `stateScene()`.

### The mascot reacting

Nearly always nothing has to be drawn: combine what it can do already.

```kotlin look
MascotLook(
    Mascot.Pose(Mascot.Eyes.Happy, look = 0 to 0, mouth = Mascot.Mouth.Grin, arms = Mascot.Arms.Cheer),
    mark = '!', motion = MascotMotion.Jump,
)
```

- `Eyes`: Open, Wide, Happy, Closed, Angry, Stars, Hearts. `look` is where they look, -1 to 1 each way.
- `Mouth`: Smile, Grin, O, Wobble, Flat, Frown.
- `Arms`: Down, Wave, Cheer, Thumb, Fists, Cover, Peek, Lens.
- Signs: `mark` '!' or '?', `sweat`, `think`, `anger`, `zap`. `blink = true` whenever it stands with open eyes.
- `motion`: Bob (calm), Hop (each key typed), Jump (joy), Shake (no, oops), Flip (a triumph), Fume, Buzz.
- Eyes, mouth and arms say the same thing. One sign at most. It glides there from the pose before by itself.

**Never redraw the mascot.** Its body, face and hands in `MascotParts.kt` are the logo, shape for
shape: a blue tile with two loose hands, no arms, no legs. A new pose of the hands is one line in
`reach()`: where each hand is, in the logo's 512 units. It appears only where the website has it too.

### A motion of the mascot

What it does once, in `ui/clean/CleanMascot.kt`. Weight first: it crouches before it leaves the ground
(`UP`), falls faster than it rose (`DOWN`) and gives a little when it lands (`SETTLE`). It turns and
squashes about its feet, and begins and ends at `Key(0f)` and `Key(1f)`, standing.

```kotlin motion
/** A dance on the spot, from one foot to the other. */
private val DANCE = act(
    0.9f, Key(0f), Key(0.22f, -1.6f, turn = -7f, sx = 1.03f, sy = 0.96f), Key(0.5f, 1.6f, turn = 7f, sx = 1.03f, sy = 0.96f),
    Key(0.8f, -0.6f, turn = -3f), Key(1f),
)
```

Then `Dance` in `MascotMotion`, `MascotMotion.Dance -> DANCE to null` in `MascotRig.show()` (instead of
`null` a `shade()` if it leaves the ground: smaller while it is up), and a branch in `mascotLayers()`.
A new `motionKey` plays it again.

### Something to wear

In `ui/clean/CleanWear.kt`, on 12 × 12, its foot at about y 11:

```kotlin wear
private fun Sketch.beanie() {
    group(motion = POMPON) { pale(circle(6f, 1.9f, 1.5f), 1.1f, 0.45f) }
    solid("M1.9 9.4C1.7 5.2 3.3 3 6 3S10.3 5.2 10.1 9.4Z", GREEN, EDGE_LINE, EDGE)
    solid(box(0.9f, 8f, 10.2f, 3f, 1.4f), GREEN, EDGE_LINE, EDGE)
}
private val BEANIE by lazy { sketch { on(112f, 11f, 26f) { beanie() } } }
```

Then `Beanie` in `Worn`, `Worn.Beanie -> BEANIE` in `hat()`, and in `hatTop()` how far it pushes the
signs above the head up (-7 to -11).

## Motion

- `Motion(seconds, keys, fades, ease, ox, oy, …)` is a CSS animation, `Joint` a CSS transition. The
  same name and numbers as the website's `.cl-*` (`app/stylized.css`).
- A loop has no seam: the last `Key` equals the first, or `alternate = true`.
- Turn a thing about the place it hangs from or stands on (`ox`, `oy`), never about its middle.
- Scenes: 4 to 9 seconds a round, a turn of at most 5°, a shift of at most 10 units (what crosses the
  picture excepted). The mascot, once: 0.3 to 1 second.
- Soft curves only (`Ease.EaseInOut` unless there is a reason). No `steps`, no linear, except what
  falls, rolls or turns evenly.
- With reduced motion everything stands still at its `rest` and `restAlpha`: set them if the thing
  would otherwise stand in a silly place or be missing.

## For slow phones

- Every drawing is `by lazy`, never built while drawing. What stands still becomes a picture once
  (`CleanPainter.kt`), so keep what moves small and in its own `group(motion = …)`.
- Something moving inside a clip meets a hard edge. Draw the outline's inner line over it once more:
  see `HOLIDAY` and `SEARCH`.
- Hollow shapes drawn on a Compose `Canvas` yourself get jagged edges: paint them once with
  `picture()` (`ui/recap/RecapClean.kt`) and move that.

## Before it is done

1. `./gradlew :app:testDebugUnitTest installDebug` (JDK 21).
2. **Look at it.** New icons, scenes, motions and hats show up in the debug gallery by themselves:

   ```sh
   adb shell am start -n dev.plattnericus.project.debug/dev.plattnericus.pokyh.debug.DebugGalleryActivity \
     --es art scenes --es style clean --ez dark false
   adb exec-out screencap -p > shot.png
   ```

   `art`: `scenes` (icons too), `figure` (the mascot's motions and hats), `mascot`, `centered`,
   `buddies`, `poster`, `card`, `pages`. Look at it with `dark true` and `style pixel` as well, and once
   with `adb shell settings put global animator_duration_scale 0` (reduced motion; afterwards `delete`
   instead of `put … 0`).
3. Compare it with its neighbours there and with the website's `/de/dev-art/`. Same line, same light,
   same roundness? Clear at 80 dp? Does it jump out of the row? Then change it, not the others.
4. The website has the same drawing with the same numbers.
