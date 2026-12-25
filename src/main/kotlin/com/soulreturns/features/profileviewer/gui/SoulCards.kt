package com.soulreturns.features.profileviewer.gui

import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.util.Locale

object SoulCards {
    fun sharedBy(ctx: ProfileContext): String? = if (ctx.isSelf) null else "· shared by ${ctx.name}"

    fun namespace(ui: KitBuilder, ctx: ProfileContext, title: String, content: KitBuilder.() -> Unit) {
        ui.surface(SurfaceStyle.TILE, gap = 8) {
            sectionHeader(title) {
                chip(if (ctx.isSelf && !ctx.shareSoulStats) "Private" else "Shared", Tokens.Tint.VIOLET)
            }
            if (!ctx.isSelf) text("Shared by ${ctx.name}", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            content()
        }.pad(12)
    }

    fun empty(ui: KitBuilder, ctx: ProfileContext, compact: Boolean) {
        val n = ctx.name
        when (ctx.soulState) {
            ProfileViewerState.SOUL_SELF_EMPTY -> ui.emptyState(
                KitIcons["spark"], "Nothing recorded yet",
                "Soul fills this in while you play: mineshafts, the Crystal Nucleus, fishing and dragons.",
            )
            ProfileViewerState.SOUL_PRIVATE -> ui.emptyState(
                KitIcons["lock"], "Private Soul stats", "$n hasn't shared their Soul stats.",
            )
            ProfileViewerState.SOUL_NOT_A_USER -> ui.emptyState(
                KitIcons["spark"], "$n doesn't use Soul",
                if (compact) "Soul records what Hypixel doesn't track, for players who use it."
                else "Soul records things Hypixel doesn't track, like mineshaft corpse odds. They show up here for players who use Soul and share them.",
            )
            ProfileViewerState.SOUL_SHARED_EMPTY -> ui.emptyState(
                KitIcons["spark"], "Nothing recorded yet", "$n shares their Soul stats, but Soul hasn't recorded anything for them yet.",
            )
            else -> ui.emptyState(KitIcons["refresh"], "Soul stats didn't load", "Soul's server didn't answer. Refresh to try again.")
        }
    }

    /** Display titles for namespaces without their own card; absence only means the key is prettified. */
    val KNOWN_TITLES = mapOf(
        "mineshaft" to "Glacite Mineshafts",
        "fishing" to "Fishing",
        "dragons" to "Dragons",
        "nucleus" to "Crystal Nucleus",
    )

    /** Backend namespaces can ship before their dedicated cards; never drop one. */
    fun generic(ui: KitBuilder, ctx: ProfileContext, key: String, payload: JsonObject) {
        val rows = scalarRows(payload)
        namespace(ui, ctx, KNOWN_TITLES[key] ?: prettify(key)) {
            if (rows.isEmpty()) text("Nothing recorded yet.", color = Tokens.Text.SECONDARY)
            for ((label, value) in rows) {
                row(gap = 8, align = Align.START) {
                    text(label, color = Tokens.Text.SECONDARY, wrap = true).grow().breakAnywhere = true
                    text(value, Tokens.Type.TOOL_TITLE, wrap = true).grow().breakAnywhere = true
                }
            }
            text("Shown as raw stats until Soul adds a dedicated card.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
        }
    }

    /**
     * A payload flattened to label/value rows one level deep; deeper objects and arrays are counted
     * ("12 entries") rather than expanded.
     */
    fun scalarRows(payload: JsonObject, prefix: String = ""): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for ((key, value) in payload) {
            val label = if (prefix.isEmpty()) prettify(key) else "$prefix · ${prettify(key)}"
            if (value is JsonPrimitive) {
                out += label to primitive(value)
            } else if (value is JsonObject) {
                if (prefix.isEmpty()) out += scalarRows(value, prettify(key)) else out += label to "${value.size} field${if (value.size == 1) "" else "s"}"
            } else if (value is JsonArray) {
                out += label to "${value.size} entr${if (value.size == 1) "y" else "ies"}"
            }
        }
        return out
    }

    private fun primitive(value: JsonPrimitive): String {
        value.booleanOrNull?.let { return if (it) "yes" else "no" }
        value.longOrNull?.let { return Format.num(it) }
        value.doubleOrNull?.let { return String.format(Locale.ROOT, "%.2f", it) }
        return value.contentOrNull ?: "—"
    }

    /** `corpses_found` → `Corpses found`. */
    fun prettify(key: String): String =
        key.replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase(Locale.ROOT) }.ifEmpty { key }
}
