package com.soulreturns.features.contests.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.Tokens.Tint

internal object Checks {
    class State(val label: String, val text: String, val color: Int)

    private val pending = State("Pending", "Waiting for Hypixel's API to show this run. It counts while the check is pending.", Tokens.Text.SECONDARY)
    private val states = mapOf(
        "verified" to State("Confirmed", "Hypixel's counters went up by one run around this time. That confirms the run happened, not what dropped.", Tint.GREEN),
        "flagged" to State("Flagged", "Hypixel's numbers do not match this run. It still counts unless an owner or manager voids it.", Tint.AMBER),
        "voided" to State("Voided", "Removed by an owner or manager. It does not count and does not use up one of the runs.", Tokens.State.DANGER),
        "queued" to State("Not sent yet", "Saved on this computer while Soul is offline. Sent when it reconnects.", Tint.BLUE),
        "unconfirmed" to State("Not confirmed by Hypixel", "The contest ended before Hypixel's API showed this run. Results are final at once, so it counts as it is.", Tint.VIOLET),
    )

    fun of(id: String): State = states[id] ?: pending

    fun reason(reason: String?): String? = when (reason) {
        "waiting" -> "Hypixel's counters have not caught up yet."
        "api_off" -> "This player's profile hides mining data in Hypixel's API, so the run can't be checked."
        "api_error" -> "Hypixel couldn't be reached to check it."
        "no_baseline" -> "There is no counter reading from before this run, so it can never be checked."
        "profile_not_found" -> "The locked SkyBlock profile isn't among the player's profiles."
        "not_in_api" -> "Hypixel's counters still show fewer runs 30 min after it."
        "too_fast" -> "Finished in under a minute, or less than a minute after the previous run."
        "duplicate_loot" -> "Exactly the same loot as the previous run, within 10 minutes."
        "implausible_loot" -> "An item count or powder amount far above what one run gives."
        "implausible_value" -> "Worth more than 100M coins in one run."
        "unreliable_price" -> "A price here may be wrong."
        else -> null
    }
}
