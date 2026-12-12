package com.soulreturns.features.dungeons.map

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.DungeonMapColors
import com.soulreturns.config.DungeonsConfig
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.model.ColorOption
import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.config.gui.model.ToggleOption

/**
 * The options of [DungeonMapConfigScreen] (spec `mocks/dungeon-map/`, Settings screen scene): the dungeon-map part
 * of [SoulConfig.dungeons]. Built once, so option identities stay stable across frames (the screen keys editing
 * state by identity). The look of your own arrow and the teammates' look mark are picture tiles in the screen.
 */
object DungeonMapConfigModel {
    private val d = SoulConfig().dungeons
    private val dc = d.colors

    /** Names: Never / Holding leap / Always, stored as `mapShowNames` + `mapNamesOnlyWithLeap`. */
    private const val NAMES_NEVER = 0
    private const val NAMES_LEAP = 1
    private const val NAMES_ALWAYS = 2

    private fun toggle(label: String, hint: String?, get: (DungeonsConfig) -> Boolean, set: DungeonsConfig.(Boolean) -> DungeonsConfig, default: Boolean, visible: () -> Boolean = { true }) =
        ToggleOption(label, hint, { get(cfg.dungeons) }, { v -> update { set(v) } }, default, visible)

    private fun slider(label: String, get: (DungeonsConfig) -> Float, set: DungeonsConfig.(Float) -> DungeonsConfig, default: Float, min: Double, max: Double, visible: () -> Boolean = { true }) =
        SliderOption(label, null, { get(cfg.dungeons).toDouble() }, { v -> update { set(v.toFloat()) } }, default.toDouble(), min, max, step = 0.05, visible = visible)

    private fun mapColor(label: String, get: (DungeonMapColors) -> ChromaColor, set: DungeonMapColors.(ChromaColor) -> DungeonMapColors, default: ChromaColor) =
        ColorOption(label, null, { get(cfg.dungeons.colors) }, { v -> ConfigManager.update { copy(dungeons = dungeons.copy(colors = dungeons.colors.set(v))) } }, default)

    private val heads: () -> Boolean = { cfg.dungeons.mapPlayerHeadsOthers }

    // ---------------------------------------------------------------- header and simple sections

    val enabled = toggle("Show map", null, { it.mapEnabled }, { copy(mapEnabled = it) }, d.mapEnabled)

    val roomNames = toggle("Room names", null, { it.mapShowRoomNames }, { copy(mapShowRoomNames = it) }, d.mapShowRoomNames)
    val secrets = toggle("Secret counts", "Found / total, in the room's state pill", { it.mapShowSecrets }, { copy(mapShowSecrets = it) }, d.mapShowSecrets)

    val teammatesAs = CycleOption(
        "Teammates as", null,
        { if (cfg.dungeons.mapPlayerHeadsOthers) 0 else 1 },
        { v -> update { copy(mapPlayerHeadsOthers = v == 0) } },
        listOf("Heads", "Arrows"), if (d.mapPlayerHeadsOthers) 0 else 1,
    )
    val headsTurn = toggle("Turn heads with the player", "Off keeps faces upright", { it.mapHeadsTurn }, { copy(mapHeadsTurn = it) }, d.mapHeadsTurn, heads)
    val names = CycleOption(
        "Names", null,
        { namesOf(cfg.dungeons) },
        { v -> update { copy(mapShowNames = v == NAMES_ALWAYS, mapNamesOnlyWithLeap = v == NAMES_LEAP) } },
        listOf("Never", "Holding leap", "Always"), namesOf(d),
    )

    val hideBoss = toggle("Hide in the boss room", null, { it.mapHideInBoss }, { copy(mapHideInBoss = it) }, d.mapHideInBoss)

    private fun namesOf(c: DungeonsConfig): Int = if (c.mapNamesOnlyWithLeap) NAMES_LEAP else if (c.mapShowNames) NAMES_ALWAYS else NAMES_NEVER

    // ---------------------------------------------------------------- advanced

    val pointerSize = slider("Pointer size", { it.mapPointerScale }, { copy(mapPointerScale = it) }, d.mapPointerScale, 0.5, 1.5) {
        heads() && cfg.dungeons.mapLookMark == DungeonMapHud.LOOK_POINTER
    }
    val headSize = slider("Head size", { it.mapPlayerHeadScale }, { copy(mapPlayerHeadScale = it) }, d.mapPlayerHeadScale, 0.5, 1.5, heads)
    val arrowSize = slider("Arrow size", { it.mapPlayerHeadScale }, { copy(mapPlayerHeadScale = it) }, d.mapPlayerHeadScale, 0.5, 1.5) { !heads() }
    val selfSize = slider("Your arrow size", { it.mapPlayerScaleSelf }, { copy(mapPlayerScaleSelf = it) }, d.mapPlayerScaleSelf, 0.5, 2.0)
    val textSize = slider("Text size", { it.mapTextScale }, { copy(mapTextScale = it) }, d.mapTextScale, 0.75, 1.5)
    val sizes = listOf(pointerSize, headSize, arrowSize, selfSize, textSize)

