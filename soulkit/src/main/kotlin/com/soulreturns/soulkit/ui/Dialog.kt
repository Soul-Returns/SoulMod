package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** What a [DialogAction]'s button does in its dialog. */
public enum class DialogRole {
    /** A plain button. */
    DEFAULT,

    /** The main action: accent button and the fallback for Enter in a nondestructive dialog. */
    PRIMARY,

    /** A destructive action: never focused automatically or triggered by the dialog's Enter shortcut. */
    DANGER,

    /** A dismiss action: focused first in a destructive dialog. Esc invokes the first cancel action. */
    CANCEL,
}

/**
 * A button in a dialog's footer: [label], its [role], whether it is [enabled] (read on every build, so it can follow a
 * [KitState] the body edits: a prompt's OK while its field is empty) and what it does: [run] returns whether the
 * dialog closes (false keeps it open, e.g. on a validation error).
 */
public class DialogAction(
    /** The button text. */
    public val label: String,
    /** The role. */
    public val role: DialogRole = DialogRole.DEFAULT,
    /** Whether the button is enabled (read during the build). */
    public val enabled: () -> Boolean = { true },
    /** The action; returns whether the dialog closes. */
    public val run: () -> Boolean = { true },
)

/** An open dialog: [close] it from code (a timer, a finished task). */
public class KitDialog internal constructor(private val tree: KitTree, overlay: KitOverlay) {
    private var layer: KitOverlay? = overlay

    /** The dialog's overlay key. */
    public val key: String = overlay.key

    /** Whether this dialog is still open. */
    public val isOpen: Boolean get() = layer?.let { it in tree.openOverlays } == true

    /** Closes the dialog as if an action ran (no cancel callback). */
    public fun close() {
        if (isOpen) {
            resolve()
            tree.close(key)
        }
    }

    /** Resolves once and drops the closed overlay's retained content. */
    internal fun resolve(): Boolean {
        if (layer == null) return false
        layer = null
        return true
    }
}

/**
 * A button filled with [tint] (the accent button's look in another color: a danger button). [tint] 0 takes the theme's
 * danger color.
 */
public class TintButton(
    /** The text. */
    public val text: String,
    /** An icon before it, or null. */
    public val icon: KitIcon?,
    /** The fill, or 0 for the theme's danger color. */
    public val tint: Int,
) : Node() {
    init {
        label = text
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = ceil(ctx.textWidth(text, STYLE)).toInt() + PAD_X * 2
        if (icon != null) w += ICON + GAP
        return size(w, HEIGHT)
    }

    override fun lift(now: Long): Float = if (enabled && !Motion.reduced) state.hover.value(now) else 0f

    override fun drawScale(now: Long): Float =
        if (enabled && !Motion.reduced) 1f - 0.03f * state.press.value(now) else 1f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val c = if (tint == 0) t.stateDanger else tint
        val foreground = if (tint == 0) t.textOnBadge else t.textOnAccent
        val h = if (enabled) state.hover.value(d.now) else 0f
        val x1 = x + w
        val y1 = y + this.h
        if (h > 0.01f) {
            val o = 3
            d.panel(x - o, y - o, x1 + o, y1 + o, SoulPanel.outer(radius, o.toFloat()), 0, d.color(c, 0.25f * h), 3f)
        }
        d.panel(x, y, x1, y1, radius, Lerp.color(c, Lerp.color(c, WHITE, 0.14f), h))
        var cx = (x + PAD_X).toFloat()
        val ic = icon
        if (ic != null) {
            d.icon(ic, cx, y + (this.h - ICON) / 2f, ICON.toFloat(), foreground)
            cx += ICON + GAP
        }
        d.text(text, cx, y + (this.h - lineHeightOf(STYLE)) / 2f, STYLE, foreground)
    }

    override fun narration(): String = named(label ?: tooltip, "button") + if (enabled) "" else ", disabled"

    private companion object {
        val STYLE = TypeStyle(11.5f, 600, 0f, false, 14f)
        const val HEIGHT = 28
        const val PAD_X = 12
        const val GAP = 6
        const val ICON = 12
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}

/** A [TintButton]: filled with [tint] (0: the theme's danger color). */
public fun KitBuilder.tintButton(label: String, tint: Int = 0, icon: KitIcon? = null, onClick: () -> Unit): TintButton =
    add(TintButton(label, icon, tint).also { it.onClick = onClick })

/** A dialog's icon: [icon] on a [tint] wash (0: the accent). */
private class DialogIcon(private val ic: KitIcon, private val tint: Int) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(BOX, BOX)

    override val radius: Float get() = Tokens.Radius.ICON_BOX

    override fun drawSelf(d: KitDraw) {
        val c = if (tint == 0) d.theme.accent else tint
        d.panel(x, y, x + BOX, y + BOX, Tokens.Radius.ICON_BOX, d.color(c, 0.14f), d.color(c, 0.28f))
        d.icon(ic, x + (BOX - 18) / 2f, y + (BOX - 18) / 2f, 18f, c)
    }

    private companion object {
        const val BOX = 34
    }
}

