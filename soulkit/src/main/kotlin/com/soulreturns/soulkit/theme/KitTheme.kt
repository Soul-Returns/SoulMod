package com.soulreturns.soulkit.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Every color a SoulKit component draws, as ARGB ints. Radii, spacing, type and motion are not themable: read them
 * from [Tokens].
 *
 * One theme per screen: a mod passes its own to the screen it builds, and components read colors from it, never from
 * [Tokens] directly. The accent is the intended knob: [withAccent] derives the whole accent family from one color.
 */
public data class KitTheme(
    public val surfaceWindow: Int = Tokens.Surface.WINDOW,
    public val surfaceTile: Int = Tokens.Surface.TILE,
    public val surfaceTileHover: Int = Tokens.Surface.TILE_HOVER,
    public val surfaceControl: Int = Tokens.Surface.CONTROL,
    public val surfaceControlHover: Int = Tokens.Surface.CONTROL_HOVER,
    public val surfaceRowHover: Int = Tokens.Surface.ROW_HOVER,
    public val surfaceField: Int = Tokens.Surface.FIELD,
    public val surfaceKbd: Int = Tokens.Surface.KBD,
    public val surfaceTooltip: Int = Tokens.Surface.TOOLTIP,
    public val surfacePopup: Int = Tokens.Surface.POPUP,
    public val surfaceScrim: Int = Tokens.Surface.SCRIM,
    public val surfaceIconNeutral: Int = Tokens.Surface.ICON_NEUTRAL,
    public val surfaceIconNeutralHover: Int = Tokens.Surface.ICON_NEUTRAL_HOVER,
    public val surfaceSwitchOff: Int = Tokens.Surface.SWITCH_OFF,
    public val surfaceSwitchKnobOff: Int = Tokens.Surface.SWITCH_KNOB_OFF,
    public val borderWindow: Int = Tokens.Border.WINDOW,
    public val borderWindowHighlight: Int = Tokens.Border.WINDOW_HIGHLIGHT,
    public val borderTile: Int = Tokens.Border.TILE,
    public val borderTileHover: Int = Tokens.Border.TILE_HOVER,
    public val borderControl: Int = Tokens.Border.CONTROL,
    public val borderTooltip: Int = Tokens.Border.TOOLTIP,
    public val borderRingSeparator: Int = Tokens.Border.RING_SEPARATOR,
    public val textStrong: Int = Tokens.Text.STRONG,
    public val textPrimary: Int = Tokens.Text.PRIMARY,
    public val textBody: Int = Tokens.Text.BODY,
    public val textSecondary: Int = Tokens.Text.SECONDARY,
    public val textHeading: Int = Tokens.Text.HEADING,
    public val textDim: Int = Tokens.Text.DIM,
    public val textFaint: Int = Tokens.Text.FAINT,
    public val textOnAccent: Int = Tokens.Text.ON_ACCENT,
    public val textOnBadge: Int = Tokens.Text.ON_BADGE,
    public val accent: Int = Tokens.Accent.BASE,
    public val accentLight: Int = Tokens.Accent.LIGHT,
    public val accentLabel: Int = Tokens.Accent.LABEL,
    public val accentHover: Int = Tokens.Accent.HOVER,
    public val accentDim: Int = Tokens.Accent.DIM,
    public val tintBlue: Int = Tokens.Tint.BLUE,
    public val tintGreen: Int = Tokens.Tint.GREEN,
    public val tintAmber: Int = Tokens.Tint.AMBER,
    public val tintViolet: Int = Tokens.Tint.VIOLET,
    public val tintPink: Int = Tokens.Tint.PINK,
    public val tintCyan: Int = Tokens.Tint.CYAN,
    public val stateOk: Int = Tokens.State.OK,
    public val stateWarn: Int = Tokens.State.WARN,
    public val stateDanger: Int = Tokens.State.DANGER,
) {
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

    public companion object {
        /** The look of the dashboard mock. */
        public val DEFAULT: KitTheme = KitTheme()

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
