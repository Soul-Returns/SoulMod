package com.soulreturns.features.chat

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.MessagesConfig
import com.soulreturns.config.cfg
import com.soulreturns.features.messages.DmStatus
import com.soulreturns.features.messages.SoulMessages
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDialog
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.passwordField
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.spinner
import com.soulreturns.soulkit.ui.state
import net.minecraft.client.Minecraft

internal class ChatMessagesPanel(private val tree: KitTree) {
    private val defaults = MessagesConfig()
    private val status = state<DmStatus?>(SoulMessages.status)
    private val load = state(StatusLoad.NOT_REQUESTED)
    private val working = state(false)
    private val notice = state<String?>(null)
    private var prompt: PinPrompt? = null

    fun KitBuilder.content() {
        surface(SurfaceStyle.TILE) {
            toggleRow(
                "Send through Soul",
                "Use Soul for /msg, /w, /tell, /message and /r with other SoulMod players. Messages are stored encrypted.",
                cfg.messages.throughSoul, defaults.throughSoul,
            ) { value -> ConfigManager.update { copy(messages = messages.copy(throughSoul = value)) } }
            separator()
            toggleRow(
                "Messages window", "Open conversations separately with /soul messages.",
                cfg.messages.window, defaults.window,
            ) { value -> ConfigManager.update { copy(messages = messages.copy(window = value)) } }
        }.pad(6)
        scope { pinCard() }
    }

    fun tick() {
        val next = SoulMessages.status
        if (next == null && status.peek() != null) {
            load.value = StatusLoad.NOT_REQUESTED
            notice.value = null
        }
        status.value = next
        if (next == null && load.peek() == StatusLoad.NOT_REQUESTED) fetchStatus()
    }

    fun removed() {
        prompt?.let(::closePrompt)
    }

    private fun fetchStatus() {
        load.value = StatusLoad.LOADING
        SoulMessages.refreshStatus {
            status.value = SoulMessages.status
            load.value = StatusLoad.FINISHED
        }
    }

    private fun KitBuilder.toggleRow(title: String, description: String, value: Boolean, default: Boolean, change: (Boolean) -> Unit) {
        listRow(title, description, wrap = true, trailing = {
            row(gap = 6) {
                if (value != default) iconButton(icon("restart"), "Reset $title") { change(default) }
                toggle(value, title, change)
            }
        })
    }

    private fun KitBuilder.pinCard() {
        val current = status.value
        val unavailable = current == null && load.value == StatusLoad.FINISHED
        val busy = working.value
        surface(SurfaceStyle.TILE, gap = 8) {
            row(gap = 8) {
                icon(icon("lock"), 15)
                text("Messages PIN", Tokens.Type.TITLE)
                spacer()
                when {
                    unavailable -> chip("Unavailable", Tokens.Text.SECONDARY)
                    current == null -> chip("Checking…", Tokens.Text.SECONDARY)
                    !current.pinSet -> chip("Not set", Tokens.Text.SECONDARY)
                    !current.unlocked -> chip("Locked", Tokens.Tint.AMBER)
                    else -> chip("Unlocked", Tokens.Tint.GREEN)
                }
            }
            val description = when {
                unavailable -> "Couldn't check your PIN status. Try again."
                current != null && current.pinSet && !current.unlocked -> "Enter your PIN once to read Soul messages on this installation."
                else -> "Protect your conversations with a PIN. Each new Minecraft installation needs it once before it can load your messages."
            }
            text(description, color = Tokens.Text.SECONDARY, wrap = true)
            when {
                unavailable -> button("Retry", onClick = ::fetchStatus)
                current == null -> Unit
                !current.pinSet -> pinButton("Set PIN", PinAction.SET, busy)
                !current.unlocked -> pinButton("Enter PIN", PinAction.UNLOCK, busy)
                else -> row(gap = 8) {
                    pinButton("Change PIN", PinAction.CHANGE, busy)
                    pinButton("Remove", PinAction.REMOVE, busy, ButtonVariant.GHOST)
                }
            }
            notice.value?.let { text(it, color = Tokens.Tint.GREEN, wrap = true) }
        }.pad(14)
    }

