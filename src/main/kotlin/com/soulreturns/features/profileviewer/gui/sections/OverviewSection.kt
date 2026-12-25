package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.KUUDRA_TIERS
import com.soulreturns.data.hypixel.KUUDRA_TIER_NAMES
import com.soulreturns.data.hypixel.HotmTreeClient
import com.soulreturns.data.hypixel.activeMemberCount
import com.soulreturns.data.hypixel.bankBalance
import com.soulreturns.data.hypixel.bestiaryMilestone
import com.soulreturns.data.hypixel.fairySouls
import com.soulreturns.data.hypixel.firstJoinMs
import com.soulreturns.data.hypixel.hotm
import com.soulreturns.data.hypixel.kuudraCompletions
import com.soulreturns.data.hypixel.magicalPower
import com.soulreturns.data.hypixel.purse
import com.soulreturns.data.hypixel.selectedPower
import com.soulreturns.features.mining.mineshaft.MineshaftStats
import com.soulreturns.features.pets.PetState
import com.soulreturns.features.profileviewer.MarketValueEstimates
import com.soulreturns.features.profileviewer.gui.LocalSoulCards
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.ProfileViewerState
import com.soulreturns.features.profileviewer.gui.SoulCards
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*
import net.minecraft.world.item.ItemStack
import java.util.Locale

