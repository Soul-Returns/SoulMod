package com.soulreturns.soulkit.hud

import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * What the HUD editor draws behind a group's HUDs (e.g. a mod's inventory preview for HUDs that only show in the
 * inventory) and the frame it offers as snap target. Both in GUI px: the editor calls it before it pushes the UI scale.
 */
public interface HudBackdrop {
    /** The backdrop's frame (left, top, right, bottom) on a GUI-scaled screen of [guiW] × [guiH]. */
    public fun frame(guiW: Int, guiH: Int): IntArray

    /** Draws the backdrop in [frame] (what [frame] returned); [mouseX]/[mouseY] the pointer in GUI px. */
    public fun draw(g: GuiGraphicsExtractor, frame: IntArray, mouseX: Int, mouseY: Int)
}

/**
 * A HUD editor tab of one mod. The editor shows one group at a time on purpose: HUDs of different groups may share
 * a spot because they never show together, so they are positioned in separate views.
 */
public class HudGroup(
    /** The id HUDs name in [MovableHud.group]. */
    public val id: String,
    /** The tab title. */
    public val title: String,
    /** Tab order within the mod (lower first). */
    public val order: Int,
    /** Drawn behind the group's HUDs in the editor, or null. */
    public val backdrop: HudBackdrop? = null,
)

/** The editor tabs mods declare. Not a closed set: a HUD naming an unregistered group still gets a tab (titled from its id). */
public object HudGroups {
    private val groups = HashMap<String, MutableMap<String, HudGroup>>()

    /** Declares [group] for mod [modId] (a later call with the same id replaces it). */
    public fun register(modId: String, group: HudGroup) {
        groups.getOrPut(modId) { LinkedHashMap() }[group.id] = group
    }

    /** Group [id] of mod [modId]; an unregistered one is titled from its id and sorts after the registered ones. */
    public fun of(modId: String, id: String): HudGroup =
        groups[modId]?.get(id) ?: HudGroup(id, id.replaceFirstChar { it.uppercaseChar() }, Int.MAX_VALUE)

    /** [ids] of mod [modId] as groups in tab order: registered ones by order, then the rest alphabetically. */
    public fun ordered(modId: String, ids: Set<String>): List<HudGroup> =
        ids.map { of(modId, it) }.sortedWith(compareBy<HudGroup> { it.order }.thenBy { it.id })
}

/** Mods by id, for the editor's labels. */
internal object HudMods {
    /** Mod [modId]'s name from its Fabric metadata, or the id when it is not loaded. */
    public fun displayName(modId: String): String =
        runCatching { FabricLoader.getInstance().getModContainer(modId).map { it.metadata.name }.orElse(null) }.getOrNull() ?: modId
}
