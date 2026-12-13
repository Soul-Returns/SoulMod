# Getting started

This page takes a Fabric mod written in Kotlin from nothing to a SoulKit screen that opens with a chat command. The
[SoulKit Example](https://github.com/Soul-Returns/SoulMod/tree/main/soulkit-example) mod in the repository does exactly
this (and more: a settings page, a HUD tracker and toasts); its build files are the ones shown here.

## What you need

- Minecraft **26.2, 26.3 or 26.4** with Fabric Loader and Fabric API.
- **Fabric Language Kotlin** (SoulKit is written in Kotlin and its entrypoint uses the Kotlin adapter; it also brings
  the Kotlin standard library and kotlinx.serialization at runtime).
- Java 25 and the no-remap Fabric Loom (`net.fabricmc.fabric-loom`). Minecraft 26.x ships unobfuscated, so there are
  no mappings and dependencies use plain `implementation`, not `modImplementation`.

## Add the dependency

SoulKit is not on a public Maven repository yet. In a checkout of the SoulMod repository, `./gradlew
soulkitPublishLocal` publishes it for every Minecraft version into the directory repository `soulkit/build/repo/`.
Point your build at that directory:

@sample soulkit-example/build.gradle.kts#repo

Then depend on it by its coordinates and nest it in your jar:

@sample soulkit-example/build.gradle.kts#deps

The coordinates are `com.soulreturns.soulkit:soulkit:<version>+mc<minecraft>`, for example
`com.soulreturns.soulkit:soulkit:0.1.0+mc26.3`. There is **one artifact per Minecraft version**, because SoulKit
compiles against each game's own classes; pick the one that matches the Minecraft you build for. Each version comes with
a `-sources` jar (your IDE shows SoulKit's code and KDoc) and a `-javadoc` jar (the [API reference](api/index.html)).

`include(...)` nests SoulKit's jar inside yours (Fabric's jar-in-jar), so players install only your mod, Fabric API and
Fabric Language Kotlin. SoulMod does the same. When several mods nest SoulKit, Fabric Loader loads one copy, the newest,
so they all share one SoulKit, one settings file and one HUD editor.

## Declare it in fabric.mod.json

Add `"soulkit": ">=0.1.0"` (the version you build against) to `depends`, next to Fabric Language Kotlin. The example
mod's file, with the version filled in by `processResources`:

@sample soulkit-example/src/main/resources/fabric.mod.json

## Your first screen

A screen is a `KitScreen` subclass that declares its content in `build()`:

@sample CoreGettingStarted.kt#screen

What each part does:

- `state(true)` is a value the screen reads; writing it updates what shows it. It lives in the screen object, outside
  `build()`, because `build()` runs again whenever a value it read changes.
- `center { … }` places its child in the middle of the screen; `surface(SurfaceStyle.WINDOW)` is a glass window
  holding a column of children 12 px apart; `.pad(20).fixedWidth(240)` gives it padding and a width.
- `toggle(greet, "Greet me")` is a switch **bound** to the state: a click writes the state and the switch redraws
  itself, nothing else is rebuilt. The label is also what the narrator reads.
- `scope { … }` marks the one part of the screen that reads `greet.value`. When the toggle changes the state, only this
  scope runs again. See [Concepts](concepts.md#state-and-scopes).
- `button("Close", …) { onClose() }` closes the screen; Esc does too, because `KitScreen` closes on Esc when nothing
  else (an open popup, a focused control) takes it.

The screen draws at the player's SoulKit UI scale, independent of Minecraft's GUI Scale, over the blurred world with
SoulKit's backdrop. Tab moves focus between the toggle and the button, Enter or Space activates them.

## Open it with a command

Register a client command in your client entrypoint and open the screen from it:

@sample CoreHelloCommand.kt#command

The entrypoint goes into `fabric.mod.json` like any other (`"client"` with the Kotlin adapter, as in the example mod's
file above). Start the game and type `/hello`.

## Where to go next

- [Concepts](concepts.md): how the tree, state, scopes and rebuilds work. Read it before building anything larger.
- [Layout](layout.md): rows, columns, grids, scrolling and sizing.
- The component pages ([Inputs](components-inputs.md), [Structure](components-structure.md),
  [Feedback](components-feedback.md), [Minecraft parts](components-minecraft.md), [Overlays](overlays.md)) and the
  recipes, starting with [A settings page](recipe-settings-page.md).
- The gallery, every component and its code, is the dev-only `soulkit-gallery` mod: add
  `localRuntime("com.soulreturns.soulkit:soulkit-gallery:<version>")` (from the same repository, never `include`) and
  `/soulkit` opens it in your dev client. `/soulkit hud` (the HUD editor) is in SoulKit itself.
