package com.soulreturns.soulkit.ui

import com.mojang.authlib.GameProfile
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.SoulTextures
import com.soulreturns.soulkit.render.TexturedShapes
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.PlayerSkinRenderCache
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.item.component.ResolvableProfile
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.math.ceil

/** A player's status, shown as a dot on a [PlayerFace]. */
public enum class Presence {
    /** Online (the theme's ok green). */
    ONLINE,

    /** Away (warn amber). */
    AWAY,

    /** Busy, do not disturb (danger red). */
    BUSY,

    /** Offline (faint grey). */
    OFFLINE,
}

/** The outline of a [PlayerFace]. */
public enum class FaceShape {
    /** Corners rounded by 22 % of the side (the dashboard's heads). */
    ROUNDED,

    /** Square, like Minecraft's own heads. */
    SQUARE,

    /** A circle. */
    CIRCLE,
}

/** What a [PlayerFace] shows while the skin loads. */
public enum class FaceFallback {
    /** The default skin the player's id gets (Steve, Alex, …), swapped for the real one when it arrives. */
    DEFAULT_SKIN,

    /** A softly pulsing tinted silhouette. */
    SILHOUETTE,
}

/** The math of a face stack: how many faces show and how many the "+N" bubble counts. */
internal object FaceStack {
    /**
     * Faces drawn when [total] players share a stack of at most [max] places: all of them when they fit, else one place
     * goes to the "+N" bubble. [max] below 1 counts as 1.
     */
    public fun shown(total: Int, max: Int): Int {
        val m = max.coerceAtLeast(1)
        val t = total.coerceAtLeast(0)
        return if (t <= m) t else m - 1
    }

    /** The N of the "+N" bubble (0: no bubble). */
    public fun extra(total: Int, max: Int): Int = total.coerceAtLeast(0) - shown(total, max)
}

/** A [PlayerFace]'s retained skin lookup and the fade from the fallback to the face. */
internal class FaceState : NodeState() {
    /** 0 the fallback .. 1 the face. */
    public val shown: Tween = Tween(0f)

    internal var profile: ResolvableProfile? = null
    internal var lookup: CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>>? = null
    internal var drawnDone = false

    override fun running(now: Long): Boolean = super.running(now) || shown.running(now)

    internal fun done(): Boolean = lookup?.isDone ?: false
}

/**
 * A player's face (face and hat layer) from [profile], through Minecraft's own skin lookup and cache: texels crisp at
 * any size (nearest sampling, edges on whole physical pixels), [shape] rounded, square or round. While the skin loads it
 * shows [fallback] and fades to the face once it arrives; a lookup that fails keeps the default skin. [cut] draws a ring
 * of [cutColor] (0: the theme's separator) around it, so overlapping faces read apart; [presence] adds a status dot.
 */
