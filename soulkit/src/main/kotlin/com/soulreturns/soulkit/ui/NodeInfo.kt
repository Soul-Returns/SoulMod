package com.soulreturns.soulkit.ui

/**
 * One node as [KitTree.inspect] reports it: what it says and where it shows. For test drivers and debug dumps that find a
 * control by its text, act on it with real input and read its new state back.
 */
public class NodeInfo(
    /** The node's class name (`Slider`, `OptionStrip`, `TextNode`, …). */
    public val kind: String,
    /** Its narration: a control's name, role and value (`Volume, slider, 40`), a text node's text. */
    public val text: String,
    /** Left edge in logical px, as shown (its ancestors' scroll applied). */
    public val x: Int,
    /** Top edge in logical px, as shown. */
    public val y: Int,
    /** Width in logical px. */
    public val w: Int,
    /** Height in logical px. */
    public val h: Int,
    /** 0 for the tree's root, 1 and up for its overlays, topmost last. */
    public val layer: Int,
    /** Whether its center lies inside every clipping ancestor and the tree (scrolled into view). */
    public val visible: Boolean,
    /** Whether it is enabled (a disabled control shows dimmed and takes no input). */
    public val enabled: Boolean,
    /**
     * Whether it takes a press or focus, or shows a tooltip: what input can reach. A text, a tile without an action or a
     * row that only lights up under the pointer does not.
     */
    public val interactive: Boolean,
    /** Whether it or an ancestor is held in a state without input ([force]): a states row's specimen, not a live control. */
    public val forced: Boolean,
    /** Whether it has keyboard focus. */
    public val focused: Boolean,
    /** Whether the pointer is over it. */
    public val hovered: Boolean,
)
