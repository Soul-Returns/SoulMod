package com.soulreturns.features.messages

import com.soulreturns.config.cfg
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.profileviewer.gui.ProfileFigure
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens.Radius
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.WindowSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.component.ResolvableProfile
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** One thread per player, combining the Soul conversation with this instance's Hypixel messages. */
class MessagesScreen private constructor(
    private val initialName: String?,
    private val lockOnly: Boolean,
    private val parent: Screen? = null,
) : KitScreen(Component.literal("Messages")) {
    override val minLayoutWidth = if (lockOnly) 425 else 650
    override val minLayoutHeight = if (lockOnly) 240 else 390

    private class Draft {
        val text = state("")
        val files = state(emptyList<Path>())
        val sending = state(false)
        val error = state<String?>(null)
    }

    private data class Contact(val display: String, val presence: Presence?, val where: String?)

    private val profiles = HashMap<String, ResolvableProfile>()
    private val contacts = state(emptyList<Contact>())
    private val pin = state("")
    private val checking = state(false)
    private val pinError = state<String?>(null)
    private val drafts = HashMap<String, Draft>()
    private var draft = Draft()
    private var selected = initialName?.let(DmMerge::key)
    private var revealRecipient = initialName != null
    private var inboxList: VirtualList? = null
    private var partners = emptyList<DmMerge.Partner>()
    private var currentIndex = -1
    private var current: DmMerge.Partner? = null
    private var soul: Boolean? = null
    private var thread: SoulMessages.Thread? = null
    private var items = emptyList<DmMerge.Item>()
    private var timeline: MessageTimeline? = null
    private var revision = -1
    private var locked = false
    private var nextPresence = 0L
    private var openingImage = false

    override fun init() {
        super.init()
        revision = -1
        SoulMessages.refreshStatus()
        if (!lockOnly) SoulMessages.refreshConversations()
    }

    override fun removed() {
        SoulMessages.viewing = null
        if (!openingImage) DmImages.releaseAll()
        openingImage = false
        super.removed()
    }

    override fun onClose() {
        if (parent == null) super.onClose() else Minecraft.getInstance().setScreenAndShow(parent)
    }

    override fun beforeFrame() {
        val now = System.currentTimeMillis()
        if (revision != SoulMessages.revision || locked != (lockOnly || SoulMessages.locked())) {
            refresh(now)
        } else if (!locked) {
            if (now >= nextPresence) updateContacts(now)
            if (revealRecipient && current != null) {
                val list = inboxList
                val row = list?.builtRow(currentIndex)
                if (list != null && row != null) {
                    list.reveal(row.y, row.y + row.h)
                    revealRecipient = false
                }
            }
        }
        if (!tree.hasOverlay && tree.focused == null) {
            if (locked) tree.requestFocus(PIN, false) else if (current != null) tree.requestFocus(COMPOSE, false)
        }
        val page = thread ?: return
        if (page.hasMore && !page.loading && page.error == null && timeline?.atTop == true) {
            current?.soul?.player?.uuid?.let(SoulMessages::loadOlder)
        }
    }

    private fun refresh(now: Long) {
        revision = SoulMessages.revision
        locked = lockOnly || SoulMessages.locked()
        tree.invalidate()
        partners = if (locked) emptyList() else SoulMessages.partners(recipient = initialName)
        currentIndex = if (partners.isEmpty()) -1 else partners.indexOfFirst { it.key == selected }.coerceAtLeast(0)
        val player = partners.getOrNull(currentIndex)
        val changed = current?.key != player?.key || (current?.uuid != null && current?.uuid != player?.uuid)
        if (changed || locked) {
            tree.close(IMAGE_PICKER)
            if (locked) drafts.clear()
            draft = if (player == null) Draft() else drafts.getOrPut(player.key, ::Draft)
            timeline = null
            tree.requestFocus(if (locked) PIN else COMPOSE, false)
        }
        current = player
        SoulMessages.viewing = player?.let { SoulMessages.Viewing(it.uuid, it.name) }
        if (player == null) {
            thread = null
            items = emptyList()
            contacts.value = emptyList()
            inboxList = null
            return
        }
        selected = player.key
        val uuid = player.soul?.player?.uuid?.takeIf(String::isNotEmpty)
        thread = uuid?.let(SoulMessages::thread)
        if (changed || player.unread > 0) {
            uuid?.let(SoulMessages::markRead)
            player.local?.name?.let(SoulMessages::markHypixelRead)
        }
        items = DmMerge.thread(thread?.messages.orEmpty(), player.local?.messages.orEmpty(), SoulMessages.selfUuid())
        updateContacts(now)
    }

    private fun updateContacts(now: Long) {
        nextPresence = now + 1000
        val player = current ?: return
        val route = SoulMessages.soulStatus(player.name, player.uuid)
        if (route != true && draft.files.peek().isNotEmpty()) draft.files.value = emptyList()
        if (route != soul) {
            soul = route
            if (route != true) tree.close(IMAGE_PICKER)
            tree.invalidate()
        }
        val friends = ContestsStore.friends.value?.friends?.associateBy { it.uuid }
        contacts.value = partners.map { p ->
            val display = SoulMessages.display(p.name)
            val status = friends?.get(p.uuid)?.presence
            when {
                status == null -> if (p.uuid != null && SoulMessages.inTabList(p.uuid)) {
                    Contact(display, Presence.ONLINE, "Online · in your lobby")
                } else Contact(display, null, null)
                status.online -> {
                    val area = if (status.areaHidden) "" else listOfNotNull(status.area, status.subLocation)
                        .filter(String::isNotBlank).joinToString(" · ")
                    Contact(display, Presence.ONLINE, area.ifEmpty { "Online" })
                }
                else -> Contact(display, Presence.OFFLINE, status.lastOnlineAt?.let { last ->
                    val minutes = ((now - last) / 60_000).coerceAtLeast(1)
                    val ago = when {
                        minutes < 60 -> "$minutes min"
                        minutes < 2880 -> "${minutes / 60} h"
                        else -> "${minutes / 1440} days"
                    }
                    "Last seen $ago ago"
                })
            }
        }
    }

    override fun KitBuilder.build() {
        center {
            if (locked) {
                unlockPanel()
            } else {
                val width = (tree.width - 24).coerceIn(1, 842)
                val height = (tree.height - 24).coerceIn(1, 560)
                val rail = (width / 3).coerceAtMost(240)
                surface {
                    row(align = Align.STRETCH) {
                        windowRail(rail) { inbox() }
                        column {
                            val player = current
                            if (player == null) {
                                row { spacer(); closeButton() }.pad(10)
                                center { emptyInbox() }.grow()
                            } else {
                                scope { heading(player, contacts.value[currentIndex]) }
                                separator()
                                messages(player, width - rail)
                                separator()
                                scope { composer(player, draft) }.key("composer:${player.key}")
                            }
                        }.grow()
                    }.grow()
                }.sized(width, height).enter(Enter.WINDOW)
            }
        }
    }

    private fun KitBuilder.closeButton() {
        iconButton(KitIcons["close"], "Close messages") { onClose() }
    }

    private fun KitBuilder.emptyInbox() {
        when {
            SoulMessages.conversationsFailed -> emptyState(KitIcons["warn"], "Couldn’t load conversations", tint = tree.theme.stateWarn,
                actionLabel = "Try again", onAction = { SoulMessages.refreshConversations(); tree.invalidate() })
            !SoulMessages.conversationsLoaded && SoulMessages.status == null -> text("Loading…", color = tree.theme.textSecondary)
            else -> emptyState(KitIcons["chat"], "No messages yet", "/msg a player to start.")
        }
    }

    private fun KitBuilder.inbox() {
        val theme = tree.theme
        column(gap = 6) {
            row(gap = 8) {
                icon(KitIcons["chat"], 17, theme.accentLight)
                text("Messages", Type.TITLE, theme.textStrong)
                spacer()
                if (partners.isNotEmpty() && SoulMessages.conversationsFailed) {
                    iconButton(KitIcons["refresh"], "Retry loading Soul conversations") {
                        SoulMessages.refreshConversations()
                        tree.invalidate()
                    }
                }
            }.padHV(8, 8)
            scope {
                val people = contacts.value
                inboxList = virtualList(partners.size, estimate = 48, gap = 3, key = { partners[it].key },
                    focusEntry = currentIndex) { index ->
                    val player = partners[index]
                    val chosen = selected == player.key
                    val contact = people[index]
                    box(Radius.CONTROL, if (chosen) theme.surfaceControl else 0,
                        ring = if (chosen) theme.borderControl else 0, hoverFill = theme.surfaceControlHover, gap = 8) {
                        avatar(player, 28, contact.presence)
                        column(gap = 2) {
                            mcText(contact.display)
                            text(DmMerge.preview(player), Type.DETAIL, if (player.unread > 0) theme.textPrimary else theme.textSecondary)
                        }.grow()
                        if (!chosen && player.unread > 0) badge(player.unread, theme.accent)
                    }.pad(8).label("Messages with ${player.name}").onClick {
                        selected = player.key
                        revision = -1
                        tree.requestFocus(COMPOSE, false)
                    }
                }.grow()
            }.grow()
        }.pad(8)
    }

    private fun KitBuilder.avatar(player: DmMerge.Partner, size: Int, presence: Presence? = null) {
        val uuid = player.uuid
        if (uuid == null) {
            box(Radius.CONTROL, tree.theme.surfaceControl) {
                center { text(player.name.take(1).uppercase(Locale.ROOT), Type.TOOL_TITLE) }.grow()
            }.sized(size, size)
        } else {
            face(profiles.getOrPut(uuid) { ProfileFigure.profile(uuid) }, size, presence = presence)
        }
    }

    private fun KitBuilder.heading(player: DmMerge.Partner, contact: Contact) {
        val theme = tree.theme
        row(gap = 10) {
            avatar(player, 32, contact.presence)
            column(gap = 2) {
                mcText(contact.display, Type.TOOL_TITLE)
                contact.where?.let { where ->
                    text(where, Type.DETAIL, if (contact.presence == Presence.ONLINE) theme.stateOk else theme.textSecondary).tooltip(where)
                }
            }.grow()
            if (soul == true) {
                row(gap = 3) {
                    icon(KitIcons["lock"], 13, theme.stateOk)
                    chip("Soul", theme.stateOk)
                }.tooltip("Both of you use SoulMod. Messages are stored encrypted on the Soul backend. Links and images work, and history follows you to every instance.")
            } else {
                val reason = if (soul == null) "Checking whether ${player.name} uses SoulMod…" else "${player.name} does not use SoulMod right now."
                chip("Hypixel /msg", theme.stateWarn).tooltip("$reason Hypixel messages are kept only on this instance.")
            }
            closeButton()
        }.padHV(14, 11)
    }

    private fun KitBuilder.messages(player: DmMerge.Partner, width: Int) {
        val page = thread
        val messages = items
        val retry = {
            page?.error = null
            if (page?.loaded == true) player.soul?.player?.uuid?.let(SoulMessages::loadOlder)
            revision = -1
        }
        if (messages.isEmpty()) {
            timeline = null
            center {
                when {
                    page?.error != null -> emptyState(KitIcons["warn"], "Couldn’t load messages", page.error, tree.theme.stateWarn,
                        actionLabel = "Try again", onAction = retry)
                    page != null && !page.loaded -> text("Loading…", color = tree.theme.textSecondary)
                    else -> emptyState(KitIcons["chat"], "No messages yet", "Say hi!")
                }
            }.grow()
            return
        }
        page?.error?.let { error ->
            row(gap = 8) {
                text(error, Type.DETAIL, tree.theme.stateDanger).grow().tooltip(error)
                button("Try again", onClick = retry)
            }.pad(8)
        }
        val mixed = DmMerge.mixed(messages)
        val maxBubble = width * 3 / 4
        val view = MessageTimeline(messages, timeline)
        timeline = view
        add(view) {
            virtualList(messages.size, estimate = 46, gap = 6, key = { messages[it].rowKey }) { i ->
                val message = messages[i]
                row(gap = 6, align = Align.END, justify = if (message.out) Justify.END else Justify.START) {
                    if (!message.out) {
                        if (messages.getOrNull(i + 1)?.out != false) avatar(player, 20) else gap(w = 20)
                    }
                    bubble(message, maxBubble, mixed)
                }
            }.grow()
        }.key(player.key).pad(12).grow()
    }

    private fun KitBuilder.bubble(message: DmMerge.Item, maxWidth: Int, mixed: Boolean) {
        val theme = tree.theme
        val fg = if (message.out) theme.textOnAccent else theme.textPrimary
        val detail = if (message.out) theme.textOnAccent else theme.textSecondary
        box(Radius.TILE, if (message.out) theme.buttonAccent else theme.surfaceControl, horizontal = false, gap = 4) {
            if (message.text.isNotEmpty()) messageText(message.text, fg, if (message.out) fg else theme.accentLight)
            for (image in message.attachments) {
                val width = (maxWidth - 20).coerceIn(1, 212)
                val height = if (image.width > 0 && image.height > 0) {
                    (width.toFloat() * image.height / image.width).roundToInt().coerceIn(44, 156)
                } else 112
                add(MessageImage { DmImages.attachment(image.id) }).sized(width, height).label("Open image").tooltip("Open image").onClick {
                    openingImage = true
                    ImageViewerScreen.open(this@MessagesScreen, image.id)
                }
            }
            row(gap = 4) {
                if (mixed && message.soul) icon(KitIcons["lock"], 10, detail).tooltip("Sent through Soul")
                val time = stamp(message.at)
                text(if (message.seen) "$time · Seen" else time, Type.SMALL, detail)
            }.alignSelf(Align.END)
        }.padHV(10, 7).limits(maxW = maxWidth)
    }

    private fun KitBuilder.messageText(value: String, color: Int, linkColor: Int) {
        fun part(content: String, uri: URI? = null) {
            if (content.isEmpty()) return
            val style = if (uri == null) McStyle.PLAIN else McStyle(underline = true)
            val node = add(MinecraftTextNode(listOf(McRun(content, style)), Type.BODY, if (uri == null) color else linkColor, true, false))
            if (uri != null) node.label("Open $content").onClick { WindowSystem.openUri(uri) }.alignSelf(Align.START)
        }
        var start = 0
        if (value.contains("://")) {
            for (match in WORD.findAll(value)) {
                if (!DmChat.isUrl(match.value)) continue
                val uri = try { URI(match.value) } catch (_: URISyntaxException) { continue }
                part(value.substring(start, match.range.first).trimEnd())
                part(match.value, uri)
                start = match.range.last + 1
            }
        }
        part(if (start == 0) value else value.substring(start).trimStart())
    }

    private fun KitBuilder.composer(player: DmMerge.Partner, editor: Draft) {
        val theme = tree.theme
        val sending = editor.sending.value
        val files = editor.files.value
        val throughSoul = soul == true
        column(gap = 7) {
            editor.error.value?.let { text(it, Type.DETAIL, theme.stateDanger, wrap = true, maxLines = 2).tooltip(it) }
            if (files.isNotEmpty()) {
                row(gap = 5) {
                    for (path in files) {
                        val name = path.fileName.toString()
                        box(Radius.CONTROL, theme.surfaceControl, gap = 3) {
                            add(MessageImage { DmImages.file(path) }).sized(26, 22)
                            text(name, Type.SMALL).grow().tooltip(name)
                            iconButton(KitIcons["close"], "Remove $name") {
                                editor.files.update { files -> files.filterNot { it == path } }
                                tree.requestFocus(COMPOSE, false)
                            }.enabled(!sending)
                        }.padHV(4, 3).tooltip(name).grow()
                    }
                }
            }
            row(gap = 7) {
                if (throughSoul) {
                    lateinit var attach: Button
                    attach = iconButton(KitIcons["attach"], "Attach a screenshot or image") {
                        openImagePicker(tree, attach, files, onClose = { tree.requestFocus(COMPOSE, false) }) { chosen ->
                            if (draft === editor && soul == true && !SoulMessages.locked()) editor.files.value = chosen
                        }
                    }.enabled(!sending && files.size < MessagesApi.MAX_ATTACHMENTS)
                }
                val hint = if (throughSoul) "Message ${player.name}" else "Message ${player.name} via Hypixel"
                textField(editor.text, hint).key(COMPOSE).grow().maxLength(MessagesApi.MAX_TEXT).onSubmit { send(player, editor) }
                button(if (sending) "Sending…" else "Send", KitIcons["arrow_up"], ButtonVariant.ACCENT) {
                    send(player, editor)
                }.enabled(!sending)
            }
        }.padHV(12, 10)
    }

    private fun send(player: DmMerge.Partner, editor: Draft) {
        if (editor !== draft || editor.sending.peek() || SoulMessages.locked()) return
        val raw = editor.text.peek()
        val text = raw.trim()
        val images = editor.files.peek().map { SoulMessages.Outgoing(it, it.fileName.toString()) }
        tree.requestFocus(COMPOSE, false)
        if (text.isEmpty() && images.isEmpty()) return
        editor.sending.value = true
        editor.error.value = null
        SoulMessages.sendFromWindow(player.name, player.uuid, text, images) { error ->
            editor.sending.value = false
            editor.error.value = error
            if (error == null) {
                if (editor.text.peek() == raw) editor.text.value = ""
                editor.files.value = emptyList()
                if (editor === draft) {
                    timeline = null
                    tree.invalidate()
                }
            }
        }
    }

    private fun KitBuilder.unlockPanel() {
        val theme = tree.theme
        val busy = checking.value
        surface(gap = 12) {
            row(gap = 8) {
                icon(KitIcons["lock"], 18, theme.accentLight)
                text("New instance", Type.TITLE, theme.textStrong)
                spacer()
                closeButton()
            }
            text("Enter your messages PIN once to load your Soul messages here.", Type.BODY, theme.textBody, wrap = true)
            row(gap = 8) {
                passwordField(pin, "PIN").apply { revealable = false }.key(PIN).grow()
                    .allow { it in '0'.code..'9'.code }.maxLength(8).onSubmit { submitPin() }
                button(if (busy) "Checking…" else "Unlock", variant = ButtonVariant.ACCENT) { submitPin() }.enabled(!busy)
            }
            pinError.value?.let { text(it, Type.DETAIL, theme.stateDanger, wrap = true, maxLines = 2).tooltip(it) }
            text("Forgot it? Reset from an instance where you're signed in.", Type.DETAIL, theme.textSecondary, wrap = true)
        }.fixedWidth(396).pad(18).enter(Enter.WINDOW)
    }

    private fun submitPin() {
        if (checking.peek()) return
        tree.requestFocus(PIN, false)
        val value = pin.peek()
        if (value.length !in 4..8) {
            pinError.value = "The PIN is 4 to 8 digits."
            return
        }
        checking.value = true
        pinError.value = null
        SoulMessages.unlock(value) { error ->
            checking.value = false
            pinError.value = error
            if (error == null) {
                pin.value = ""
                if (lockOnly) {
                    if (Minecraft.getInstance().gui.screen() === this) onClose()
                    if (!cfg.messages.window) DmChat.info("Soul messages unlocked on this instance.")
                }
                SoulMessages.refreshConversations()
            }
        }
    }

    companion object {
        private const val COMPOSE = "message-text"
        private const val PIN = "message-pin"
        private val WORD = Regex("\\S+")
        private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
        private val day = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH)

        private fun stamp(at: Long): String {
            if (at <= 0) return ""
            val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
            return date.format(if (date.toLocalDate() == LocalDate.now()) time else day)
        }

        fun open(name: String?, parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute {
                if (cfg.messages.window) {
                    mc.setScreenAndShow(MessagesScreen(name, lockOnly = false, parent))
                } else if (SoulMessages.locked()) {
                    mc.setScreenAndShow(MessagesScreen(null, lockOnly = true, parent))
                } else {
                    DmChat.info("The Messages window is off: turn it on in /soul › Everyday › HUD › Messages.")
                }
            }
        }

        fun openUnlock(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute {
                if (SoulMessages.status?.let { !it.pinSet || it.unlocked } == true) {
                    DmChat.info("Your Soul messages are not locked on this instance.")
                    return@execute
                }
                mc.setScreenAndShow(MessagesScreen(null, lockOnly = !cfg.messages.window, parent))
            }
        }
    }
}
