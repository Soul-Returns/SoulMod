package com.soulreturns.soulkit.motion

import com.soulreturns.soulkit.settings.SoulKitSettings

/** Runs [block] with the reduce-motion setting on, and restores it off afterwards. */
internal fun <T> withReducedMotion(block: () -> T): T {
    SoulKitSettings.update { it.copy(reduceMotion = true) }
    try {
        return block()
    } finally {
        SoulKitSettings.update { it.copy(reduceMotion = false) }
    }
}
