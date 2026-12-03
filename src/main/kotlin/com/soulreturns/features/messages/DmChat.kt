package com.soulreturns.features.messages

import com.soulreturns.config.cfg
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import java.net.URI

/**
 * Soul message lines in the chat, in Hypixel's `/msg` form so they read like any other DM and the Soul chat files
 * them under Messages (`From `/`To ` prefix, [com.soulreturns.features.chat.ChatChannels]): `From <rank name> 🔒: text`.
 * Added through vanilla's chat (`addClientSystemMessage`), so other mods, the history and the Soul chat see them.
 * Links open in the browser; each image is a clickable `[Image]` that opens the viewer.
 */
object DmChat {
    private val URL = Regex("https?://[^\\s]+")

    fun isUrl(word: String): Boolean = URL.matches(word)

    /** One Soul message as a chat line. [display] is the rank-colored name of the other player. */
    fun soulLine(outgoing: Boolean, display: String, name: String, message: DmMessage) {
        Minecraft.getInstance().gui.hud.chat.addClientSystemMessage(line(outgoing, display, name, message.text, message.attachments.map { it.id }))
    }

    internal fun line(outgoing: Boolean, display: String, name: String, text: String?, imageIds: List<String>): Component {
        val out = Component.literal(if (outgoing) "§dTo " else "§dFrom ")
        out.append(Component.literal(display))
        val lockHover = Component.literal("§aSoul message\n§7Sent through the Soul backend, stored encrypted.")
        val lockStyle = Style.EMPTY.withHoverEvent(HoverEvent.ShowText(lockHover)).let {
            if (cfg.messages.window) it.withClickEvent(ClickEvent.RunCommand("/soul messages open $name")) else it
        }
        out.append(Component.literal(" §8\uD83D\uDD12").withStyle(lockStyle))
        out.append(Component.literal("§7: "))
        if (!text.isNullOrEmpty()) appendText(out, text)
        for (id in imageIds) {
            if (!text.isNullOrEmpty() || id != imageIds.first()) out.append(Component.literal(" "))
            out.append(
                Component.literal("§b[Image]").withStyle(
                    Style.EMPTY.withClickEvent(ClickEvent.RunCommand("/soul messages image $id"))
                        .withHoverEvent(HoverEvent.ShowText(Component.literal("§7Click to view the image"))),
                ),
            )
        }
        return out
    }

    /** [text] in Hypixel's gray with every http(s) link clickable. */
    private fun appendText(out: MutableComponent, text: String) {
        var at = 0
        for (match in URL.findAll(text)) {
            if (match.range.first > at) out.append(Component.literal("§7" + text.substring(at, match.range.first)))
            val uri = try {
                URI(match.value)
            } catch (_: Exception) {
                null
            }
            if (uri == null) {
                out.append(Component.literal("§7" + match.value))
            } else {
                out.append(
                    Component.literal("§9" + match.value).withStyle(
                        Style.EMPTY.withClickEvent(ClickEvent.OpenUrl(uri))
                            .withHoverEvent(HoverEvent.ShowText(Component.literal("§7Open link"))),
                    ),
                )
            }
            at = match.range.last + 1
        }
        if (at < text.length) out.append(Component.literal("§7" + text.substring(at)))
    }

    /** One hint per lock episode: Soul messages need the PIN on this instance. */
    fun lockHint() {
        val line = Component.literal("§8[§6Soul§8]§r §7Your Soul messages are locked on this instance. ")
        line.append(
            Component.literal("§b[Enter PIN]").withStyle(
                Style.EMPTY.withClickEvent(ClickEvent.RunCommand("/soul messages unlock"))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("§7Enter your messages PIN once to load your Soul messages here."))),
            ),
        )
        Minecraft.getInstance().gui.hud.chat.addClientSystemMessage(line)
    }

    fun error(text: String) {
        Minecraft.getInstance().gui.hud.chat.addClientSystemMessage(Component.literal("§8[§6Soul§8]§r §c$text"))
    }

    fun info(text: String) {
        Minecraft.getInstance().gui.hud.chat.addClientSystemMessage(Component.literal("§8[§6Soul§8]§r §7$text"))
    }
}