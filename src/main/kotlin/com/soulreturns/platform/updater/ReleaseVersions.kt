package com.soulreturns.platform.updater

import net.fabricmc.loader.api.SemanticVersion

/**
 * Soul release versions: `x.y.z` (stable), `x.y.z-<prerelease>` (beta) and `x.y.z-beta.N.test.M`
 * (test: a prerelease with the identifier `test`), compared with Fabric's own [SemanticVersion].
 *
 * Fabric's order is the one that matters: with two `soul` jars in the mods folder the loader picks
 * the higher one by exactly this comparison, and the backend's `latest` uses the same SemVer 2.0
 * order. A hand-rolled "natural" order would disagree with both, so the updater could offer a jar
 * Fabric never loads, or delete the one it would. A test build sorts above the beta it is built on
 * and below the next beta and stable (`0.3.5-beta.5 < 0.3.5-beta.5.test.1 < 0.3.5-beta.6 < 0.3.5`).
 *
 * SemVer compares alphanumeric prerelease identifiers lexically: `0.2.0-beta10 < 0.2.0-beta9`. Past
 * beta 9, tag `-beta.10` (a dot-separated numeric identifier compares numerically); `make bump`
 * refuses the ambiguous form.
 */
object ReleaseVersions {
    /** Strict SemVer parse; null for anything else (wildcards, `Unknown`, garbage). */
    fun parse(text: String): SemanticVersion? =
        try {
            SemanticVersion.parse(text.trim()).takeIf { !it.hasWildcard() }
        } catch (_: Exception) {
            null
        }

    /** True when [candidate] is strictly newer than [current]; false when either does not parse. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(current) ?: return false
        return a > b
    }

    /**
     * The mod version without SemVer build metadata: every jar is `<mod version>+mc<minecraft>`
     * (`0.3.6-beta.1+mc26.3`), while release notes, What's new and the version players read are the
     * mod version (`0.3.6-beta.1`). Build metadata takes no part in the order, so comparisons keep
     * the full string.
     */
    fun withoutBuild(version: String): String = version.substringBefore('+')

    /**
     * The backend's channel rule: `test` when the prerelease part has the identifier `test`, `beta`
     * for any other prerelease, else `stable`.
     */
    fun channelOf(version: SemanticVersion): String {
        val pre = version.prereleaseKey.orElse(null) ?: return STABLE
        return if (pre.split('.').contains(TEST)) TEST else BETA
    }

    /**
     * Whether a player on [channel] is offered a release of [releaseChannel]: Stable takes stable,
     * Beta takes beta and stable, Test takes all three. An unknown [channel] counts as Stable.
     */
    fun accepts(channel: String, releaseChannel: String): Boolean =
        releaseChannel == STABLE ||
            (releaseChannel == BETA && (channel == BETA || channel == TEST)) ||
            (releaseChannel == TEST && channel == TEST)

    /** Player-facing name of a channel. */
    fun label(channel: String): String = if (channel == TEST) "Test" else if (channel == BETA) "Beta" else "Stable"

    const val STABLE = "stable"
    const val BETA = "beta"
    const val TEST = "test"
}
