package com.soulreturns.config.migrations

import com.soulreturns.config.ConfigCodec
import com.soulreturns.soulkit.hud.HudEditorSettings
import com.soulreturns.soulkit.hud.HudHandover
import com.soulreturns.soulkit.hud.HudTransform
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull

/**
 * Version 26: every HUD placement, the action bar's custom-position switch and the Move GUI settings moved to
 * SoulKit's own file (`config/soulkit/huds.json`). [extract] reads them from a version-25 file for
 * [com.soulreturns.config.ConfigManager] to hand over ([com.soulreturns.soulkit.hud.HudPlacements.adopt]);
 * [migrate] drops them from Soul's file. The handover is saved before Soul's file is, so a crash in between
 * keeps the old file and repeats this harmlessly.
 */
object HudHandoverMigration {
    /** The version this step migrates from. */
    const val FROM = 25

    private const val SOUL = "soul"
    private const val KIT = "soulkit"

    /** Where a placement lived in Soul's file and the HUD that reads it now. */
    private class Place(val path: List<String>, val modId: String, val key: String)

    private val places =
        listOf(
            Place(listOf("general", "actionBarTransform"), SOUL, "action_bar"),
            Place(listOf("general", "chatTransform"), SOUL, "chat"),
            Place(listOf("general", "alertTransform"), KIT, "alert"),
            Place(listOf("general", "toggleSprintHudTransform"), SOUL, "toggle_sprint"),
            Place(listOf("combo", "hud"), SOUL, "combo"),
            Place(listOf("contests", "hudTransform"), SOUL, "contest_hud"),
            Place(listOf("contests", "toastTransform"), SOUL, "contest_toasts"),
            Place(listOf("dungeons", "mapHud"), SOUL, "dungeon_map"),
            Place(listOf("fishing", "trackerHudTransform"), SOUL, "fishing_tracker"),
            Place(listOf("mining", "commissions", "hudTransform"), SOUL, "commissions"),
            Place(listOf("mining", "metalDetector", "hudTransform"), SOUL, "metal_detector_tracker"),
            Place(listOf("mining", "metalDetector", "toolsCounterTransform"), SOUL, "metal_detector_tools"),
            Place(listOf("mining", "mineshaft", "corpsesHudTransform"), SOUL, "mineshaft_corpses"),
            Place(listOf("mining", "nucleus", "hudTransform"), SOUL, "nucleus_tracker"),
            Place(listOf("mining", "nucleus", "checklistTransform"), SOUL, "nucleus_checklist"),
            Place(listOf("mining", "nucleus", "balTransform"), SOUL, "nucleus_bal"),
            Place(listOf("combat", "mobHealth", "hud"), SOUL, "mob_health"),
            Place(listOf("combat", "dragons", "profitHudTransform"), SOUL, "dragon_profit_tracker"),
            Place(listOf("notifications", "hud"), SOUL, "notifications"),
            Place(listOf("petHud", "hud"), SOUL, "pet_hud"),
            Place(listOf("sacks", "hudTransform"), SOUL, "sack_tracker"),
            Place(listOf("scoreboard", "hud"), SOUL, "scoreboard"),
        )

    /** What a version-25 file stored; HUDs it had nothing (or nothing readable) for are simply absent. */
    fun extract(root: Map<String, JsonElement>): HudHandover {
        val placements = LinkedHashMap<String, MutableMap<String, HudTransform>>()
        fun put(modId: String, key: String, element: JsonElement?) {
            val t = decode(element) ?: return
            placements.getOrPut(modId) { LinkedHashMap() }[key] = t
        }
        for (p in places) put(p.modId, p.key, at(root, p.path))
        (at(root, listOf("scoreboard", "activityPositions")) as? JsonObject)?.forEach { (activity, element) ->
            put(SOUL, "scoreboard@$activity", element)
        }

        val options = LinkedHashMap<String, Map<String, Map<String, String>>>()
        (at(root, listOf("general", "actionBarCustomPosition")) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull?.let {
            options[SOUL] = mapOf("action_bar" to mapOf("customPosition" to it.toString()))
        }
        return HudHandover(placements, options, editor(at(root, listOf("general", "moveGui")) as? JsonObject))
    }

    /** The Move GUI settings the file stored, field by field (an unreadable field keeps its default); null when it had none. */
    private fun editor(moveGui: JsonObject?): HudEditorSettings? {
        if (moveGui == null) return null
        fun float(key: String) = (moveGui[key] as? JsonPrimitive)?.takeUnless { it.isString }?.floatOrNull
        fun bool(key: String) = (moveGui[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        val d = HudEditorSettings()
        return HudEditorSettings(
            edgeSnap = float("edgeSnap") ?: d.edgeSnap,
            linkGap = float("linkGap") ?: d.linkGap,
            confirmDetach = bool("confirmDetach") ?: d.confirmDetach,
            openOnSelect = bool("openOnSelect") ?: d.openOnSelect,
            barPinned = bool("barPinned") ?: d.barPinned,
            controlsOpen = bool("controlsOpen") ?: d.controlsOpen,
            controlsAdvanced = bool("controlsAdvanced") ?: d.controlsAdvanced,
        )
    }

    private fun decode(element: JsonElement?): HudTransform? {
        val obj = element as? JsonObject ?: return null
        val link = obj["link"] as? JsonObject
        val target = link?.get("target")
        val fixed = if (link == null || target == null) obj else JsonObject(obj + ("link" to JsonObject(link + ("target" to retarget(target)))))
        return runCatching { ConfigCodec.json.decodeFromJsonElement(HudTransform.serializer(), fixed) }.getOrNull()
    }

    /** `hud:<id>` becomes `hud:soul:<id>` (the alert is SoulKit's own); `vanilla:<id>` and anything else stays. */
    private fun retarget(target: JsonElement): JsonElement {
        val text = (target as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return target
        if (!text.startsWith("hud:")) return target
        val id = text.removePrefix("hud:")
        if (':' in id) return target
        return JsonPrimitive("hud:${if (id == "alert") KIT else SOUL}:$id")
    }

    private fun at(root: Map<String, JsonElement>, path: List<String>): JsonElement? {
        var node: JsonElement? = root[path.first()]
        for (key in path.drop(1)) node = (node as? JsonObject)?.get(key)
        return node
    }

    /** Soul's tree without the fields above. */
    fun migrate(root: Map<String, JsonElement>): Map<String, JsonElement> {
        var tree = root
        for (p in places) tree = tree.without(p.path)
        tree = tree.without(listOf("scoreboard", "activityPositions"))
        tree = tree.without(listOf("general", "actionBarCustomPosition"))
        return tree.without(listOf("general", "moveGui"))
    }

    private fun Map<String, JsonElement>.without(path: List<String>): Map<String, JsonElement> {
        val key = path.first()
        val child = this[key] ?: return this
        if (path.size == 1) return this - key
        val obj = child as? JsonObject ?: return this
        return this + (key to JsonObject(obj.without(path.drop(1))))
    }
}
