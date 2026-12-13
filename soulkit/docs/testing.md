# Testing

A lot of a SoulKit UI can be tested without starting Minecraft: building, layout, state and rebuilds, focus and
keyboard handling, motion curves and settings files are plain JVM code. Drawing needs the game. For that, SoulKit has
forced states for screenshots, the gallery, an inspection API for test drivers, and an interaction sweep that drives the
real game.

## Unit tests without a game

What runs headless (in a JUnit test of your mod, with Minecraft's classes on the test classpath as Loom sets it up):

| Part | How |
|---|---|
| Build, layout, rebuild | `KitTree { … }` with `metrics` replaced by a `LayoutContext` that measures text without fonts; `update(w, h)` builds and lays out; nodes' `x`, `y`, `w`, `h` hold the result |
| State and scopes | Write states, call `update(w, h)` again, count builds |
| Focus and keys | `setFocus`, `key(Keys.…, mods)`, `char(codepoint)`, `pointerDown`/`pointerUp` at node coordinates |
| Motion | Every `Tween`, `ColorTween`, `Spring` and `CountUp` takes an explicit `now`: pass timestamps, no clock or frames |
| Settings files | `KitSettingsFile(path)` on a temporary file |

Without a Fabric game, `SoulKitSettings` holds defaults in memory and writes nothing, and `KitClipboard` is a value in
memory, so tests neither read nor change a player's files. Drawing (`tree.draw`) and anything that touches Minecraft's
renderer do not run headless.

The samples below use `check(…)` so they compile in the guide's sample set without a test framework; in your test source
set write them as `@Test` functions with `kotlin.test`.

A tree with fixed-width text:

@sample CoreTesting.kt#metrics

Layout:

@sample CoreTesting.kt#layout

Keyboard input and a bound control:

@sample CoreTesting.kt#input

Finding a node by what it says and clicking it:

@sample CoreTesting.kt#inspect

Motion:

@sample CoreTesting.kt#motion

A settings file:

@sample CoreTesting.kt#settings

SoulKit's own tests (`soulkit/src/test/kotlin/com/soulreturns/soulkit/`) are more examples of the same kind:
`ui/KitTreeTest.kt` and `ui/ScopedRebuildTest.kt` (rebuilds, scopes, bound controls, threads), `ui/InputsTest.kt`,
`ui/OverlaysTest.kt` and `ui/PaletteTest.kt` (controls and overlays driven by keys and pointer), `motion/TweenTest.kt`
and `motion/SpringTest.kt` (curves at given timestamps), `settings/KitSettingsFileTest.kt` (round trips, broken and newer
files, backups) and `hud/HudLayoutTest.kt` (HUD anchors and links). In the SoulMod repository,
`./gradlew :soulkit:26.2:test` runs them for one Minecraft version.

## Forced states for screenshots

`.force(hover, press, focus)` holds a node in an interaction state without input: hovered, pressed, or focused with its
ring. Tweens snap to the forced state when the node mounts, and the node takes no hover, press or Tab focus while
forced. Parts that follow the pointer (a tile's light) read the forced pointer position (`pointerX`, `pointerY`,
fractions of the node's size). Use it for states rows in a gallery, stable screenshots and tests of a look.

@sample CoreTesting.kt#forced

## The gallery

`/soulkit` opens SoulKit's gallery, which comes with the dev-only `soulkit-gallery` jar
(`localRuntime("com.soulreturns.soulkit:soulkit-gallery:<version>")`, never in a release; SoulMod's `runClient` and test
client load it): every token, part and component on its own page, with its states row (built with
`force`) and the code that makes it, plus example screens (`/soulkit bento`, `settings`, `friends`, `form`). The
header switches the UI scale, the accent and reduce motion and replays the entrance. `/soulkit <page>` opens a page
directly, `/soulkit hud` the HUD editor; `/soulkit slowmo <factor>` slows all motion down for stills
([Motion](motion.md#slow-motion)). It is the
quickest visual check of a change to SoulKit, and a reference for how each component looks at every scale.

## Inspecting a running screen

Test drivers and debug tools read a tree through public API, without pixels:

- `tree.inspect()` returns a `NodeInfo` for every mounted node that says something (its narration, or a text node's
  text), in draw order: `kind` (the class name), `text`, its box (`x`, `y`, `w`, `h` in SoulKit px, scroll applied),
  `layer` (0 for the tree, 1 and up for overlays), `visible` (scrolled into view and inside every clip), `enabled`,
  `interactive` (input can reach it), `forced`, `focused` and `hovered`. It allocates; never call it per frame.
- `tree.lastClicked` is the last click: a running count, the node's kind and its narration
  (`12 Button What's new, button`). It shows that a press reached its node even when the node's action changes nothing.
- `tree.shownTooltip()` is the tooltip showing now, `tree.focused` the focused node, `tree.hasOverlay` whether an
  overlay is open.
- `KitScreen.lastInput` is the last input event raw and translated ([Input](input.md#the-version-seam)).
- `KitScreen.inspectState()` is what a screen holds outside its nodes; empty by default, override it with plain values
  (strings, numbers, lists, maps):

@sample CoreTesting.kt#inspectstate

SoulMod's development bridge (a dev-only mod in the SoulMod repository) exposes all of this as the `kit` part of its
`screen` snapshot: `tools/devbridge/listen --test snapshot --providers screen --json` prints, for an open `KitScreen`,
the nodes with their boxes in window pixels, `lastInput`, the focused node, whether an overlay is open, the tooltip, the
last click and `inspectState()`.

## The interaction sweep

`tools/kitsweep/sweep` (SoulMod repository) drives every live control of the SoulKit gallery, Soul's dashboard and the
HUD editor in SoulMod's isolated test client with real input (xdotool through a headless gamescope, so Minecraft's own
GLFW or SDL input path), and reads each control's state back through the dev bridge's `kit` dump. A control that ignores
input fails here instead of under a player's hands.

- `tools/testclient/lock testclient tools/kitsweep/sweep --mc 26.3` installs Minecraft 26.3 in the test client (holding
  the test client's lock), starts the test server and the client at UI scale 1.5, sweeps, and stops both. Without
  `--mc` the running test client is swept.
- `tools/kitsweep/sweep --only gallery --pages slider,tabs` limits a run; its results go to
  `build/kitsweep/<mc>.partial.json`.
- `tools/kitsweep/sweep --table build/kitsweep/26.2.json build/kitsweep/26.3.json build/kitsweep/26.4.json` merges
  result files into a control × version table.