    val othersAbove = toggle("Teammates above room text", null, { it.mapOthersAboveText }, { copy(mapOthersAboveText = it) }, d.mapOthersAboveText)
    val selfAbove = toggle("Your arrow above room text", null, { it.mapSelfAboveText }, { copy(mapSelfAboveText = it) }, d.mapSelfAboveText)
    val ring = toggle("Class-colored head ring", null, { it.mapClassColorBorders }, { copy(mapClassColorBorders = it) }, d.mapClassColorBorders, heads)
    val layering = listOf(othersAbove, selfAbove, ring)

    val font = CycleOption(
        "Font", null, { cfg.dungeons.mapFontChoice }, { v -> update { copy(mapFontChoice = v) } },
        listOf("Same as Soul", "Baloo 2", "Nunito", "Inter", "Minecraft"), d.mapFontChoice,
    )
    val background = toggle("Background", null, { it.mapBackground }, { copy(mapBackground = it) }, d.mapBackground)
    val backgroundColor = ColorOption("Background color", null, { cfg.dungeons.mapBackgroundColor }, { v -> update { copy(mapBackgroundColor = v) } }, d.mapBackgroundColor, hasAlpha = true)
    val border = toggle("Border", null, { it.mapBorder }, { copy(mapBorder = it) }, d.mapBorder)
    val borderColor = ColorOption("Border color", null, { cfg.dungeons.mapBorderColor }, { v -> update { copy(mapBorderColor = v) } }, d.mapBorderColor, hasAlpha = true)

    /** Every map color, in the mock's grid order (rooms, doors, your arrow, classes). */
    val colors = listOf(
        mapColor("Unopened", { it.unopened }, { copy(unopened = it) }, dc.unopened),
        mapColor("Normal", { it.normal }, { copy(normal = it) }, dc.normal),
        mapColor("Rare", { it.rare }, { copy(rare = it) }, dc.rare),
        mapColor("Entrance", { it.entrance }, { copy(entrance = it) }, dc.entrance),
        mapColor("Puzzle", { it.puzzle }, { copy(puzzle = it) }, dc.puzzle),
        mapColor("Trap", { it.trap }, { copy(trap = it) }, dc.trap),
        mapColor("Miniboss", { it.miniboss }, { copy(miniboss = it) }, dc.miniboss),
        mapColor("Fairy", { it.fairy }, { copy(fairy = it) }, dc.fairy),
        mapColor("Blood", { it.blood }, { copy(blood = it) }, dc.blood),
        mapColor("Wither door", { it.doorWither }, { copy(doorWither = it) }, dc.doorWither),
        mapColor("Blood door", { it.doorBlood }, { copy(doorBlood = it) }, dc.doorBlood),
        mapColor("Entrance door", { it.doorEntrance }, { copy(doorEntrance = it) }, dc.doorEntrance),
        mapColor("Your arrow", { it.markerSelf }, { copy(markerSelf = it) }, dc.markerSelf),
        mapColor("Archer", { it.classArcher }, { copy(classArcher = it) }, dc.classArcher),
        mapColor("Berserk", { it.classBerserk }, { copy(classBerserk = it) }, dc.classBerserk),
        mapColor("Healer", { it.classHealer }, { copy(classHealer = it) }, dc.classHealer),
        mapColor("Mage", { it.classMage }, { copy(classMage = it) }, dc.classMage),
        mapColor("Tank", { it.classTank }, { copy(classTank = it) }, dc.classTank),
    )

    fun setSelfStyle(style: Int) = update { copy(mapSelfStyle = style) }

    fun setLookMark(look: Int) = update { copy(mapLookMark = look) }

    /** "Reset map settings": every map option back to its default; the switch and the map's position stay. */
    fun resetAll() = update {
        copy(
            mapHideInBoss = d.mapHideInBoss, mapFontChoice = d.mapFontChoice, mapBackground = d.mapBackground, mapBorder = d.mapBorder,
            mapBackgroundColor = d.mapBackgroundColor, mapBorderColor = d.mapBorderColor, colors = d.colors,
            mapShowSecrets = d.mapShowSecrets, mapShowRoomNames = d.mapShowRoomNames, mapTextScale = d.mapTextScale,
            mapShowNames = d.mapShowNames, mapNamesOnlyWithLeap = d.mapNamesOnlyWithLeap, mapPlayerHeadsOthers = d.mapPlayerHeadsOthers,
            mapLookMark = d.mapLookMark, mapPointerScale = d.mapPointerScale, mapHeadsTurn = d.mapHeadsTurn, mapSelfStyle = d.mapSelfStyle,
            mapClassColorBorders = d.mapClassColorBorders, mapPlayerHeadScale = d.mapPlayerHeadScale, mapPlayerScaleSelf = d.mapPlayerScaleSelf,
            mapOthersAboveText = d.mapOthersAboveText, mapSelfAboveText = d.mapSelfAboveText,
        )
    }

    private inline fun update(crossinline block: DungeonsConfig.() -> DungeonsConfig) {
        ConfigManager.update { copy(dungeons = dungeons.block()) }
    }
}
