# Motion

SoulKit's animations are **time-based**: every animated value is a pure function of when it started and the
timestamp you ask for. The frame rate never changes a curve, a skipped frame never makes anything jump, and nothing
allocates per frame. Built-in components already animate hover, press, focus, toggles, sliders and overlays; this page
is about entrances and about animating your own components.

## The clock

`Motion.now()` is SoulKit's clock: a monotonic timestamp in milliseconds with no relation to the wall clock. Every
animation takes a `now` argument that defaults to it; in drawing code pass the frame's time, `d.now`, so every node of
a frame reads the same instant.

`Motion.loop(periodMs, now)` is a sawtooth from 0 up to 1 every period (CSS `linear infinite`), and
`Motion.pingPong(periodMs, now)` goes 0 to 1 and back with an ease-in-out each way (CSS `ease-in-out infinite alternate`,
`periodMs` being one way). Both stay at 0 while motion is reduced.

@sample CoreMotion.kt#loops

## Entrances

`.enter(…)` makes a node enter when its screen opens: it moves, scales and fades from a start state to its place.

| Entrance | Motion |
|---|---|
| `Enter.RISE` | Rises 14 px from scale 0.98 over 500 ms, after 140 ms; **staggered** |
| `Enter.SLIDE` | Slides in from 10 px to the left over 500 ms, after 80 ms |
| `Enter.FADE` | Fades in over 600 ms, after 600 ms |
| `Enter.WINDOW` | Fades in from 14 px lower and scale 0.965 over 450 ms |
| `Enter.POP` | Scales from 0 past 1.25 back to 1 over 500 ms, after 700 ms |

Staggered entrances take increasing delays in build order: each one starts `Tokens.Motion.STAGGER` (40 ms) after the
one before it. `Enter(dx, dy, scale, durationMs, delayMs, stagger, easing, fade)` makes your own.

@sample CoreMotion.kt#enter

Entrances play when the tree first builds and again after `tree.replayEntrance()`. Nodes that appear in a later
rebuild show at once (set `tree.replayIfFresh` to let them enter too). A scope rebuild does not restart entrances of
nodes that stay.

## Tweens

`Tween(initial)` is an animated float. `to(target, durationMs, easing, delayMs, now)` starts an eased move from
wherever the value is at `now` (retargeting mid-flight never jumps), `value(now)` reads it, `snap(value)` jumps, and
`running(now)` says whether a move or its delay is still going. `to` with the current target does nothing.

`ColorTween` does the same for an ARGB color, blending with alpha weighting:

@sample CoreMotion.kt#color

Easings (`Easings`):

| Easing | Curve |
|---|---|
| `STANDARD` | SoulKit's house curve, `cubic-bezier(.2, .8, .2, 1)`: a fast start that settles softly (the default) |
| `LINEAR` | No easing |
| `OUT_CUBIC`, `IN_OUT_CUBIC` | Cubic ease-out, cubic ease-in-out |
| `EASE`, `EASE_OUT`, `EASE_IN_OUT` | The CSS keywords |
| `POP` | 0 up to 1.25 at 60 % of the time, then back to 1: for scale and offsets, not colors |

`CubicBezier(x1, y1, x2, y2)` makes any CSS cubic-bezier, and `Easing` is a `fun interface` for your own.

The durations components use are in `Tokens.Motion`: `PRESS` 80, `TOOLTIP` 180, `QUICK` 200, `HOVER` 250, `FADE` 300,
`WINDOW` 450, `ENTER` 500, `BAR` 800 ms, among others.

## A component that animates

Keep the tween in the node's **retained state**, so it survives rebuilds and the animation continues from where it was.
Include it in `running(now)`: while it runs the node is drawn every frame instead of replaying its last frame.

@sample CoreMotion.kt#tween

Starting the move from `drawSelf` when the target differs is the pattern SoulKit's own toggle uses: a rebuild with a new
value makes a new node with the old retained state, and the first draw starts the move from where the bar stands.

## Springs

`Spring(initial, stiffness = 170f, damping = 26f)` is an animated float driven by a damped spring. Unlike a tween it
keeps its velocity when the target changes, so a target that moves every frame (a position following the pointer) is
followed smoothly. With the defaults a move is nearly critically damped: no visible overshoot, about half a second.
`velocity(now)` gives the speed in value units per second.

@sample CoreMotion.kt#spring

## Counting up and staggering by hand

`CountUp(target, durationMs, delayMs, easing)` counts from 0 to `target` after `start(now)`; it reads 0 before and
shows the target at once when motion is reduced. `Stagger(stepMs, baseDelayMs)` hands out delays for a row of items
that animate one after another.

@sample CoreMotion.kt#countup

@sample CoreMotion.kt#stagger

## Reduce motion

Players can turn on **reduce motion** (`reduceMotion` in SoulKit's settings, shared by every mod; see
[Settings SoulKit owns](settings.md)). Then every `Tween`, `ColorTween` and `Spring` snaps to its target, `loop` and
`pingPong` stay at 0, `CountUp` shows its target, and entrances do not move. You get this for free as long as you
animate with SoulKit's types. For anything else, read `Motion.reduced` at the point of use, every time:

@sample CoreMotion.kt#reduced

## Slow motion

`/soulkit slowmo <factor>` (1 to 100; part of the dev-only `soulkit-gallery` mod) slows every SoulKit animation in every screen by that factor, to look at motion
frame by frame or take stills of an entrance; `/soulkit slowmo 1` is real time again. The clock stays continuous when
the factor changes, so nothing jumps. It is not saved. Code can set `Motion.timeScale` the same way.
