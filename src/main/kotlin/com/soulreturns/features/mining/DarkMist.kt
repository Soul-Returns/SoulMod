package com.soulreturns.features.mining

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.skyblock.AreaChanged
import com.soulreturns.data.skyblock.SkyblockLocation
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState

/**
 * "Dark Mist" (Mining › Dwarven Mines): the Mist's floor is drawn black instead of glaring white. Render only: the
 * chunk mesher reads blocks through `RenderSectionRegion.getBlockState` (`RenderSectionRegionMixin`), which hands it
 * black stained glass for white stained glass and black carpet for white carpet inside the floor's box. The world,
 * collision, targeting and mining stay vanilla; carpet stays carpet so the visible floor height matches the real one.
 *
 * The floor (world capture 2026-12-07): white stained glass on every other layer y 69..75, white carpet at y 64 and 68,
 * x -65..176, z 35..157. The box below adds a few blocks around that and holds nothing else white; the rest of the
 * Mines lies far above y 100.
 */
object DarkMist {
    private const val MIN_X = -72
    private const val MAX_X = 184
    private const val MIN_Z = 28
    private const val MAX_Z = 164
    private const val MIN_Y = 60
    private const val MAX_Y = 76

    /** By id: 26.4 moved the colored blocks into `ColorCollection`s, the ids stayed. */
    private class Swaps {
        val whiteGlass = block("white_stained_glass")
        val whiteCarpet = block("white_carpet")
        val blackGlass: BlockState = block("black_stained_glass").defaultBlockState()
        val blackCarpet: BlockState = block("black_carpet").defaultBlockState()

        private fun block(id: String): Block = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(id)).orElseThrow()
    }

    private val swaps by lazy(LazyThreadSafetyMode.PUBLICATION) { Swaps() }

    /** Read by the chunk mesher's worker threads; written on the client thread. */
    @Volatile
    private var active = false

    fun register() {
        Events.subscribe<AreaChanged> { refresh() }
    }

    fun setEnabled(v: Boolean) {
        ConfigManager.update { copy(mining = mining.copy(darkMist = v)) }
        refresh()
    }

    /** Recomputes the gate; a change re-meshes every loaded chunk (F3+A), since meshes are only rebuilt on demand. */
    private fun refresh() {
        val now = cfg.mining.darkMist && SkyblockLocation.area == GhostVision.AREA
        if (now == active) return
        active = now
        Minecraft.getInstance().levelExtractor.allChanged()
    }

    @JvmStatic
    fun swap(pos: BlockPos, state: BlockState): BlockState = swap(pos.x, pos.y, pos.z, state)

    @JvmStatic
    fun swap(x: Int, y: Int, z: Int, state: BlockState): BlockState {
        if (!active || !inFloor(x, y, z)) return state
        val s = swaps
        val block = state.block
        return if (block === s.whiteGlass) s.blackGlass
        else if (block === s.whiteCarpet) s.blackCarpet
        else state
    }

    fun inFloor(x: Int, y: Int, z: Int): Boolean =
        y in MIN_Y..MAX_Y && x in MIN_X..MAX_X && z in MIN_Z..MAX_Z
}
