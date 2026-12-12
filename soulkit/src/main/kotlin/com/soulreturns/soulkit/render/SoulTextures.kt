package com.soulreturns.soulkit.render

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.textures.GpuTextureView
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import java.util.function.Supplier
//? if >=26.4 {
/*import net.minecraft.client.renderer.texture.ExternalTextureProvider
import net.minecraft.client.renderer.texture.TextureResources
*///?} else {
import net.minecraft.client.renderer.texture.DynamicTexture
//?}

/**
 * Textures Soul makes from an image (capes, badges, Dark UI, message pictures) and the GPU view of any texture.
 * 26.4 removed DynamicTexture: there the image goes straight to the GPU and its resources are freed on [release].
 * Render thread only.
 */
public object SoulTextures {
    //? if >=26.4 {
    /*private val uploaded = HashMap<Identifier, TextureResources>()
    *///?}

    /** Uploads [image] as texture [id] (nearest filtering, repeat) and takes ownership of the image. */
    public fun upload(id: Identifier, label: Supplier<String>, image: NativeImage) {
        val manager = Minecraft.getInstance().textureManager
        //? if >=26.4 {
        /*val resources = image.use { TextureResources.from2dImage(label, it) }
        manager.registerProvider(id, ExternalTextureProvider(resources))
        uploaded.put(id, resources)?.close()
        *///?} else {
        manager.register(id, DynamicTexture(label, image))
        //?}
    }

    /** Frees texture [id]. */
    public fun release(id: Identifier) {
        Minecraft.getInstance().textureManager.release(id)
        //? if >=26.4
        //uploaded.remove(id)?.close()
    }

    /** The GPU view of texture [id], loaded on first use when it is a resource. */
    public fun view(id: Identifier): GpuTextureView =
        //? if >=26.4 {
        /*Minecraft.getInstance().textureManager.getTexture(id).textureView()
        *///?} else {
        Minecraft.getInstance().textureManager.getTexture(id).textureView
        //?}
}
