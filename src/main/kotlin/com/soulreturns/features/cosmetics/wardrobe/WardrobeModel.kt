package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Loadout
import java.util.Locale

/**
 * What the wardrobe lists and previews (spec `mocks/cosmetics-wardrobe/`, design b), pure so it is testable
 * without a client. Every input is a snapshot the screen takes per frame.
 */
internal object WardrobeModel {
    /** A slot lists more than this many cosmetics: the search field and the All/Owned/Locked filter appear. */
    const val TOOLS_ABOVE = 12

    const val FILTER_ALL = "all"
    const val FILTER_OWNED = "owned"
    const val FILTER_LOCKED = "locked"

    /** Whether a player who does not own [cosmetic] can get it, i.e. it carries an `unlock` line. */
    fun unlockable(cosmetic: Cosmetic): Boolean = !cosmetic.unlock.isNullOrBlank()

    /** Whether [cosmetic] appears in the list at all: owned, or obtainable. Hand-granted ones stay hidden from others. */
    fun listed(cosmetic: Cosmetic, owned: Set<String>): Boolean = cosmetic.id in owned || unlockable(cosmetic)

    /**
     * The slots shown in the rail: every slot the catalog has (also when nothing in it is listed, so a player who owns
     * nothing still sees where cosmetics go), the known ones in [CosmeticSlots.KNOWN] order, any other after them by name.
     */
    fun slots(catalog: Collection<Cosmetic>): List<String> {
        val present = catalog.mapTo(HashSet()) { it.slot }
        val known = CosmeticSlots.KNOWN.filter { it in present }
        return known + (present - known.toSet()).sorted()
    }

    /** [slot]'s cosmetics as listed: owned first, then the obtainable ones, each group by name. */
    fun entries(catalog: Collection<Cosmetic>, slot: String, owned: Set<String>): List<Cosmetic> =
        catalog.filter { it.slot == slot && listed(it, owned) }
            .sortedWith(compareBy<Cosmetic>({ it.id !in owned }, { it.name.lowercase(Locale.ROOT) }, { it.id }))

    /** [entries] narrowed by the search [query] (name, case-insensitive) and the [filter] (`all`, `owned`, `locked`). */
    fun filter(entries: List<Cosmetic>, owned: Set<String>, query: String, filter: String): List<Cosmetic> {
        val q = query.trim().lowercase(Locale.ROOT)
        return entries.filter { c ->
            (q.isEmpty() || c.name.lowercase(Locale.ROOT).contains(q)) &&
                (filter == FILTER_ALL || (filter == FILTER_OWNED) == (c.id in owned))
        }
    }

    fun showTools(listed: Int): Boolean = listed > TOOLS_ABOVE

    /** Owned and listed count of [slot], for the rail's `2/3`. */
    fun counts(catalog: Collection<Cosmetic>, slot: String, owned: Set<String>): Pair<Int, Int> {
        val listed = catalog.filter { it.slot == slot && listed(it, owned) }
        return listed.count { it.id in owned } to listed.size
    }

    /** True when [selected] is shown in place of what is worn in its slot. */
    fun previewing(worn: Loadout, selected: Cosmetic?): Boolean = selected != null && worn[selected.slot] != selected.id

    /**
     * What the preview draws, per slot: the worn loadout resolved against the catalog ([resolve]), with [selected]
     * replacing its slot. Nothing at all while cosmetics are off ([show] false). Local to the screen: never stored,
     * never sent.
     */
    fun look(worn: Loadout, selected: Cosmetic?, show: Boolean, resolve: (String) -> Cosmetic?): Map<String, Cosmetic> {
        if (!show) return emptyMap()
        val out = LinkedHashMap<String, Cosmetic>()
        for ((slot, id) in worn) resolve(id)?.takeIf { it.slot == slot }?.let { out[slot] = it }
        if (selected != null) out[selected.slot] = selected
        return out
    }

    /**
     * [worn] with the equip requests still in flight ([pending]: slot → id asked for, null = unequip) already applied, so
     * the preview shows the equipped-to-be item while the backend answers. Pressing Equip or Unequip also ends any
     * preview (the screen drops its selection), so after a press the pane shows exactly this.
     */
    fun wornWithPending(worn: Loadout, pending: Map<String, String?>): Loadout {
        if (pending.isEmpty()) return worn
        val out = LinkedHashMap(worn)
        for ((slot, id) in pending) if (id == null) out.remove(slot) else out[slot] = id
        return out
    }
}
