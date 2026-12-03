package com.soulreturns.features.messages

import com.soulreturns.util.SoulLogger
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64

/**
 * This installation's messages instance: a random 32-byte secret (base64url, 43 characters) generated once and kept
 * in `config/soul/messages_instance.txt`, sent as `X-Soul-Instance` on every `/messages` call. With a messages PIN
 * set, the backend unlocks an instance for good once the PIN was entered on it (it stores only the secret's hash).
 * Not player data: it belongs to the installation, so it is not split by dataset.
 */
object MessagesInstance {
    private val logger = SoulLogger("Soul/Messages")
    private val SHAPE = Regex("[A-Za-z0-9_-]{43}")

    internal var file: () -> Path = { FabricLoader.getInstance().configDir.resolve("soul").resolve("messages_instance.txt") }

    @Volatile
    private var cached: String? = null

    @Synchronized
    fun secret(): String {
        cached?.let { return it }
        val path = file()
        val stored = try {
            if (Files.isRegularFile(path)) Files.readString(path).trim() else null
        } catch (e: Exception) {
            logger.warn("Cannot read the messages instance; making a new one", e)
            null
        }
        val secret = stored?.takeIf { SHAPE.matches(it) } ?: generate().also { fresh ->
            try {
                Files.createDirectories(path.parent)
                Files.writeString(path, fresh + "\n")
            } catch (e: Exception) {
                logger.warn("Cannot save the messages instance; it lasts until the game closes", e)
            }
        }
        cached = secret
        return secret
    }

    private fun generate(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
