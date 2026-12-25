package com.soulreturns.features.updater

import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.features.updater.ReleaseNotesFormat.Block
import com.soulreturns.platform.updater.ReleaseNote
import com.soulreturns.platform.updater.ReleaseVersions
import com.soulreturns.platform.updater.UpdateError
import com.soulreturns.platform.updater.UpdateNotice
import com.soulreturns.platform.updater.UpdatePhase
import com.soulreturns.platform.updater.UpdateRelease
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.platform.updater.UpdateSnapshot
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Banner
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.progressBar
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.util.WindowSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.Locale

/** The same update dialog opens before the title screen, over a menu, or over the game. */
class UpdateScreen(
    private val parent: Screen?,
    initialMode: Int,
    private val initial: Boolean = false,
) : KitScreen(Component.literal("Soul update")) {
    companion object {
        const val AUTO = 0
        const val OFFER = 1
        const val PROGRESS = 2
        const val WHATS_NEW = 3
        const val ASK_AUTO = 4

        private const val HOST = "sky.soulreturns.com"

        fun isOpen(): Boolean = Minecraft.getInstance().gui.screen() is UpdateScreen

        fun mb(bytes: Long): String = String.format(Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)
    }

    override val underlay: Screen? get() = parent
    override val backdrop: Boolean get() = parent == null
    override val minLayoutWidth: Int get() = 464
    override val minLayoutHeight: Int get() = 310

    private var mode = initialMode
    private var latest = UpdateService.snapshot
    private val page = state(latest)
    private val amount = state(latest.progress)
    private var formattedFor: List<ReleaseNote>? = null
    private var formatted: List<Block> = emptyList()

    override fun init() {
        super.init()
        parent?.init(width, height)
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    override fun beforeFrame() {
        val next = UpdateService.snapshot
        val previous = latest
        if (mode == ASK_AUTO || next === previous) return
        latest = next
        if (next.phase == UpdatePhase.DOWNLOADING) {
            amount.value = next.progress
            if (previous.phase == next.phase && previous.release === next.release && previous.verifying == next.verifying) return
        }
        page.value = next
    }

    override fun onClose() {
        if (mode == ASK_AUTO) return answerAuto(false)
        if (mode == WHATS_NEW) UpdateService.dismissUpdated()
        leave()
    }

    private fun leave() {
        when {
            parent != null -> minecraft?.setScreenAndShow(parent)
            initial -> UpdateTitlePrompt.finishInitial()
            else -> super.onClose()
        }
    }

    override fun removed() {
        super.removed()
        // A mod replacing the initial window must not strand vanilla's launch sequence.
        if (initial) UpdateTitlePrompt.finishInitialIfIdle()
    }

    private fun answerAuto(turnOn: Boolean) {
        UpdateTitlePrompt.answerAutoInstall(turnOn)
        val next = UpdateTitlePrompt.next(parent, initial)
        if (next != null) minecraft?.setScreenAndShow(next) else leave()
    }

    override fun KitBuilder.build() {
        if (tree.hasOverlay) return
        // The one-time question must not count an outside click as an answer.
        tree.open(KitOverlay("soul-update", modal = mode == ASK_AUTO, scrim = true, onClose = ::onClose) {
            val s = page.value
            val release = s.release
            val updated = s.updated
            mode = when {
                mode == ASK_AUTO -> ASK_AUTO
                mode == WHATS_NEW && updated != null -> WHATS_NEW
                release != null && s.phase == UpdatePhase.AVAILABLE -> OFFER
                release != null -> PROGRESS
                updated != null -> WHATS_NEW
                else -> AUTO
            }
            val withNotes = mode == OFFER || mode == WHATS_NEW
            val width = minOf(if (withNotes) 516 else 440, tree.width - 24)
            surface(SurfaceStyle.POPUP, gap = 14) {
                when {
                    mode == ASK_AUTO -> askAuto()
                    mode == WHATS_NEW && updated != null -> {
                        header("ok_circle", Tokens.State.OK, "Updated to v${updated.to}", "From v${updated.from} · the old jar was removed")
                        notes(updated.notes, updated.to)
                        footer { spacer(); primary("Got it", ::onClose) }
                    }
                    mode == OFFER && release != null -> offer(s, release)
                    mode == PROGRESS && release != null -> progress(s, release)
                    else -> status(s)
                }
            }.fixedWidth(width).limits(
                minH = if (withNotes) minOf(340, tree.height - 24) else 0,
                maxH = minOf(560, tree.height - 24),
            ).pad(20)
        })
    }

    private fun KitBuilder.askAuto() {
        header("download", Tokens.Accent.LIGHT, "Automatic updates", "Would you like Soul to download updates automatically?")
        body {
            notice("New versions **download by themselves** and take effect the next time you start Minecraft. You can change this in **Settings › About**.", Tokens.Accent.BASE)
        }
        footer {
            button("No thanks") { answerAuto(false) }
            spacer()
            primary("Turn on") { answerAuto(true) }
        }
    }

    private fun KitBuilder.offer(s: UpdateSnapshot, r: UpdateRelease) {
        val chip = ReleaseNotesFormat.chip(r.channel, r.version)
        val details = if (chip != null) mb(r.size) else "${ReleaseVersions.label(r.channel)} · ${mb(r.size)}"
        header("download", Tokens.Accent.LIGHT, "Update available", "v${s.running} → **v${r.version}** · $details", chip)
        notes(r.notes, r.version, s)
        footer {
            if (s.urgent == null) {
                button("Skip") {
                    val live = UpdateService.snapshot
                    if (live.release?.version == r.version && live.phase == UpdatePhase.AVAILABLE && live.urgent == null) {
                        UpdateService.skip()
                        onClose()
                    }
                }.key("skip-${r.version}").tooltip("Skip this version: no reminders until the next one")
            } else {
                button("Later", onClick = ::onClose)
            }
            spacer()
            val install = button("Update Now", icon("download"), ButtonVariant.ACCENT) {
                val live = UpdateService.snapshot
                if (live.release?.version == r.version && live.phase == UpdatePhase.AVAILABLE) UpdateService.install()
            }.key("install-${r.version}").enabled(s.canInstall)
            if (!s.canInstall) s.cannotInstallReason?.let { install.tooltip(it) }
        }
    }

    private fun KitBuilder.progress(s: UpdateSnapshot, r: UpdateRelease) {
        val version = "v${r.version}"
        val ready = s.phase == UpdatePhase.READY_RESTART
        if (s.phase == UpdatePhase.ERROR) return failure(s, version)
        when {
            ready -> header("ok_circle", Tokens.State.OK, "Ready: restart required", "$version is saved next to your current Soul jar")
            s.verifying -> header("shield", Tokens.Accent.LIGHT, "Checking signature…", "Checking the jar's SHA-256 against the Ed25519-signed release")
            else -> header("download", Tokens.Accent.LIGHT, "Downloading $version", "From $HOST")
        }
        val size = mb(r.size)
        body {
            scope {
                when {
                    ready -> progressBar(1f, "$size downloaded", Tokens.State.OK)
                    s.verifying -> progressBar(null, "$size of $size · Verifying")
                    else -> {
                        val fraction = amount.value
                        progressBar(fraction, "${mb((r.size * fraction).toLong())} of $size")
                    }
                }
            }
            notice("**Restart Minecraft to use the new version.** Close the game, then press Play in your launcher. Soul can't restart Minecraft for you. Choose **Later** to keep playing on v${s.running}.", Tokens.State.WARN)
        }
        footer {
            button("Later", onClick = ::onClose).tooltip(if (ready) "Updates the next time you start Minecraft" else "Keeps downloading in the background")
            spacer()
            button("Close game now", icon("exit"), if (ready) ButtonVariant.ACCENT else ButtonVariant.DEFAULT) {
                if (UpdateService.snapshot.phase == UpdatePhase.READY_RESTART) UpdateService.closeGame()
            }.key("quit").enabled(ready).tooltip(if (ready) "Saves and quits Minecraft like Quit Game" else "Available once the download is done")
        }
    }

    private fun KitBuilder.failure(s: UpdateSnapshot, version: String) {
        val error = s.error.orEmpty()
        val running = "v${s.running}"
        when (s.errorKind) {
            UpdateError.VERIFY -> {
                header("x_circle", Tokens.State.DANGER, "Update rejected", "$version · signature check failed")
                body {
                    notice("The file **does not match Soul's signed release**. It was deleted and nothing was installed. You keep $running.", Tokens.State.DANGER)
                    markup("Please report this on Discord. Soul will try again at the next check.")
                    rich(RichText.runs(listOf(RichText.Span(error, RichText.CODE)))).breakAnywhere = true
                }
                footer {
                    button("Report on Discord") { WindowSystem.openUri(ConfigRegistry.DISCORD_URL) }
                    spacer()
                    primary("OK", ::onClose)
                }
            }
            UpdateError.INCOMPATIBLE -> {
                header("warn", Tokens.State.WARN, "Can't install $version", "Your launcher setup is too old for this version")
                body {
                    notice("**$error.** Update it in your launcher (Prism: Edit › Version › Fabric Loader › Change version), then check again.", Tokens.State.WARN)
                }
                footer {
                    downloadPage()
                    spacer()
                    primary("OK", ::onClose)
                }
            }
            else -> {
                val download = s.errorKind == UpdateError.DOWNLOAD
                val pct = (s.progress * 100).toInt()
                header("x_circle", Tokens.State.DANGER, if (download) "Download failed" else "Update failed", if (pct > 0) "$version · stopped at $pct%" else version)
                body {
                    val reason = if (download) "The download from **$HOST** failed: $error" else error
                    notice("$reason. Nothing was changed: you keep $running.", Tokens.State.DANGER)
                    markup("If this keeps happening, get the jar from the **download page** and replace it by hand.")
                }
                footer {
                    button("Later", onClick = ::onClose)
                    downloadPage()
                    spacer()
                    primary("Retry") {
                        val live = UpdateService.snapshot
                        if (live.release?.version == s.release?.version && live.phase == UpdatePhase.ERROR) UpdateService.install()
                    }
                }
            }
        }
    }

    private fun KitBuilder.status(s: UpdateSnapshot) {
        val sub = "Soul v${s.running}"
        val failure = s.checkError?.takeUnless { s.checking }
        when {
            s.checking -> header("refresh", Tokens.Accent.LIGHT, "Checking…", sub)
            failure != null -> header("warn", Tokens.State.WARN, "Couldn't check for updates", sub)
            s.urgent != null -> header("warn", Tokens.State.DANGER, "Update required", sub)
            else -> header("ok_circle", Tokens.State.OK, "Up to date", sub)
        }
        if (failure != null || s.urgent != null) body {
            s.urgent?.let { notice(it.message, Tokens.State.DANGER) }
            if (failure != null) notice(failure, Tokens.State.WARN)
        }
        footer {
            if (failure != null) button("Check again") { UpdateService.checkNow() }
            spacer()
            primary("OK", ::onClose)
        }
    }

    private fun KitBuilder.header(symbol: String, tint: Int, title: String, sub: String, channel: String? = null) {
        row(gap = 12) {
            icon(icon(symbol), 26, tint)
            column(gap = 4) {
                row(gap = 8) {
                    text(title, Tokens.Type.TITLE, Tokens.Text.STRONG, wrap = true).apply { breakAnywhere = true; shrink = true }
                    if (channel != null) channelChip(channel)
                }
                rich(RichText.runs(RichText.parse(sub)), Tokens.Type.DETAIL).breakAnywhere = true
            }.grow()
            val close = when (mode) {
                ASK_AUTO -> "No thanks"
                OFFER, PROGRESS -> "Later"
                else -> "Close"
            }
            iconButton(icon("close"), "$close (Esc)", onClick = ::onClose)
        }
    }

    private fun KitBuilder.body(content: KitBuilder.() -> Unit) {
        scroll { column(gap = 12, block = content).pad(0, 0, 10, 0) }.grow()
    }

    private fun KitBuilder.footer(content: KitBuilder.() -> Unit) {
        separator()
        row(gap = 8, block = content)
    }

    private fun KitBuilder.primary(label: String, action: () -> Unit) {
        button(label, variant = ButtonVariant.ACCENT, onClick = action).key(label)
    }

    private fun KitBuilder.downloadPage() {
        button("Download page") { WindowSystem.openUri(UpdateNotices.DOWNLOAD_PAGE) }
    }

    private fun KitBuilder.notice(message: String, tint: Int) {
        add(Banner(tint, 0)) { markup(message) }.pad(12, 10, 12, 10)
    }

    private fun KitBuilder.markup(message: String) {
        rich(RichText.runs(RichText.parse(message))).breakAnywhere = true
    }

    private fun KitBuilder.channelChip(channel: String) {
        chip(channel, if (channel == "TEST") Tokens.Tint.VIOLET else Tokens.Tint.AMBER)
    }

    private fun UpdateSnapshot.warning(): String? {
        val notice = urgent ?: return null
        return if (notice.kind == UpdateNotice.REVOKED) {
            "**v$running was withdrawn**: ${notice.detail ?: "it has a known problem"}. Please update."
        } else {
            val minimum = notice.detail?.let { " (v$it)" }.orEmpty()
            "**v$running is below the minimum version**$minimum the backend supports. Please update."
        }
    }

    private fun KitBuilder.notes(notes: List<ReleaseNote>, version: String, offer: UpdateSnapshot? = null) {
        if (formattedFor !== notes) {
            formatted = ReleaseNotesFormat.blocks(notes)
            formattedFor = notes
        }
        val blocks = formatted
        val warning = offer?.warning()
        val incompatible = offer?.incompatible
        val reason = offer?.takeUnless { it.canInstall }?.cannotInstallReason
        val lead = if (warning != null || incompatible != null || reason != null) 1 else 0
        virtualList(count = lead + maxOf(1, blocks.size), estimate = 26, gap = 6) { i ->
            column(gap = 8) {
                when {
                    i < lead -> {
                        if (warning != null) notice(warning, Tokens.State.DANGER)
                        if (incompatible != null) notice("**$incompatible.** Update it in your launcher, then check again.", Tokens.State.WARN)
                        else if (reason != null) notice(reason, Tokens.State.WARN)
                    }
                    blocks.isEmpty() -> text("No release notes were published for this version.", wrap = true)
                    else -> noteBlock(blocks[i - lead], first = i == lead)
                }
            }.pad(0, 0, 10, 0)
        }.grow().key("notes-$version-$lead")
    }

    private fun KitBuilder.noteBlock(block: Block, first: Boolean) {
        when (block) {
            is Block.Version -> {
                if (!first) separator().pad(0, 8, 0, 0)
                row(gap = 8) {
                    text(block.version, Tokens.Type.TOOL_TITLE, wrap = true).apply { breakAnywhere = true; shrink = true }
                    block.chip?.let { channelChip(it) }
                    spacer()
                    block.date?.let { text(it, Tokens.Type.DETAIL) }
                }
            }
            is Block.Heading -> text(block.text, Tokens.Type.CAPTION, wrap = true).pad(0, 6, 0, 0).breakAnywhere = true
            is Block.Bullet -> row(gap = 7, align = Align.START) {
                text("•", color = Tokens.Accent.LABEL)
                rich(RichText.runs(block.spans)).grow().breakAnywhere = true
            }
            is Block.Paragraph -> rich(RichText.runs(block.spans), color = Tokens.Text.SECONDARY).breakAnywhere = true
        }
    }
}
