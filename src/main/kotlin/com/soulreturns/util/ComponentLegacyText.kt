package com.soulreturns.util

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import java.util.Optional

private const val LEGACY_CODES = "0123456789abcdef"

// The same vanilla color can arrive as a name in chat and an RGB value in a hover.
private val LEGACY_RGB = IntArray(LEGACY_CODES.length) {
    TextColor.fromLegacyFormat(ChatFormatting.getByCode(LEGACY_CODES[it])!!)!!.value
}

/** Emits legacy color and style codes for each span, skipping colors outside the vanilla palette. */
fun Component.toLegacyText(): String {
    val sb = StringBuilder()
    this.visit(
        { style: Style, content: String ->
            style.color?.let { color ->
                val index = LEGACY_RGB.indexOf(color.value)
                if (index >= 0) sb.append('§').append(LEGACY_CODES[index])
            }
            if (style.isBold) sb.append("§l")
            if (style.isItalic) sb.append("§o")
            if (style.isUnderlined) sb.append("§n")
            if (style.isStrikethrough) sb.append("§m")
            if (style.isObfuscated) sb.append("§k")
            sb.append(content)
            Optional.empty<Unit>()
        },
        Style.EMPTY,
    )
    return sb.toString()
}
