package com.soulreturns.soulkit.gallery

/** The rail's groups, in order; every [Page.group] is one of them. */
internal val GROUPS: List<String> = listOf("Foundations", "Inputs", "Structure", "Feedback", "Minecraft", "Examples")

/**
 * Every gallery page, grouped by [GROUPS] (within a group in the order of the lists below). Each component area keeps
 * its pages in its own file, so they can grow independently.
 */
internal val PAGES: List<Page> =
    (CORE_PAGES + INPUT_PAGES + TEXT_PAGES + OVERLAY_PAGES + STRUCTURE_PAGES + SETTINGS_PARTS_PAGES + DASH_PARTS_PAGES + FEEDBACK_PAGES + PLAYGROUND_PAGES + HUD_PAGES)
        .sortedBy { GROUPS.indexOf(it.group) }

/**
 * The docs guide page (`soulkit/docs`) that explains page [id] of [group], as the gallery names it under the title:
 * the guide's title and the page's file name.
 */
internal fun guideFor(id: String, group: String): String =
    if (id == "motion") {
        "Concepts › Motion (motion.md)"
    } else if (id == "text") {
        "Concepts › Text and fonts (text-and-fonts.md)"
    } else if (group == "Foundations") {
        "Concepts › Theming and tokens (theming.md)"
    } else if (group == "Inputs") {
        "Components › Inputs (components-inputs.md)"
    } else if (group == "Structure") {
        "Components › Structure (components-structure.md)"
    } else if (group == "Feedback") {
        "Components › Feedback (components-feedback.md)"
    } else if (group == "Minecraft") {
        "Components › Minecraft parts (components-minecraft.md)"
    } else if (id == "hud-framework") {
        "HUDs and settings › HUDs (huds.md)"
    } else if (id == "playground") {
        "Start › Getting started (getting-started.md)"
    } else {
        "Recipes › A dashboard-like bento (recipe-bento.md)"
    }
