package com.soulreturns.soulkit.theme

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class TokensGeneratedTest {
    @Test
    fun generatedKotlinIsUpToDate() {
        // Tests run from the repository root.
        val process = ProcessBuilder("python3", "tools/soulkit/tokens.py", "--check")
            .directory(File("."))
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().readText()
        assertEquals(true, process.waitFor(60, TimeUnit.SECONDS), "tokens.py timed out")
        assertEquals(
            0, process.exitValue(),
            "Generated Kotlin tokens are stale:\n$out\nRegenerate with: python3 tools/soulkit/tokens.py (from the repository root)",
        )
    }
}
