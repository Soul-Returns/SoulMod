package com.soulreturns.platform.updater

/** Pure rules for when the updater acts by itself, so they are testable. */
object UpdatePolicy {
    /**
     * Startup and hourly checks, the title-screen question and offer. A development run
     * (`FabricLoader.isDevelopmentEnvironment`, the same notion as [ModsFolder.locate]) stays silent;
     * only an explicit check (`/soul update check`, Check now) and `/soul dev update` previews run there.
     */
    fun automatic(isDevelopment: Boolean): Boolean = !isDevelopment

    /**
     * The channel checks run on: the stored `updates.channel`, except that Test needs the backend to
     * list the player as a tester ([tester] true; null = not known yet this session). Otherwise a
     * stored Test behaves as Beta. Unknown values are Stable.
     */
    fun channel(stored: String, tester: Boolean?): String = when (stored) {
        ReleaseVersions.TEST -> if (tester == true) ReleaseVersions.TEST else ReleaseVersions.BETA
        ReleaseVersions.BETA -> ReleaseVersions.BETA
        else -> ReleaseVersions.STABLE
    }

    /** The value to store instead of [stored], or null to keep it: Test falls back to Beta once the player is known not to be a tester. */
    fun channelReset(stored: String, tester: Boolean?): String? =
        if (stored == ReleaseVersions.TEST && tester == false) ReleaseVersions.BETA else null
}
