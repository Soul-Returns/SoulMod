package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.DungeonFloorProgress
import com.soulreturns.data.hypixel.dungeonTreasures
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale

object DungeonsSection : ProfileSection {
    override val id = "dungeons"
    override val title = "Dungeons"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_skull"

    override fun badge(ctx: ProfileContext): String? = if (ctx.member.hasDungeons) "${ctx.member.catacombsLevel.level}" else null

    fun grade(score: Int): Pair<String, Int> = when {
        score >= 300 -> "S+" to Tokens.Tint.AMBER
        score >= 270 -> "S" to Tokens.Tint.AMBER
        score >= 230 -> "A" to Tokens.Tint.CYAN
        score >= 160 -> "B" to Tokens.Tint.GREEN
        score >= 100 -> "C" to Tokens.Text.SECONDARY
        else -> "D" to Tokens.Text.DIM
    }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val m = ctx.member
            if (!m.hasDungeons) {
                emptyState(KitIcons["sword"], "No dungeon runs yet", "${ctx.name} hasn't entered the Catacombs on ${ctx.profile.cuteName}.")
                return
            }
            val cata = m.catacombsLevel
            val master = ctx.state.get("$id.floorMode") == "master"
            row(gap = 12) {
                text("Catacombs ${cata.level}", Tokens.Type.PAGE_TITLE, wrap = true).grow()
                segmented(listOf("Normal", "Master"), if (master) 1 else 0, "Dungeon mode") {
                    ctx.state.set("$id.floorMode", if (it == 1) "master" else "normal")
                    ctx.refresh()
                }
            }
            val into = (m.catacombsExperience - cata.currentLevelXp).coerceAtLeast(0.0)
            column(gap = 4) {
                progressBar(cata.progress.toFloat(), tint = if (cata.maxed) Tokens.Tint.AMBER else Tokens.Tint.VIOLET, thickness = 5)
                text(if (cata.maxed) "max · ${Format.short(into)} XP past ${cata.level}" else "${Format.short(into)} / ${Format.short(cata.levelSpanXp)} XP",
                    Tokens.Type.DETAIL, Tokens.Text.DIM)
            }
            profileCard("Floor records") {
                val floors = if (master) m.masterCatacombsFloors else m.catacombsFloors
                if (floors.isEmpty()) {
                    emptyState(KitIcons["sword"], if (master) "No Master Mode runs" else "No floor runs")
                } else {
                    grid(Track.repeat(6), gap = 8, rowGap = 12) {
                        for (title in listOf("Floor", "Completions", "Best score", "Fastest", "Fastest S", "Fastest S+")) {
                            text(title, Tokens.Type.CAPTION, Tokens.Text.DIM, wrap = true)
                        }
                        for (floor in floors) floorRow(floor, master)
                    }
                }
            }
            profileCard("Classes") {
                val classes = m.dungeonClasses
                val runs = m.totalDungeonRuns
                val secrets = m.dungeonSecrets
                val treasures = m.dungeonTreasures
                flow(gap = 8) {
                    chip("Class average: ${Format.avg(m.classAverage)}", Tokens.Tint.VIOLET)
                        .tooltip("${classes.count { it.level.maxed }} classes at 50")
                    if (secrets == null) {
                        chip("Secrets: —", Tokens.Text.DIM).tooltip("Not reported for this profile. Hypixel only puts secrets on some profiles.")
                    } else {
                        chip("Secrets: ${Format.num(secrets)}", Tokens.Tint.CYAN)
                            .tooltip("${String.format(Locale.ROOT, "%.1f", secrets.toDouble() / maxOf(1, runs))} per run")
                    }
                    chip("Runs: ${Format.num(runs)}", Tokens.Tint.GREEN)
                        .tooltip(treasures?.let { "${Format.num(it.second)} chests in the last ${it.first} runs" } ?: "Every floor")
                }
                for (c in classes) {
                    row(gap = 8) {
                        text(c.displayName).fixedWidth(70)
                        if (c.selected) chip("PLAYING", Tokens.Tint.CYAN)
                        progressBar(c.level.progress.toFloat(), tint = if (c.level.maxed) Tokens.Tint.AMBER else Tokens.Tint.VIOLET, thickness = 5).grow()
                        text(c.level.level.toString(), Tokens.Type.TOOL_TITLE).fixedWidth(24)
                    }
                }
            }
        }
    }

    private fun KitBuilder.floorRow(f: DungeonFloorProgress, master: Boolean) {
        val played = f.completions > 0
        val name = if (master) "M${f.tier}" else if (f.tier == 0) "Entrance" else "F${f.tier}"
        val color = if (played) Tokens.Text.PRIMARY else Tokens.Text.FAINT
        text(name, color = color, wrap = true)
        text(if (played) Format.num(f.completions) else "—", color = color, wrap = true)
        if (played && f.bestScore > 0) {
            val (grade, tint) = grade(f.bestScore)
            text("$grade ${f.bestScore}", color = tint, wrap = true)
        } else {
            text("—", color = color)
        }
        text(time(f.fastestTimeMs), color = color, wrap = true)
        text(time(f.fastestSTimeMs), color = color, wrap = true)
        text(time(f.fastestSPlusTimeMs), color = color, wrap = true)
    }

    private fun time(ms: Long): String = if (ms > 0) Format.dur(ms) else "—"
}
