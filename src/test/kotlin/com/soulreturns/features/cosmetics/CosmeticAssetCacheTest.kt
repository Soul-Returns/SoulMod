package com.soulreturns.features.cosmetics

import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.BackendResult
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CosmeticAssetCacheTest {
    private val dir: Path = Files.createTempDirectory("soul-cosmetics-test")
    private val png = ByteArray(300) { (it * 7).toByte() }
    private val asset = CosmeticAsset(CosmeticAssetCache.sha256(png), png.size.toLong())
    private var now = 1_000_000L
    private val ready = AtomicInteger()
    private val fetches = AtomicInteger()

    private fun cache(bytes: () -> ByteArray?): CosmeticAssetCache = CosmeticAssetCache(
        dir = { dir },
        clock = { now },
        onReady = { ready.incrementAndGet() },
        fetch = { _, target ->
            fetches.incrementAndGet()
            val body = bytes()
            if (body == null) BackendResult.Failure(404, "HTTP 404")
            else {
                Files.write(target, body)
                BackendResult.Ok(BackendClient.Downloaded(body.size.toLong(), CosmeticAssetCache.sha256(body)), false, Instant.EPOCH)
            }
        },
    )

    @AfterTest
    fun cleanup() {
        dir.toFile().deleteRecursively()
    }

    private fun await(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < until) Thread.sleep(10)
        assertTrue(condition(), "timed out")
    }

    @Test
    fun `admit accepts the exact bytes and rejects a wrong hash`() {
        val cache = cache { png }
        val good = Files.write(dir.resolve("good.tmp"), png)
        assertTrue(cache.admit(good, asset, dir.resolve(asset.sha256)))
        assertTrue(Files.isRegularFile(dir.resolve(asset.sha256)))
        assertFalse(Files.exists(good))

        val tampered = png.clone().also { it[10] = (it[10] + 1).toByte() }
        val bad = Files.write(dir.resolve("bad.tmp"), tampered)
        assertFalse(cache.admit(bad, asset, dir.resolve("other")))
        assertFalse(Files.exists(bad), "a rejected file is deleted")
        assertFalse(Files.exists(dir.resolve("other")))
    }

    @Test
    fun `admit rejects a wrong size and anything over the largest kind's cap`() {
        val cache = cache { png }
        val short = Files.write(dir.resolve("short.tmp"), png.copyOf(100))
        assertFalse(cache.admit(short, asset, dir.resolve("x")))

        val big = ByteArray((CosmeticCodec.MAX_ANY_ASSET_BYTES + 1).toInt()) { 1 }
        val bigAsset = CosmeticAsset(CosmeticAssetCache.sha256(big), big.size.toLong())
        val bigFile = Files.write(dir.resolve("big.tmp"), big)
        assertFalse(cache.admit(bigFile, bigAsset, dir.resolve("y")), "even a matching hash does not make an oversized file legal")
    }

    @Test
    fun `an asset downloads once for many callers and then answers with the file`() {
        val cache = cache { png }
        assertNull(cache.file(asset, allowDownload = true))
        repeat(20) { cache.file(asset, allowDownload = true) }
        await { cache.file(asset, allowDownload = true) != null && ready.get() > 0 }
        assertEquals(1, fetches.get())
        assertEquals(1, ready.get())
        assertEquals(dir.resolve(asset.sha256), cache.file(asset, allowDownload = true))
    }

    @Test
    fun `nothing is fetched while downloads are not allowed`() {
        val cache = cache { png }
        assertNull(cache.file(asset, allowDownload = false))
        Thread.sleep(100)
        assertEquals(0, fetches.get())
    }

    @Test
    fun `a wrong body is rejected and the failure cools down`() {
        val cache = cache { png.copyOf(png.size).also { it[0] = 9 } }
        assertNull(cache.file(asset, true))
        await { cache.status().coolingDown == 1 }
        assertEquals(1, fetches.get())
        assertEquals(0, ready.get())
        assertEquals(0, dir.toFile().listFiles()!!.size, "no partial file is left")

        repeat(5) { assertNull(cache.file(asset, true)) }
        Thread.sleep(50)
        assertEquals(1, fetches.get(), "no retry inside the cooldown")

        now += CosmeticAssetCache.FAILURE_COOLDOWN_MS + 1
        assertNull(cache.file(asset, true))
        await { fetches.get() == 2 }
    }

    @Test
    fun `a valid file already on disk is used without the network`() {
        Files.write(dir.resolve(asset.sha256), png)
        val cache = cache { null }
        assertNull(cache.file(asset, true))
        await { cache.file(asset, true) != null }
        assertEquals(0, fetches.get())
        assertNotNull(cache.file(asset, true))
    }

    @Test
    fun `a load that finishes at once does not trip over its own bookkeeping`() {
        // Unconfined runs the job inside file(): a finished job's cleanup must not land inside the map update that
        // registers it (it threw "Recursive update" on the render thread when the file was already cached).
        Files.write(dir.resolve(asset.sha256), png)
        val cache = CosmeticAssetCache(
            dir = { dir },
            onReady = { ready.incrementAndGet() },
            fetch = { _, _ -> error("no network expected") },
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
        )
        assertNull(cache.file(asset, true))
        assertEquals(dir.resolve(asset.sha256), cache.file(asset, true))
        assertEquals(1, ready.get())
        assertEquals(0, cache.status().downloading)
    }

    @Test
    fun `a corrupt file on disk is replaced by a download`() {
        Files.write(dir.resolve(asset.sha256), png.copyOf(10))
        val cache = cache { png }
        cache.file(asset, true)
        await { cache.file(asset, true) != null }
        assertEquals(1, fetches.get())
        assertTrue(CosmeticAssetCache.verify(dir.resolve(asset.sha256), asset))
    }

    @Test
    fun `a local override file is served as is`() {
        val local = Files.write(dir.resolve("mine.png"), png)
        val cache = cache { null }
        cache.registerLocal(asset.sha256, local)
        assertEquals(local, cache.file(asset, allowDownload = false))
        assertEquals(0, fetches.get())
    }

    @Test
    fun `an invalid asset is never requested`() {
        val cache = cache { png }
        assertNull(cache.file(CosmeticAsset("zz", 10), true))
        assertNull(cache.file(CosmeticAsset(asset.sha256, CosmeticCodec.MAX_ANY_ASSET_BYTES + 1), true))
        Thread.sleep(50)
        assertEquals(0, fetches.get())
    }
}
