package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** What a [DialogAction]'s button does in its dialog. */
public enum class DialogRole {
    /** A plain button. */
    DEFAULT,

    /** The main action: accent button, focused when the dialog opens, Enter runs it. */
    PRIMARY,

    /** A destructive main action: danger button, otherwise like [PRIMARY]. */
    DANGER,

    /** Closes without acting; Esc runs it too. */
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
public class KitDialog internal constructor(private val tree: KitTree, /** The dialog's overlay key. */ public val key: String) {
    internal var resolved = false

    /** Whether the dialog is still open. */
    public val isOpen: Boolean get() = tree.openOverlays.any { it.key == key }

    /** Closes the dialog as if an action ran (no cancel callback). */
    public fun close() {
        resolved = true
        tree.close(key)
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

    override fun lift(now: Long): Float = if (enabled) state.hover.value(now) else 0f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val c = if (tint == 0) t.stateDanger else tint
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
            d.icon(ic, cx, y + (this.h - ICON) / 2f, ICON.toFloat(), t.textOnAccent)
            cx += ICON + GAP
        }
        d.text(text, cx, y + (this.h - lineHeightOf(STYLE)) / 2f, STYLE, t.textOnAccent)
    }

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

/**
 * A dialog's panel: an optional [icon] on a [tint] wash, the [title], an optional [text], the [body] slot and the
 * [actions] right-aligned in the footer. The dialogs [KitTree.dialog] opens are this panel; alone it is a static
 * specimen (each button calls [onAction]).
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
): SurfaceBox = surface(SurfaceStyle.POPUP, gap = 16) {
    row(gap = 12, align = Align.START) {
        if (icon != null) add(DialogIcon(icon, tint))
        column(gap = 4) {
            text(title, Tokens.Type.TITLE)
            if (text != null) text(text, Tokens.Type.BODY, wrap = true)
        }.grow()
    }
    if (body != null) column(gap = 8) { body() }.key(DIALOG_BODY)
    row(gap = 8) {
        spacer()
        for ((i, a) in actions.withIndex()) {
            val primary = a.role == DialogRole.PRIMARY || a.role == DialogRole.DANGER
            val node: Node = if (a.role == DialogRole.DANGER) {
                tintButton(a.label) { onAction(a) }
            } else if (a.role == DialogRole.PRIMARY) {
                button(a.label, variant = ButtonVariant.ACCENT) { onAction(a) }
            } else {
                button(a.label) { onAction(a) }
            }
            node.key = if (primary) DIALOG_PRIMARY else "dialog-action-$i"
            node.enabled = a.enabled()
        }
    }
}.pad(18).fixedWidth(width)

/** Whether [n] lies in a dialog's body slot. */
private fun inBody(n: Node): Boolean {
    var p: Node? = n
    while (p != null) {
        if (p.key == DIALOG_BODY) return true
        p = p.parent
    }
    return false
}

/**
 * Opens a modal dialog (key [key]): a [dialogPanel] centered over a dimmed screen. Focus moves to the first focusable
 * node of the [body] (a prompt's field) or else the primary action, and Tab cycles inside the dialog. Enter runs the
 * primary action (when the focused node does not take Enter itself), Esc and the [DialogRole.CANCEL] action close it
 * (then [onDismiss] runs). An action whose [DialogAction.run] returns true closes the dialog.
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
    val dialog = KitDialog(this, key)
    val cancel = actions.firstOrNull { it.role == DialogRole.CANCEL }
    val primary = actions.firstOrNull { it.role == DialogRole.PRIMARY || it.role == DialogRole.DANGER }
    val run: (DialogAction) -> Unit = { a ->
        if (!dialog.resolved && a.enabled() && a.run()) dialog.close()
    }
    open(
        KitOverlay(
            key,
            Placement.CENTER,
            modal = true,
            onClose = {
                if (!dialog.resolved) {
                    dialog.resolved = true
                    cancel?.run?.invoke()
                    onDismiss()
                }
            },
            initialFocus = { nodes -> nodes.firstOrNull { inBody(it) } ?: nodes.firstOrNull { it.key == DIALOG_PRIMARY } },
            onKey = { k, _ ->
                if ((k == Keys.ENTER || k == Keys.KP_ENTER) && primary != null) {
                    run(primary)
                    true
                } else {
                    false
                }
            },
        ) {
            dialogPanel(title, text, icon, tint, width, actions, run, body)
        },
    )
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
 * Enter confirms, Esc cancels.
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
