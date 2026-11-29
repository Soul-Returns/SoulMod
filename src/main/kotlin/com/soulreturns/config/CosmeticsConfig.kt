package com.soulreturns.config

import kotlinx.serialization.Serializable

/** Cosmetics other Soul users wear ([com.soulreturns.features.cosmetics.Cosmetics], rule://cosmetics). */
@Serializable
data class CosmeticsConfig(
    /** Ask the backend what players around you wear and draw it. Off: nothing is requested and nothing is shown. */
    val enabled: Boolean = false,
)
