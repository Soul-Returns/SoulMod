package com.soulreturns.features.contests.gui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.features.contests.ActionResult
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.profileviewer.ProfileViewerService
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

class ContestsScreen(
    override val src: ContestsSource = StoreContestsSource,
    start: N = N(),
    private val parent: Screen? = null,
) : KitScreen(Component.literal(if (start.page == N.FRIENDS) "Friends" else "Contests")), ContestsHost {
    override val nav = start
    override val minLayoutWidth get() = 564
    override val minLayoutHeight get() = 366
    override val mainW get() = windowWidth(tree.width) - 46
    override val nowMs get() = System.currentTimeMillis()
    private val fields = mutableMapOf<String, String>()
    private var lastVersion = -1L
    private var lastUpdate = 0L
    private var stale = false
    private var initialized = false

    override fun init() {
        super.init()
        if (!initialized) {
            initialized = true
            refetch()
        }
    }

    private fun refetch() {
        src.refreshContests()
        if (src.types().isEmpty()) src.loadTypes()
        val p = nav.page
        if (p == N.FRIENDS || p == N.CREATE || p == N.HOME || p == N.CONTEST) src.refreshFriends()
        if (p == N.HISTORY) src.loadHistory(true)
        val id = nav.contestId
        if (id != null && (p == N.CONTEST || p == N.PAST || p == N.PLAYER)) {
            src.openContest(id)
            if (p == N.PLAYER) nav.player?.let { src.loadRuns(id, it) }
        }
        refresh()
    }

    override fun beforeFrame() {
        val version = if (src === StoreContestsSource) ContestsStore.version else 0L
        val now = nowMs
        if (lastVersion == version && now < lastUpdate) return
        lastVersion = version
        val down = src.connection().stale
        if (stale && !down) refetch()
        stale = down
        lastUpdate = now + if (down || nav.page == N.CONTEST || nav.page == N.PLAYER) 1000 else 15_000
        refresh()
    }

    override fun KitBuilder.build() {
        socialWindow(this@ContestsScreen, tree.width, tree.height, ::onClose)
    }

    override fun refresh() = tree.invalidate()
    override fun field(key: String) = fields[key].orEmpty()
    override fun setField(key: String, value: String) {
        if (fields.put(key, value) != value) refresh()
    }

    override fun resetCreate() {
        nav.resetCreate()
        fields.keys.removeIf { it.startsWith("create.") }
    }

    override fun go(page: String, contestId: Long?, player: String?, fromHistory: Boolean) {
        if (page == N.FRIENDS) {
            if (parent is ContestsScreen) onClose() else minecraft?.setScreenAndShow(ContestsScreen(src, parent = parent))
            return
        }
        if (nav.page == N.FRIENDS) {
            val next = N().apply {
                this.page = page
                this.contestId = contestId
                this.player = player
                this.fromHistory = fromHistory
                if (page == N.CREATE) createInvites.putAll(nav.createInvites)
            }
            minecraft?.setScreenAndShow(ContestsScreen(src, next, this))
            return
        }
        tree.setFocus(null, false)
        if (nav.contestId != null && (page in N.tabs || page == N.CREATE)) src.closeContest()
        nav.page = page
        nav.contestId = if (page in N.tabs || page == N.CREATE) null else contestId
        nav.player = player
        nav.fromHistory = fromHistory
        refetch()
    }

    override fun menu(title: String, items: List<Pair<String, () -> Unit>>) {
        tree.dialog(title, key = "social-menu", actions = listOf(DialogAction("Cancel", DialogRole.CANCEL))) {
            for ((label, run) in items) button(label) {
                tree.close("social-menu")
                run()
                refresh()
            }
        }
    }

    override fun info(title: String, message: String) {
        tree.alert(title, message, key = "social-info")
    }

    override fun confirm(title: String, message: String, label: String, action: () -> Unit) {
        tree.confirm(title, message, label, danger = true, onConfirm = action)
    }

    override fun prompt(title: String, message: String, label: String, initial: String, action: (String) -> Unit) {
        val input = state(initial)
        tree.dialog(title, message, key = "social-prompt", actions = listOf(
            DialogAction("Cancel", DialogRole.CANCEL),
            DialogAction(label, if (label == "Save") DialogRole.PRIMARY else DialogRole.DANGER) {
                action(input.peek().trim())
                true
            },
        )) { textField(input).label(title).key("social-value") }
        tree.requestFocus("social-value", true)
    }

    override fun act(call: (Done) -> Unit, then: (ActionResult) -> Unit) {
        if (nav.busy) return
        nav.busy = true
        refresh()
        call { result ->
            nav.busy = false
            refresh()
            if (Minecraft.getInstance().gui.screen() !== this) return@call
            if (result.ok) then(result)
            else info("That didn't work", result.message ?: "Soul's server said no (${result.code ?: result.status}).")
        }
    }

    override fun openProfile(name: String) = ProfileViewerService.open(name)
    override fun openChat(text: String) {
        Minecraft.getInstance().setScreenAndShow(ChatScreen(text, false))
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (event.key() == InputConstants.KEY_F5 && !tree.hasOverlay) {
            refetch()
            return true
        }
        return super.keyPressed(event)
    }

    override fun removed() {
        initialized = false
        if (nav.contestId != null) src.closeContest()
        super.removed()
    }

    override fun onClose() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }

    companion object {
        fun open(page: String, id: Long? = null, parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute {
                val nav = N().apply {
                    this.page = page
                    contestId = id
                }
                mc.setScreenAndShow(ContestsScreen(start = nav, parent = parent))
            }
        }

        fun openHome() = open(N.HOME)
        fun openFriends() = open(N.FRIENDS)
        fun openHistory() = open(N.HISTORY)
        fun openContest(id: Long) = open(N.CONTEST, id)
        fun openResults(id: Long) = open(N.CONTEST, id)
    }
}
