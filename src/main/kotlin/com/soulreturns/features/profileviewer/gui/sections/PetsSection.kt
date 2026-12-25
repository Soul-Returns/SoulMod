package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.autopetRuleCount
import com.soulreturns.data.hypixel.katTypesSacrificed
import com.soulreturns.data.hypixel.petMarketKey
import com.soulreturns.data.hypixel.petScore
import com.soulreturns.data.items.ItemCatalogClient
import com.soulreturns.data.items.ItemIcons
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.data.skyblock.SkyblockRarity
import com.soulreturns.features.pets.ApiPet
import com.soulreturns.features.pets.PetItems
import com.soulreturns.features.pets.PetHeads
import com.soulreturns.features.pets.PetLevels
import com.soulreturns.features.pets.PetState
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.MessageDetector
import net.minecraft.world.item.ItemStack

/**
 * The active pet and every pet (mock `petsSec`): level from XP with the Pet HUD's own math (`PetLevels`),
 * held item and skin, the pet score, Kat's care and the autopet rules. The pets themselves come from
 * `pets_data.pets[]` through `PetState.apiPets`; for you, XP the Pet HUD read live is newer and wins.
 */
object PetsSection : ProfileSection {
    override val id = "pets"
    override val title = "Pets"
    override val group = ProfileSection.GROUP_ITEMS
    override val icon = "pv_paw"

    override fun badge(ctx: ProfileContext): String = PetState.apiPets(ctx.member).size.toString()

    // ------------------------------------------------------------------ data

    /** One pet, with its level worked out. */
    internal class PetRow(
        val name: String,
        val rarity: SkyblockRarity?,
        val level: Int,
        val maxLevel: Int,
        val maxed: Boolean,
        val into: Double,
        val need: Long,
        val overflow: Double,
        val xp: Double,
        /** The held item's display name, null when it holds none. */
        val held: String?,
        /** The skin's display name, null without one. */
        val skin: String?,
        val active: Boolean,
        /** The XP is the Pet HUD's live reading, not the API's. */
        val live: Boolean,
        /** The market key (`TYPE;tier`), null for an unknown tier. */
        val priceKey: String?,
        /** The pet's real head ([PetHeads]), null = the rarity tile. */
        val head: ItemStack? = null,
        /** The held item's icon ([ItemIcons]), null = text only. */
        val heldIcon: ItemStack? = null,
    ) {
        val fraction: Float get() = if (maxed) 1f else if (need > 0) (into / need).toFloat().coerceIn(0f, 1f) else 0f
        val color: Int get() = rarity?.color ?: Tokens.Text.PRIMARY
    }

    /** A Tier Boost held item lifts the shown rarity one step (the base tier stays the market key's). */
    private fun shownRarity(tier: String?, heldItem: String?): SkyblockRarity? {
        val base = SkyblockRarity.forName(tier)
        if (base != null && heldItem == "PET_ITEM_TIER_BOOST") return SkyblockRarity.entries.getOrNull(base.ordinal + 1) ?: base
        return base
    }

    /**
     * Every pet of [pets] as a row. [live] gives the Pet HUD's XP reading for a pet (null = none); it counts only
     * when it is ahead of the API's. [heldName] turns a held item id into its display name, [head] gives a pet's
     * head and [heldIcon] a held item's icon (both null when unknown).
     */
    internal fun rows(
        pets: List<ApiPet>,
        live: (ApiPet) -> Double?,
        head: (ApiPet) -> ItemStack? = { null },
        heldIcon: (String) -> ItemStack? = { null },
        heldName: (String) -> String,
    ): List<PetRow> = pets.map { p ->
        val name = PetItems.titleOf(p.type)
        val rarity = shownRarity(p.tier, p.heldItem)
        val liveXp = live(p)?.takeIf { it > p.exp }
        val xp = liveXp ?: p.exp
        val lv = PetLevels.levelOf(xp, rarity, name)
        PetRow(
            name = name, rarity = rarity, level = lv.level, maxLevel = PetLevels.maxLevel(name), maxed = lv.maxed,
            into = lv.into, need = lv.need, overflow = lv.overflow, xp = xp,
            held = p.heldItem?.let(heldName),
            skin = p.skin?.let { PetItems.titleOf(it.removePrefix("PET_SKIN_")) },
            active = p.active, live = liveXp != null, priceKey = petMarketKey(p.type, p.tier, lv.level),
            head = head(p), heldIcon = p.heldItem?.let(heldIcon),
        )
    }

