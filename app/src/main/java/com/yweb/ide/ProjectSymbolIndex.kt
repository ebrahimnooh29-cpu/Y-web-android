package com.yweb.ide

import java.io.File

data class OutlineEntry(
    val name: String,
    val kind: String,
    val line: Int
)

data class ProjectSymbolSnapshot(
    val phpVars: Set<String> = emptySet(),
    val phpFunctions: Set<String> = emptySet(),
    val jsIdentifiers: Set<String> = emptySet(),
    val cssClasses: Set<String> = emptySet(),
    val cssIds: Set<String> = emptySet(),
    val relativeFiles: List<String> = emptyList()
)

object ProjectSymbolIndex {

    private val ignoredDirs = setOf(".git", ".yweb_trash", "node_modules", "vendor", "build")
    private val textExts = setOf("html", "htm", "css", "js", "mjs", "ts", "php", "sql", "json", "md", "txt")
    private val ignoredClassTokens = setOf(
        "html", "htm", "css", "js", "mjs", "ts", "php", "sql", "json", "xml",
        "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "woff", "woff2", "ttf",
        "txt", "md", "pdf", "zip", "com", "org", "net", "edu", "io", "min"
    )

    private val phpVarRegex = Regex("""(\$[A-Za-z_][A-Za-z0-9_]*)""")
    private val phpFnRegex = Regex("""\bfunction\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
    private val jsDeclRegex = Regex("""\b(?:const|let|var|function|class)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val cssClassRegex = Regex("""(?:^|[\s,>+~(])\.([A-Za-z_-][A-Za-z0-9_-]*)""", RegexOption.MULTILINE)
    private val cssIdRegex = Regex("""(?:^|[\s,>+~(])#([A-Za-z_-][A-Za-z0-9_-]*)""", RegexOption.MULTILINE)
    private val htmlAttrClassRegex = Regex("""class\s*=\s*["']([^"']+)["']""")
    private val htmlAttrIdRegex = Regex("""id\s*=\s*["']([^"']+)["']""")

    fun scanProject(root: File, activeText: String = "", activeExt: String = ""): ProjectSymbolSnapshot {
        val phpVars = LinkedHashSet<String>()
        val phpFns = LinkedHashSet<String>()
        val jsIds = LinkedHashSet<String>()
        val cssClasses = LinkedHashSet<String>()
        val cssIds = LinkedHashSet<String>()
        val relFiles = ArrayList<String>()

        if (root.exists() && root.isDirectory) {
            val rootPath = root.canonicalPath
            collectFiles(root, rootPath, relFiles, phpVars, phpFns, jsIds, cssClasses, cssIds)
        }

        if (activeText.isNotEmpty()) {
            extractFromText(activeText, activeExt.lowercase(), phpVars, phpFns, jsIds, cssClasses, cssIds)
        }

        return ProjectSymbolSnapshot(
            phpVars = phpVars,
            phpFunctions = phpFns,
            jsIdentifiers = jsIds,
            cssClasses = cssClasses,
            cssIds = cssIds,
            relativeFiles = relFiles.sorted()
        )
    }

    private fun collectFiles(
        dir: File,
        rootPath: String,
        relFiles: MutableList<String>,
        phpVars: MutableSet<String>,
        phpFns: MutableSet<String>,
        jsIds: MutableSet<String>,
        cssClasses: MutableSet<String>,
        cssIds: MutableSet<String>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                if (child.name in ignoredDirs) continue
                collectFiles(child, rootPath, relFiles, phpVars, phpFns, jsIds, cssClasses, cssIds)
            } else {
                val rel = child.canonicalPath.removePrefix(rootPath).trimStart('/', '\\').replace('\\', '/')
                relFiles.add(rel)
                val ext = child.extension.lowercase()
                if (ext in textExts && child.length() <= 250_000L) {
                    val content = try {
                        child.readText()
                    } catch (_: Exception) {
                        ""
                    }
                    extractFromText(content, ext, phpVars, phpFns, jsIds, cssClasses, cssIds)
                }
            }
        }
    }

    private fun extractFromText(
        text: String,
        ext: String,
        phpVars: MutableSet<String>,
        phpFns: MutableSet<String>,
        jsIds: MutableSet<String>,
        cssClasses: MutableSet<String>,
        cssIds: MutableSet<String>
    ) {
        if (ext == "php") {
            phpVarRegex.findAll(text).forEach { phpVars.add(it.groupValues[1]) }
            phpFnRegex.findAll(text).forEach { phpFns.add(it.groupValues[1]) }
        }
        if (ext in setOf("js", "mjs", "ts", "html", "htm", "php")) {
            jsDeclRegex.findAll(text).forEach { jsIds.add(it.groupValues[1]) }
        }
        if (ext in setOf("css", "html", "htm", "php")) {
            if (ext == "css") {
                cssClassRegex.findAll(text).forEach {
                    val token = it.groupValues[1]
                    if (token.lowercase() !in ignoredClassTokens) cssClasses.add(token)
                }
                cssIdRegex.findAll(text).forEach {
                    val token = it.groupValues[1]
                    if (!Regex("""^[0-9a-fA-F]{3,8}$""").matches(token)) cssIds.add(token)
                }
            }
            htmlAttrClassRegex.findAll(text).forEach { m ->
                m.groupValues[1].split(Regex("""\s+""")).filter { it.isNotBlank() && !it.contains("<?") }.forEach { cssClasses.add(it) }
            }
            htmlAttrIdRegex.findAll(text).forEach {
                val v = it.groupValues[1].trim()
                if (v.isNotEmpty() && !v.contains("<?")) cssIds.add(v)
            }
        }
    }

    fun extractOutline(text: String, ext: String): List<OutlineEntry> {
        val out = ArrayList<OutlineEntry>()
        val lines = text.split("\n")
        val fnRe = Regex("""\bfunction\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
        val clsRe = Regex("""\bclass\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
        val varAssignRe = Regex("""^\s*(?:const|let|var)\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*=\s*(?:async\s*)?(?:\(|function)""")
        val htmlIdRe = Regex("""<(h[1-6]|section|form|div|header|footer|nav|main)\b[^>]*id\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val cssSelRe = Regex("""^\s*([.#@][A-Za-z_-][A-Za-z0-9_\s.,:#>-]*)\s*\{""")
        val sqlTblRe = Regex("""\bCREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?([A-Za-z_][A-Za-z0-9_]*)""", RegexOption.IGNORE_CASE)

        lines.forEachIndexed { idx, line ->
            val ln = idx + 1
            fnRe.find(line)?.let { out.add(OutlineEntry(it.groupValues[1] + "()", "fn", ln)) }
            clsRe.find(line)?.let { out.add(OutlineEntry(it.groupValues[1], "class", ln)) }
            varAssignRe.find(line)?.let { out.add(OutlineEntry(it.groupValues[1] + "()", "fn", ln)) }
            if (ext in setOf("html", "htm", "php")) {
                htmlIdRe.find(line)?.let { out.add(OutlineEntry("<${it.groupValues[1]}#${it.groupValues[2]}>", "tag", ln)) }
            }
            if (ext == "css") {
                cssSelRe.find(line)?.let { out.add(OutlineEntry(it.groupValues[1].trim(), "css", ln)) }
            }
            if (ext == "sql") {
                sqlTblRe.find(line)?.let { out.add(OutlineEntry(it.groupValues[1], "table", ln)) }
            }
        }
        return out
    }
}
