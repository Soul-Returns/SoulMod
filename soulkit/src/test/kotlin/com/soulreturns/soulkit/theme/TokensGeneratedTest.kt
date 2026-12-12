package com.soulreturns.soulkit.theme

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tokens.kt and the mockkit CSS are generated from soulkit/tokens.json; this fails when they were not regenerated. */
class TokensGeneratedTest {
    @Test
    fun generatedFilesAreUpToDate() {
        // Tests run from the repository root.
        val process = ProcessBuilder("python3", "tools/soulkit/tokens.py", "--check")
            .directory(File("."))
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().readText()
        assertEquals(true, process.waitFor(60, TimeUnit.SECONDS), "tokens.py timed out")
        assertEquals(
            0, process.exitValue(),
            "Generated token files are stale:\n$out\nRegenerate with: python3 tools/soulkit/tokens.py (from the repository root)",
        )
    }
}
