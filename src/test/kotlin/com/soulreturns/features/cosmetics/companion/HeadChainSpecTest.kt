package com.soulreturns.features.cosmetics.companion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HeadChainSpecTest {
    private val head = "df03ad96092f3f789902436709cdf69de6b727c121b3c2daef9ffa1ccaed186c"
    private val body = "9624160eb99bdc651da38db99cd7c09f1da669ed82b9cbc2828746e650c765da"

    private fun params(extra: String = ""): JsonObject = Json.parseToJsonElement(
        """{"head":"$head","body":"$body","segments":6,"scale":0.25,"spacing":0.5,"offset":[0.75,1.35,-0.2],
           "wiggle":{"amplitude":0.4,"periodMs":1600,"phasePerSegment":0.6}$extra}""",
    ).jsonObject

    private fun at(spec: HeadChainSpec, i: Int, t: Long) = FloatArray(3).also { spec.segment(i, t, it) }

    private fun close(expected: Double, actual: Number, eps: Double = 1e-5) =
        assertTrue(abs(expected - actual.toDouble()) < eps, "expected $expected, got $actual")

    @Test
    fun contractExampleParses() {
        val s = assertNotNull(HeadChainSpec.parse(params()))
        assertEquals(head, s.head)
        assertEquals(body, s.body)
        assertEquals(6, s.segments)
        close(0.25, s.scale)
        close(0.75, s.offsetRight)
        close(1.35, s.offsetUp)
        close(-0.2, s.offsetBack)
        assertEquals(1600L, s.periodMs)
        close(0.5 * 1.1875 * 0.25, s.headSize)
    }

    @Test
    fun headSitsAtTheOffsetAndTheBodyTrailsBehindAtScaledSpacing() {
        val s = HeadChainSpec.parse(params())!!
        // t = 0: sin(0) = 0 for the head, so it sits exactly at the offset (0.2 forward).
        val h = at(s, 0, 0)
        close(0.75, h[0]); close(1.35, h[1]); close(0.2, h[2])
        for (i in 1 until 6) close(0.2 - i * 0.5 * 0.25, at(s, i, 0)[2])
    }

    @Test
    fun wiggleIsSidewaysHalfTheAmplitudeEitherWayAndPhaseShiftedPerSegment() {
        val s = HeadChainSpec.parse(params())!!
        // A quarter period: the head is at its rightmost, amplitude 0.4 * scale 0.25 = 0.1 swing, 0.05 each way.
        close(0.75 + 0.05, at(s, 0, 400)[0])
        close(0.75 - 0.05, at(s, 0, 1200)[0])
        // Segment i lags the head by i * phasePerSegment.
        close(0.75 + 0.05 * kotlin.math.sin(Math.PI / 2 - 3 * 0.6), at(s, 3, 400)[0])
        // Height and chain position never move.
        for (t in longArrayOf(0, 123, 400, 999, 1599)) {
            close(1.35, at(s, 2, t)[1]); close(0.2 - 2 * 0.125, at(s, 2, t)[2])
        }
        // Periodic, also for times before zero.
        close(at(s, 4, 250)[0].toDouble(), at(s, 4, 250 + 1600 * 1000L)[0])
        close(at(s, 4, 250)[0].toDouble(), at(s, 4, 250 - 1600L)[0])
    }

    @Test
    fun toWorldFollowsMinecraftYaw() {
        val p = floatArrayOf(1f, 2f, 3f) // 1 right, 2 up, 3 forward
        // yaw 0 faces +Z, right hand towards -X
        HeadChainSpec.toWorld(p, 0f).let { close(-1.0, it[0]); close(2.0, it[1]); close(3.0, it[2]) }
        // yaw 90 faces -X, right hand towards -Z
        HeadChainSpec.toWorld(p, 90f).let { close(-3.0, it[0]); close(-1.0, it[2]) }
        // yaw 180 faces -Z, right hand towards +X
        HeadChainSpec.toWorld(p, 180f).let { close(1.0, it[0]); close(-3.0, it[2]) }
    }

    @Test
    fun clampsWhateverTheBackendSends() {
        val wild = Json.parseToJsonElement(
            """{"head":"$head","body":"$body","segments":500,"scale":40,"spacing":9,"offset":[30,40,0],
               "wiggle":{"amplitude":50,"periodMs":1,"phasePerSegment":99}}""",
        ).jsonObject
        val s = HeadChainSpec.parse(wild)!!
        assertEquals(HeadChainSpec.MAX_SEGMENTS, s.segments)
        close(HeadChainSpec.MAX_SCALE.toDouble(), s.scale)
        close(HeadChainSpec.MAX_SPACING.toDouble(), s.spacing)
        close(HeadChainSpec.MAX_AMPLITUDE.toDouble(), s.amplitude)
        assertEquals(HeadChainSpec.MIN_PERIOD_MS, s.periodMs)
        close(2 * Math.PI, s.phasePerSegment)
        // Offset keeps its direction, shortened to 4 blocks.
        close(4.0, sqrt((s.offsetRight * s.offsetRight + s.offsetUp * s.offsetUp + s.offsetBack * s.offsetBack).toDouble()), 1e-4)
        close(2.4, s.offsetRight, 1e-4); close(3.2, s.offsetUp, 1e-4)
        val low = Json.parseToJsonElement("""{"head":"$head","body":"$body","segments":-3,"scale":0.001,"spacing":-1}""").jsonObject
        HeadChainSpec.parse(low)!!.let {
            assertEquals(1, it.segments)
            close(HeadChainSpec.MIN_SCALE.toDouble(), it.scale)
            close(0.0, it.spacing)
        }
    }

    @Test
    fun missingOrWrongTypedValuesFallBackToDefaults() {
        val s = HeadChainSpec.parse(
            Json.parseToJsonElement("""{"head":"$head","body":"$body","segments":"9","offset":"x","wiggle":[]}""").jsonObject,
        )!!
        assertEquals(6, s.segments)
        close(0.75, s.offsetRight)
        close(0.4, s.amplitude)
    }

    @Test
    fun malformedTexturesDrawNothing() {
        assertNull(HeadChainSpec.parse(Json.parseToJsonElement("""{"body":"$body"}""").jsonObject))
        assertNull(HeadChainSpec.parse(Json.parseToJsonElement("""{"head":"not a hash","body":"$body"}""").jsonObject))
        assertNull(HeadChainSpec.parse(Json.parseToJsonElement("""{"head":"$head","body":12}""").jsonObject))
        // Upper case hashes are fine.
        assertNotNull(HeadChainSpec.parse(Json.parseToJsonElement("""{"head":"${head.uppercase()}","body":"$body"}""").jsonObject))
    }
}