internal const val DIALOG_BODY = "dialog-body"
internal const val DIALOG_PRIMARY = "dialog-primary"
internal const val DIALOG_CANCEL = "dialog-cancel"

private const val PANEL_PAD = 20
private const val PANEL_GAP = 16

/**
 * A dialog's panel: an optional [icon] on a [tint] wash, the [title], an optional [text], the [body] slot and the
 * [actions] in a right-aligned, wrapping footer. Each button calls [onAction]. [width] is the panel width when
 * used on its own; [KitTree.dialog] also fits it to the viewport.
 */
public fun KitBuilder.dialogPanel(
    title: String,
    text: String? = null,
    icon: KitIcon? = null,
    tint: Int = 0,
    width: Int = 360,
    actions: List<DialogAction>,
    onAction: (DialogAction) -> Unit = { it.run() },
    body: (KitBuilder.() -> Unit)? = null,
): SurfaceBox = buildDialogPanel(title, text, icon, tint, width, UNBOUNDED, actions, onAction, body)

private fun KitBuilder.buildDialogPanel(
    title: String,
    text: String?,
    icon: KitIcon?,
    tint: Int,
    width: Int,
    maxHeight: Int,
    actions: List<DialogAction>,
    onAction: (DialogAction) -> Unit,
    body: (KitBuilder.() -> Unit)?,
): SurfaceBox {
    val inset = minOf(PANEL_PAD, if (width >= 0) width / 10 else PANEL_PAD, maxHeight / 8)
    val contentWidth = if (width >= 0) width - inset * 2 else UNBOUNDED
    val ringInset = minOf(4, inset)
    val panelPad = inset - ringInset
    val cancel = actions.indexOfFirst { it.role == DialogRole.CANCEL }
    val primary = actions.indexOfFirst { it.role == DialogRole.PRIMARY || it.role == DialogRole.DANGER }
    return surface(SurfaceStyle.POPUP) {
        add(DialogLayout().limits(maxH = maxHeight - panelPad * 2)) {
            scroll {
                column(gap = PANEL_GAP) {
                    row(gap = 12, align = Align.START) {
                        if (icon != null && contentWidth >= 90) add(DialogIcon(icon, tint))
                        column(gap = 4) {
                            text(title, Tokens.Type.TITLE, wrap = true).breakAnywhere = true
                            if (text != null) text(text, Tokens.Type.BODY, wrap = true).breakAnywhere = true
                        }.grow()
                    }
                    if (body != null) column(gap = 8, block = body).key(DIALOG_BODY)
                }.pad(ringInset, ringInset, ringInset * 2, ringInset)
            }
            if (actions.isNotEmpty()) scroll {
                column(align = Align.END) {
                    flow(gap = 8) {
                        for ((i, a) in actions.withIndex()) {
                            val node: Node = when (a.role) {
                                DialogRole.DANGER -> tintButton(a.label) { onAction(a) }
                                DialogRole.PRIMARY -> button(a.label, variant = ButtonVariant.ACCENT) { onAction(a) }
                                else -> button(a.label) { onAction(a) }
                            }
                            node.key = when (i) {
                                cancel -> DIALOG_CANCEL
                                primary -> DIALOG_PRIMARY
                                else -> "dialog-action-$i"
                            }
                            node.enabled = a.enabled()
                        }
                    }.limits(maxW = contentWidth)
                }.pad(ringInset)
            }
        }
    }.pad(panelPad).fixedWidth(width)
}

/** The footer stays in view while the message scrolls; only exceptionally short windows need both to scroll. */
private class DialogLayout : Container() {
    private var sectionGap = 0

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val message = kids[0]
        val footer = kids.getOrNull(1)
        if (footer == null) {
            measureChild(message, maxW, maxH, ctx)
            return size(minOf(maxW, measuredW(message)), measuredH(message))
        }
        sectionGap = minOf(PANEL_GAP, maxH / 6)
        val messageRoom = minOf(24, maxH / 3)
        measureChild(footer, maxW, maxH - sectionGap - messageRoom, ctx)
        measureChild(message, maxW, maxH - sectionGap - measuredH(footer), ctx)
        return size(minOf(maxW, maxOf(measuredW(message), measuredW(footer))), measuredH(message) + sectionGap + measuredH(footer))
    }

    override fun layoutContent(ctx: LayoutContext) {
        var top = contentY
        for (c in kids) {
            val h = measuredH(c)
            placeChild(c, contentX, top, contentW, h, ctx)
            top += h + sectionGap
        }
    }
}

/** Whether [n] lies in a dialog's body slot. */
private fun inBody(n: Node): Boolean {
    var p: Node? = n
    while (p != null) {
        if (p.key == DIALOG_BODY) return true
        p = p.parent
    }
    return false
}

