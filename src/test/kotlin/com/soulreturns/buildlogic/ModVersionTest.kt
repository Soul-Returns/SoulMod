package com.soulreturns.buildlogic

import com.soulreturns.platform.updater.ReleaseVersions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ModVersionTest {
    @Test
    fun stableReleaseIsFollowedByTheNextBetaZeroDev() {
        assertEquals("0.3.4-beta.0.work.dev", ModVersion.dev("0.3.3"))
        assertEquals("1.0.10-beta.0.work.dev", ModVersion.dev("1.0.9"))
        assertEquals("0.4.1-beta.0.work.dev", ModVersion.dev("0.4.0"))
    }

    @Test
    fun betaReleaseIsFollowedByItsOwnDev() {
        assertEquals("0.3.4-beta.2.work.dev", ModVersion.dev("0.3.4-beta.2"))
        assertEquals("0.3.4-beta.10.work.dev", ModVersion.dev("0.3.4-beta.10"))
        assertEquals("0.3.4-rc1.work.dev", ModVersion.dev("0.3.4-rc1"))
    }

    @Test
    fun aDevNameKeepsOneSuffixEvenWhenUpgradingTheOldFormat() {
        val dev = ModVersion.dev("0.3.4-beta.2")
        assertEquals(dev, ModVersion.dev(dev))
        assertEquals(dev, ModVersion.dev("0.3.4-beta.2.dev"))
    }

    @Test
    fun anExplicitVersionWinsUnchanged() {
        assertEquals("0.3.3", ModVersion.resolve("0.3.3", "0.3.3"))
        assertEquals("0.3.4-beta.1", ModVersion.resolve("0.3.3", "0.3.4-beta.1"))
        assertEquals("0.3.4-beta.2.test.3", ModVersion.resolve("0.3.3", "0.3.4-beta.2.test.3"))
        assertEquals(ModVersion.dev("0.3.3"), ModVersion.resolve("0.3.3", null))
        assertEquals(ModVersion.dev("0.3.3"), ModVersion.resolve("0.3.3", "  "))
    }

    @Test
    fun malformedDeclaredVersionFailsTheBuild() {
        assertFailsWith<IllegalStateException> { ModVersion.dev("0.3") }
        assertFailsWith<IllegalStateException> { ModVersion.dev("0.3.3+build.5") }
        assertFailsWith<IllegalStateException> { ModVersion.dev("") }
    }

    @Test
    fun everyJarCarriesItsMinecraftAsBuildMetadata() {
        assertEquals("0.3.6-beta.1+mc26.3", ModVersion.forMinecraft("0.3.6-beta.1", "26.3"))
        assertEquals("0.3.7-beta.0.work.dev+mc26.2", ModVersion.forMinecraft(ModVersion.resolve("0.3.6", null), "26.2"))
        // The build adds the suffix; a release version given with one would get two.
        assertFailsWith<IllegalStateException> { ModVersion.resolve("0.3.6", "0.3.6+mc26.2") }
        assertFailsWith<IllegalStateException> { ModVersion.forMinecraft("0.3.6+mc26.2", "26.3") }
        assertFailsWith<IllegalStateException> { ModVersion.forMinecraft("0.3.6", "26.3 ") }
    }

    /** Jars of one mod version for different Minecraft versions are equal; neither is an update of the other. */
    @Test
    fun theMinecraftSuffixDoesNotChangeTheOrder() {
        val on262 = ModVersion.forMinecraft("0.3.6-beta.1", "26.2")
        val on263 = ModVersion.forMinecraft("0.3.6-beta.1", "26.3")
        assertEquals(0, ReleaseVersions.parse(on262)!!.compareTo(ReleaseVersions.parse(on263)!!))
        assertTrue(!ReleaseVersions.isNewer(on263, on262) && !ReleaseVersions.isNewer(on262, on263))
        assertTrue(ReleaseVersions.isNewer(on262, "0.3.5-beta.7"))
        assertTrue(ReleaseVersions.isNewer("0.3.6-beta.2+mc26.2", on263))
        assertTrue(ReleaseVersions.isNewer(ModVersion.forMinecraft(ModVersion.dev("0.3.6-beta.1"), "26.3"), on262))
    }

    /** The point of the `.dev` name, in the order the loader and the updater use. */
    @Test
    fun aDevBuildSortsAboveItsReleaseAndBelowTheNextOnes() {
        fun between(release: String, vararg later: String) {
            val dev = ModVersion.dev(release)
            assertNotNull(ReleaseVersions.parse(dev), "$dev must parse like Fabric parses it")
            assertTrue(ReleaseVersions.isNewer(dev, release), "$dev above $release")
            for (next in later) assertTrue(ReleaseVersions.isNewer(next, dev), "$next above $dev")
        }
        between("0.3.3", "0.3.4-beta.1", "0.3.4-beta.2", "0.3.4", "0.4.0")
        between("0.3.4-beta.2", "0.3.4-beta.3", "0.3.4-beta.10", "0.3.4")
        between("0.3.4-beta.9", "0.3.4-beta.10", "0.3.4")
        assertTrue(ReleaseVersions.isNewer(ModVersion.dev("0.3.3"), "0.3.4-beta.0"))
    }
}
