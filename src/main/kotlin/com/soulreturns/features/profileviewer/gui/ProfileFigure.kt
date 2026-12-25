package com.soulreturns.features.profileviewer.gui

import com.mojang.authlib.GameProfile
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.entityPreview
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.util.MojangUuid
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.RemotePlayer
import net.minecraft.client.renderer.PlayerSkinRenderCache
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ResolvableProfile
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import org.joml.Quaternionf
import kotlin.math.atan

/**
 * The Overview's full-body model of one viewed player: a client-side [RemotePlayer] that is never
 * added to the level, wearing the decoded armor, drawn by vanilla's inventory entity renderer (which
 * also turns it toward the pointer). The screen keeps one per viewed player and drops it on close.
 *
 * The skin comes from [PlayerSkinRenderCache.lookup] by uuid, so it works for players who are not in
 * the tab list (an entity's own skin would come from the tab list's PlayerInfo, which is null for
 * them). The renderer reads the skin through `ClientAvatarEntity.getSkin()`, so [FigurePlayer]
 * overrides it.
 */
class ProfileFigure(val uuidUndashed: String, private val name: String) {
    private val uuid: UUID = MojangUuid.parse(uuidUndashed) ?: UUID(0L, 0L)
    private val lookup: CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>> = when (fixtureSkinStates[uuidUndashed]) {
        "loading" -> CompletableFuture()
        "none" -> CompletableFuture.completedFuture(Optional.empty())
        else -> Minecraft.getInstance().playerSkinRenderCache().lookup(profile(uuidUndashed))
    }
    private var player: FigurePlayer? = null
    private var worn: List<ItemStack?>? = null

    private fun skin(): PlayerSkin? {
        if (lookup.isCompletedExceptionally) return null
        return lookup.getNow(Optional.empty()).orElse(null)?.playerSkin()
    }

    internal fun preview(ui: KitBuilder, height: Int, armor: List<ItemStack?>?, hidden: Boolean) {
        val width = height * 2 / 3
        val level = Minecraft.getInstance().level
        val skin = skin()
        if (level == null || skin == null) {
            val loading = !lookup.isDone
            val unit = (height - 13) / 32
            ui.column(align = Align.CENTER) {
                if (loading) face(profile(uuidUndashed), size = 8 * unit)
                else skeleton(8 * unit, 8 * unit)
                skeleton(16 * unit, 12 * unit)
                skeleton(8 * unit, 12 * unit)
                caption(if (loading) "Loading skin" else "No skin")
            }.fixedWidth(width).tooltip(if (loading) "Loading the skin…" else "The skin couldn't be loaded.")
            return
        }
        val p = player ?: FigurePlayer(level, GameProfile(uuid, name), skin).also { player = it }
        if (worn != armor) {
            worn = armor
            for ((i, slot) in ARMOR_SLOTS.withIndex()) p.setItemSlot(slot, armor?.getOrNull(i) ?: ItemStack.EMPTY)
        }
        ui.column(align = Align.CENTER) {
            custom(width, if (hidden) height - 13 else height, Redraw.EVERY_FRAME) { d, node ->
                val yaw = atan((node.x + node.w / 2f - d.pointerX) / 40f)
                val pitch = atan((node.y + node.h / 2f - d.pointerY) / 40f)
                val renderer = Minecraft.getInstance().entityRenderDispatcher.getRenderer(p)
                val state = renderer.createRenderState(p, 1f)
                state.shadowPieces.clear()
                state.outlineColor = 0
                state.nameTag = null
                state.scoreText = null
                if (state is LivingEntityRenderState) {
                    state.bodyRot = 180f + yaw * 20f
                    state.yRot = yaw * 20f
                    state.xRot = -pitch * 20f
                }
                val camera = Quaternionf().rotateX(pitch * 0.35f)
                val rotation = Quaternionf().rotateZ(Math.PI.toFloat()).mul(camera)
                d.entityPreview(node, state, 0.45f, 0.94f, rotation, camera)
            }.tooltip("Their player model turns toward your mouse.")
            if (hidden) caption("Armor hidden", Tokens.Text.DIM)
        }.fixedWidth(width)
    }

    private class FigurePlayer(level: ClientLevel, profile: GameProfile, private val skin: PlayerSkin) : RemotePlayer(level, profile) {
        init {
            // Never added to the level, so it gets no id there; renderers key per-entity state on one.
            id = FIGURE_ENTITY_ID
            // Every skin layer (hat, jacket, sleeves, trousers) on, as the player's own client shows them.
            entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, 0x7F.toByte())
        }

        override fun getSkin(): PlayerSkin = skin

        // No name tag over the model.
        override fun isInvisibleTo(player: Player): Boolean = true
    }

    companion object {
        private val ARMOR_SLOTS = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)

        /** Negative: no server-assigned entity id is ever negative, so it cannot collide with a real one. */
        private const val FIGURE_ENTITY_ID = -0x5_0760

        /** Dev fixtures: skins given inline (`/soul dev spv fixture`), since the test client has no session server. */
        val fixtureSkins = ConcurrentHashMap<String, GameProfile>()

        /** Dev fixtures: `"loading"` holds the skin lookup forever, `"none"` fails it (the figure's two fallbacks). */
        val fixtureSkinStates = ConcurrentHashMap<String, String>()

        /** What the skin cache resolves for [uuidUndashed]: a fixture's inline skin, else the uuid. */
        fun profile(uuidUndashed: String): ResolvableProfile =
            fixtureSkins[uuidUndashed]?.let { ResolvableProfile.createResolved(it) }
                ?: ResolvableProfile.createUnresolved(MojangUuid.parse(uuidUndashed) ?: UUID(0L, 0L))
    }
}
