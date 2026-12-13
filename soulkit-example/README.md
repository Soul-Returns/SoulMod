# SoulKit Example

A small Fabric mod that uses SoulKit the way any other mod would: only its public API, taken from a Maven repository by
its coordinates. It is the proof that the API is enough, and the code the guide's "Getting started" refers to. MIT
licensed (`LICENSE`).

It is **not** part of Soul's Gradle build and not in Soul's jar: it has its own `settings.gradle.kts`.

## What it shows

| Command | What you get |
|---|---|
| `/soulkitexample` | A `KitScreen` with an Overview page: a toggle, a slider and a segmented control bound to state, and buttons that show a toast, count a click and open the HUD editor. |
| `/soulkitexample settings` | The same screen on its Settings page: sections of list rows with toggles, a slider and a dropdown bound to state, and a collapsible Advanced section with a confirm dialog. |
| `/soulkitexample hud` | The shared HUD editor (`HudEditor.open`). |

- **A tracker HUD** (`ExampleTrackerHud`): SoulKit's tracker panel counting seconds sprinting, seconds in the air and
  clicks. It is registered with `SoulKitHud.add`, so it draws on the HUD, and with `TrackerHudHost`, so it also shows over
  your inventory with its Sort, Columns and Reset controls. In the HUD editor it appears under a **SoulKit Example** tab
  (the mod's `name`), in its own group (`HudGroups.register`), next to Soul's tab when Soul is installed.
- **Toasts**: one in the screen's own stack (the button), one on the HUD (`KitHud.toasts`) the first time you join a
  world or server.
- **State**: every setting is a `KitState`. The screen's controls bind to it and the HUD reads it with `peek()`, so a
  change shows in both at once. Settings are not saved (SoulKit offers mods no settings store).

The code: `SoulKitExample.kt` (entrypoint, command), `ExampleScreen.kt`, `ExampleTrackerHud.kt`, `ExampleState.kt`.

## Build

SoulKit comes from its Maven repository, `https://soulkit.soulreturns.com/maven/` (one artifact per Minecraft version:
`com.soulreturns.soulkit:soulkit:<version>+mc<mc>`). Inside the SoulMod checkout the SoulKit built from the source tree
comes first: `./gradlew soulkitPublishLocal` writes it to `soulkit/build/repo/`.

From the repository root:

```sh
./gradlew soulkitExample                       # publish SoulKit locally, then build the example for 26.2, 26.3 and 26.4
./gradlew -p soulkit-example build -Pmc=26.3   # one version; default is 26.2
```

The jars are `soulkit-example/build/<mc>/libs/soulkit-example-<version>+mc<mc>.jar`; each nests SoulKit, so it is the only
file a player needs besides Fabric API and Fabric Language Kotlin. The Minecraft, loader and Fabric API versions come from
the repository's `versions/<mc>/gradle.properties`.

## Run it next to Soul

Put the example's jar into the `mods/` folder of an instance of the same Minecraft version that has Soul, Fabric API and
Fabric Language Kotlin. Soul nests SoulKit too; Fabric loads the newer of the two copies once, so there is one SoulKit and
the HUD editor lists both mods. For a dev client of the example alone: `./gradlew -p soulkit-example runClient -Pmc=26.3`.