    private fun KitBuilder.pinButton(label: String, action: PinAction, busy: Boolean, variant: ButtonVariant = ButtonVariant.DEFAULT) {
        button(label, variant = variant) { openPrompt(action) }.enabled(!busy)
    }

    private fun openPrompt(action: PinAction) {
        if (working.peek()) return
        val owner = Minecraft.getInstance().gui.screen() ?: return
        notice.value = null
        val p = PinPrompt()
        prompt = p
        p.dialog = tree.dialog(
            action.title, action.description, icon("lock"), key = "chat-messages-pin",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction(
                    action.confirm,
                    if (action == PinAction.REMOVE) DialogRole.DANGER else DialogRole.PRIMARY,
                    enabled = { !working.value && (action == PinAction.REMOVE || p.pin.select(::validPin)) },
                ) {
                    val pin = p.pin.peek()
                    if (action == PinAction.REMOVE || validPin(pin)) {
                        p.error.value = null
                        working.value = true
                        val done: (String?) -> Unit = done@{ error ->
                            working.value = false
                            if (Minecraft.getInstance().gui.screen() !== owner || prompt !== p) return@done
                            if (error == null) {
                                status.value = SoulMessages.status
                                notice.value = action.success
                                closePrompt(p)
                            } else {
                                p.error.value = error
                                if (action != PinAction.REMOVE) tree.requestFocus(p)
                            }
                        }
                        when {
                            action == PinAction.REMOVE -> SoulMessages.removePin(done)
                            action == PinAction.UNLOCK -> SoulMessages.unlock(pin, done)
                            else -> SoulMessages.setPin(pin, done)
                        }
                    }
                    false
                },
            ),
            onDismiss = { clearPrompt(p) },
        ) {
            if (action != PinAction.REMOVE) {
                passwordField(p.pin, "4 to 8 digits") { p.error.value = null }
                    .also { it.revealable = false }
                    .label("Messages PIN")
                    .key(p)
                    .enabled(!working.value)
            }
            scope {
                if (working.value) {
                    row(gap = 6) {
                        spinner(12)
                        text("Working…", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                    }
                } else {
                    val invalid = p.pin.select { it.isNotEmpty() && !validPin(it) }
                    val error = p.error.value ?: if (invalid) "The PIN must be 4 to 8 digits (0–9)." else null
                    error?.let { text(it, Tokens.Type.SMALL, Tokens.State.DANGER, wrap = true) }
                }
            }
        }
    }

    private fun closePrompt(p: PinPrompt) {
        clearPrompt(p)
        p.dialog?.close()
    }

    private fun clearPrompt(p: PinPrompt) {
        p.pin.value = ""
        if (prompt === p) prompt = null
    }

    internal companion object {
        fun validPin(pin: String): Boolean = pin.length in 4..8 && pin.all { it in '0'..'9' }
    }

    private class PinPrompt {
        val pin = state("")
        val error = state<String?>(null)
        var dialog: KitDialog? = null
    }

    private enum class StatusLoad { NOT_REQUESTED, LOADING, FINISHED }

    private enum class PinAction(val title: String, val description: String, val confirm: String, val success: String) {
        SET("Set your messages PIN", "Choose 4 to 8 digits. Each new installation needs this PIN once before it can load your Soul messages.", "Set PIN", "PIN saved."),
        CHANGE("Change your messages PIN", "Choose 4 to 8 digits. Previously unlocked installations stay unlocked.", "Change PIN", "PIN saved."),
        UNLOCK("Enter your messages PIN", "Use 4 to 8 digits. You only need to unlock this installation once.", "Unlock", "Messages unlocked."),
        REMOVE("Remove your messages PIN?", "Every installation will be able to load your Soul messages without a PIN.", "Remove", "PIN removed."),
    }
}