public class PlayerFace(
    /** Whose face. */
    public val profile: ResolvableProfile,
    /** Side in px. */
    public val size: Int,
    /** The outline. */
    public val shape: FaceShape,
    /** What shows while loading. */
    public val fallback: FaceFallback,
    /** The status dot, or null for none. */
    public val presence: Presence?,
    /** Whether a ring cut surrounds the face. */
    public val cut: Boolean,
    /** The ring cut's color (the surface behind), or 0 for the theme's separator. */
    public val cutColor: Int,
    /** The silhouette's tint, or null for dim text. */
    public val tint: Int?,
) : Node() {
    /** Shows the loading look whether or not the skin arrived (galleries, screenshots). */
    public var holdLoading: Boolean = false

    init {
        label = profile.name().orElse(null) ?: profile.partialProfile().name().takeIf { it.isNotEmpty() }
    }

    override val radius: Float get() = shape.cornerOf(size.toFloat())

    override fun newState(): NodeState = FaceState()

    override fun accepts(state: NodeState): Boolean = state is FaceState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun dynamic(now: Long): Boolean {
        val st = state as FaceState
        val loading = holdLoading || !st.done()
        return st.done() != st.drawnDone || (loading && fallback == FaceFallback.SILHOUETTE && !Motion.reduced)
    }

    override fun drawSelf(d: KitDraw) {
        val st = state as FaceState
        if (st.profile != profile || st.lookup == null) {
            st.profile = profile
            st.lookup = Minecraft.getInstance().playerSkinRenderCache().lookup(profile)
            // Already cached (a rebuild, a face seen before): no fade.
            st.shown.snap(if (st.done()) 1f else 0f)
        }
        val done = st.done()
        st.drawnDone = done
        val loaded = done && !holdLoading
        if (loaded && st.shown.target < 1f) st.shown.to(1f, Tokens.Motion.FADE, now = d.now)
        val a = if (holdLoading) 0f else st.shown.value(d.now)
        val x1 = x + w
        val y1 = y + h
        if (cut) {
            val o = CUT
            d.panel(x - o, y - o, x1 + o, y1 + o, SoulPanel.outer(radius, o.toFloat()), if (cutColor != 0) cutColor else d.theme.borderRingSeparator)
        }
        if (a < 1f) {
            if (fallback == FaceFallback.SILHOUETTE) {
                silhouette(d, 1f - a)
            } else {
                drawSkin(d, DefaultPlayerSkin.get(profile.partialProfile().id()), shape, d.color(-1))
            }
        }
        if (a > 0f) {
            val info = st.lookup?.getNow(Optional.empty())?.orElse(null)
            drawSkin(d, info?.playerSkin() ?: DefaultPlayerSkin.get(profile.partialProfile().id()), shape, d.color(-1, a))
        }
        val p = presence ?: return
        val t = d.theme
        val c = if (p == Presence.ONLINE) t.stateOk else if (p == Presence.AWAY) t.stateWarn else if (p == Presence.BUSY) t.stateDanger else t.textFaint
        val dot = maxOf(6, ceil(size * 0.27f).toInt())
        val sx = x1 + 2 - dot
        val sy = y1 + 2 - dot
        d.panel(sx - 2, sy - 2, sx + dot + 2, sy + dot + 2, SoulPanel.PILL, if (cutColor != 0) cutColor else t.borderRingSeparator)
        d.panel(sx, sy, sx + dot, sy + dot, SoulPanel.PILL, c)
    }

    private fun silhouette(d: KitDraw, alpha: Float) {
        val c = tint ?: d.theme.textDim
        val pulse = if (holdLoading || !(state as FaceState).done()) 0.7f + 0.3f * Motion.pingPong(PULSE_MS, d.now) else 1f
        d.panel(x, y, x + w, y + h, radius, d.color(c, 0.2f * alpha * pulse))
        val s = size * 0.62f
        d.icon(KitIcons["user"], x + (w - s) / 2f, y + (h - s) / 2f + size * 0.04f, s, d.color(c, 0.8f * alpha * pulse))
    }

    override fun narration(): String {
        val name = label ?: "Player"
        val p = presence ?: return name
        return name + ", " + p.name.lowercase(java.util.Locale.ROOT)
    }

    private companion object {
        const val CUT = 2
        const val PULSE_MS = 1200L
    }
}

private fun FaceShape.cornerOf(side: Float): Float = when (this) {
    FaceShape.CIRCLE -> SoulPanel.PILL
    FaceShape.SQUARE -> 0f
    FaceShape.ROUNDED -> side * 0.22f
}

private const val TEXEL8 = 8f / 64f
private const val FACE_U0 = 8f / 64f
private const val FACE_V0 = 8f / 64f
private const val HAT_U0 = 40f / 64f

private fun Node.drawSkin(d: KitDraw, skin: PlayerSkin, shape: FaceShape, color: Int) {
    val view = SoulTextures.view(skin.body().texturePath())
    val fx0 = PixelSnap.x(d, x.toFloat())
    val fy0 = PixelSnap.y(d, y.toFloat())
    val fx1 = PixelSnap.x(d, (x + w).toFloat())
    val fy1 = PixelSnap.y(d, (y + h).toFloat())
    val r = shape.cornerOf(fx1 - fx0)
    val feather = PixelSnap.feather(d)
    TexturedShapes.roundRect(d.g, view, fx0, fy0, fx1, fy1, r, FACE_U0, FACE_V0, FACE_U0 + TEXEL8, FACE_V0 + TEXEL8, color, feather, d.scissor)
    TexturedShapes.roundRect(d.g, view, fx0, fy0, fx1, fy1, r, HAT_U0, FACE_V0, HAT_U0 + TEXEL8, FACE_V0 + TEXEL8, color, feather, d.scissor)
}

private class ResolvedFace(
    private val skin: PlayerSkin,
    private val side: Int,
    private val shape: FaceShape,
    private val tint: Int,
) : Node() {
    override val radius: Float get() = shape.cornerOf(side.toFloat())

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(side, side)

    override fun drawSelf(d: KitDraw) = drawSkin(d, skin, shape, d.color(tint))
}

/** A resolved [skin] at [size] px, with no profile lookup or loading transition. [tint] multiplies both skin layers. */
public fun KitBuilder.face(skin: PlayerSkin, size: Int = 24, shape: FaceShape = FaceShape.ROUNDED, tint: Int = -1): Node =
    add(ResolvedFace(skin, size, shape, tint))