/** Initial focus must be in view even after opening by mouse, when the focus ring is hidden. */
private fun revealInitialFocus(n: Node) {
    var p = n.parent
    while (p != null) {
        if (p is Scroll) p.reveal(n.y, n.y + n.h)
        p = p.parent
    }
}

/**
 * Opens a modal dialog (key [key]) centered over a dimmed screen. Tab cycles inside; clicking the backdrop does
 * nothing. Focus starts in the [body] or on the primary action. Enter runs the primary action if the focused node
 * passes on it. If there is a [DialogRole.DANGER] action, Cancel takes initial focus when available, and actions
 * only run when clicked or explicitly focused and activated.
 *
 * An action whose [DialogAction.run] returns true closes the dialog. Esc dismisses it and invokes the first
 * [DialogRole.CANCEL] action once. [onDismiss] runs after a successful cancel action or an Esc dismissal.
 *
 * A prompt: keep the field's text in a [KitState] made before the call, read it in [body] (the field) and in the
 * primary action's `run` and `enabled`.
 */
public fun KitTree.dialog(
    title: String,
    text: String? = null,
    icon: KitIcon? = null,
    tint: Int = 0,
    width: Int = 360,
    key: String = "dialog",
    actions: List<DialogAction>,
    onDismiss: () -> Unit = {},
    body: (KitBuilder.() -> Unit)? = null,
): KitDialog {
    val cancel = actions.firstOrNull { it.role == DialogRole.CANCEL }
    val primary = actions.firstOrNull { it.role == DialogRole.PRIMARY }
    val destructive = actions.any { it.role == DialogRole.DANGER }
    lateinit var dialog: KitDialog
    var running: DialogAction? = null
    val run: (DialogAction) -> Unit = run@{ a ->
        if (running != null || !dialog.isOpen || !a.enabled()) return@run
        running = a
        val close = try {
            a.run()
        } finally {
            running = null
        }
        if (close && dialog.isOpen) {
            dialog.close()
            if (a.role == DialogRole.CANCEL) onDismiss()
        }
    }
    val overlay = KitOverlay(
        key,
        Placement.CENTER,
        modal = true,
        onClose = {
            if (dialog.resolve()) {
                if (running?.role != DialogRole.CANCEL) cancel?.run?.invoke()
                onDismiss()
            }
        },
        initialFocus = { nodes ->
            val target = if (destructive) {
                nodes.firstOrNull { it.key == DIALOG_CANCEL } ?: nodes.firstOrNull { inBody(it) }
            } else {
                nodes.firstOrNull { inBody(it) } ?: nodes.firstOrNull { it.key == DIALOG_PRIMARY }
            }
            target?.also(::revealInitialFocus)
        },
        onKey = { k, _ ->
            if ((k == Keys.ENTER || k == Keys.KP_ENTER) && (destructive || primary != null)) {
                if (!destructive && primary != null) run(primary)
                true
            } else {
                false
            }
        },
    ) {
        val maxW = (this@dialog.width - Anchoring.MARGIN * 2).coerceAtLeast(0)
        val maxH = (this@dialog.height - Anchoring.MARGIN * 2).coerceAtLeast(0)
        val panelWidth = if (width >= 0) minOf(width, maxW) else maxW
        buildDialogPanel(title, text, icon, tint, panelWidth, maxH, actions, run, body)
    }.also { it.fallbackInitialFocus = !destructive }
    dialog = KitDialog(this, overlay)
    open(overlay)
    return dialog
}

/** An alert: [title], [text] and one OK button ([ok]); Enter, Esc or the button close it, then [onOk] runs. */
public fun KitTree.alert(title: String, text: String, ok: String = "OK", icon: KitIcon? = icon("info"), key: String = "dialog", onOk: () -> Unit = {}): KitDialog {
    var done = false
    val once = { if (!done) { done = true; onOk() } }
    return dialog(title, text, icon, key = key, actions = listOf(DialogAction(ok, DialogRole.PRIMARY) { once(); true }), onDismiss = once)
}

/**
 * A confirmation: [title], [text], Cancel and Confirm ([danger] makes Confirm a danger button and the icon a warning).
 * Enter confirms only in a nondestructive confirmation unless the Confirm button is explicitly focused. Esc cancels.
 */
public fun KitTree.confirm(
    title: String,
    text: String,
    confirm: String = "Confirm",
    cancel: String = "Cancel",
    danger: Boolean = false,
    icon: KitIcon? = if (danger) icon("warn") else null,
    key: String = "dialog",
    onCancel: () -> Unit = {},
    onConfirm: () -> Unit,
): KitDialog = dialog(
    title, text, icon, tint = if (danger) theme.stateDanger else 0, key = key,
    actions = listOf(
        DialogAction(cancel, DialogRole.CANCEL) { onCancel(); true },
        DialogAction(confirm, if (danger) DialogRole.DANGER else DialogRole.PRIMARY) { onConfirm(); true },
    ),
)
