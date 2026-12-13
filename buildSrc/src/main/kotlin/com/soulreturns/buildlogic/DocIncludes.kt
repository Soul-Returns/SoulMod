package com.soulreturns.buildlogic

/**
 * How SoulKit's guide pulls code samples out of real source files (soulkit/src/docsSamples), so every sample on the
 * site is code the build compiled. A Markdown line of its own `@sample Path.kt#region` becomes a Kotlin code block
 * holding that region of the file; `@sample Path.kt` takes the whole file without its package and import lines.
 *
 * In a sample file a region runs from `// region name` to the next `// endregion`; regions may nest, and every
 * region marker line is left out of what the page shows. The region's common indentation is removed.
 */
object DocIncludes {
    private val DIRECTIVE = Regex("""^@sample\s+(\S+?)(?:#(\S+))?\s*$""")
    private val START = Regex("""^\s*//\s*region\s+(\S+)\s*$""")
    private val END = Regex("""^\s*//\s*endregion\b.*$""")

    /**
     * [markdown] with each `@sample` line replaced by its code block; [load] reads a sample file by its path. The
     * block's language follows the file's extension (`.json` JSON, `.toml` TOML, otherwise Kotlin).
     */
    fun expand(markdown: String, load: (String) -> String): String = markdown.lines().joinToString("\n") { line ->
        val m = DIRECTIVE.matchEntire(line.trim()) ?: return@joinToString line
        val (path, region) = m.destructured
        val code = extract(load(path), region.ifEmpty { null }, path)
        val lang = when (path.substringAfterLast('.')) {
            "json" -> "json"
            "toml" -> "toml"
            else -> "kotlin"
        }
        "```$lang\n$code\n```"
    }

    /** The lines of [region] in [source] (all of it, minus package and imports, when null), dedented, markers removed. */
    fun extract(source: String, region: String?, path: String = "sample"): String {
        val lines = source.lines()
        val picked = if (region == null) {
            lines.filterNot { it.startsWith("package ") || it.startsWith("import ") }
                .dropWhile { it.isBlank() }
        } else {
            val start = lines.indexOfFirst { START.matchEntire(it)?.groupValues?.get(1) == region }
            require(start >= 0) { "$path has no region '$region'" }
            var depth = 0
            val out = ArrayList<String>()
            for (i in start + 1 until lines.size) {
                val l = lines[i]
                if (START.matches(l)) {
                    depth++
                    continue
                }
                if (END.matches(l)) {
                    if (depth == 0) return finish(out)
                    depth--
                    continue
                }
                out.add(l)
            }
            error("$path: region '$region' has no // endregion")
        }
        return finish(picked.filterNot { START.matches(it) || END.matches(it) })
    }

    private fun finish(lines: List<String>): String {
        val body = lines.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        val indent = body.filter { it.isNotBlank() }.minOfOrNull { l -> l.length - l.trimStart().length } ?: 0
        return body.joinToString("\n") { if (it.isBlank()) "" else it.substring(indent) }
    }
}
