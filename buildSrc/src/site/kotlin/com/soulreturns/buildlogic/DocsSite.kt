package com.soulreturns.buildlogic

import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import java.io.File

/**
 * SoulKit's docs site: plain static HTML, no server and no JavaScript. The guide is Markdown in soulkit/docs (pages in
 * the order and groups of `nav.md`, pictures in `images/`), its samples come from compiled source files
 * ([DocIncludes]), and the Dokka API reference goes under `api/`. Fails on a page missing from the nav, a nav entry
 * without a page, a link to a page that does not exist and a missing picture, so a broken site never builds.
 */
object DocsSite {
    private val extensions = listOf(TablesExtension.create(), HeadingAnchorExtension.create())
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder().extensions(extensions).build()

    private class Entry(val file: String, val title: String)
    private class Group(val title: String, val entries: MutableList<Entry> = ArrayList())

    /** Builds the site from [docs] (Markdown), [samples] (sample sources) and [api] (Dokka HTML) into [out]. */
    fun build(docs: File, samples: File, api: File, out: File) {
        val groups = readNav(File(docs, "nav.md"))
        val pages = groups.flatMap { it.entries }
        val onDisk = docs.listFiles { f -> f.extension == "md" && f.name != "nav.md" }!!.map { it.name }.toSet()
        val listed = pages.map { it.file }.toSet()
        val problems = ArrayList<String>()
        (onDisk - listed).forEach { problems += "$it is not in nav.md" }
        (listed - onDisk).forEach { problems += "nav.md lists $it, which does not exist" }
        check(problems.isEmpty()) { problems.joinToString("\n") }

        out.deleteRecursively()
        out.mkdirs()
        for (page in pages) {
            val source = DocIncludes.expand(File(docs, page.file).readText()) { path ->
                // A path with a slash is relative to the repository root (the example mod's real build files);
                // a bare file name is a docsSamples source.
                val f = if ('/' in path) File(docs.parentFile.parentFile, path).also { check(it.isFile) { "no file $path" } }
                else File(samples, path).takeIf { it.isFile } ?: findSample(samples, path)
                f.readText()
            }
            val doc = parser.parse(source)
            doc.accept(object : AbstractVisitor() {
                override fun visit(link: Link) {
                    link.destination = rewrite(link.destination, page.file, onDisk, problems)
                    visitChildren(link)
                }

                override fun visit(image: Image) {
                    val dest = image.destination
                    if (!dest.contains("://") && !File(docs, dest).isFile) problems += "${page.file}: picture $dest does not exist"
                    visitChildren(image)
                }
            })
            val title = page.title
            val html = page(title, renderer.render(doc), groups, page.file)
            File(out, page.file.removeSuffix(".md") + ".html").writeText(html)
        }
        check(problems.isEmpty()) { problems.joinToString("\n") }

        File(docs, "images").takeIf { it.isDirectory }?.copyRecursively(File(out, "images"), overwrite = true)
        api.copyRecursively(File(out, "api"), overwrite = true)
        File(out, "style.css").writeText(CSS)
    }

    private fun findSample(samples: File, path: String): File =
        samples.walkTopDown().firstOrNull { it.isFile && it.name == path }
            ?: error("no sample file $path under $samples")

    private fun rewrite(dest: String, page: String, pages: Set<String>, problems: MutableList<String>): String {
        if (dest.contains("://") || dest.startsWith("#") || dest.startsWith("mailto:")) return dest
        if (dest.startsWith("api/")) return dest
        val file = dest.substringBefore('#')
        val anchor = dest.substringAfter('#', "")
        if (!file.endsWith(".md")) return dest
        if (file !in pages) problems += "$page links to $file, which is not a page"
        return file.removeSuffix(".md") + ".html" + if (anchor.isEmpty()) "" else "#$anchor"
    }

    private fun readNav(nav: File): List<Group> {
        val groups = ArrayList<Group>()
        val item = Regex("""^-\s*\[(.+)]\((.+\.md)\)\s*$""")
        for (line in nav.readLines()) {
            val t = line.trim()
            if (t.startsWith("## ")) groups += Group(t.removePrefix("## ").trim())
            else item.matchEntire(t)?.let { m ->
                if (groups.isEmpty()) groups += Group("")
                groups.last().entries += Entry(m.groupValues[2], m.groupValues[1])
            }
        }
        return groups
    }

    private fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun page(title: String, body: String, groups: List<Group>, current: String): String = buildString {
        append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
        append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        append("<title>").append(esc(title)).append(" · SoulKit</title>\n")
        append("<link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n<nav>\n")
        append("<a class=\"brand\" href=\"index.html\">SoulKit</a>\n")
        for (g in groups) {
            if (g.title.isNotEmpty()) append("<h4>").append(esc(g.title)).append("</h4>\n")
            append("<ul>\n")
            for (e in g.entries) {
                val cls = if (e.file == current) " class=\"current\"" else ""
                append("<li><a$cls href=\"").append(e.file.removeSuffix(".md")).append(".html\">").append(esc(e.title)).append("</a></li>\n")
            }
            append("</ul>\n")
        }
        append("<h4>Reference</h4>\n<ul><li><a href=\"api/index.html\">API reference</a></li></ul>\n")
        append("</nav>\n<main>\n").append(body).append("</main>\n</body>\n</html>\n")
    }

    private val CSS = """
        :root { color-scheme: dark; --bg: #0f1218; --panel: #161b24; --line: #262d3a; --text: #d7dce5; --dim: #8b94a5; --accent: #6ea8fe; }
        * { box-sizing: border-box; }
        body { margin: 0; display: flex; background: var(--bg); color: var(--text); font: 16px/1.6 system-ui, sans-serif; }
        nav { width: 250px; flex: none; height: 100vh; position: sticky; top: 0; overflow-y: auto; padding: 20px 16px; border-right: 1px solid var(--line); background: var(--panel); }
        nav .brand { display: block; font-weight: 700; font-size: 20px; color: var(--text); text-decoration: none; margin-bottom: 12px; }
        nav h4 { margin: 18px 0 6px; font-size: 12px; letter-spacing: .08em; text-transform: uppercase; color: var(--dim); }
        nav ul { list-style: none; margin: 0; padding: 0; }
        nav li a { display: block; padding: 3px 8px; border-radius: 6px; color: var(--text); text-decoration: none; font-size: 14px; }
        nav li a:hover { background: var(--line); }
        nav li a.current { background: #22304a; color: #fff; }
        main { max-width: 860px; padding: 28px 40px 80px; min-width: 0; }
        a { color: var(--accent); }
        h1, h2, h3 { line-height: 1.25; }
        h2 { margin-top: 2em; padding-top: .4em; border-top: 1px solid var(--line); }
        code { font: 14px/1.5 ui-monospace, monospace; background: var(--panel); padding: 1px 5px; border-radius: 4px; }
        pre { background: var(--panel); border: 1px solid var(--line); border-radius: 8px; padding: 14px 16px; overflow-x: auto; }
        pre code { background: none; padding: 0; }
        table { border-collapse: collapse; margin: 1em 0; }
        th, td { border: 1px solid var(--line); padding: 6px 10px; text-align: left; vertical-align: top; }
        th { background: var(--panel); }
        img { max-width: 100%; border: 1px solid var(--line); border-radius: 8px; }
        blockquote { margin: 1em 0; padding: 4px 16px; border-left: 3px solid var(--accent); color: var(--dim); }
    """.trimIndent()
}