    private val RARITY_ORDER = listOf("MYTHIC", "LEGENDARY", "EPIC", "RARE", "UNCOMMON", "COMMON")

    /** The mock's three sorts: level (then XP), rarity (then level), name; [query] filters by name. */
    internal fun sorted(rows: List<PetRow>, sort: String, query: String): List<PetRow> {
        val list = rows.filter { query.isEmpty() || it.name.lowercase().contains(query) }
        val byLevel = compareByDescending<PetRow> { it.level }.thenByDescending { it.xp }
        val comparator: Comparator<PetRow> = if (sort == "name") {
            compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        } else if (sort == "rarity") {
            compareBy<PetRow> { r -> r.rarity?.name?.let { RARITY_ORDER.indexOf(it) } ?: -1 }.thenByDescending { it.level }
        } else {
            byLevel
        }
        return list.sortedWith(comparator)
    }

    /** The Pet HUD's reading only counts for your own profile that is also the one you are playing. */
    private fun playing(ctx: ProfileContext) = ctx.isSelf && ctx.profile.cuteName.equals(SkyblockProfileState.current, ignoreCase = true)

    internal fun liveReader(ctx: ProfileContext): (ApiPet) -> Double? {
        if (!playing(ctx)) return { null }
        return { p -> p.uuid?.let { PetState.tracker.record(it) }?.takeIf { it.expLive }?.exp }
    }

    /** Real heads; the head a Pets menu showed counts only for the profile you are playing (the Pet HUD's records). */
    internal fun headReader(ctx: ProfileContext): (ApiPet) -> ItemStack? {
        val own = playing(ctx)
        return { p -> PetHeads.icon(p.type, p.tier, p.skin, if (own) p.uuid?.let { PetState.tracker.record(it) }?.icon else null) }
    }

    internal fun heldIcon(id: String): ItemStack? = ItemIcons.icon(id)

    internal fun heldName(id: String): String {
        val named = ItemCatalogClient.byId(id)?.displayName?.takeIf { it.isNotBlank() }?.let(MessageDetector::stripColorCodes)
        return named ?: PetItems.titleOf(id)
    }

