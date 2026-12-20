package com.soulreturns.soulkit.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Every color a SoulKit component draws, as ARGB ints. Radii, spacing, type and motion are not themable: read them
 * from [Tokens].
 *
 * One theme per screen: a mod passes its own to the screen it builds, and components read colors from it, never from
 * [Tokens] directly. The accent is the intended knob: [withAccent] derives the whole accent family from one color.
 */
public data class KitTheme(
    /** The glass body of a window ([com.soulreturns.soulkit.ui.window], a [com.soulreturns.soulkit.ui.KitScreen]'s panel). */
    public val surfaceWindow: Int = Tokens.Surface.WINDOW,
    /** A tile at rest. */
    public val surfaceTile: Int = Tokens.Surface.TILE,
    /** A tile under the pointer. */
    public val surfaceTileHover: Int = Tokens.Surface.TILE_HOVER,
    /** A button or other control at rest. */
    public val surfaceControl: Int = Tokens.Surface.CONTROL,
    /** A button or other control under the pointer. */
    public val surfaceControlHover: Int = Tokens.Surface.CONTROL_HOVER,
    /** A list row under the pointer. */
    public val surfaceRowHover: Int = Tokens.Surface.ROW_HOVER,
    /** The inset fill of a text field. */
    public val surfaceField: Int = Tokens.Surface.FIELD,
    /** A key-cap chip (a keyboard shortcut hint). */
    public val surfaceKbd: Int = Tokens.Surface.KBD,
    /** A tooltip's background. */
    public val surfaceTooltip: Int = Tokens.Surface.TOOLTIP,
    /** The background of a popup, menu or search palette. */
    public val surfacePopup: Int = Tokens.Surface.POPUP,
    /** The dim layer a modal overlay draws over the screen behind it. */
    public val surfaceScrim: Int = Tokens.Surface.SCRIM,
    /** A neutral (untinted) icon box. */
    public val surfaceIconNeutral: Int = Tokens.Surface.ICON_NEUTRAL,
    /** A neutral icon box under the pointer. */
    public val surfaceIconNeutralHover: Int = Tokens.Surface.ICON_NEUTRAL_HOVER,
    /** A switch's track while it is off. */
    public val surfaceSwitchOff: Int = Tokens.Surface.SWITCH_OFF,
    /** A switch's knob while it is off. */
    public val surfaceSwitchKnobOff: Int = Tokens.Surface.SWITCH_KNOB_OFF,
    /** A window's hairline ring. */
    public val borderWindow: Int = Tokens.Border.WINDOW,
    /** The highlight line along a window's top edge. */
    public val borderWindowHighlight: Int = Tokens.Border.WINDOW_HIGHLIGHT,
    /** A tile's hairline ring. */
    public val borderTile: Int = Tokens.Border.TILE,
    /** A tile's ring under the pointer. */
    public val borderTileHover: Int = Tokens.Border.TILE_HOVER,
    /** The ring of a control or text field. */
    public val borderControl: Int = Tokens.Border.CONTROL,
    /** A tooltip's ring. */
    public val borderTooltip: Int = Tokens.Border.TOOLTIP,
    /** The gap ring that cuts an avatar or status dot out of what lies under it. */
    public val borderRingSeparator: Int = Tokens.Border.RING_SEPARATOR,
    /** Titles and emphasis: the strongest text. */
    public val textStrong: Int = Tokens.Text.STRONG,
    /** Default text. */
    public val textPrimary: Int = Tokens.Text.PRIMARY,
    /** Body and row text. */
    public val textBody: Int = Tokens.Text.BODY,
    /** Secondary lines under a title. */
    public val textSecondary: Int = Tokens.Text.SECONDARY,
    /** Large headings (a greeting). */
    public val textHeading: Int = Tokens.Text.HEADING,
    /** Hints and captions. */
    public val textDim: Int = Tokens.Text.DIM,
    /** Disabled text and decorative marks, not instructions or timestamps. */
    public val textFaint: Int = Tokens.Text.FAINT,
    /** Text on an accent fill (a primary button). */
    public val textOnAccent: Int = Tokens.Text.ON_ACCENT,
    /** Text on a solid tint badge. */
    public val textOnBadge: Int = Tokens.Text.ON_BADGE,
    /** The accent for active switches and selections. [withAccent] sets it with its family. */
    public val accent: Int = Tokens.Accent.BASE,
    /** A light accent for icons and text on dark accent fills. */
    public val accentLight: Int = Tokens.Accent.LIGHT,
    /** The accent for small labels (readable at caption size). */
    public val accentLabel: Int = Tokens.Accent.LABEL,
    /** An accent fill under the pointer. */
    public val accentHover: Int = Tokens.Accent.HOVER,
    /** A pressed or darker accent. */
    public val accentDim: Int = Tokens.Accent.DIM,
    /** The blue category tint (tiles, icon boxes, badges pick one of the six). */
    public val tintBlue: Int = Tokens.Tint.BLUE,
    /** The green category tint. */
    public val tintGreen: Int = Tokens.Tint.GREEN,
    /** The amber category tint. */
    public val tintAmber: Int = Tokens.Tint.AMBER,
    /** The violet category tint. */
    public val tintViolet: Int = Tokens.Tint.VIOLET,
    /** The pink category tint. */
    public val tintPink: Int = Tokens.Tint.PINK,
    /** The cyan category tint. */
    public val tintCyan: Int = Tokens.Tint.CYAN,
    /** Success. */
    public val stateOk: Int = Tokens.State.OK,
    /** Warning. */
    public val stateWarn: Int = Tokens.State.WARN,
    /** Error and destructive actions. */
    public val stateDanger: Int = Tokens.State.DANGER,
) {
    /** Opaque keyboard ring, with a readable fallback for very dark custom accents. */
    public val focusRing: Int = if (luminance(accentLight) >= 0.27) accentLight or 0xFF000000.toInt() else textPrimary

    /** Primary button fill, darkened independently of the selection and focus colors. */
    public val buttonAccent: Int = if (accent == Tokens.Accent.BASE) Tokens.Accent.BUTTON else buttonFill(accent, 0.132)

    /** Brighter primary button fill that keeps white labels readable. */
    public val buttonAccentHover: Int = if (accent == Tokens.Accent.BASE) Tokens.Accent.BUTTON_HOVER else buttonFill(accentHover, 0.172)

    /** The six tints in the order of [Tokens.Tint.ALL]. */
    public val tints: List<Int> get() = listOf(tintBlue, tintGreen, tintAmber, tintViolet, tintPink, tintCyan)

    /**
     * A copy with [argb] as the accent and light, label, hover and dim derived from it by shifting hue, saturation
     * and lightness by the amounts that turn the mock's #3b82f6 into its #93c5fd, #7fb0ff, #4f90ff and #2563eb.
     * The alpha of [argb] is kept on every derived color.
     */
    public fun withAccent(argb: Int): KitTheme = copy(
        accent = argb,
        accentLight = shifted(argb, -5.5f, 0.052f, 0.186f),
        accentLabel = shifted(argb, -1f, 0.09f, 0.15f),
        accentHover = shifted(argb, 0f, 0.09f, 0.054f),
        accentDim = shifted(argb, 4f, -0.08f, -0.065f),
    )

    /** Holds [DEFAULT]. */
    public companion object {
        /** The look of the dashboard mock. */
        public val DEFAULT: KitTheme = KitTheme()

        private fun linear(color: Int, shift: Int): Double {
            val c = (color shr shift and 255) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }

        private fun luminance(color: Int): Double =
            0.2126 * linear(color, 16) + 0.7152 * linear(color, 8) + 0.0722 * linear(color, 0)

        // Scale linear RGB together to cap relative luminance without changing the accent's hue.
        private fun buttonFill(color: Int, limit: Double): Int {
            val r = linear(color, 16)
            val g = linear(color, 8)
            val b = linear(color, 0)
            val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
            if (luminance <= limit) return color
            val scale = limit / luminance
            fun channel(c: Double): Int {
                val v = c * scale
                val srgb = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1.0 / 2.4) - 0.055
                return (srgb * 255).roundToInt()
            }
            return (color and 0xFF000000.toInt()) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
        }

        private fun shifted(argb: Int, dHue: Float, dSat: Float, dLight: Float): Int {
            val r = (argb shr 16 and 0xFF) / 255f
            val g = (argb shr 8 and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val hi = max(r, max(g, b))
            val lo = min(r, min(g, b))
            val l = (hi + lo) / 2f
            val d = hi - lo
            val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
            var h = when {
                d == 0f -> 0f
                hi == r -> 60f * (((g - b) / d + 6f) % 6f)
                hi == g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            h = ((h + dHue) % 360f + 360f) % 360f
            val ns = (s + dSat).coerceIn(0f, 1f)
            val nl = (l + dLight).coerceIn(0f, 1f)
            val c = (1f - abs(2f * nl - 1f)) * ns
            val x = c * (1f - abs((h / 60f) % 2f - 1f))
            val m = nl - c / 2f
            val sector = (h / 60f).toInt()
            val (rr, gg, bb) = if (sector == 0) Triple(c, x, 0f) else if (sector == 1) Triple(x, c, 0f)
            else if (sector == 2) Triple(0f, c, x) else if (sector == 3) Triple(0f, x, c)
            else if (sector == 4) Triple(x, 0f, c) else Triple(c, 0f, x)
            fun ch(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
            return (argb.toLong() and 0xFF000000L).toInt() or (ch(rr) shl 16) or (ch(gg) shl 8) or ch(bb)
        }
    }
}
