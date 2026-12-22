package com.soulreturns.features.dungeons.partyfinder

import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket
import net.minecraft.world.level.block.entity.SignBlockEntity
//? if >=26.3 {
/*import net.minecraft.world.level.block.entity.SignTextSlot
*///?}

internal class FinderSign private constructor(private val sign: SignBlockEntity, val lines: List<String>) {
    val position get() = sign.blockPos.asLong()

    fun live(player: LocalPlayer): Boolean = !sign.isRemoved && !sign.playerIsTooFarAwayToEdit(player.uuid) &&
        player.level().getBlockEntity(sign.blockPos) === sign

    fun fits(value: String) = value.length <= 384 && Minecraft.getInstance().font.width(value) <= sign.maxTextLineWidth

    fun update(value: String): ServerboundSignUpdatePacket =
        //? if >=26.3 {
        /*ServerboundSignUpdatePacket(sign.blockPos, listOf(value, lines[1], lines[2], lines[3]), SignTextSlot.FRONT)
        *///?} else {
        ServerboundSignUpdatePacket(sign.blockPos, true, value, lines[1], lines[2], lines[3])
        //?}

    companion object {
        fun read(packet: ClientboundOpenSignEditorPacket, player: LocalPlayer): FinderSign? {
            //? if >=26.3 {
            /*if (packet.slot() != SignTextSlot.FRONT) return null
            val sign = player.level().getBlockEntity(packet.pos()) as? SignBlockEntity ?: return null
            val text = sign.getText(SignTextSlot.FRONT)
            *///?} else {
            if (!packet.isFrontText) return null
            val sign = player.level().getBlockEntity(packet.pos) as? SignBlockEntity ?: return null
            val text = sign.frontText
            //?}
            return FinderSign(sign, text.getMessages(player.isTextFilteringEnabled).map { it.string })
        }
    }
}
