# Pixel art

SoulKit's own look is drawn from shapes and smooth fonts at any scale. A mod with a pixel-art look of its own (a game
mode's menus, a resource pack's frames) needs three more things, and SoulKit has them: textures drawn as sprites,
Minecraft's own font renderer, and a whole-pixel scale so both stay crisp. Samples are build code
([Concepts](concepts.md)).

## Sprites

A `KitSprite` is a region of a texture, named by its full path in any namespace (`mymod:textures/gui/sheet.png`),
optionally nine-sliced. Textures are sampled NEAREST, so texture pixels keep hard edges. `sprite` draws one at its
region's size times `scale` (logical px per texture pixel); size the node to stretch it, or to fill it nine-sliced:

@sample CompPixelArt.kt#sprites

- `KitSprite(texture, u = 0, v = 0, width = 0, height = 0, textureWidth = 0, textureHeight = 0, slice = null)`: `width`
  and `height` 0 run to the texture's edge; `textureWidth`/`textureHeight` 0 read the size from the PNG (once, until
  the next resource reload). Give the size the coordinates are written for and a pack that ships the sheet at twice
  the resolution still cuts the same regions. `region(u, v, w, h, slice)` cuts another sprite from the same sheet,
  `sliced(slice)` changes the slice.
- `NineSlice(left, top, right, bottom, edges = STRETCH, center = STRETCH)` in texture pixels, or `NineSlice.all(n)`
  (vanilla's `"border": n`). `SliceFill.TILE` repeats the edges along their side and the centre both ways from the
  top-left, the last copy cut off. `NineSlice.TILED` tiles the whole region (a repeating background). Borders wider
  than the box shrink in proportion.
- `sprite(sprite, scale = 1f, tint = WHITE)`: `tint` is ARGB multiplied with the texture.

`spriteBox` puts children on a sprite stretched or nine-sliced over the whole box; with `hover` and `pressed` sprites
and an `onClick` it is a pixel-art button:

@sample CompPixelArt.kt#spriteBox

Pad a sprite box by the sprite's borders (times `scale`), so the content sits inside them.

### Missing textures

A texture a server resource pack brings is only there while the pack is. A missing texture never crashes and never
draws the magenta checkerboard: it draws nothing. `KitSprites.exists(id)` says whether it is there, so you can choose
your own look without it; presence is cached and asked again after every resource reload (a pack applied or removed,
F3+T).

@sample CompPixelArt.kt#fallback

### Drawing sprites yourself

`custom` nodes draw with `d.sprite(sprite, x0, y0, x1, y1, tint, scale)` (opacity and clip applied), which returns
false when the texture is missing; HUD elements and other drawing code call `KitSprites.draw(g, sprite, x0, y0, x1, y1,
tint, scale, scissor)`.

@sample CompPixelArt.kt#customDraw

## Minecraft's font

`vanillaText` draws with Minecraft's own font renderer: the default font or any font of a resource pack by its id
(bitmap glyph fonts too), `§` codes and `Component` styles, and Minecraft's drop shadow. It lays out like `text`: one
line that ends in an ellipsis when its box is narrower, or with `wrap` Minecraft's own word wrap.

@sample CompPixelArt.kt#vanillaText

- `VanillaTextStyle(font = null, scale = 1f, shadow = false)`: `font` null is Minecraft's default font; `scale` is
  logical px per font pixel, so a line is `9 * scale` px tall and capitals `7 * scale`. Whole scales keep the font's
  pixels even.
- `vanillaText(text: String | Component, style = DEFAULT, color = white, wrap = false, maxLines)`: colors in the text
  win over `color`.
- Drawing code: `d.vanillaText(…)` in a `custom` node, `VanillaText.draw(g, …)`, `VanillaText.width`,
  `VanillaText.split` and `VanillaText.ellipsize` elsewhere.
- Use it for a pixel-art look. For SoulKit's own look, `text(…)` and `rich(…)` draw the smooth fonts, and `mcText(…)`
  shows Minecraft-formatted text in them ([Minecraft parts](components-minecraft.md)).

## Whole-pixel scale

SoulKit draws at its own UI scale, 1 to 6 in quarter steps ([Settings SoulKit owns](settings.md)). At 1.5 a logical
px is one and a half screen pixels: a texture pixel then covers one screen pixel here and two there, and pixel art looks
uneven. Pixel snapping draws at the UI scale rounded to a whole number instead, with the origin on a screen pixel, so
every logical px is exactly N screen pixels.

A screen: override `pixelScale` in your `KitScreen` (a screen hosting a tree through `KitHost` sets
`host.pixelScale`). Layout, drawing and input all use the snapped scale.

@sample CompPixelArt.kt#pixelScreen

A HUD element (or any drawing code): `PixelScale.push(g)` before drawing, then pop the pose. It snaps whatever pose
it finds, the element's own scale from the HUD editor included, and returns the factor it applied; size the element's
box with `PixelScale.ratio`:

@sample CompPixelArt.kt#pixelHud

**How it meets the UI-scale setting**: the setting still sets the size; snapping only rounds it. At a whole UI scale
(1, 2, 3) nothing changes. At 1.5, `PixelRounding.NEAREST` draws at 2 (a third larger than the SoulKit screens around
it, with fewer logical px to lay out in), `DOWN` at 1 (never larger than the setting), `UP` at 2 (never smaller).
Minecraft's GUI Scale plays no part, as everywhere in SoulKit. Inside a snapped screen keep to whole px: hover lifts,
press scales and entrances move nodes by fractions of a px.

Reference: [`KitSprite`](api/-soul-kit/com.soulreturns.soulkit.render/-kit-sprite/index.html),
[`KitSprites`](api/-soul-kit/com.soulreturns.soulkit.render/-kit-sprites/index.html),
[`NineSlice`](api/-soul-kit/com.soulreturns.soulkit.render/-nine-slice/index.html),
[`sprite`](api/-soul-kit/com.soulreturns.soulkit.ui/sprite.html),
[`spriteBox`](api/-soul-kit/com.soulreturns.soulkit.ui/sprite-box.html),
[`vanillaText`](api/-soul-kit/com.soulreturns.soulkit.ui/vanilla-text.html),
[`VanillaText`](api/-soul-kit/com.soulreturns.soulkit.text/-vanilla-text/index.html),
[`VanillaTextStyle`](api/-soul-kit/com.soulreturns.soulkit.text/-vanilla-text-style/index.html),
[`PixelScale`](api/-soul-kit/com.soulreturns.soulkit.scale/-pixel-scale/index.html).
