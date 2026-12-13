# Minecraft parts

Components that show things from the game itself: player faces, items and Minecraft-formatted text. They use
Minecraft's own skin lookup, item models and text components, drawn crisp at SoulKit's UI scale. Samples are build code
([Concepts](concepts.md)).

## Player face

![Player faces: loading, loaded, by name, with a status dot](images/face.png)

A player's face (face and hat layer) at any size, with texels kept sharp. Faces come from Minecraft's profile resolver
and skin cache: while a skin loads the face shows a fallback (the default skin, or a silhouette) and fades to the real
face when it arrives; a lookup that fails keeps the default skin. A status dot (`Presence`) and three shapes are
available.

@sample CompMinecraft.kt#face

Faces work well as a list row's leading part:

@sample CompMinecraft.kt#faceRow

For a party or a group, `faceStack` overlaps faces with a ring cut between them and ends in a "+N" bubble past `max`:

@sample CompMinecraft.kt#faceStack

- `face(profile: ResolvableProfile, size = 24, shape = ROUNDED, presence = null, cut = false, cutColor = 0, fallback = DEFAULT_SKIN, tint = null)`,
  plus forms that take a `GameProfile` (the local player's `Minecraft.getInstance().gameProfile` carries its skin), a
  `UUID` and a name, or just a name. `profileOf(gameProfile)` makes the `ResolvableProfile` for a game profile.
- `FaceShape`: `ROUNDED`, `SQUARE`, `CIRCLE`. `Presence`: `ONLINE`, `AWAY`, `BUSY`, `OFFLINE`. `FaceFallback`:
  `DEFAULT_SKIN`, `SILHOUETTE`.
- `faceStack(profiles, size = 26, max = 4, overlap = 6, shape, cutColor, presenceOf = { null })`.
- Make `ResolvableProfile`s once in your model (as above), not in every build; Minecraft caches the skins.
- `holdLoading = true` on the returned `PlayerFace` holds the loading look for screenshots.
- Narration: the name (when given) and the status ("Notch, online").

Reference: [`face`](api/-soul-kit/com.soulreturns.soulkit.ui/face.html),
[`faceStack`](api/-soul-kit/com.soulreturns.soulkit.ui/face-stack.html),
[`profileOf`](api/-soul-kit/com.soulreturns.soulkit.ui/profile-of.html),
[`PlayerFace`](api/-soul-kit/com.soulreturns.soulkit.ui/-player-face/index.html),
[`Presence`](api/-soul-kit/com.soulreturns.soulkit.ui/-presence/index.html).

## Item slot

![Item slots: rest, hover, pressed, focused, marked, disabled, empty](images/item.png)

An inventory slot holding an `ItemStack`: the item drawn crisp at the slot's size, its durability bar and cooldown, the
count in SoulKit's font, on a dark inset that lights up on hover. Hovering (or keyboard focus) shows Minecraft's own
item tooltip. A tinted mark in the corner flags a slot (a check or a dot).

@sample CompMinecraft.kt#itemSlot

`itemGrid` lays out slots in rows; the arrow keys walk it:

@sample CompMinecraft.kt#itemGrid

- `itemSlot(stack, size = 24, markTint = 0, mark = SlotMark.CHECK, onClick = null)`; `markTint` 0 means no mark.
- `itemGrid(stacks, columns, slotSize = 24, gap = 2, mark, markOf = { 0 }, onClick = null)`: `markOf` gives slot `i`'s
  mark tint, `onClick` the index of a clicked slot.
- Item models stay live: clocks, compasses, glint and use-dependent models keep updating while the slot's surface, count
  and mark replay from the recorded draw ([Performance rules](performance.md)).
- Keyboard: focusable; Enter or Space runs `onClick`. Narration: "64 Diamond", "Empty slot".

Reference: [`itemSlot`](api/-soul-kit/com.soulreturns.soulkit.ui/item-slot.html),
[`itemGrid`](api/-soul-kit/com.soulreturns.soulkit.ui/item-grid.html),
[`ItemSlot`](api/-soul-kit/com.soulreturns.soulkit.ui/-item-slot/index.html),
[`SlotMark`](api/-soul-kit/com.soulreturns.soulkit.ui/-slot-mark/index.html).

## Minecraft text

![Minecraft text: § codes, hex colors, components, wrapping, shadow](images/mctext.png)

Minecraft-formatted text in SoulKit's font: `§` color and format codes (including `§x` hex colors) or a `Component`,
with colors, bold as the semibold weight, italic slanted, underline and strikethrough as hairlines and obfuscated text as
a still scramble. It wraps at spaces (newlines break) unless `wrap = false`.

@sample CompMinecraft.kt#mcText

- `mcText(text: String, style = BODY, color = null, wrap = true, shadow = false)` and `mcText(component: Component, …)`.
  `color` is the color of text without a color code; `shadow` adds Minecraft's drop shadow.
- Use it for text that comes from the game (item names, lore, chat). For your own text, `text(…)` and `rich(…)` are the
  SoulKit way ([Text and fonts](text-and-fonts.md)).

Reference: [`mcText`](api/-soul-kit/com.soulreturns.soulkit.ui/mc-text.html),
[`MinecraftTextNode`](api/-soul-kit/com.soulreturns.soulkit.ui/-minecraft-text-node/index.html).
