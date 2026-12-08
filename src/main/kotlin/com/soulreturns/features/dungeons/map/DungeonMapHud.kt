package com.soulreturns.features.dungeons.map

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.AddressMode
import com.mojang.blaze3d.textures.FilterMode
import com.soulreturns.api.LocationApi
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.render.Chroma
import com.soulreturns.config.gui.render.GuiPipelines
import com.soulreturns.config.gui.render.MsdfFont
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.Shapes
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulText
import com.soulreturns.config.gui.render.SoulTextures
import com.soulreturns.config.gui.render.TexturedQuadRenderState
import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.features.dungeons.DungeonFloor
import com.soulreturns.features.dungeons.DungeonPlayer
import com.soulreturns.features.dungeons.DungeonRunState
import com.soulreturns.ui.hud.movable.HudTransform
import com.soulreturns.ui.hud.movable.MovableHud
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.resources.Identifier
import org.joml.Matrix3x2f
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Soul's dungeon map HUD (spec `mocks/dungeon-map/`, S-123). A fixed [BOX]×[BOX] card (times the Move GUI scale);
 * the room grid scales to fit the floor. Rooms round only their outer corners and sit over the doors; each room's
 * labels are one block (a state pill with the secret count or a check, then the name) laid out from the font's cap
 * height and centered in the room. Teammates are head tiles with a look mark (or class-colored arrows), you are a
 * styled arrow. Markers are lerped like devonian's map.
 */
object DungeonMapHud : MovableHud("dungeon_map", "Dungeon Map", "dungeons") {
    private const val BOX = 128
    private const val PAD = 6
    private const val GAP_RATIO = 0.22f
    private const val PANEL_RADIUS = 6f
    private const val ROOM_RADIUS = 1.5f
    private const val HALF_PI = (PI / 2).toFloat()

    /** `mapLookMark`: a chevron just outside the head, a notch in its ring, or a translucent view cone. */
    const val LOOK_POINTER = 0
    const val LOOK_NOTCH = 1
    const val LOOK_CONE = 2

    /** `mapSelfStyle`: the plain arrow, white + dark rims, a soft glow under it, or a pulsing dark disc. */
    const val SELF_ARROW = 0
    const val SELF_OUTLINED = 1
    const val SELF_GLOW = 2
    const val SELF_BEACON = 3

    // Per-frame layout, set by render() from the floor + fixed box.
    private var cell = 18
    private var gap = 4
    private var originX = PAD
    private var originY = PAD
    private val unitPx: Double get() = (cell + gap) / 2.0

    /** One physical pixel in map units (the AA feather of [Shapes]), set per render. */
    private var onePx = 1f

    /** The scissor the map is drawn under (a settings list scrolled under its viewport), passed to every draw. */
    private var scissor: ScreenRectangle? = null

    /**
     * A renderable snapshot of a map: the room/door grid, the (alive) player markers, the floor (for layout) and who
     * "self" is. The live HUD builds one from [DungeonGrid]/[DungeonRunState]; the settings preview builds synthetic
     * ones ([DungeonMapPreview]), which also turn every player by [turn] radians, light up [leapTarget] as the leap
     * menu would and show names as if [holdingLeap].
     */
    class MapScene(
        val rooms: Array<DungeonRoom?>,
        val doors: Array<DungeonDoor?>,
        val players: List<DungeonPlayer>,
        val floor: DungeonFloor,
        val selfName: String?,
        val preview: Boolean = false,
        val turn: Float = 0f,
        val leapTarget: String? = null,
        val holdingLeap: Boolean = false,
    )

    /** The map's outer footprint at scale 1. */
    const val SIZE = BOX

    // Show whenever in a Catacombs instance (incl. before the run starts, to see the entrance).
    // "Hide in boss room" uses the same test the scanner does: the boss arena lies outside the
    // floor's own rooms.
    override fun isEnabled(): Boolean {
        if (!cfg.dungeons.mapEnabled || !LocationApi.inDungeon) return false
        if (!cfg.dungeons.mapHideInBoss) return true
        val player = Minecraft.getInstance().player ?: return true
        return ComponentPos.fromWorld(player.x, player.z).inFloor(DungeonRunState.floor)
    }

    override fun configuredOn(): Boolean = cfg.dungeons.mapEnabled

    override fun readTransform(): HudTransform = cfg.dungeons.mapHud

    override fun writeTransform(transform: HudTransform) {
        ConfigManager.update { copy(dungeons = dungeons.copy(mapHud = transform)) }
    }

    override fun defaultTransform(): HudTransform = SoulConfig().dungeons.mapHud

    override fun contentSize(preview: Boolean): Pair<Int, Int> = SIZE to SIZE

    /** The map owns its font + background/colors in its own settings screen — no Move-GUI font override. */
    override fun supportsFontOverride(): Boolean = false

    /** Map labels draw their own shadows (names only) — no Move-GUI text-shadow override. */
    override fun supportsTextShadow(): Boolean = false

