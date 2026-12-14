package com.soulreturns.soulkit.text

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.settings.SoulKitSettings
import org.slf4j.LoggerFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager

/**
 * One MSDF font weight, parsed from an msdf-atlas-gen JSON + its atlas PNG. One instance per weight
 * (see [MsdfFonts]). JSON units: `advance` / `planeBounds` / kerning in em, `atlasBounds` in atlas
 * pixels, yOrigin = top (`top` < `bottom`, +y down).
 *
 * **Metrics are normalized to the vanilla font**, so any family drops in wherever Minecraft's font
 * (or a texture-pack font) would go. At nominal size `s` — the size at which the vanilla font is
 * drawn at scale `s / 8` — every family has the vanilla cap height (`7/8 s`), the vanilla baseline
 * (`7/8 s` below the text's top, so capitals start exactly at the top) and the vanilla line height
 * (`9/8 s`). Each family's em is scaled by [scale] to reach that cap height: families differ by up
 * to 15% in how much of the em their capitals fill, so equal em sizes looked like different sizes,
 * and anchoring on the font's own ascender put Baloo 2's baseline 1.08 em down (text sat low and
 * spilled into the next row). Lowercase ends up a little taller than vanilla's (5.4 vs 5 px at 1×)
 * because smooth fonts have proportionally larger x-heights; matching the x-height instead left
 * every capital ~9% shorter than vanilla's, which read as a smaller font.
 */
