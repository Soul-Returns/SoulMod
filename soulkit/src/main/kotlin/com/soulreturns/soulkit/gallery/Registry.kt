package com.soulreturns.soulkit.gallery

/** The rail's groups, in order; every [Page.group] is one of them. */
internal val GROUPS: List<String> = listOf("Foundations", "Inputs", "Structure", "Feedback", "Minecraft", "Examples")

/**
 * Every gallery page, grouped by [GROUPS] (within a group in the order of the lists below). Each component area keeps
 * its pages in its own file, so they can grow independently.
 */
internal val PAGES: List<Page> =
    (CORE_PAGES + INPUT_PAGES + TEXT_PAGES + OVERLAY_PAGES + STRUCTURE_PAGES + DASH_PARTS_PAGES + FEEDBACK_PAGES + PLAYGROUND_PAGES + HUD_PAGES)
        .sortedBy { GROUPS.indexOf(it.group) }
