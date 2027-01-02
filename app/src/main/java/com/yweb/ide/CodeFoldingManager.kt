package com.yweb.ide

import java.util.UUID

data class FoldEntry(
    val id: String,
    val placeholder: String,
    val original: String,
    val lineCount: Int
)

class CodeFoldingManager {
    private val foldsByFile = LinkedHashMap<String, MutableList<FoldEntry>>()

    fun hasFolds(filePath: String): Boolean = !foldsByFile[filePath].isNullOrEmpty()

    fun foldCount(filePath: String): Int = foldsByFile[filePath]?.size ?: 0

    fun unfoldAllInText(filePath: String, currentText: String): String {
        val entries = foldsByFile[filePath] ?: return currentText
        var result = currentText
        for (entry in entries.asReversed()) {
            if (result.contains(entry.placeholder)) {
                result = result.replace(entry.placeholder, entry.original)
            }
        }
        return result
    }

    fun clearAndUnfold(filePath: String, currentText: String): String {
        val expanded = unfoldAllInText(filePath, currentText)
        foldsByFile.remove(filePath)
        return expanded
    }

    fun foldAtLine(filePath: String, text: String, lineIndex: Int, ext: String): Pair<String, String>? {
        val lines = text.split("\n")
        if (lineIndex !in lines.indices) return null
        val cur = lines[lineIndex]

        val existing = foldsByFile[filePath]?.firstOrNull { cur.contains(it.placeholder) }
        if (existing != null) {
            val unfolded = text.replace(existing.placeholder, existing.original)
            foldsByFile[filePath]?.remove(existing)
            return unfolded to "تم فتح الكتلة المطوية"
        }

        val range = findFoldableRange(lines, lineIndex) ?: return null
        val (startLn, endLn) = range
        if (endLn <= startLn) return null

        val original = lines.subList(startLn, endLn + 1).joinToString("\n")
        val id = UUID.randomUUID().toString().take(5)
        val count = endLn - startLn + 1
        val indent = lines[startLn].takeWhile { it == ' ' || it == '\t' }
        val headPreview = lines[startLn].trim().take(28)
        val isHtmlLike = ext in setOf("html", "htm") && lines[startLn].trim().startsWith("<")
        val placeholder = if (isHtmlLike) {
            "$indent<!-- ▸ $headPreview ... [FOLD#$id: $count lines] -->"
        } else {
            "$indent/* ▸ $headPreview ... [FOLD#$id: $count lines] */"
        }

        val newLines = ArrayList<String>(lines.size - count + 1)
        newLines.addAll(lines.subList(0, startLn))
        newLines.add(placeholder)
        if (endLn + 1 < lines.size) {
            newLines.addAll(lines.subList(endLn + 1, lines.size))
        }

        val list = foldsByFile.getOrPut(filePath) { mutableListOf() }
        list.add(FoldEntry(id, placeholder, original, count))
        return newLines.joinToString("\n") to "تم طي $count سطر"
    }

    fun foldAllComments(filePath: String, text: String): Pair<String, Int> {
        var current = text
        var folded = 0
        val patterns = listOf(
            Regex("""/\*[\s\S]*?\*/"""),
            Regex("""<!--[\s\S]*?-->""")
        )
        for (re in patterns) {
            val matches = re.findAll(current).toList().filter {
                it.value.contains("\n") && !it.value.contains("[FOLD#")
            }
            for (m in matches.asReversed()) {
                val orig = m.value
                val lines = orig.split("\n")
                val id = UUID.randomUUID().toString().take(5)
                val placeholder = if (orig.startsWith("<!--")) {
                    "<!-- ▸ Comment ... [FOLD#$id: ${lines.size} lines] -->"
                } else {
                    "/* ▸ Comment ... [FOLD#$id: ${lines.size} lines] */"
                }
                current = current.substring(0, m.range.first) + placeholder + current.substring(m.range.last + 1)
                val list = foldsByFile.getOrPut(filePath) { mutableListOf() }
                list.add(FoldEntry(id, placeholder, orig, lines.size))
                folded++
            }
        }
        return current to folded
    }

    private fun findFoldableRange(lines: List<String>, startLine: Int): Pair<Int, Int>? {
        val trimmed = lines[startLine].trim()

        if (trimmed.startsWith("/*") && !trimmed.contains("*/")) {
            for (i in (startLine + 1) until lines.size) {
                if (lines[i].contains("*/")) return startLine to i
            }
        }

        if (trimmed.startsWith("<!--") && !trimmed.contains("-->")) {
            for (i in (startLine + 1) until lines.size) {
                if (lines[i].contains("-->")) return startLine to i
            }
        }

        if (trimmed.startsWith("<?php") && !trimmed.contains("?>")) {
            for (i in (startLine + 1) until lines.size) {
                if (lines[i].contains("?>")) return startLine to i
            }
            if (lines.lastIndex > startLine) return startLine to lines.lastIndex
        }

        if (lines[startLine].contains("{")) {
            var depth = 0
            for (i in startLine until lines.size) {
                for (ch in lines[i]) {
                    if (ch == '{') depth++
                    else if (ch == '}') depth--
                }
                if (depth <= 0 && i > startLine) return startLine to i
            }
        }

        val openTag = Regex("""^<([A-Za-z][A-Za-z0-9-]*)\b[^>]*>""").find(trimmed)
        if (openTag != null) {
            val tag = openTag.groupValues[1].lowercase()
            if (!trimmed.contains("</$tag>", ignoreCase = true) && !trimmed.endsWith("/>")) {
                var depth = 0
                val openRe = Regex("""<$tag\b[^>]*>""", RegexOption.IGNORE_CASE)
                val closeRe = Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE)
                for (i in startLine until lines.size) {
                    depth += openRe.findAll(lines[i]).count()
                    depth -= closeRe.findAll(lines[i]).count()
                    if (depth <= 0 && i > startLine) return startLine to i
                }
            }
        }

        return null
    }
}