public class MsdfFont(
    private val jsonResource: String,
    /** Atlas texture identifier — the PNG is lazily loaded by the texture manager on first use. */
    public val atlas: Identifier,
) : Kerning {
    private val json = Json { ignoreUnknownKeys = true }

    /** msdf-atlas-gen's `atlas` block: the distance range and glyph size the atlas was generated with, its size. */
    @Serializable
    internal data class AtlasInfo(
        /** Distance field range in atlas px. */
        public val distanceRange: Float = 4f,
        /** Glyph em size in atlas px. */
        public val size: Float = 40f,
        /** Atlas width in px. */
        public val width: Int = 0,
        /** Atlas height in px. */
        public val height: Int = 0,
    )

    /** msdf-atlas-gen's `metrics` block, in em. */
    @Serializable
    internal data class Metrics(
        /** The em size (1 for msdf-atlas-gen's em-normalized output). */
        public val emSize: Float = 1f,
        /** The font's own line height. */
        public val lineHeight: Float = 1.2f,
        /** The font's ascender. */
        public val ascender: Float = 0f,
        /** The font's descender. */
        public val descender: Float = 0f,
    )

    /** A box: plane bounds in em (y down), atlas bounds in atlas px. */
    @Serializable
    public data class Bounds(
        /** Left edge. */
        public val left: Float = 0f,
        /** Top edge. */
        public val top: Float = 0f,
        /** Right edge. */
        public val right: Float = 0f,
        /** Bottom edge. */
        public val bottom: Float = 0f,
    )

    /** One glyph of the atlas. */
    @Serializable
    public data class Glyph(
        /** The codepoint. */
        public val unicode: Int,
        /** Pen advance in em. */
        public val advance: Float = 0f,
        /** The quad relative to the pen and baseline, in em; null for blank glyphs (space). */
        public val planeBounds: Bounds? = null,
        /** The glyph's place in the atlas, in px; null for blank glyphs. */
        public val atlasBounds: Bounds? = null,
    )

    /** msdf-atlas-gen's kerning entry; written by `scripts/msdf_kerning.py` from the font's GPOS. */
    @Serializable
    internal data class KerningPair(
        /** The left codepoint. */
        public val unicode1: Int,
        /** The right codepoint. */
        public val unicode2: Int,
        /** The advance change in em. */
        public val advance: Float,
    )

    /** A whole msdf-atlas-gen JSON file. */
    @Serializable
    internal data class FontData(
        /** The atlas block. */
        public val atlas: AtlasInfo,
        /** The metrics block. */
        public val metrics: Metrics,
        /** Every glyph. */
        public val glyphs: List<Glyph>,
        /** Kerning pairs. */
        public val kerning: List<KerningPair> = emptyList(),
    )

    /** The parsed JSON; set by [init]. */
    internal lateinit var data: FontData
        private set

    @PublishedApi internal var glyphs: Map<Int, Glyph> = emptyMap()
    @PublishedApi internal var kerning: Map<Long, Float> = emptyMap()

    /** Em multiplier that gives this family the vanilla cap height; 1 until loaded. */
    @PublishedApi internal var scale: Float = 1f

    /** The widest digit's advance in em (0 without digits): the cell every digit takes in tabular layout. */
    @PublishedApi internal var digitAdvance: Float = 0f

    /** True once [init] read the JSON. */
    public var loaded: Boolean = false
        private set

    /**
     * Fallback font for codepoints this atlas lacks (set once in [MsdfFonts.init]). Baloo 2 / Nunito
     * don't ship glyphs like `↺` (reset), `→`, `✓` — Inter does, so those families fall back to Inter
     * per-glyph. Inter itself has no fallback. [SoulText] renders fallback glyphs from the fallback's
     * atlas in a second draw; measurement here consults it so widths/centering stay accurate.
     */
    public var fallback: MsdfFont? = null

    /** Reads the JSON once; a failure is logged and leaves the font unloaded (it then measures and draws nothing). */
    public fun init() {
        if (loaded) return
        try {
            val stream = javaClass.getResourceAsStream(jsonResource)
                ?: error("$jsonResource not found on classpath")
            read(stream.bufferedReader().use { it.readText() })
            logger.debug("MSDF font loaded: $jsonResource, ${glyphs.size} glyphs, atlas ${data.atlas.width}x${data.atlas.height}")
        } catch (t: Throwable) {
            logger.warn("Failed to load MSDF font $jsonResource", t)
        }
    }

    // Hash of the JSON text last read, so a resource reload parses only a changed file.
    private var readHash = 0

    /**
     * Reads the JSON again through [manager] on a resource reload, so a regenerated atlas (or a resource pack's) comes
     * with its own metrics. A missing or unreadable file keeps the current metrics.
     */
    internal fun reload(manager: ResourceManager) {
        val id = Identifier.tryParse(jsonResource.removePrefix("/assets/").replaceFirst('/', ':')) ?: return
        try {
            val text = manager.getResource(id).orElse(null)?.openAsReader()?.use { it.readText() } ?: return
            if (text.hashCode() != readHash) {
                read(text)
                logger.info("MSDF font reloaded: $id, ${glyphs.size} glyphs")
            }
        } catch (t: Throwable) {
            logger.warn("Failed to reload MSDF font $id", t)
        }
    }

    private fun read(text: String) {
        val parsed = json.decodeFromString<FontData>(text)
        val byCodepoint = parsed.glyphs.associateBy { it.unicode }
        val capHeight = byCodepoint['H'.code]?.planeBounds?.top?.let { -it }
        data = parsed
        glyphs = byCodepoint
        kerning = parsed.kerning.associate { pairKey(it.unicode1, it.unicode2) to it.advance }
        scale = if (capHeight != null && capHeight > 0f) CAP_HEIGHT / capHeight else 1f
        digitAdvance = ('0'..'9').maxOf { byCodepoint[it.code]?.advance ?: 0f }
        readHash = text.hashCode()
        loaded = true
    }

    /** This atlas's own glyph for [codepoint] (no fallback), or null. */
    public fun glyph(codepoint: Int): Glyph? = glyphs[codepoint]

    /** The fallback font's glyph for a [codepoint] this atlas lacks — else null (own glyph wins). */
    public fun fallbackGlyph(codepoint: Int): Glyph? =
        if (glyphs.containsKey(codepoint)) null else fallback?.takeIf { it.loaded }?.glyphs?.get(codepoint)

    /** Whether this family (or its [fallback]) can draw [codepoint]; anything else draws nothing. */
    public fun covers(codepoint: Int): Boolean =
        glyphs.containsKey(codepoint) || fallback?.takeIf { it.loaded }?.glyphs?.containsKey(codepoint) == true

    /**
     * Lays out [text] at nominal [size]: calls [visit] with each drawable glyph, the font that owns
     * it (this one or the [fallback]), its pen x in px from the origin, and its px-per-em. Applies
     * kerning between neighbors of this font. Returns the total advance in px. The one layout every
     * measurement and [SoulText.draw] share, so what is measured is exactly what is drawn.
     *
     * [tabular] gives every digit the same cell (the widest digit's advance, the glyph centered in it) and no kerning
     * next to a digit, so a changing number (a countdown) keeps its width and the text around it stays put.
     */
    public inline fun layout(text: String, size: Float, tabular: Boolean = false, visit: (glyph: Glyph, owner: MsdfFont, penX: Float, em: Float) -> Unit): Float {
        if (!loaded) return 0f
        val em = scale * size
        val fb = fallback?.takeIf { it.loaded }
        var pen = 0f
        var prev = -1
        for (ch in text) {
            val cp = ch.code
            val own = glyphs[cp]
            if (own != null && tabular && ch in '0'..'9' && digitAdvance > 0f) {
                visit(own, this, pen + (digitAdvance - own.advance) * em * 0.5f, em)
                pen += digitAdvance * em
                prev = -1
                continue
            }
            if (own != null) {
                if (prev >= 0) pen += (kerning[pairKey(prev, cp)] ?: 0f) * em
                visit(own, this, pen, em)
                pen += own.advance * em
                prev = cp
                continue
            }
            prev = -1
            val fg = fb?.glyphs?.get(cp)
            if (fb != null && fg != null) {
                val fbEm = fb.scale * size
                visit(fg, fb, pen, fbEm)
                pen += fg.advance * fbEm
            } else {
                pen += 0.5f * size
            }
        }
        return pen
    }

    /** Advance width of [text] at nominal [size], unrounded. */
    public fun widthF(text: String, size: Float, tabular: Boolean = false): Float = layout(text, size, tabular) { _, _, _, _ -> }

    /** Advance of one [codepoint] at nominal [size] as [layout] places it, without kerning (a text splitter's width). */
    public fun advancePx(codepoint: Int, size: Float): Float {
        if (!loaded) return 0f
        glyphs[codepoint]?.let { return it.advance * scale * size }
        val fb = fallback?.takeIf { it.loaded }
        val fg = fb?.glyphs?.get(codepoint) ?: return 0.5f * size
        return fg.advance * fb.scale * size
    }

    /** Kerning [layout] applies between [prev] and [next] in px at [size]; 0 unless both are this font's own glyphs. */
    override fun kernPx(prev: Int, next: Int, size: Float): Float {
        if (!loaded || glyphs[prev] == null || glyphs[next] == null) return 0f
        return (kerning[pairKey(prev, next)] ?: 0f) * scale * size
    }

    /** Advance width of [text] at nominal [size], rounded the same way [SoulText.draw] snaps. */
    public fun width(text: String, size: Float, tabular: Boolean = false): Int = kotlin.math.round(widthF(text, size, tabular)).toInt()

    /**
     * Horizontal offset from the text origin (the `x` passed to [SoulText.draw]) to the *ink* center
     * of [text]. Centering on this (rather than half the advance width) keeps text visually centered
     * even when the first/last glyphs have asymmetric side-bearings.
     */
    public fun inkCenterOffsetPx(text: String, size: Float): Float {
        val (l, r) = inkBounds(text, size)
        return (l + r) / 2f
    }

    /** The ink's [left, right] extent relative to the text origin, in px (for exact centering/alignment). */
    public fun inkBounds(text: String, size: Float): Pair<Float, Float> {
        if (!loaded) return 0f to width(text, size).toFloat()
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        val pen = layout(text, size) { glyph, _, penX, em ->
            glyph.planeBounds?.let {
                val l = penX + it.left * em
                val r = penX + it.right * em
                if (l < left) left = l
                if (r > right) right = r
            }
        }
        return if (left > right) 0f to pen else left to right
    }

    /** Baseline offset from the text's top edge at nominal [size]: the vanilla 7/8. */
    public fun baselinePx(size: Float): Float = BASELINE * size

    /** Line advance at nominal [size]: the vanilla 9/8. */
    public fun lineHeightPx(size: Float): Float = LINE_HEIGHT * size

    private var capCenterCache = Float.NaN

    /**
     * Midpoint of the cap band (cap-top → baseline) in em, negative (above baseline). Computed once
     * from reference capitals/digits — deliberately **string-independent** so a row of labels shares
     * one baseline instead of each word shifting by its own ascenders/descenders.
     */
    private fun capCenterEm(): Float {
        if (!capCenterCache.isNaN()) return capCenterCache
        var top = 0f
        for (ch in "HMEBRX0") glyphs[ch.code]?.planeBounds?.let { if (it.top < top) top = it.top }
        capCenterCache = (if (top < 0f) top else -0.7f) / 2f
        return capCenterCache
    }

    /**
     * Distance from the text top (the `y` passed to [SoulText.draw]) to the visual vertical center
     * (the cap band), for centering text in a box. Font-dependent but string-independent, so labels
     * in a row align. Falls back to half the em before the atlas loads.
     */
    public fun centerOffsetPx(size: Float): Float = if (loaded) baselinePx(size) + capCenterEm() * scale * size else size * 0.5f

    /**
     * Cap height (baseline → cap top) in px at font size [size], positive. String-independent and
     * cached (via [capCenterEm]); use to size glyph-like decorations (e.g. an icon) to match the
     * font's capitals. Falls back to 0.7·[size] before the atlas loads.
     */
    public fun capHeightPx(size: Float): Float = if (loaded) -2f * capCenterEm() * scale * size else size * 0.7f

    /**
     * Like [centerOffsetPx] but centered on *this string's* tight ink box (accounts for its own
     * ascenders/descenders). Use for a single label centered in its own box (a room), not for rows
     * of labels that must share a baseline. Falls back to the cap-band center for space-only strings.
     */
    public fun tightCenterOffsetPx(text: String, size: Float): Float {
        if (!loaded) return size * 0.5f
        var minTop = Float.MAX_VALUE
        var maxBottom = -Float.MAX_VALUE
        for (ch in text) {
            glyphs[ch.code]?.planeBounds?.let {
                if (it.top < minTop) minTop = it.top
                if (it.bottom > maxBottom) maxBottom = it.bottom
            }
        }
        if (minTop > maxBottom) return centerOffsetPx(size)
        return baselinePx(size) + (minTop + maxBottom) / 2f * scale * size
    }

    /** The vanilla proportions every family is normalized to. */
    public companion object {
        private val logger = LoggerFactory.getLogger("SoulKit/Font")

        /** Vanilla cap height per nominal size unit: 7/8. */
        public const val CAP_HEIGHT: Float = 0.875f

        /** Vanilla baseline below the text's top per nominal size unit: 7/8. */
        public const val BASELINE: Float = 0.875f

        /** Vanilla line advance per nominal size unit: 9/8. */
        public const val LINE_HEIGHT: Float = 1.125f

        /**
         * Converts a size written for the pre-normalization em (layouts tuned on Baloo 2, the
         * default) into a nominal size that keeps that look: Baloo's cap height is 0.688 em.
         */
        public const val LEGACY_EM: Float = 0.688f / CAP_HEIGHT

        @PublishedApi
        internal fun pairKey(first: Int, second: Int): Long = (first.toLong() shl 32) or second.toLong()
    }
}

