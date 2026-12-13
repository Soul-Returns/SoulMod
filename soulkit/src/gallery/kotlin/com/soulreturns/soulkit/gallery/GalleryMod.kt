package com.soulreturns.soulkit.gallery

import net.fabricmc.api.ClientModInitializer

/** The dev-only soulkit-gallery mod's client entrypoint: `/soulkit [page]`, the examples and `/soulkit slowmo`. */
internal object GalleryMod : ClientModInitializer {
    override fun onInitializeClient() {
        Gallery.register()
    }
}
