package com.soulreturns.platform.updater

import com.soulreturns.Soul
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.http.BackendAuthenticated
import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.BackendResult
import com.soulreturns.util.SoulLogger
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft

/**
 * Whether the backend lists this player as an update tester (`GET /updates/tester`, bearer), cached
 * for the session. Asked after every backend authentication, on the `mod-release` hint and before
 * the first check that could use Test. Only a tester sees and uses the Test
 * channel ([UpdatePolicy.channel]); once the player is known not to be one, a stored Test becomes Beta.
 */
object UpdateTester {
    private val logger = SoulLogger("Soul/Updater")

    /** Null until the backend answered this session. */
    @Volatile
    var isTester: Boolean? = null
        private set

    /** From [UpdateService.register]. */
    fun register() {
        Events.subscribe<BackendAuthenticated> {
            SoulScope.io.launch { if (refresh()) UpdateService.recheck() }
        }
    }

    /**
     * Re-reads the status. True when that changed the channel checks run on, so the caller checks
     * again. A failed request keeps the last answer; a 404 (a backend without the endpoint) is a no.
     */
    suspend fun refresh(): Boolean {
        val result = BackendClient.get("/updates/tester", TesterResponse.serializer(), intent = "update.tester", bypassCache = true)
        if (result is BackendResult.Ok) return set(result.value.tester)
        val failure = result as BackendResult.Failure
        if (failure.status == 404) return set(false)
        logger.debug("Tester status unavailable: ${failure.message}")
        return false
    }

    /** A Test-channel request answered `403 not_tester`. Same return as [refresh]. */
    fun notTester(): Boolean = set(false)

    private fun set(value: Boolean): Boolean {
        val before = isTester
        isTester = value
        val stored = cfg.updates.channel
        val reset = UpdatePolicy.channelReset(stored, value)
        if (reset != null) {
            logger.info("Not an update tester: the Test channel falls back to Beta")
            val mc = Minecraft.getInstance()
            mc.execute { ConfigManager.update { copy(updates = updates.copy(channel = reset)) } }
        }
        return UpdatePolicy.channel(stored, before, Soul.version) != UpdatePolicy.channel(stored, value, Soul.version)
    }
}