/**
 * The bundled MSDF font families (Baloo 2, Nunito, Inter), each with a regular and semibold weight; SoulKit loads
 * them at startup. [regular] / [semibold] resolve to the HUD font the player chose
 * ([com.soulreturns.soulkit.settings.KitSettings.hudFont]), [menuRegular] / [menuSemibold] to the menu font, so
 * switching the font applies everywhere the UI reads a weight. When the choice is "Minecraft" a vector font is still
 * needed here, so it falls back to Inter (the HUD path uses [SoulText]'s Minecraft-font fallback instead).
 */
public object MsdfFonts {
    /** Font index of Baloo 2 ([com.soulreturns.soulkit.settings.SoulFont.BALOO2]). */
    public const val BALOO2: Int = 0

    /** Font index of Nunito. */
    public const val NUNITO: Int = 1

    /** Font index of Inter. */
    public const val INTER: Int = 2

    /** Font index of Minecraft's own font (no MSDF atlas; [SoulText] draws it with the vanilla font). */
    public const val MINECRAFT: Int = 3

    private fun id(path: String) = Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, path)

    private val interRegular = MsdfFont("/assets/soulkit/msdf/inter_msdf.json", id("textures/font/inter_msdf.png"))
    private val interSemibold = MsdfFont("/assets/soulkit/msdf/inter_semibold.json", id("textures/font/inter_semibold_msdf.png"))
    private val nunitoRegular = MsdfFont("/assets/soulkit/msdf/nunito_regular.json", id("textures/font/nunito_regular_msdf.png"))
    private val nunitoSemibold = MsdfFont("/assets/soulkit/msdf/nunito_semibold.json", id("textures/font/nunito_semibold_msdf.png"))
    // Baloo 2 at its normal weights (Regular + SemiBold), matching Inter/Nunito.
    private val baloo2Regular = MsdfFont("/assets/soulkit/msdf/baloo2_regular.json", id("textures/font/baloo2_regular_msdf.png"))
    private val baloo2Semibold = MsdfFont("/assets/soulkit/msdf/baloo2_semibold.json", id("textures/font/baloo2_semibold_msdf.png"))

    /** The font index of the chosen HUD/overlay font (Inter if the settings cannot be read). */
    public fun choice(): Int = try {
        SoulKitSettings.current.hudFont.ordinal
    } catch (_: Throwable) {
        INTER
    }

    /**
     * The font index of the chosen menu font — drawn as a vector font (Baloo 2 / Nunito / Inter). Menus can't render
     * the Minecraft font, so [MINECRAFT] resolves to Inter in [regularFor] / [semiboldFor]. Independent of the HUD
     * [choice].
     */
    public fun menuChoice(): Int = try {
        SoulKitSettings.current.menuFont.ordinal
    } catch (_: Throwable) {
        BALOO2
    }

    /** Regular weight of the HUD font (Minecraft ⇒ Inter). */
    public val regular: MsdfFont get() = regularFor(choice())

    /** Semibold weight of the HUD font (Minecraft ⇒ Inter). */
    public val semibold: MsdfFont get() = semiboldFor(choice())

    /** Config-menu regular weight (vector-only; Minecraft ⇒ Inter). */
    public val menuRegular: MsdfFont get() = regularFor(menuChoice())

    /** Config-menu semibold weight (vector-only; Minecraft ⇒ Inter). */
    public val menuSemibold: MsdfFont get() = semiboldFor(menuChoice())

    /** Regular weight for a specific choice index (Minecraft has no MSDF font → Inter placeholder). */
    public fun regularFor(choice: Int): MsdfFont {
        ensureInit()
        return when (choice) {
            BALOO2 -> baloo2Regular
            NUNITO -> nunitoRegular
            else -> interRegular
        }
    }

    /** Semibold weight for a specific choice index (Minecraft has no MSDF font → Inter placeholder). */
    public fun semiboldFor(choice: Int): MsdfFont {
        ensureInit()
        return when (choice) {
            BALOO2 -> baloo2Semibold
            NUNITO -> nunitoSemibold
            else -> interSemibold
        }
    }

    /** Whether [font] is one of the semibold weights (their strokes are about half again as thick as regular's). */
    public fun isSemibold(font: MsdfFont): Boolean = font === interSemibold || font === nunitoSemibold || font === baloo2Semibold

    @Volatile
    private var ready = false

    private fun ensureInit() {
        if (!ready) init()
    }

    /**
     * Loads every atlas JSON. SoulKit's entrypoint calls it; the first font lookup does too, since Fabric does not
     * order entrypoints and a depending mod may measure text in its own.
     */
    @Synchronized
    internal fun init() {
        if (ready) return
        interRegular.init()
        interSemibold.init()
        nunitoRegular.init()
        nunitoSemibold.init()
        baloo2Regular.init()
        baloo2Semibold.init()
        // Baloo 2 / Nunito lack glyphs Inter has (↺ reset, →, ✓, …) — fall back to Inter per-glyph,
        // matching weight so a semibold row's fallback icon reads as semibold too.
        nunitoRegular.fallback = interRegular
        baloo2Regular.fallback = interRegular
        nunitoSemibold.fallback = interSemibold
        baloo2Semibold.fallback = interSemibold
        ready = true
    }

    /** Re-reads every changed atlas JSON after a resource reload (SoulKit's reload listener). */
    internal fun reload(manager: ResourceManager) {
        if (!ready) return
        for (font in listOf(interRegular, interSemibold, nunitoRegular, nunitoSemibold, baloo2Regular, baloo2Semibold)) {
            font.reload(manager)
        }
    }
}