    override fun settingsScreen(parent: Screen?): Screen = DungeonMapConfigScreen(parent)

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val scene =
            if (preview) {
                DungeonMapPreview.build(Minecraft.getInstance().player?.gameProfile?.name)
            } else {
                liveDrawnAt = System.currentTimeMillis()
                val self = Minecraft.getInstance().player?.gameProfile?.name
                MapScene(
                    DungeonGrid.rooms,
                    DungeonGrid.doors,
                    // A dead teammate has no map marker, but your own arrow comes from your entity and stays as a ghost.
                    DungeonRunState.players.filterNotNull().filter { !it.isDead || it.name == self },
                    DungeonRunState.floor,
                    self,
                )
            }
        render(g, scene)
    }

    /** A teammate the leap menu points at: a pulsing ring in [color] around their marker and their name. */
    class Highlight(val name: String, val color: Int)

    /** Set by the leap menu every frame while a tile is hovered (`LeapScreen`), null otherwise. Live HUD only. */
    @Volatile
    var leapHighlight: Highlight? = null

    private var liveDrawnAt = 0L

    /**
     * Where the live map was drawn this frame, border included, in Soul px (x0, y0, x1, y1); null when it is not
     * on screen. The HUD draws before any screen, so a screen asking during its own frame gets this frame's box.
     */
    fun liveRect(): FloatArray? {
        if (System.currentTimeMillis() - liveDrawnAt > 100 || !isEnabled()) return null
        val s = readTransform().scale
        return floatArrayOf(drawnX - BORDER * s, drawnY - BORDER * s, drawnX + (BOX + BORDER) * s, drawnY + (BOX + BORDER) * s)
    }

    /** Render [scene] at ([x],[y]) with [scale] — used by the settings screen's live preview. */
    fun renderPreview(g: GuiGraphicsExtractor, scene: MapScene, x: Float, y: Float, scale: Float) {
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().scale(scale, scale)
        render(g, scene)
        g.pose().popMatrix()
    }

    /** Layout of the settings screen's picture tiles: one marker in a 42×28 box around the pose origin. */
    private const val SAMPLE_CELL = 16
    private const val SAMPLE_ROT = -0.55f
    const val SAMPLE_W = 42
    const val SAMPLE_H = 28

    private val samplePlayer by lazy { DungeonPlayer("Teammate").apply { uuid = UUID.nameUUIDFromBytes("Teammate2".toByteArray()) } }

    /**
     * One marker for a settings picture tile, centered on the pose origin in a [SAMPLE_W]×[SAMPLE_H] box: your arrow
     * in self style [style] on a normal room ([self]), else a healer's head with look mark [style].
     */
    fun drawSample(g: GuiGraphicsExtractor, self: Boolean, style: Int) {
        cell = SAMPLE_CELL
        gap = 4
        onePx = onePxOf(g)
        scissor = g.scissorStack.peek()
        if (self) {
            SoulPanel.draw(g, -SAMPLE_W / 2, -SAMPLE_H / 2, SAMPLE_W / 2, SAMPLE_H / 2, 3f, cfg.dungeons.colors.normal.effective(), scissor = scissor)
            drawSelf(g, 0f, 0f, SAMPLE_ROT, style)
        } else {
            drawTeammate(g, samplePlayer, 0f, 0f, SAMPLE_ROT, classColor(DungeonClass.HEALER), style, preview = true)
        }
    }

    /** Border ring width, in map units. */
    private const val BORDER = 2

    private fun render(g: GuiGraphicsExtractor, scene: MapScene) {
        val conf = cfg.dungeons
        computeLayout(scene.floor)
        onePx = onePxOf(g)
        scissor = g.scissorStack.peek()
        val bg = if (conf.mapBackground) conf.mapBackgroundColor.effective() else 0
        if (conf.mapBorder) {
            SoulPanel.draw(g, -BORDER, -BORDER, BOX + BORDER, BOX + BORDER, SoulPanel.outer(PANEL_RADIUS, BORDER.toFloat()), bg, conf.mapBorderColor.effective(), BORDER.toFloat(), scissor)
        } else if ((bg ushr 24) != 0) {
            SoulPanel.draw(g, 0, 0, BOX, BOX, PANEL_RADIUS, bg, scissor = scissor)
        }
        // Doors first: they reach half a unit into the rooms, which then cover that overlap (no seam).
        drawDoors(g, scene)
        drawRooms(g, scene)

        val markers = markersOf(scene)
        for (m in markers) if (m.lit) drawLeapRing(g, m)
        // Layering, bottom to top: markers below text, room labels, markers above text, name pills.
        drawMarkers(g, scene, markers, aboveText = false)
        drawLabels(g, scene)
        drawMarkers(g, scene, markers, aboveText = true)
        val names = showNames(scene)
        for (m in markers) {
            if (m.lit) drawLeapLabel(g, m) else if (names && !m.self) drawNameTag(g, m)
        }
    }

    /** Fit the room grid to the fixed box: uniform square cells sized by the larger axis, centered. */
    private fun computeLayout(floor: DungeonFloor) {
        val rw = if (floor == DungeonFloor.NONE) 6 else floor.roomsW
        val rh = if (floor == DungeonFloor.NONE) 6 else floor.roomsH
        val maxDim = max(max(rw, rh), 1)
        val inner = BOX - 2 * PAD
        val cf = inner / (maxDim + (maxDim - 1) * GAP_RATIO)
        cell = cf.toInt().coerceAtLeast(6)
        gap = (cell * GAP_RATIO).roundToInt().coerceAtLeast(1)
        val gridW = rw * cell + (rw - 1) * gap
        val gridH = rh * cell + (rh - 1) * gap
        originX = PAD + (inner - gridW) / 2
        originY = PAD + (inner - gridH) / 2
    }

    private fun onePxOf(g: GuiGraphicsExtractor): Float {
        val m = g.pose()
        val s = sqrt(m.m00() * m.m00() + m.m01() * m.m01()) * Minecraft.getInstance().window.guiScale.toFloat()
        return if (s > 1e-4f) 1f / s else 1f
    }

    // ---------------------------------------------------------------- rooms and doors

    private val visited = HashSet<DungeonRoom>()

    /** One panel per cell, rounding only corners that are outer corners of the whole room, plus square joins. */
    private fun drawRooms(g: GuiGraphicsExtractor, scene: MapScene) {
        visited.clear()
        for (room in scene.rooms) {
            if (room == null || !visited.add(room)) continue
            val color = roomColor(room)
            for (comp in room.comps) {
                val x = cellX(comp)
                val y = cellY(comp)
                fun has(dx: Int, dz: Int) = room.comps.any { it.x == comp.x + 2 * dx && it.z == comp.z + 2 * dz }
                val left = has(-1, 0)
                val right = has(1, 0)
                val up = has(0, -1)
                val down = has(0, 1)
                var corners = 0
                if (!left && !up) corners = corners or 1
                if (!right && !up) corners = corners or 2
                if (!right && !down) corners = corners or 4
                if (!left && !down) corners = corners or 8
                SoulPanel.draw(g, x, y, x + cell, y + cell, ROOM_RADIUS, color, scissor = scissor, corners = corners)
                if (right) Chroma.fill(g, x + cell, y, x + cell + gap, y + cell, color)
                if (down) Chroma.fill(g, x, y + cell, x + cell, y + cell + gap, color)
                if (right && down && has(1, 1)) Chroma.fill(g, x + cell, y + cell, x + cell + gap, y + cell + gap, color)
            }
        }
    }

    private fun drawDoors(g: GuiGraphicsExtractor, scene: MapScene) {
        val half = max(1.5f, cell * 0.18f)
        val s = Shapes(onePx)
        for (door in scene.doors) {
            if (door == null) continue
            val color = doorColor(door)
            val comp = door.comp
            if ((comp.x and 1) == 1) {
                val left = ComponentPos(comp.x - 1, comp.z)
                val x = (cellX(left) + cell).toFloat()
                val y = (cellY(left) + cell / 2).toFloat()
                s.roundRect(x - 0.5f, y - half, x + gap + 0.5f, y + half, 0f, color)
            } else {
                val top = ComponentPos(comp.x, comp.z - 1)
                val y = (cellY(top) + cell).toFloat()
                val x = (cellX(top) + cell / 2).toFloat()
                s.roundRect(x - half, y - 0.5f, x + half, y + gap + 0.5f, 0f, color)
            }
        }
        s.submit(g, scissor)
    }

    private fun doorColor(door: DungeonDoor): Int {
        val c = cfg.dungeons.colors
        val type = door.type
        return if (type == DoorType.WITHER) {
            if (door.opened) c.normal.effective() else c.doorWither.effective()
        } else if (type == DoorType.BLOOD) {
            c.doorBlood.effective()
        } else if (type == DoorType.ENTRANCE) {
            c.doorEntrance.effective()
        } else {
            c.normal.effective()
        }
    }

    private fun roomColor(room: DungeonRoom): Int {
        val c = cfg.dungeons.colors
        if (!room.explored) return c.unopened.effective()
        val type = room.type
        return if (type == RoomType.ENTRANCE) {
            c.entrance.effective()
        } else if (type == RoomType.PUZZLE) {
            c.puzzle.effective()
        } else if (type == RoomType.TRAP) {
            c.trap.effective()
        } else if (type == RoomType.MINIBOSS) {
            c.miniboss.effective()
        } else if (type == RoomType.FAIRY) {
            c.fairy.effective()
        } else if (type == RoomType.BLOOD) {
            c.blood.effective()
        } else if (type == RoomType.RARE) {
            c.rare.effective()
        } else if (type == RoomType.UNKNOWN) {
            c.unopened.effective()
        } else {
            c.normal.effective()
        }
    }

    // ---------------------------------------------------------------- room labels

    /** Inset of the label block from the label band, and the state pill's padding above/below its text. */
    private const val INSET = 1.5f
    private const val PILL_PAD_Y = 1f

    private fun drawLabels(g: GuiGraphicsExtractor, scene: MapScene) {
        visited.clear()
        for (room in scene.rooms) {
            if (room == null || !visited.add(room)) continue
            drawLabel(g, room)
        }
    }

    /**
     * Every size comes from the font's cap height. One count size for the whole map; names start at one size and
     * shrink in 0.25 px cap steps only where they do not fit. The block [pill] gap [line] leading [line] is laid out
     * on baselines and centered in the band; x centers on ink at the band's exact (float) middle.
     */
    private fun drawLabel(g: GuiGraphicsExtractor, room: DungeonRoom) {
        val conf = cfg.dungeons
        val count = secretLabelFor(room)
        val name = if (conf.mapShowRoomNames && room.explored) room.roomName else null
        val check = room.checkmark
        val checked = check == Checkmark.GREEN || check == Checkmark.WHITE || check == Checkmark.FAILED
        if (count == null && name == null && !checked) return
        val band = labelBand(room)
        val bh = (band[3] - band[1]).toFloat()
        val cx = (band[0] + band[2]) / 2f
        val k0 = conf.mapTextScale
        val capPer = capPerSize()
        val capS = max(2.5f, (cell * 0.2f * k0 * 2f).roundToInt() / 2f)
        val availW = band[2] - band[0] - 2 * INSET
        val hasHead = count != null || checked
        val headH = if (hasHead) capS + 2 * PILL_PAD_Y else 0f
        val gapY = if (hasHead && name != null) max(1f, capS * 0.35f) else 0f
        val availH = bh - 2 * INSET - headH - gapY
        var capN = 0f
        var lead = 0f
        var lines = emptyList<String>()
        if (name != null) {
            capN = max(2f, (cell * 0.18f * k0 * 4f).roundToInt() / 4f)
            while (true) {
                val s = capN / capPer
                lead = max(1f, capN * 0.45f)
                lines = wrap(name, availW, s)
                val fits = lines.maxOf { inkWidth(it, s) } <= availW && lines.size * capN + (lines.size - 1) * lead <= availH
                if (fits || capN <= 1.75f) break
                capN -= 0.25f
            }
        }
        val blockH = headH + gapY + if (lines.isEmpty()) 0f else lines.size * capN + (lines.size - 1) * lead
        var y = band[1] + (bh - blockH) / 2f
        if (hasHead) {
            val fg: Int
            val bg: Int
            if (check == Checkmark.GREEN || room.type == RoomType.FAIRY) {
                bg = 0xB80C3410.toInt(); fg = 0xFF5CF062.toInt()
            } else if (check == Checkmark.WHITE) {
                bg = 0x80000000.toInt(); fg = 0xFFFFFFFF.toInt()
            } else if (check == Checkmark.FAILED) {
                bg = 0xB8500A0A.toInt(); fg = 0xFFFF6B6B.toInt()
            } else {
                bg = 0x61000000; fg = 0xFFA8A8B0.toInt()
            }
            val sizeS = capS / capPer
            val w = if (count != null) inkWidth(count, sizeS) + 2 * max(1.5f, capS * 0.55f) else headH
            panel(g, cx - w / 2, y, cx + w / 2, y + headH, SoulPanel.PILL, bg)
            if (count != null) {
                text(g, count, cx, y + PILL_PAD_Y + capS, sizeS, fg, shadow = false)
            } else {
                val k = capS * 0.42f
                val my = y + headH / 2
                val s = Shapes(onePx)
                if (check == Checkmark.FAILED) {
                    s.line(cx - k, my - k, cx + k, my + k, 0.8f, fg)
                    s.line(cx + k, my - k, cx - k, my + k, 0.8f, fg)
                } else {
                    s.line(cx - k, my, cx - 0.3f * k, my + 0.7f * k, 0.8f, fg)
                    s.line(cx - 0.3f * k, my + 0.7f * k, cx + k, my - 0.7f * k, 0.8f, fg)
                }
                s.submit(g, scissor)
            }
        }
        y += headH + gapY
        val color = stateColor(room)
        for ((i, line) in lines.withIndex()) text(g, line, cx, y + capN + i * (capN + lead), capN / capPer, color, shadow = true)
    }

    private fun secretLabelFor(room: DungeonRoom): String? {
        if (!cfg.dungeons.mapShowSecrets || room.secretsTotal <= 0) return null
        if (room.type != RoomType.NORMAL && room.type != RoomType.RARE && room.type != RoomType.TRAP) return null
        val found = if (room.checkmark == Checkmark.GREEN) room.secretsTotal else room.secretsFound.coerceAtLeast(0)
        return "$found/${room.secretsTotal}"
    }

    /** Name color: the state lives in the pill, so names are light (bright once cleared) and red when failed. */
    private fun stateColor(room: DungeonRoom): Int {
        val check = room.checkmark
        if (check == Checkmark.FAILED) return 0xFFFF8080.toInt()
        val done = check == Checkmark.GREEN || check == Checkmark.WHITE || room.type == RoomType.ENTRANCE || room.type == RoomType.FAIRY
        return if (done) 0xFFF4F4F6.toInt() else 0xFFD2D2D8.toInt()
    }

    /**
     * The rectangle a room's labels sit in: the whole room for rectangular shapes, or the wider 2×1 arm (the
     * corner's row) for an L, so its labels sit in the solid part rather than over the empty corner. [x0, y0, x1, y1].
     */
    private fun labelBand(room: DungeonRoom): IntArray {
        if (room.shape == RoomShape.L) {
            val row = room.comps.groupBy { it.z }.values.maxBy { it.size }
            val x0 = row.minOf { cellX(it) }
            val x1 = row.maxOf { cellX(it) + cell }
            val y0 = cellY(row.first())
            return intArrayOf(x0, y0, x1, y0 + cell)
        }
        val x0 = room.comps.minOf { cellX(it) }
        val x1 = room.comps.maxOf { cellX(it) + cell }
        val y0 = room.comps.minOf { cellY(it) }
        val y1 = room.comps.maxOf { cellY(it) + cell }
        return intArrayOf(x0, y0, x1, y1)
    }

    // ---------------------------------------------------------------- text

    /** The map's font choice (0 = follow the global setting; else 1..4 → Baloo 2/Nunito/Inter/Minecraft). */
    private fun mapChoice(): Int {
        val c = cfg.dungeons.mapFontChoice
        return if (c == 0) cfg.general.fontChoice else c - 1
    }

    private fun mapFont(): MsdfFont = MsdfFonts.semiboldFor(mapChoice())

    private fun minecraftFont(): Boolean = mapChoice() == MsdfFonts.MINECRAFT

    /** Cap height per nominal size unit (vanilla's 7/8 for the Minecraft font). */
    private fun capPerSize(): Float = if (minecraftFont()) MsdfFont.CAP_HEIGHT else mapFont().capHeightPx(1f)

    /** The map's legacy em sizes (player names) as nominal SoulText sizes. */
    private fun em(size: Float): Float = size * MsdfFont.LEGACY_EM

    private fun advanceWidth(s: String, size: Float): Float =
        if (minecraftFont()) Minecraft.getInstance().font.width(s) * size / 8f else mapFont().widthF(s, size)

    private fun inkWidth(s: String, size: Float): Float {
        if (minecraftFont()) return advanceWidth(s, size)
        val (l, r) = mapFont().inkBounds(s, size)
        return r - l
    }

    /** [s] with its baseline at [baseline], centered on its ink at [cx] (advance for the Minecraft font). */
    private fun text(g: GuiGraphicsExtractor, s: String, cx: Float, baseline: Float, size: Float, color: Int, shadow: Boolean) {
        val half = if (minecraftFont()) advanceWidth(s, size) / 2f else mapFont().inkCenterOffsetPx(s, size)
        g.pose().pushMatrix()
        g.pose().translate(cx - half, baseline - MsdfFont.BASELINE * size)
        SoulText.draw(g, s, 0, 0, size, color, mapFont(), shadow = shadow, scissor = scissor, fontChoice = mapChoice())
        g.pose().popMatrix()
    }

    /** [s] with its cap band centered on [cy] (baseline on a whole unit), no shadow. */
    private fun capText(g: GuiGraphicsExtractor, s: String, cx: Float, cy: Float, size: Float, color: Int) =
        text(g, s, cx, (cy + size * capPerSize() / 2f).roundToInt().toFloat(), size, color, shadow = false)

    /** Greedy word wrap by advance width (a lone over-wide word gets its own line). */
    private fun wrap(text: String, maxW: Float, size: Float): List<String> {
        val lines = ArrayList<String>(3)
        var cur = ""
        for (word in text.split(' ')) {
            val candidate = if (cur.isEmpty()) word else "$cur $word"
            if (cur.isEmpty() || advanceWidth(candidate, size) <= maxW) {
                cur = candidate
            } else {
                lines.add(cur)
                cur = word
            }
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines
    }

    // ---------------------------------------------------------------- players

    /** A player placed on this frame's map: position in map units, facing (+x at 0, clockwise), state. */
    private class Marker(val player: DungeonPlayer, val x: Float, val y: Float, val rot: Float, val self: Boolean, val lit: Boolean, val color: Int)

    /** Room grid extent in [MapPlayerPos] units (6 rooms × 32 blocks / 16 blocks per unit). */
    private const val GRID_UNITS =
        (DungeonGeometry.ROOM_GRID * DungeonGeometry.COMBINED_SIZE / DungeonGeometry.HALF_COMBINED).toDouble()

    /** One pulse of the leap highlight's ring. */
    private const val PULSE_MS = 900L

    /** One pulse of the Beacon self marker. */
    private const val BEACON_MS = 1600L

    /** Teammates first, you last (on top). */
    private fun markersOf(scene: MapScene): List<Marker> {
        val out = ArrayList<Marker>(scene.players.size)
        var self: Marker? = null
        for (player in scene.players) {
            val pos = player.lerpedPosition() ?: continue
            // Outside the room grid (boss arena) the position has no place on this map.
            if (pos.x < 0 || pos.z < 0 || pos.x >= GRID_UNITS || pos.z >= GRID_UNITS) continue
            val isSelf = player.name == scene.selfName
            val lit = !isSelf && isLeapTarget(scene, player)
            val classColor = classColor(player.dungeonClass)
            val color = if (lit && !scene.preview) leapHighlight?.color ?: classColor else classColor
            val m = Marker(player, (originX + pos.x * unitPx).toFloat(), (originY + pos.z * unitPx).toFloat(), pos.rot.toFloat() + scene.turn, isSelf, lit, color)
            if (isSelf) self = m else out.add(m)
        }
        self?.let { out.add(it) }
        return out
    }

    private fun isLeapTarget(scene: MapScene, player: DungeonPlayer): Boolean {
        val target = if (scene.preview) scene.leapTarget else leapHighlight?.name
        return target != null && player.name.equals(target, ignoreCase = true)
    }

    /** Names: Always, or Holding leap while a leap item is in hand (the preview's Leap hover pretends it is). */
    private fun showNames(scene: MapScene): Boolean {
        val conf = cfg.dungeons
        if (conf.mapNamesOnlyWithLeap) return if (scene.preview) scene.holdingLeap else holdingLeap()
        return conf.mapShowNames
    }

    private fun drawMarkers(g: GuiGraphicsExtractor, scene: MapScene, markers: List<Marker>, aboveText: Boolean) {
        val conf = cfg.dungeons
        for (m in markers) {
            val above = if (m.self) conf.mapSelfAboveText else conf.mapOthersAboveText
            if (above != aboveText) continue
            if (m.self) {
                drawSelf(g, m.x, m.y, m.rot, conf.mapSelfStyle)
            } else {
                drawTeammate(g, m.player, m.x, m.y, m.rot, classColor(m.player.dungeonClass), conf.mapLookMark, scene.preview)
            }
        }
    }

    private fun headRadius(): Float = (cell * 0.34f * cfg.dungeons.mapPlayerHeadScale).coerceIn(3f, 14f)

    private fun teammateArrowRadius(): Float = max(3f, cell * 0.3f) * cfg.dungeons.mapPlayerHeadScale

    /** Half size of what a teammate's marker covers (head tile or arrow), for rings and name pills around it. */
    private fun markerRadius(): Float = if (cfg.dungeons.mapPlayerHeadsOthers) headRadius() else teammateArrowRadius() * 0.8f

    /**
     * A teammate: their head on a rounded tile ringed in their class color, with look mark [look] (upright face with
     * the mark moving round it, or the whole tile turning when `mapHeadsTurn`); a class-colored arrow when heads are
     * off or their skin is not known.
     */
    private fun drawTeammate(g: GuiGraphicsExtractor, player: DungeonPlayer, x: Float, y: Float, rot: Float, color: Int, look: Int, preview: Boolean) {
        val conf = cfg.dungeons
        val face = if (conf.mapPlayerHeadsOthers) faceSetup(player, preview) else null
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        if (face == null) {
            g.pose().rotate(rot)
            val s = Shapes(onePx)
            arrow(s, teammateArrowRadius(), 0xFF000000.toInt(), grow = 0.5f)
            arrow(s, teammateArrowRadius(), color)
            s.submit(g, scissor)
            g.pose().popMatrix()
            return
        }
        val hR = headRadius()
        val ring = max(1f, cell * 0.08f)
        val o = hR + ring
        val turn = conf.mapHeadsTurn
        if (turn) g.pose().rotate(rot + HALF_PI)
        val a = if (turn) -HALF_PI else rot
        val ringColor = if (conf.mapClassColorBorders) color else 0xFF2A2A30.toInt()
        val s = Shapes(onePx)
        if (look == LOOK_CONE) {
            val r = cell * 1.05f
            val steps = 12
            val xs = FloatArray(steps + 2)
            val ys = FloatArray(steps + 2)
            for (i in 0..steps) {
                val t = a - 0.6f + 1.2f * i / steps
                xs[i + 1] = r * cos(t)
                ys[i + 1] = r * sin(t)
            }
            s.polygon(xs, ys, withAlpha(color, 0.34f))
        }
        s.roundRect(-o - 0.5f, -o - 0.5f, o + 0.5f, o + 0.5f, 2f, 0x99000000.toInt())
        if (look == LOOK_NOTCH) notch(s, o, ring, a, 0x99000000.toInt(), 0.5f)
        s.roundRect(-o, -o, o, o, 1.5f, ringColor)
        if (look == LOOK_NOTCH) notch(s, o, ring, a, ringColor, 0f)
        if (look == LOOK_POINTER) {
            val sz = max(1.6f, cell * 0.125f) * conf.mapPointerScale
            val e = edge(o + 0.5f, 2f, a) + 0.9f
            // Listed from the tip: the chevron's notched back is seen whole from there.
            val px = floatArrayOf(e + sz * 1.35f, e, e + sz * 0.45f, e)
            val py = floatArrayOf(0f, sz, 0f, -sz)
            rotate(px, py, a)
            s.polygon(px, py, 0xBF000000.toInt(), grow = 0.35f)
            s.polygon(px, py, color)
        }
        s.submit(g, scissor)
        // Face (skin 8,8..16,16) then the hat layer (40,8..48,16) of the 64 px skin.
        texturedQuad(g, face, -hR, -hR, hR, hR, 8f / 64, 8f / 64, 16f / 64, 16f / 64, 0xFFFFFFFF.toInt())
        texturedQuad(g, face, -hR, -hR, hR, hR, 40f / 64, 8f / 64, 48f / 64, 16f / 64, 0xFFFFFFFF.toInt())
        g.pose().popMatrix()
    }

    /** The notch: a triangle growing out of the ring along [a], its base inside the ring on its rounded outline. */
    private fun notch(s: Shapes, o: Float, ring: Float, a: Float, color: Int, grow: Float) {
        val n = max(1.3f, cell * 0.09f)
        val e = edge(o, 1.5f, a) - ring * 0.6f
        val tip = e + ring * 0.6f + n * 1.5f
        val px = floatArrayOf(tip, e, e)
        val py = floatArrayOf(0f, n, -n)
        rotate(px, py, a)
        s.polygon(px, py, color, grow)
    }

    /** You: an arrow in your marker color, styled by [style] so it stands out at a glance. */
    private fun drawSelf(g: GuiGraphicsExtractor, x: Float, y: Float, rot: Float, style: Int) {
        val r = max(3f, cell * 0.34f) * cfg.dungeons.mapPlayerScaleSelf
        val color = cfg.dungeons.colors.markerSelf.effective()
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().rotate(rot)
        val s = Shapes(onePx)
        if (style == SELF_OUTLINED) {
            // White rim and a dark rim outside it: reads on every room color.
            arrow(s, r * 1.15f, 0xD9000000.toInt(), grow = 1.4f)
            arrow(s, r * 1.15f, 0xFFFFFFFF.toInt(), grow = 0.55f)
            arrow(s, r * 1.15f, color)
        } else if (style == SELF_GLOW) {
            s.glow(0f, 0f, r * 2.2f, withAlpha(color, 0.6f))
            arrow(s, r, 0xFF000000.toInt(), grow = 0.55f)
            arrow(s, r, color)
        } else if (style == SELF_BEACON) {
            val big = r * 1.2f
            val t = (System.currentTimeMillis() % BEACON_MS) / BEACON_MS.toFloat()
            s.arc(0f, 0f, big + 6f * t, 0.9f, 0.0, 2 * PI, withAlpha(color, 0.9f * (1f - t)))
            s.disc(0f, 0f, big, 0xEB0C0E12.toInt())
            s.arc(0f, 0f, big, 0.9f, 0.0, 2 * PI, 0xFFFFFFFF.toInt())
            arrow(s, r * 0.72f, color, dx = r * 0.08f)
        } else {
            arrow(s, r, 0xFF000000.toInt(), grow = 0.55f)
            arrow(s, r, color)
        }
        s.submit(g, scissor)
        g.pose().popMatrix()
    }

    /** The map arrow (+x is forward, notched back), [r] from center to tip; [grow] > 0 draws its outline. */
    private fun arrow(s: Shapes, r: Float, color: Int, grow: Float = 0f, dx: Float = 0f) {
        s.polygon(
            floatArrayOf(dx + r, dx - 0.8f * r, dx - 0.35f * r, dx - 0.8f * r),
            floatArrayOf(0f, -0.75f * r, 0f, 0.75f * r),
            color,
            grow,
        )
    }

    /** Distance from the center of a rounded square (half size [h], corner radius [r]) to its outline along [a]. */
    private fun edge(h: Float, r: Float, a: Float): Float {
        val dx = cos(a)
        val dy = sin(a)
        var lo = 0f
        var hi = h * 1.5f
        repeat(20) {
            val t = (lo + hi) / 2
            val qx = abs(dx * t) - (h - r)
            val qy = abs(dy * t) - (h - r)
            val sdf = hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - r
            if (sdf < 0) lo = t else hi = t
        }
        return lo
    }

    private fun rotate(xs: FloatArray, ys: FloatArray, a: Float) {
        val c = cos(a)
        val s = sin(a)
        for (i in xs.indices) {
            val x = xs[i]
            xs[i] = x * c - ys[i] * s
            ys[i] = x * s + ys[i] * c
        }
    }

    // ---------------------------------------------------------------- names and the leap highlight

    /** Under the markers: a ring in the head's shape with a pulse running outward, turning with turning heads. */
    private fun drawLeapRing(g: GuiGraphicsExtractor, m: Marker) {
        val conf = cfg.dungeons
        val o = markerRadius() + max(1f, cell * 0.08f)
        val k = 2.2f
        val t = (System.currentTimeMillis() % PULSE_MS) / PULSE_MS.toFloat()
        g.pose().pushMatrix()
        g.pose().translate(m.x, m.y)
        if (conf.mapHeadsTurn && conf.mapPlayerHeadsOthers) g.pose().rotate(m.rot + HALF_PI)
        ringBox(g, o + k + 5f * t, 1.2f, 1.5f + k + 5f * t, withAlpha(m.color, 0.7f * (1f - t)))
        ringBox(g, o + k, 2.4f, 1.5f + k, 0xB3000000.toInt())
        ringBox(g, o + k, 1.4f, 1.5f + k, m.color)
        g.pose().popMatrix()
    }

    /** A ring [w] wide centered on the rounded square of half size [half] and corner radius [r] (an SVG stroke). */
    private fun ringBox(g: GuiGraphicsExtractor, half: Float, w: Float, r: Float, color: Int) {
        val out = half + w / 2
        panel(g, -out, -out, out, out, r + w / 2, 0, color, w)
    }

    /** The highlighted teammate's name above their marker, in their color, over everything else on the map. */
    private fun drawLeapLabel(g: GuiGraphicsExtractor, m: Marker) {
        val size = em((cell * 0.36f).coerceIn(4.5f, 7f) * cfg.dungeons.mapTextScale)
        val h = (size * capPerSize() + 5f).roundToInt().toFloat()
        val top = max(1f, m.y - markerRadius() - 5f - h)
        val w = advanceWidth(m.player.name, size)
        panel(g, m.x - w / 2 - 3.5f, top, m.x + w / 2 + 3.5f, top + h, SoulPanel.PILL, 0xE0101114.toInt())
        capText(g, m.player.name, m.x, top + h / 2, size, m.color)
    }

    /** A teammate's name in a pill under their marker. */
    private fun drawNameTag(g: GuiGraphicsExtractor, m: Marker) {
        val size = em((cell * 0.32f).coerceIn(4.5f, 7f) * cfg.dungeons.mapTextScale)
        val h = (size * capPerSize() + 4f).roundToInt().toFloat()
        val top = m.y + markerRadius() + 2.5f
        val w = advanceWidth(m.player.name, size)
        panel(g, m.x - w / 2 - 2.5f, top, m.x + w / 2 + 2.5f, top + h, SoulPanel.PILL, 0xB8101114.toInt())
        capText(g, m.player.name, m.x, top + h / 2, size, 0xFFE8E8E8.toInt())
    }

    // ---------------------------------------------------------------- helpers

    /** Marker/ring color for a dungeon class, read live from config. */
    private fun classColor(dungeonClass: DungeonClass): Int {
        val c = cfg.dungeons.colors
        return if (dungeonClass == DungeonClass.ARCHER) {
            c.classArcher.effective()
        } else if (dungeonClass == DungeonClass.BERSERK) {
            c.classBerserk.effective()
        } else if (dungeonClass == DungeonClass.MAGE) {
            c.classMage.effective()
        } else if (dungeonClass == DungeonClass.HEALER) {
            c.classHealer.effective()
        } else if (dungeonClass == DungeonClass.TANK) {
            c.classTank.effective()
        } else {
            DungeonClass.UNKNOWN.color
        }
    }

    private fun withAlpha(c: Int, a: Float): Int = (((c ushr 24) * a).roundToInt().coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    /** Sub-unit resolution of [panel]: map coordinates are drawn at this many steps per unit. */
    private const val Q = 4

    /** A [SoulPanel] at float map coordinates (pills, rings), resolved to a quarter unit. */
    private fun panel(g: GuiGraphicsExtractor, x0: Float, y0: Float, x1: Float, y1: Float, radius: Float, fill: Int, ring: Int = 0, ringWidth: Float = 1f) {
        g.pose().pushMatrix()
        g.pose().scale(1f / Q, 1f / Q)
        SoulPanel.draw(
            g, (x0 * Q).roundToInt(), (y0 * Q).roundToInt(), (x1 * Q).roundToInt(), (y1 * Q).roundToInt(),
            if (radius < 0f) SoulPanel.PILL else radius * Q, fill, ring, ringWidth * Q, scissor,
        )
        g.pose().popMatrix()
    }

    /** True while the local player holds a Spirit Leap / Infinileap (for names-on-leap). */
    private fun holdingLeap(): Boolean {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return false
        if (stack.isEmpty) return false
        return stack.hoverName.string.contains("leap", ignoreCase = true)
    }

    /** The skin to draw a head from: the player's own live, a default skin picked by uuid in the preview. */
    private fun faceSetup(player: DungeonPlayer, preview: Boolean): TextureSetup? {
        val loc = if (preview) DefaultPlayerSkin.get(player.uuid ?: UUID(0L, 0L)).body().texturePath() else skinLocation(player)
        return loc?.let { skinSetup(it) }
    }

    private fun skinLocation(player: DungeonPlayer): Identifier? {
        val uuid = player.uuid ?: return null
        val info = Minecraft.getInstance().connection?.getPlayerInfo(uuid) ?: return null
        return try {
            info.skin.body().texturePath()
        } catch (t: Throwable) {
            null
        }
    }

    private fun skinSetup(loc: Identifier): TextureSetup? = try {
        val view = SoulTextures.view(loc)
        val sampler = RenderSystem.getSamplerCache().getSampler(
            AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
            FilterMode.NEAREST, FilterMode.NEAREST, false,
        )
        TextureSetup.singleTexture(view, sampler)
    } catch (t: Throwable) {
        null
    }

    private fun cellX(comp: ComponentPos): Int = originX + (comp.x / 2) * (cell + gap)

    private fun cellY(comp: ComponentPos): Int = originY + (comp.z / 2) * (cell + gap)

    private fun texturedQuad(
        g: GuiGraphicsExtractor,
        setup: TextureSetup,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        color: Int,
    ) {
        val pose = Matrix3x2f(g.pose())
        // Non-null bounds (culling): AABB of the rotated quad.
        val bounds = ScreenRectangle(x0.toInt() - 1, y0.toInt() - 1, (x1 - x0).toInt() + 2, (y1 - y0).toInt() + 2)
            .transformMaxBounds(pose)
        g.guiRenderState.addGuiElement(
            TexturedQuadRenderState(
                GuiPipelines.GUI_TEXTURED, setup, pose,
                x0, y0, x1, y1, u0, v0, u1, v1, color, bounds, scissor,
            ),
        )
    }
}
