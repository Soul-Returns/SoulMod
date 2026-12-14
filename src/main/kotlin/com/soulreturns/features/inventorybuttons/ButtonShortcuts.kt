package com.soulreturns.features.inventorybuttons

/**
 * Ready-made commands the editor offers for a free spot (spec `mocks/inventory-buttons-kit/`, `CAT`): Hypixel menus,
 * trading and common warps, each with the name and icon a new button takes. Plus the Popular icon grid.
 */
object ButtonShortcuts {
    /** One quick pick: the command without `/`, the button's name and its icon's item id. */
    class Shortcut(val command: String, val name: String, val item: String)

    val menus: List<Shortcut> = listOf(
        Shortcut("storage", "Storage", "chest"),
        Shortcut("wardrobe", "Wardrobe", "leather_chestplate"),
        Shortcut("pets", "Pets", "bone"),
        Shortcut("sacks", "Sacks", "bundle"),
        Shortcut("loadouts", "Loadouts", "armor_stand"),
        Shortcut("stats", "Stats", "writable_book"),
        Shortcut("trades", "Trades", "emerald"),
        Shortcut("craft", "Crafting Table", "crafting_table"),
        Shortcut("skills", "Skills", "diamond_sword"),
        Shortcut("collection", "Collections", "painting"),
        Shortcut("hotm", "Heart of the Mountain", "player_head"),
        Shortcut("bz", "Bazaar", "gold_block"),
        Shortcut("ah", "Auction House", "gold_ingot"),
    )

    val warps: List<Shortcut> = listOf(
        Shortcut("warp hub", "Hub", "compass"),
        Shortcut("warp home", "Private Island", "red_bed"),
        Shortcut("warp garden", "Garden", "wheat"),
        Shortcut("warp dungeon_hub", "Dungeon Hub", "wither_skeleton_skull"),
        Shortcut("warp mines", "Dwarven Mines", "iron_pickaxe"),
        Shortcut("warp forge", "The Forge", "anvil"),
        Shortcut("warp camp", "Base Camp", "campfire"),
    )

    val all: List<Shortcut> = menus + warps

    /** The icon picker's Popular grid. */
    val popular: List<String> = listOf(
        "chest", "ender_chest", "bone", "bundle", "gold_block", "gold_ingot", "crafting_table", "compass", "red_bed", "diamond_sword",
        "painting", "emerald", "wheat", "wither_skeleton_skull", "anvil", "campfire", "iron_pickaxe", "player_head", "nether_star",
        "ender_pearl", "armor_stand", "writable_book", "cake", "oak_sign",
    )
}