object OverviewSection : ProfileSection {
    override val id = "overview"
    override val title = "Overview"
    override val group = ProfileSection.GROUP_TOP
    override val icon = "pv_home"

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val gear = if (ctx.member.apiAccessDisabled) null else GearSection.view(ctx)
            val compact = ctx.width < 550
            box(Tokens.Radius.TILE, 0x22A78BFA, ring = Tokens.Surface.CONTROL, gap = if (compact) 10 else 20) {
                ctx.figure?.preview(this, if (compact) 92 else 125, gear?.armor, gear == null)
                column(gap = 7) { identity(ctx) }.grow()
                column(gap = 5, align = Align.END) { market(ctx) }.fixedWidth(if (compact) 105 else 158)
            }.padHV(16, 10)
            grid(Track.repeat(if (ctx.width < 625) 2 else 4), gap = 9) { headlines(ctx) }
            grid(Track.repeat(if (ctx.width >= 745) 3 else 2), gap = 10) {
                column { equipped(ctx, gear) }
                column { skills(ctx) }
                column(gap = 10) {
                    highlights(ctx)
                    soul(ctx)
                }
            }
        }
    }

    private fun KitBuilder.identity(ctx: ProfileContext) {
        val member = ctx.member
        val mode = when (val gameMode = ctx.profile.gameMode) {
            null, "" -> "Classic"
            "island" -> "Stranded"
            else -> gameMode.replaceFirstChar { it.uppercase() }
        }
        val members = ctx.profile.activeMemberCount
        row(gap = 8) {
            text(ctx.name, Type.PAGE_TITLE).shrinks().tooltip(ctx.name)
            chip(mode, Tint.VIOLET).tooltip(when (mode) {
                "Ironman" -> "No trading, auctions or bazaar."
                "Stranded" -> "Alone on one island."
                "Bingo" -> "A seasonal profile with goals."
                else -> "$mode profile"
            })
            if (ctx.width > 640) chip(if (ctx.isSelf) "You" else ctx.profile.cuteName, Tint.CYAN)
        }
        val details = buildList {
            if (ctx.isSelf || ctx.width <= 640) add(ctx.profile.cuteName)
            member.firstJoinMs?.let { add("Since ${Format.date(it)}") }
            member.selectedDungeonClass?.let { add("${it.replaceFirstChar { c -> c.uppercase() }} main") }
            if (members > 1) add("Co-op · $members")
        }.joinToString(" · ")
        if (details.isNotEmpty()) text(details, Type.DETAIL, Tokens.Text.DIM, wrap = true)
        val level = member.skyblockLevel?.level
        if (level == null) {
            text("SkyBlock Level —", Type.TITLE, Tokens.Text.DIM).tooltip("Not in the response")
        } else {
            val xp = (member.skyblockExperience - level * 100).toInt().coerceIn(0, 100)
            row(gap = 4) {
                text("SkyBlock Level $level", Type.TITLE, Format.levelColor(level))
                spacer()
                text("$xp / 100 XP", Type.DETAIL)
            }
            progressBar(xp / 100f, tint = Tint.CYAN).label("SkyBlock level").tooltip("$xp / 100 XP to ${level + 1}")
        }
    }

    private fun KitBuilder.market(ctx: ProfileContext) {
        val state = MarketValueEstimates.get(ctx.profile, ctx.member)
        val estimate = state.estimate
        caption("Market value")
        val style = if (ctx.width < 650) Type.PAGE_TITLE else Type.DISPLAY
        when {
            estimate != null -> text(Format.short(estimate.total), style, Tint.AMBER).tooltip(Format.num(estimate.total))
            state.noPrices -> text("—", style, Tokens.Text.DIM)
            else -> skeleton(80, 20)
        }
        val description = when {
            state.noPrices -> "Prices couldn't be loaded from Soul's server."
            estimate == null -> "Pricing the items…"
            estimate.itemsHidden -> "Coins and pets only. Inventory API off."
            else -> "Estimated at base prices. Each item counts once."
        }
        link("Breakdown") {
            ctx.tree.dialog("Market value", description, actions = listOf(DialogAction("Done", DialogRole.PRIMARY))) {
                if (estimate != null) {
                    for (part in estimate.parts) profileStat(part.label, coins(part.coins), color = Tint.AMBER)
                    profileStat("Total", coins(estimate.total), color = Tint.AMBER)
                    for (hidden in estimate.hidden) text("$hidden, not counted", Type.DETAIL, Tokens.Text.DIM, wrap = true)
                    if (estimate.unpriced > 0) {
                        val noun = if (estimate.unpriced == 1) "item" else "items"
                        text("${Format.num(estimate.unpriced)} $noun without a price", Type.DETAIL, Tokens.Text.DIM)
                    }
                    text("Enchantments, stars and upgrades are not priced.", Type.DETAIL, Tokens.Text.DIM, wrap = true)
                }
            }
        }.tooltip(description)
    }

    private fun KitBuilder.headlines(ctx: ProfileContext) {
        val m = ctx.member
        fun metric(section: ProfileSection, title: String, glyph: String, tint: Int, value: String?, detail: String) {
            tile(tint, icon(if (value == null) "lock" else glyph), title, arrow = ctx.width >= 760, onClick = { ctx.open(section.id) }) {
                text(value ?: "Hidden", if (section == SlayersSection) Type.TITLE else Type.PAGE_TITLE, tint)
            }.pad(10).tooltip(detail)
        }
        val avg = m.skillAverageCapped(ctx.caps)
        val skills = m.skillsCapped(ctx.caps).filterNot { it.def.cosmetic }
        metric(SkillsSection, "Skill average", "chart", Tint.GREEN, avg?.let { Format.avg(it) },
            if (avg == null) "Skills API off" else "${skills.count { it.level.maxed }} of ${skills.size} skills maxed. Excludes cosmetic skills and uses this profile's Farming and Taming caps.")
        val cata = m.catacombsLevel
        val classes = String.format(Locale.ROOT, "%.1f", m.classAverage)
        metric(DungeonsSection, "Catacombs", "sword", Tint.VIOLET, cata.level.toString(),
            "Class average $classes · ${if (cata.maxed) "Maxed" else Format.pct(cata.progress)}")
        metric(SlayersSection, "Slayers", "skull", Tint.PINK, SlayersSection.all(ctx).joinToString(" · ") { it.level.level.toString() },
            "${Format.short(m.totalSlayerXp)} XP in total")
        val power = m.magicalPower
        metric(AccessoriesSection, "Magical Power", "gem", Tint.AMBER, power?.let { Format.num(it) },
            if (power == null) "Inventory API off" else m.selectedPower?.let { "${it.replaceFirstChar { c -> c.uppercase() }} power" } ?: "No power selected")
    }

    private fun KitBuilder.equipped(ctx: ProfileContext, gear: GearSection.View?) {
        surface(SurfaceStyle.TILE, gap = 8) {
            sectionHeader("Equipped") { link("All gear") { ctx.open(GearSection.id) } }
            if (gear == null) {
                text("Inventory API off", color = Tokens.Text.DIM).tooltip("${ctx.possessive} gear is hidden.")
            } else {
                if (gear.equipped.ready) caption(GearSection.setName(gear.armor))
                if (gear.equipped.loading) skeletonLines(4) else {
                    for (i in 0 until 4) {
                        val armor = gear.armor.getOrNull(i)
                        val equipment = gear.equipment.getOrNull(i)
                        row(gap = 6) {
                            slot(ctx, armor)
                            slot(ctx, equipment)
                            column {
                                if (armor == null) text("Empty", color = Tokens.Text.DIM)
                                else mcText(GearSection.plainName(armor), wrap = false)
                                if (equipment != null) mcText(GearSection.plainName(equipment), Type.DETAIL, Tokens.Text.DIM, wrap = false)
                            }.grow()
                        }
                    }
                }
                if (gear.equipped.failed) text("Some equipment couldn't be read.", Type.DETAIL, Tokens.Text.DIM, wrap = true)
                caption("Weapons")
                when {
                    gear.weaponsPart.loading -> skeletonLines(2)
                    gear.weapons.isEmpty() -> text("None found", Type.DETAIL, Tokens.Text.DIM)
                    else -> for (weapon in gear.weapons.take(6)) row(gap = 8) {
                        slot(ctx, weapon.stack)
                        mcText(GearSection.plainName(weapon.stack), wrap = false).grow().tooltip(weapon.where)
                    }
                }
            }
            val active = PetState.apiPets(ctx.member).filter { it.active }
            if (active.isNotEmpty()) {
                val pets = PetsSection.rows(active, PetsSection.liveReader(ctx), PetsSection.headReader(ctx), heldName = PetsSection::heldName)
                pets.firstOrNull()?.let { pet ->
                    row(gap = 8) {
                        petTile(pet, 21)
                        column(gap = 2) {
                            text("${pet.name} · Lv ${pet.level}", Type.TOOL_TITLE, pet.color)
                            text(pet.held?.let { "Holding $it" } ?: "No pet item", Type.DETAIL, Tokens.Text.DIM)
                            progressBar(pet.fraction, tint = if (pet.maxed) Tint.AMBER else Tint.VIOLET, thickness = 4)
                        }.grow()
                    }.onClick { ctx.open(PetsSection.id) }
                }
            }
        }.pad(12)
    }

    private fun KitBuilder.slot(ctx: ProfileContext, stack: ItemStack?) {
        if (stack == null) itemSlot(ItemStack.EMPTY, size = 21)
        else itemSlot(stack, size = 21) { GearSection.inspect(ctx, stack, "Overview") }
    }

    private fun KitBuilder.skills(ctx: ProfileContext) {
        surface(SurfaceStyle.TILE, gap = 8) {
            sectionHeader("Skills") { link("Details") { ctx.open(SkillsSection.id) } }
            val skills = ctx.member.skillsCapped(ctx.caps).filterNot { it.def.cosmetic }
            if (skills.isEmpty()) text("Skills API off", color = Tokens.Text.DIM).tooltip("${ctx.possessive} skills are hidden.")
            for (skill in skills) {
                val level = skill.level
                row(gap = 8) {
                    text(skill.def.displayName).fixedWidth(68)
                    progressBar(level.progress.toFloat(), tint = if (level.maxed) Tint.AMBER else Tint.VIOLET, thickness = 5).grow().label(skill.def.displayName)
                    text(level.level.toString(), Type.TOOL_TITLE, if (level.maxed) Tint.AMBER else Tokens.Text.DIM).fixedWidth(20)
                }.fixedHeight(19).onClick { ctx.open(SkillsSection.id) }
            }
        }.pad(12)
    }

    private fun KitBuilder.highlights(ctx: ProfileContext) {
        val member = ctx.member
        profileCard("Highlights") {
            fun highlight(title: String, value: String, glyph: String, section: ProfileSection, color: Int? = null, sub: String? = null) {
                listRow(title, sub, icon(glyph), trailing = { text(value, Type.TOOL_TITLE, color) }, onClick = { ctx.open(section.id) })
            }
            val master = member.masterCatacombsFloors.lastOrNull { it.completions > 0 }
            val best = master ?: member.catacombsFloors.lastOrNull { it.completions > 0 }
            if (best != null) {
                val (grade, color) = DungeonsSection.grade(best.bestScore)
                val name = if (master != null) "M${best.tier}" else if (best.tier == 0) "Entrance" else "F${best.tier}"
                val time = if (best.fastestSPlusTimeMs > 0) Format.dur(best.fastestSPlusTimeMs) else null
                highlight("Best floor", "$name · $grade", "sword", DungeonsSection, color, time)
            }
            member.dungeonSecrets?.let { highlight("Secrets", Format.num(it), "sword", DungeonsSection) }
            val kuudra = member.kuudraCompletions
            KUUDRA_TIERS.lastOrNull { (kuudra[it] ?: 0) > 0 }?.let { tier ->
                val count = kuudra[tier] ?: 0
                highlight("Kuudra", Format.num(count), "sun", CrimsonIsleSection, sub = KUUDRA_TIER_NAMES[tier])
            }
            val tree = HotmTreeClient.tree
            member.hotm?.let { if (tree.available) highlight("HOTM", "Tier ${tree.tierOf(it.xp)}", "pick", MiningSection) }
            member.bestiaryMilestone?.let { highlight("Bestiary milestone", Format.num(it), "book", BestiarySection) }
            member.fairySouls?.let { highlight("Fairy Souls", Format.num(it), "grid", MiscSection) }
            member.purse?.let { profileStat("Purse", coins(it), color = Tint.AMBER) }
            val bank = ctx.profile.bankBalance
            profileStat("Bank", bank?.let { coins(it) } ?: "Banking API off", color = if (bank == null) Tokens.Text.DIM else Tint.AMBER)
        }
    }

    private fun KitBuilder.soul(ctx: ProfileContext) {
        val local = if (ctx.isSelf) LocalSoulCards.overviewRows(ctx) else emptyList()
        val all = ctx.soulNamespace("mineshaft")?.let { MineshaftStats.from(it) }
        val mines = all?.let { it.forProfile(ctx.profile.profileId) ?: it }?.takeIf { it.totalVisits > 0 }
        val loading = ctx.soulState == ProfileViewerState.SOUL_LOADING && local.isEmpty()
        val sub = when {
            loading -> "Loading…"
            mines != null -> "${Format.num(mines.totalVisits)} mineshafts"
            ctx.isSelf -> if (ctx.shareSoulStats) "Shared" else "Private"
            ctx.soulState == ProfileViewerState.SOUL_SHARED_EMPTY || ctx.soulState == ProfileViewerState.SOUL_DATA -> "Shared"
            ctx.soulState == ProfileViewerState.SOUL_PRIVATE -> "Private"
            ctx.soulState == ProfileViewerState.SOUL_NOT_A_USER -> "Not a Soul user"
            else -> "Unavailable"
        }
        tile(Tint.VIOLET, icon("spark"), "Soul", sub, compact = true, onClick = { ctx.open(SoulSection.id) })
        if (loading) {
            skeletonLines(3)
        } else if (mines == null && local.isEmpty()) {
            SoulCards.empty(this, ctx, compact = true)
        } else {
            surface(SurfaceStyle.TILE, gap = 4) {
                if (ctx.isSelf) chip(if (ctx.shareSoulStats) "Shared" else "Private", Tint.VIOLET)
                else caption("Shared by ${ctx.name}")
                if (mines != null) {
                    profileStat("Littlefoot found", "${Format.num(mines.littlefootFound)} (${Format.pct(mines.littlefootFindRate)})")
                    mines.byCorpse["VANGUARD"]?.let { profileStat("Vanguard per visit", Format.pct(it.spawnRate)) }
                }
                if (local.isNotEmpty()) caption("Only you")
                for ((name, value) in local) {
                    listRow(name, sub = value, wrap = true, onClick = { ctx.open(SoulSection.id) })
                }
            }.pad(12)
        }
    }

    private fun coins(value: Double): String = if (value >= 1e4) Format.short(value) else Format.num(value)
}
