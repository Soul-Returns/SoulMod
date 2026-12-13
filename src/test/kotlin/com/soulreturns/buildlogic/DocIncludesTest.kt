package com.soulreturns.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DocIncludesTest {
    private val source = """
        package demo

        import a.B

        class Screen {
            // region build
            fun build() {
                // region inner
                column { }
                // endregion
            }
            // endregion
        }
    """.trimIndent()

    @Test
    fun regionIsDedentedWithoutMarkers() {
        assertEquals("fun build() {\n    column { }\n}", DocIncludes.extract(source, "build"))
        assertEquals("column { }", DocIncludes.extract(source, "inner"))
    }

    @Test
    fun wholeFileDropsPackageImportsAndMarkers() {
        val all = DocIncludes.extract(source, null)
        assertEquals(false, "package" in all || "import" in all || "region" in all)
        assertEquals(true, all.startsWith("class Screen {"))
    }

    @Test
    fun directiveBecomesACodeBlock() {
        val page = "Text\n@sample Demo.kt#inner\nMore"
        assertEquals("Text\n```kotlin\ncolumn { }\n```\nMore", DocIncludes.expand(page) { source })
    }

    @Test
    fun missingRegionFails() {
        assertFailsWith<IllegalArgumentException> { DocIncludes.extract(source, "nope") }
    }
}
