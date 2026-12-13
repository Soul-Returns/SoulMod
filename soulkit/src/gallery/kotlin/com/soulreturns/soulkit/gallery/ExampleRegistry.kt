package com.soulreturns.soulkit.gallery

import net.minecraft.client.gui.screens.Screen

/**
 * A full-size example the Examples page lists and `/soulkit <id>` opens: [open] makes its screen; closing it returns to
 * `back` (the gallery when opened from there, else nothing).
 */
internal class Example(
    val id: String,
    val title: String,
    val sub: String,
    val icon: String,
    val tint: Int,
    val open: (back: Screen?) -> Screen,
)

/** Every example, in the Examples page's order: the Bento dashboard's scenes first, then the others. */
internal val EXAMPLES: List<Example> get() = BENTO_EXAMPLES + MORE_EXAMPLES
