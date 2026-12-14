package com.soulreturns.devbridge

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import java.util.Locale
import java.util.Optional

/** Components as legacy `§` strings, the form Hypixel features parse and every recording stores. */
object Text {
    private const val MAX_STRING = 4096

    private val LEGACY_RGB =
        intArrayOf(
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
        )

    /** Every styled run as `§r` + color (`§#rrggbb` off the 16 legacy colors) + format codes + text, capped at 4096 chars. */
    fun legacy(component: Component): String {
        val sb = StringBuilder()
        component.visit(
            FormattedText.StyledContentConsumer<Unit> { style, text ->
                if (text.isNotEmpty()) {
                    sb.append(codes(style))
                    sb.append(text)
                }
                Optional.empty()
            },
            Style.EMPTY,
        )
        return if (sb.length > MAX_STRING) sb.substring(0, MAX_STRING) else sb.toString()
    }

    /** [legacy] without its codes. */
    fun plain(legacy: String): String = CODES.replace(legacy, "")

    private val CODES = Regex("§(#[0-9a-fA-F]{6}|.)")

    private fun codes(style: Style): String {
        val sb = StringBuilder("§r")
        style.color?.value?.let { rgb ->
            val index = LEGACY_RGB.indexOf(rgb)
            if (index >= 0) sb.append('§').append("0123456789abcdef"[index]) else sb.append(String.format(Locale.ROOT, "§#%06x", rgb))
        }
        if (style.isBold) sb.append("§l")
        if (style.isItalic) sb.append("§o")
        if (style.isUnderlined) sb.append("§n")
        if (style.isStrikethrough) sb.append("§m")
        if (style.isObfuscated) sb.append("§k")
        return sb.toString()
    }
}
