package com.soulreturns.features.dev

import com.soulreturns.soulkit.ui.KitHost
import com.soulreturns.soulkit.ui.KitTree
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import java.lang.reflect.Modifier

/**
 * Dev-only hook of the hot-reload agent (`tools/hotreload`): right after the agent redefined classes in a running client
 * it calls [afterReload] on the client thread through reflection, so a change shows without closing the open screen.
 * Nothing in the mod calls it; in normal play it never runs.
 */
object HotReload {
    /**
     * Drops SoulKit's recorded draws (a node whose drawing code changed would replay its old frame) and rebuilds the open
     * screen in place, as a window resize does: [Screen.resize] runs its `init()` again on the same instance, so its
     * fields keep their values, and every SoulKit tree it holds rebuilds from its `build()`. Returns what it refreshed.
     */
    @JvmStatic
    fun afterReload(): String {
        // SoulKit drops them itself on every resource reload; KitCapture is internal to it.
        val capture = Class.forName("com.soulreturns.soulkit.ui.KitCapture")
        capture.getMethod("invalidateAll").invoke(capture.getField("INSTANCE").get(null))
        val screen = Minecraft.getInstance().gui.screen() ?: return "no screen open (HUDs redraw)"
        val trees = treesOf(screen)
        trees.forEach(KitTree::invalidate)
        screen.resize(screen.width, screen.height)
        return screen.javaClass.name + " re-initialized" + if (trees.isEmpty()) "" else ", ${trees.size} SoulKit tree(s) rebuilt"
    }

    private fun treesOf(screen: Screen): List<KitTree> {
        val trees = LinkedHashSet<KitTree>()
        var type: Class<*>? = screen.javaClass
        while (type != null && type != Screen::class.java) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                if (!KitTree::class.java.isAssignableFrom(field.type) && !KitHost::class.java.isAssignableFrom(field.type)) continue
                field.isAccessible = true
                when (val value = field.get(screen)) {
                    is KitTree -> trees += value
                    is KitHost -> trees += value.tree
                }
            }
            type = type.superclass
        }
        return trees.toList()
    }
}
