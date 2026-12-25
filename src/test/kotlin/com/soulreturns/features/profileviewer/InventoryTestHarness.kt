package com.soulreturns.features.profileviewer

import com.soulreturns.data.hypixel.PlayerIdentity
import com.soulreturns.data.hypixel.SkyblockProfileMember
import com.soulreturns.data.hypixel.SkyblockProfiles
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.ViewState
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class InvRecorder(val state: ViewState = ViewState(), val nodes: List<NodeInfo> = emptyList(), val controls: List<Node> = emptyList()) {
    val texts get() = nodes.map { it.text }
    fun all(): String = texts.joinToString(" ").replace(Regex("§."), "").replace(Regex("\\s+"), " ")
}

internal fun renderProfile(
    ctx: ProfileContext,
    w: Int = 969,
    state: ViewState = ViewState(),
    build: (ProfileContext, KitBuilder) -> Unit,
): Pair<InvRecorder, Int> {
    lateinit var tree: KitTree
    lateinit var content: Node
    tree = KitTree {
        scroll {
            content = column(gap = 10) { build(ctx.copy(width = w, state = state, tree = tree), this) }
        }
    }
    tree.metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
    }
    tree.update(w, 720)
    return InvRecorder(state, tree.inspect(), content.children) to content.h
}

/** Loads a shared fixture with fragment files (`fragments/`) deep-merged into the selected profile's member. */
internal object InvHarness {
    private val json = Json { ignoreUnknownKeys = true }

    private fun resource(path: String): JsonObject =
        json.parseToJsonElement(InvHarness::class.java.getResource(path)!!.readText()).jsonObject

    /** [b] over [a]: objects merge key by key, anything else is replaced. */
    fun merge(a: JsonObject, b: JsonObject): JsonObject {
        val out = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>(a)
        for ((key, value) in b) {
            val old = a[key]
            out[key] = if (old is JsonObject && value is JsonObject) merge(old, value) else value
        }
        return JsonObject(out)
    }

    private fun patched(fixture: JsonObject, fragments: List<JsonObject>): JsonObject {
        val uuid = fixture["uuid"]!!.jsonPrimitive.content
        val profiles = fixture["profiles"]!!.jsonObject
        val list = profiles["profiles"]!!.jsonArray.map { p ->
            val o = p.jsonObject
            if (o["selected"]?.jsonPrimitive?.boolean != true) {
                o
            } else {
                val members = o["members"]!!.jsonObject
                val member = fragments.fold(members[uuid]!!.jsonObject) { acc, fragment -> merge(acc, fragment) }
                JsonObject(o + ("members" to JsonObject(members + (uuid to member))))
            }
        }
        return JsonObject(profiles + ("profiles" to JsonArray(list)))
    }

    fun context(fixture: String, vararg fragments: String): ProfileContext {
        // a section built from this context decodes blobs on a background thread; without the game version that
        // decode fails Minecraft's DataFixers init for every later test class in this JVM
        net.minecraft.SharedConstants.tryDetectVersion()
        net.minecraft.server.Bootstrap.bootStrap()
        val f = resource("/profileviewer/fixtures/$fixture.json")
        val frags = fragments.map { resource("/profileviewer/fragments/$it.json") }
        val identity = PlayerIdentity(f["uuid"]!!.jsonPrimitive.content, f["name"]!!.jsonPrimitive.content)
        val profiles = SkyblockProfiles.from(patched(f, frags))
        val profile = profiles.pick(null)!!
        return ProfileContext(
            identity, profiles, profile, profile.member(identity.uuidUndashed)!!, isSelf = false,
            caps = null, capsLoaded = true, soulAnswer = null,
            nowMs = 1_800_000_000_000L, opener = {}, looker = {},
        )
    }

    fun member(fixture: String, vararg fragments: String): SkyblockProfileMember = context(fixture, *fragments).member

    fun render(ctx: ProfileContext, section: ProfileSection, canvas: InvRecorder = InvRecorder(), w: Int = 969) =
        renderProfile(ctx, w, canvas.state, section::build)
}
