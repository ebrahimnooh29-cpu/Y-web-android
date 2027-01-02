package com.yweb.ide

import org.json.JSONArray
import org.json.JSONObject

object CodeFormatter {

    private val voidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr"
    )

    fun format(text: String, ext: String, tabSize: Int): String {
        val indentUnit = " ".repeat(tabSize.coerceIn(2, 4))
        return when (ext.lowercase()) {
            "json" -> formatJson(text, tabSize)
            "html", "htm" -> formatHtml(text, indentUnit)
            "css", "js", "mjs", "ts", "php" -> formatBraceCode(text, indentUnit)
            "sql" -> formatSql(text)
            else -> text.split("\n").joinToString("\n") { it.trimEnd() }
        }
    }

    private fun formatJson(text: String, tabSize: Int): String {
        val t = text.trim()
        return try {
            when {
                t.startsWith("{") -> JSONObject(t).toString(tabSize)
                t.startsWith("[") -> JSONArray(t).toString(tabSize)
                else -> text
            }
        } catch (_: Exception) {
            text
        }
    }

    private fun formatBraceCode(text: String, indentUnit: String): String {
        val out = ArrayList<String>()
        var level = 0
        for (rawLine in text.split("\n")) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                out.add("")
                continue
            }
            if (trimmed.startsWith("}") || trimmed.startsWith("]") || trimmed.startsWith(")")) {
                level = (level - 1).coerceAtLeast(0)
            }
            out.add(indentUnit.repeat(level) + trimmed)
            val opens = trimmed.count { it == '{' }
            val closes = trimmed.count { it == '}' }
            val net = opens - closes
            if (net > 0) {
                level += net
            } else if (net < 0 && !trimmed.startsWith("}")) {
                level = (level + net).coerceAtLeast(0)
            }
        }
        return out.joinToString("\n")
    }

    private fun formatHtml(text: String, indentUnit: String): String {
        val out = ArrayList<String>()
        var level = 0
        val openRe = Regex("""^<([A-Za-z][A-Za-z0-9-]*)\b[^>]*>$""")
        for (rawLine in text.split("\n")) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                out.add("")
                continue
            }
            if (trimmed.startsWith("</")) {
                level = (level - 1).coerceAtLeast(0)
            }
            out.add(indentUnit.repeat(level) + trimmed)
            val openMatch = openRe.find(trimmed)
            if (openMatch != null) {
                val tag = openMatch.groupValues[1].lowercase()
                if (tag !in voidTags && !trimmed.endsWith("/>") && !trimmed.contains("</$tag>", ignoreCase = true)) {
                    level++
                }
            }
        }
        return out.joinToString("\n")
    }

    private fun formatSql(text: String): String {
        val keywords = listOf(
            "SELECT", "FROM", "WHERE", "ORDER BY", "GROUP BY", "INSERT INTO",
            "VALUES", "UPDATE", "SET", "DELETE FROM", "CREATE TABLE", "INNER JOIN", "LEFT JOIN"
        )
        var res = text.trim()
        for (kw in keywords) {
            res = res.replace(Regex("""\b${Regex.escape(kw)}\b""", RegexOption.IGNORE_CASE), kw)
        }
        return res.split("\n").joinToString("\n") { it.trimEnd() }
    }

    fun toggleComment(text: String, startLine: Int, endLine: Int, mode: String): String {
        val lines = text.split("\n").toMutableList()
        if (lines.isEmpty()) return text
        val from = startLine.coerceIn(0, lines.lastIndex)
        val to = endLine.coerceIn(from, lines.lastIndex)

        val isHtml = mode == "html"
        val isCss = mode == "css"
        val isSql = mode == "sql"

        val allCommented = (from..to).all { idx ->
            val t = lines[idx].trim()
            when {
                t.isEmpty() -> true
                isHtml -> t.startsWith("<!--") && t.endsWith("-->")
                isCss -> t.startsWith("/*") && t.endsWith("*/")
                isSql -> t.startsWith("--")
                else -> t.startsWith("//")
            }
        }

        for (idx in from..to) {
            val line = lines[idx]
            val indent = line.takeWhile { it == ' ' || it == '\t' }
            val body = line.substring(indent.length)
            if (body.isBlank()) continue
            lines[idx] = if (allCommented) {
                when {
                    isHtml -> indent + body.removePrefix("<!--").removeSuffix("-->").trim()
                    isCss -> indent + body.removePrefix("/*").removeSuffix("*/").trim()
                    isSql -> indent + body.removePrefix("--").trimStart()
                    else -> indent + body.removePrefix("//").trimStart()
                }
            } else {
                when {
                    isHtml -> "$indent<!-- $body -->"
                    isCss -> "$indent/* $body */"
                    isSql -> "$indent-- $body"
                    else -> "$indent// $body"
                }
            }
        }
        return lines.joinToString("\n")
    }
}
