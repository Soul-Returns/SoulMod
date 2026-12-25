package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.features.mining.mineshaft.MineshaftStatsSection
import com.soulreturns.features.profileviewer.gui.LocalSoulCards
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.ProfileViewerState
import com.soulreturns.features.profileviewer.gui.SoulCards
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object SoulSection : ProfileSection {
    override val id = "soul"
    override val title = "Soul"
    override val group = ProfileSection.GROUP_SOUL
    override val icon = "pv_soul"
    override val subtitle = "What Soul recorded, which Hypixel doesn't track"

    override fun muted(ctx: ProfileContext): Boolean = ctx.soulState != ProfileViewerState.SOUL_DATA

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val state = ctx.soulState
            val loading = state == ProfileViewerState.SOUL_LOADING
            val data = state == ProfileViewerState.SOUL_DATA
            if (!ctx.isSelf && !data && !loading) {
                SoulCards.empty(this, ctx, compact = false)
                return
            }
            if (ctx.isSelf) {
                surface(SurfaceStyle.TILE, gap = 4) {
                    sectionHeader("Share my Soul stats") {
                        toggle(ctx.shareSoulStats, "Share my Soul stats") {
                            ctx.setShareSoulStats(it)
                            ctx.refresh()
                        }
                    }
                    text("Other Soul users can see what Soul records while sharing is on. Stats marked Only you never leave your computer.", color = Tokens.Text.SECONDARY, wrap = true)
                }.pad(12)
            } else {
                text("Soul records these stats while ${ctx.name} plays. They can turn sharing off at any time.", color = Tokens.Text.SECONDARY, wrap = true)
            }
            if (loading) SoulCards.namespace(this, ctx, "Glacite Mineshafts") { repeat(4) { skeleton() } }
            for ((key, payload) in ctx.soulNamespaces) {
                if (key == "mineshaft" && MineshaftStatsSection.card(this, ctx, payload, full = true)) continue
                SoulCards.generic(this, ctx, key, payload)
            }
            if (ctx.isSelf) LocalSoulCards.all(this, ctx, showEmpty = data || loading)
        }
    }
}
