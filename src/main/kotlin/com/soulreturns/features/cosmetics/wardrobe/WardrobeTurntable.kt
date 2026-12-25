package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.CosmeticSlots
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** The view lives across remounts of the player node, including a catalog arriving during a drag. */
internal class WardrobeTurntable {
    private var restingYaw = FRONT
    private var targetYaw = FRONT
    private var targetTilt = TILT
    var yaw = FRONT
        private set
    var tilt = TILT
        private set
    private var lastFrame = Long.MIN_VALUE
    private var lastPress = Long.MIN_VALUE
    private var pressX = 0f
    private var pressY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var startYaw = FRONT
    private var startTilt = TILT
    private var dragging = false

    fun open(slot: String?) {
        restingYaw = if (slot == CosmeticSlots.CAPE) FRONT + 180f else FRONT
        if (!dragging) reset()
        if (lastFrame == Long.MIN_VALUE) yaw = targetYaw
    }

    fun reset() {
        dragging = false
        lastPress = Long.MIN_VALUE
        targetYaw = restingYaw + ((yaw - restingYaw) / 360f).roundToInt() * 360f
        targetTilt = TILT
    }

    fun press(x: Float, y: Float, now: Long) {
        if (now - lastPress in 0L..400L && abs(x - pressX) <= 4 && abs(y - pressY) <= 4) {
            reset()
            return
        }
        lastPress = now
        pressX = x
        pressY = y
        lastX = x
        lastY = y
        startYaw = yaw
        startTilt = tilt
        dragging = true
    }

    fun drag(x: Float, y: Float) {
        if (!dragging) return
        if (abs(x - pressX) > 4 || abs(y - pressY) > 4) lastPress = Long.MIN_VALUE
        turn((lastX - x) * 0.8f, (y - lastY) * 0.3f)
        lastX = x
        lastY = y
    }

    fun release() {
        dragging = false
    }

    fun cancel(): Boolean {
        if (!dragging) return false
        dragging = false
        lastPress = Long.MIN_VALUE
        targetYaw = startYaw
        targetTilt = startTilt
        return true
    }

    fun turn(degrees: Float, pitch: Float) {
        targetYaw += degrees
        targetTilt = (targetTilt + pitch).coerceIn(-10f, 25f)
    }

    fun advance(now: Long, reduced: Boolean) {
        val elapsed = if (lastFrame == Long.MIN_VALUE) 0L else (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now
        val amount = if (reduced) 1f else 1f - exp(-elapsed / 70f)
        yaw += (targetYaw - yaw) * amount
        tilt += (targetTilt - tilt) * amount
        if (!dragging && abs(yaw - targetYaw) < 0.01f) {
            if (abs(targetYaw) > 360f) targetYaw -= ((targetYaw - restingYaw) / 360f).roundToInt() * 360f
            yaw = targetYaw
        }
        if (abs(tilt - targetTilt) < 0.01f) tilt = targetTilt
    }

    private companion object {
        const val FRONT = -26.02f
        const val TILT = 9.98f
    }
}
