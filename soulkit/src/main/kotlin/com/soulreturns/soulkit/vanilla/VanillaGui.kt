package com.soulreturns.soulkit.vanilla

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.entity.LivingEntity
//? if >=26.4 {
/*import net.minecraft.client.gui.screens.social.EntityPortraitWidget
*///?} else {
import net.minecraft.client.gui.screens.inventory.InventoryScreen
//?}

/** A draw hook on a screen: the screen, the extractor, the pointer in GUI pixels and the frame's partial tick. */
public typealias ScreenDraw = (screen: Screen, g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) -> Unit

/**
 * Drawing into vanilla screens, one shape on every version. From 26.4 Fabric's screen events and vanilla's entity
 * preview pass only the extractor, which carries the pointer and the frame time.
 */
public object VanillaGui {
    /** Calls [draw] before [screen] draws anything, every frame while it is open. */
    public fun beforeExtract(screen: Screen, draw: ScreenDraw) {
        //? if >=26.4 {
        /*ScreenEvents.beforeExtract(screen).register(ScreenEvents.BeforeExtract { s, g -> draw(s, g, g.mouseX(), g.mouseY(), g.partialTicks()) })
        *///?} else {
        ScreenEvents.beforeExtract(screen).register(ScreenEvents.BeforeExtract { s, g, mouseX, mouseY, partialTick -> draw(s, g, mouseX, mouseY, partialTick) })
        //?}
    }

    /** Calls [draw] after [screen]'s background, under its widgets. */
    public fun afterBackground(screen: Screen, draw: ScreenDraw) {
        //? if >=26.4 {
        /*ScreenEvents.afterBackground(screen).register(ScreenEvents.AfterBackground { s, g -> draw(s, g, g.mouseX(), g.mouseY(), g.partialTicks()) })
        *///?} else {
        ScreenEvents.afterBackground(screen).register(ScreenEvents.AfterBackground { s, g, mouseX, mouseY, partialTick -> draw(s, g, mouseX, mouseY, partialTick) })
        //?}
    }

    /** Calls [draw] after [screen] drew everything, on top. */
    public fun afterExtract(screen: Screen, draw: ScreenDraw) {
        //? if >=26.4 {
        /*ScreenEvents.afterExtract(screen).register(ScreenEvents.AfterExtract { s, g -> draw(s, g, g.mouseX(), g.mouseY(), g.partialTicks()) })
        *///?} else {
        ScreenEvents.afterExtract(screen).register(ScreenEvents.AfterExtract { s, g, mouseX, mouseY, partialTick -> draw(s, g, mouseX, mouseY, partialTick) })
        //?}
    }

    /**
     * [entity] in the box ([x0], [y0])-([x1], [y1]) at [size], turned toward the pointer like the inventory's player.
     * [mouseX]/[mouseY] must be the real pointer: from 26.4 vanilla reads it from [g] itself.
     */
    public fun entityFollowsMouse(
        g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, size: Int, offsetY: Float, mouseX: Float, mouseY: Float, entity: LivingEntity,
    ) {
        //? if >=26.4 {
        /*EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size.toFloat(), offsetY, entity)
        *///?} else {
        InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size, offsetY, mouseX, mouseY, entity)
        //?}
    }
}
