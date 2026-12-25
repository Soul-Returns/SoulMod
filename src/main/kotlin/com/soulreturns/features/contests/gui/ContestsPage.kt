package com.soulreturns.features.contests.gui

class ContestsNavState {
    var page: String = FRIENDS
    var contestId: Long? = null
    var player: String? = null

    /** The player page came from History (a past contest) instead of the live one. */
    var fromHistory: Boolean = false

    var feedFilter: String = "all"
    var lbSort: String = "total"

    /** Result of the last friend request: kind (sent, accepted, not_a_user, …) and the name typed. */
    var addResult: String? = null
    var addName: String = ""
    var busy: Boolean = false

    /** Create form. */
    var createType: String? = null
    var createUnits: Int? = null
    var createLateJoin: Boolean = false
    val createInvites = LinkedHashMap<String, String>()

    fun resetCreate() {
        createType = null
        createUnits = null
        createLateJoin = false
        createInvites.clear()
    }

    companion object {
        const val HOME = "home"
        const val FRIENDS = "friends"
        const val HISTORY = "history"
        const val CHECKS = "checks"
        const val CREATE = "create"
        const val CONTEST = "contest"
        const val PLAYER = "player"
        const val PAST = "past"

        val tabs = listOf(HOME, HISTORY, CHECKS)
    }
}

interface ContestsHost {
    val src: ContestsSource
    val nav: ContestsNavState
    val nowMs: Long
    val mainW: Int

    fun go(page: String, contestId: Long? = nav.contestId, player: String? = null, fromHistory: Boolean = false)

    fun refresh()
    fun field(key: String): String
    fun setField(key: String, value: String)
    fun resetCreate()
    fun menu(title: String, items: List<Pair<String, () -> Unit>>)
    fun info(title: String, message: String)

    fun confirm(title: String, message: String, label: String, action: () -> Unit)
    fun prompt(title: String, message: String, label: String, initial: String, action: (String) -> Unit)

    /** Runs a store action; an error shows as a modal with its message, [then] runs on success. */
    fun act(call: (Done) -> Unit, then: (com.soulreturns.features.contests.ActionResult) -> Unit = {})

    fun openProfile(name: String)
    fun openChat(text: String)
}