/** The "+N" bubble at the end of a face stack: the count of the faces left out. */
public class MoreFaces(
    /** How many more. */
    public val count: Int,
    /** Side in px. */
    public val size: Int,
    /** Corner radius. */
    public val corner: Float,
    /** The ring cut's color, or 0 for the theme's separator. */
    public val cutColor: Int,
) : Node() {
    private val text = "+$count"

    init {
        label = "$count more"
    }

    override val radius: Float get() = corner

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(maxOf(size, ceil(ctx.textWidth(text, TYPE)).toInt() + 12), size)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val o = 2
        d.panel(x - o, y - o, x + w + o, y + h + o, SoulPanel.outer(corner, o.toFloat()), if (cutColor != 0) cutColor else t.borderRingSeparator)
        d.panel(x, y, x + w, y + h, corner, t.surfaceSwitchOff)
        val tw = d.textWidth(text, TYPE)
        d.text(text, x + (w - tw) / 2f, y + (h - lineHeightOf(TYPE)) / 2f, TYPE, t.textPrimary)
    }

    private companion object {
        val TYPE = TypeStyle(10f, 600, 0f, false, 12f)
    }
}

/** [profile]'s face at [size] px ([FaceShape], status dot, ring cut and loading look as [PlayerFace]). */
public fun KitBuilder.face(
    profile: ResolvableProfile,
    size: Int = 24,
    shape: FaceShape = FaceShape.ROUNDED,
    presence: Presence? = null,
    cut: Boolean = false,
    cutColor: Int = 0,
    fallback: FaceFallback = FaceFallback.DEFAULT_SKIN,
    tint: Int? = null,
): PlayerFace = add(PlayerFace(profile, size, shape, fallback, presence, cut, cutColor, tint))

/**
 * The face of [profile]: as is when it carries its skin (the local player's `Minecraft.getGameProfile()`, a tab list
 * entry), else looked up by its id.
 */
public fun KitBuilder.face(
    profile: GameProfile,
    size: Int = 24,
    shape: FaceShape = FaceShape.ROUNDED,
    presence: Presence? = null,
    cut: Boolean = false,
    fallback: FaceFallback = FaceFallback.DEFAULT_SKIN,
): PlayerFace = face(profileOf(profile), size, shape, presence, cut, fallback = fallback)

/** The face of the player with [id] (looked up through Minecraft's profile resolver); [name] is read by the narrator. */
public fun KitBuilder.face(
    id: UUID,
    name: String,
    size: Int = 24,
    shape: FaceShape = FaceShape.ROUNDED,
    presence: Presence? = null,
    cut: Boolean = false,
    fallback: FaceFallback = FaceFallback.DEFAULT_SKIN,
): PlayerFace = face(ResolvableProfile.createUnresolved(id), size, shape, presence, cut, fallback = fallback).label(name)

/** The face of the player called [name] (looked up through Minecraft's profile resolver). */
public fun KitBuilder.face(
    name: String,
    size: Int = 24,
    shape: FaceShape = FaceShape.ROUNDED,
    presence: Presence? = null,
    cut: Boolean = false,
    fallback: FaceFallback = FaceFallback.DEFAULT_SKIN,
): PlayerFace = face(ResolvableProfile.createUnresolved(name), size, shape, presence, cut, fallback = fallback).label(name)

/** A [ResolvableProfile] for [profile]: resolved when it carries its textures, else looked up by id. */
public fun profileOf(profile: GameProfile): ResolvableProfile =
    if (profile.properties().isEmpty) ResolvableProfile.createUnresolved(profile.id()) else ResolvableProfile.createResolved(profile)

/**
 * Overlapping faces of [profiles] ([size] px, [overlap] px over each other), each cut out of the one before by a ring,
 * at most [max] places: past that the last place is a "+N" bubble ([FaceStack]). [presenceOf] gives a face's status
 * dot by index. Laid out at the size of what it shows.
 */
public fun KitBuilder.faceStack(
    profiles: List<ResolvableProfile>,
    size: Int = 26,
    max: Int = 4,
    overlap: Int = 6,
    shape: FaceShape = FaceShape.ROUNDED,
    cutColor: Int = 0,
    presenceOf: (Int) -> Presence? = { null },
): Flex {
    val shown = FaceStack.shown(profiles.size, max)
    val extra = FaceStack.extra(profiles.size, max)
    return row(gap = -overlap) {
        for (i in 0 until shown) {
            face(profiles[i], size, shape, presenceOf(i), cut = true, cutColor = cutColor).key("face$i")
        }
        if (extra > 0) add(MoreFaces(extra, size, shape.cornerOf(size.toFloat()), cutColor))
    }.label(if (profiles.size == 1) "1 player" else "${profiles.size} players")
}