    private val sorts = listOf("level", "rarity", "name")
    private val labels = listOf("Level", "Rarity", "Name")

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        val pets = rows(PetState.apiPets(ctx.member), liveReader(ctx), headReader(ctx), ::heldIcon, ::heldName)
        render(ctx, ui, pets)
    }

    internal fun render(ctx: ProfileContext, ui: KitBuilder, rows: List<PetRow>) {
        with(ui) {
            val active = rows.firstOrNull { it.active }
            val value = rows.sumOf { r -> r.priceKey?.let { PriceCache.value(it) } ?: 0L }
            val tracks = if (ctx.width >= 575) listOf(Track.fr(), Track.px(238)) else listOf(Track.fr())
            grid(tracks, gap = 10) {
                profileCard("Active pet") {
                    if (active == null) emptyState(KitIcons["paw"], "No active pet") else hero(active)
                }
                profileCard("Pet facts") {
                    profileStat("Pets", "${rows.size} · ${rows.count { it.maxed }} max level")
                    column {
                        profileStat("Pet score", ctx.member.petScore?.let { Format.num(it) } ?: "—")
                    }.tooltip("leveling.highest_pet_score")
                    column {
                        profileStat("Kat pet care", "${ctx.member.katTypesSacrificed.coerceAtMost(10)} of 10 types")
                    }.tooltip("Each unique pet type sacrificed to Kat raises the Taming cap by 1")
                    profileStat("Autopet rules", Format.num(ctx.member.autopetRuleCount))
                    profileStat("Pets value", if (value > 0) Format.short(value) else "—", color = Tokens.Tint.AMBER)
                }
            }

            val sort = ctx.state.get("$id.sort") ?: "level"
            val query = ctx.state.text("$id.query")
            val shown = sorted(rows, sort, query.trim().lowercase())
            profileCard("Pet collection") {
                flow(8) {
                    segmented(labels, sorts.indexOf(sort), "Sort pets") {
                        ctx.state.set("$id.sort", sorts[it])
                        ctx.refresh()
                    }
                    row(6) {
                        textField(query, "Filter pets", KitIcons["search"]) {
                            ctx.state.set("$id.query", it)
                            ctx.refresh()
                        }.fixedWidth(168).key("$id.query")
                        if (query.isNotBlank()) badge(shown.size)
                    }
                }
                if (shown.isEmpty()) {
                    if (query.isBlank()) emptyState(KitIcons["paw"], "No pets on this profile")
                    else emptyState(KitIcons["search"], "No pets match", "Try another name.")
                } else {
                    grid(Track.repeat(((ctx.width - 14) / 284).coerceAtLeast(1)), gap = 10) {
                        for (pet in shown) {
                            column(2) {
                                val detail = buildString {
                                    if (pet.active) append("Lv ${pet.level}")
                                    else append(pet.rarity?.name?.let(PetItems::titleOf) ?: "Unknown rarity")
                                    if (!pet.maxed) append(" · ${Format.pct(pet.fraction.toDouble(), 0)}")
                                    pet.held?.let { append(" · $it") }
                                }
                                listRow(
                                    pet.name, detail, selected = pet.active,
                                    leading = { petTile(pet, 28) },
                                    trailing = {
                                        if (pet.active) chip("ACTIVE", Tokens.Tint.GREEN)
                                        else text("Level ${pet.level}", Tokens.Type.TITLE, Tokens.Tint.AMBER)
                                    },
                                )
                                progressBar(pet.fraction, tint = if (pet.maxed) Tokens.Tint.GREEN else pet.color, thickness = 3)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun KitBuilder.hero(p: PetRow) {
        row(12) {
            petTile(p, 46)
            column(5) {
                flow(6) {
                    text(p.name, Tokens.Type.TITLE, p.color)
                    text("Lv ${p.level}" + if (p.maxed) "" else " of ${p.maxLevel}", Tokens.Type.DETAIL)
                    if (p.live) chip("SOUL · LIVE XP", Tokens.Tint.VIOLET)
                        .tooltip("Your pet XP from the tab list and chat, newer than Hypixel's (Pet HUD cache).")
                }
                progressBar(p.fraction, tint = if (p.maxed) Tokens.Tint.GREEN else p.color)
                val xp = if (p.maxed) {
                    "Max level" + if (p.overflow > 0) " · ${Format.short(p.overflow)} overflow XP" else ""
                } else {
                    "${Format.num(p.into)} / ${Format.num(p.need)} XP to level ${p.level + 1}"
                }
                text(xp, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
                row(4) {
                    p.heldIcon?.let { itemIcon(it, 12) }
                    val held = p.held?.let { "Holding $it" } ?: "No pet item"
                    text(held + (p.skin?.let { " · $it skin" } ?: ""), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).grow()
                }
            }.grow()
        }
    }
}

internal fun KitBuilder.petTile(p: PetsSection.PetRow, size: Int) {
    val rgb = p.color and 0x00FFFFFF
    box(4f, rgb or 0x2E000000, rgb or (0xB0 shl 24)) {
        if (p.head != null) itemIcon(p.head, size - 6)
        else icon(KitIcons["paw"], size - 6, p.color)
    }.pad(3).sized(size, size).tooltip {
        title("[Lvl ${p.level}] ${p.name}")
        if (p.maxed) {
            line("MAX LEVEL", Tokens.Tint.CYAN)
            if (p.overflow > 0) line("${Format.num(p.overflow)} overflow XP")
        } else {
            line("Progress to Level ${p.level + 1}: ${Format.pct(p.fraction.toDouble())}", Tokens.Tint.AMBER)
            line("${Format.num(p.into)} / ${Format.short(p.need)} XP")
        }
        p.held?.let { line("Held Item: $it", Tokens.Tint.AMBER) }
        p.skin?.let { line("Skin: $it", Tokens.Tint.PINK) }
        line(p.rarity?.name ?: "COMMON", p.color)
    }
}
