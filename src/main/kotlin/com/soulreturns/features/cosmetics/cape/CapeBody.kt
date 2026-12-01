package com.soulreturns.features.cosmetics.cape

import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

/**
 * The wearer's body for the cloth (rule://cosmetics, "Capes"): the shoulder anchors, the rest drape and the colliders in
 * the feet frame, from the model poses. Pure (no game state), so the motion tests drive the very body the renderer
 * does. One caller at a time (shared scratch).
 */
internal object CapeBody {
    private val tmp = Matrix4f()
    private val v = Vector3f()

    /** What the colliders follow, filled by the caller per frame. */
    class Pose {
        var crouching = false
        var sitting = false
        var head = false
        var chest = false
        var legs = false

        /** The right leg's swing (rad, HumanoidModel's): the left leg swings opposite, each arm against its leg. */
        var legSwing = 0f

        /** The head's turn against the body and its pitch (rad). */
        var headYaw = 0f
        var headPitch = 0f

        /** Vanilla's cape lean in degrees (PlayerCapeModel: 6 + half the lean + the flap): the rest drape only. */
        var leanDeg = 6f
    }

    /**
     * [rootL]: the model root in the feet frame (model pixels × 1/16 come after); [capeL]: the cape layer's pose (the
     * armor offset applied). Fills [w]'s anchors and drape, and [env]'s colliders and body frame when [colliders].
     */
    fun fill(w: CapeWearer, env: ClothEnv, rootL: Matrix4fc, capeL: Matrix4fc, cloth: ClothParams, p: Pose, colliders: Boolean) {
        // HumanoidModel's crouch (26.2 setupAnim): the body drops 3.2 px and leans 0.5 rad forward around its new top, the
        // head drops 4.2 px, the arms 3.2 px (and tilt 0.4 rad further), the legs sit 4 px further back. The cape is the
        // body's child, so its pins and the torso both live in that dropped, leaning frame.
        val bodyX = if (p.crouching) CROUCH_LEAN else 0f
        val bodyY = if (p.crouching) CROUCH_BODY_DROP else 0f
        tmp.set(capeL).scale(1f / 16f).translate(0f, bodyY, 0f).rotateX(bodyX)
        val cols = w.sim.cols
        for (c in 0 until cols) {
            // The cape hangs at body z 2..3 (vanilla's cape box): its middle sheet at 2.5.
            v.set((-5f + 10f * c / (cols - 1)) * cloth.width, 0f, 2.5f)
            tmp.transformPosition(v)
            w.anchors[c * 3] = v.x
            w.anchors[c * 3 + 1] = v.y
            w.anchors[c * 3 + 2] = v.z
        }
        val lean = Math.toRadians(p.leanDeg.toDouble().coerceIn(0.0, 150.0)).toFloat()
        v.set(0f, cos(lean), sin(lean))
        tmp.transformDirection(v).normalize()
        w.downX = v.x
        w.downY = v.y
        w.downZ = v.z
        w.outward = if (tmp.determinant3x3() >= 0f) 1f else -1f
        // Where the head looks, level: the model's forward is -z.
        tmp.set(rootL).rotateY(p.headYaw)
        v.set(0f, 0f, -1f)
        tmp.transformDirection(v)
        val fl = kotlin.math.sqrt(v.x * v.x + v.z * v.z)
        env.facingX = if (fl > 1e-4f) v.x / fl else 0f
        env.facingZ = if (fl > 1e-4f) v.z / fl else 0f
        w.poseLean = bodyX
        w.poseDrop = bodyY
        w.root.set(rootL).scale(1f / 16f)
        if (!colliders) return

        val torsoGrow = if (p.chest) 1f else if (p.legs) 0.5f else 0f
        val legGrow = if (p.legs) 0.5f else 0f
        val armGrow = if (p.chest) 1f else 0f
        val headGrow = if (p.head) 1f else 0f
        tmp.set(rootL).scale(1f / 16f).translate(0f, bodyY, 0f).rotateX(bodyX)
        env.body.set(tmp, 0f, 0f, 0f, 0f, 0f, 0f)
        env.limits = true
        // Torso: its top is under the head, its front never open; the back is where the cape lies.
        env.boxes[0].set(
            tmp, -4f - torsoGrow, 0f, -2f - torsoGrow, 4f + torsoGrow, 12f + torsoGrow, 2f + torsoGrow,
            FLAT, ClothBox.X0 or ClothBox.X1 or ClothBox.BOTTOM or ClothBox.BACK,
        )
        // The head overhangs the pins: cloth flipping up folds back under it and leaves by its underside, which keeps only
        // HEAD_UNDER below the shoulder line (the collar right under a turned head is the cape's, not the head's). Crouched,
        // the head's underside sits 2.2 px below the shoulder line: vanilla's cape passes under its lower back there, so the
        // collider's underside stays at the shoulder line instead of shoving the top rows down into the leaning back.
        val headY = if (p.crouching) CROUCH_HEAD_DROP else 0f
        val under = bodyY - 2.5f * sin(bodyX) - headY
        tmp.set(rootL).scale(1f / 16f).translate(0f, headY, 0f).rotateZYX(0f, p.headYaw, p.headPitch)
        env.boxes[1].set(
            tmp, -4f - headGrow, -8f - headGrow, -4f - headGrow, 4f + headGrow, minOf(0f, under) + HEAD_UNDER - ROUND, 4f + headGrow,
            ROUND, ClothBox.TOP or ClothBox.BOTTOM or ClothBox.BACK,
        )
        val armTilt = if (p.crouching) 0.4f else 0f
        val armY = 2f + bodyY
        val rightArm = if (p.sitting) -0.62831855f else -p.legSwing / 1.4f + armTilt
        val leftArm = if (p.sitting) -0.62831855f else p.legSwing / 1.4f + armTilt
        tmp.set(rootL).scale(1f / 16f).translate(-5f, armY, 0f).rotateX(rightArm)
        env.boxes[2].set(
            tmp, -3f - armGrow, -2f - armGrow, -2f - armGrow, 1f + armGrow, 10f + armGrow, 2f + armGrow,
            ARM, ClothBox.TOP or ClothBox.BOTTOM or ClothBox.BACK,
        )
        tmp.set(rootL).scale(1f / 16f).translate(5f, armY, 0f).rotateX(leftArm)
        env.boxes[3].set(
            tmp, -1f - armGrow, -2f - armGrow, -2f - armGrow, 3f + armGrow, 10f + armGrow, 2f + armGrow,
            ARM, ClothBox.TOP or ClothBox.BOTTOM or ClothBox.BACK,
        )
        val legZ = if (p.crouching) 4f else 0f
        val rightLeg = if (p.sitting) -1.4137167f else p.legSwing
        val leftLeg = if (p.sitting) -1.4137167f else -p.legSwing
        tmp.set(rootL).scale(1f / 16f).translate(-1.9f, 12f, legZ).rotateX(rightLeg)
        env.boxes[4].set(
            tmp, -2f - legGrow, 0f, -2f - legGrow, 2f + legGrow, 12f + legGrow, 2f + legGrow,
            LEG, ClothBox.BOTTOM or ClothBox.BACK,
        )
        tmp.set(rootL).scale(1f / 16f).translate(1.9f, 12f, legZ).rotateX(leftLeg)
        env.boxes[5].set(
            tmp, -2f - legGrow, 0f, -2f - legGrow, 2f + legGrow, 12f + legGrow, 2f + legGrow,
            LEG, ClothBox.BOTTOM or ClothBox.BACK,
        )
        env.boxCount = 6
    }

    /**
     * Distance kept from each part (model px). The back is flat, so the mesh between two nodes lying on it stays outside;
     * around the head's edges a straight edge between two nodes cuts the corner, so it keeps more. The arms stay under
     * half a pixel: the pins sit on the shoulders, half a pixel behind the arms' back. On the back the cloth's inner face
     * (half its thickness in) clears the skin's outer layer (a quarter pixel), so a cape pressed flat stays in sight.
     */
    private const val FLAT = 0.85f
    private const val ROUND = 1.1f
    private const val HEAD_UNDER = 0.3f
    private const val ARM = 0.4f
    private const val LEG = 1.2f

    // HumanoidModel's crouch pose (model px and rad), from 26.2's setupAnim.
    private const val CROUCH_LEAN = 0.5f
    private const val CROUCH_BODY_DROP = 3.2f
    private const val CROUCH_HEAD_DROP = 4.2f
}
