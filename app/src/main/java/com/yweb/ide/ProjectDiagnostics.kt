package com.yweb.ide

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DiagnosticItem(
    val line: Int,
    val message: String,
    val isError: Boolean
)

object ProjectDiagnostics {

    private val htmlAssetRe = Regex("""(?:src|href)\s*=\s*["']([^"'#?]+)["']""", RegexOption.IGNORE_CASE)
    private val phpIncludeRe = Regex("""\b(?:require|require_once|include|include_once)\s*\(?\s*["']([^"']+)["']""")

    fun analyze(text: String, file: File, projectRoot: File): List<DiagnosticItem> {
        val out = ArrayList<DiagnosticItem>()
        val ext = file.extension.lowercase()
        val lines = text.split("\n")

        if (ext == "json") {
            val t = text.trim()
            try {
                when {
                    t.startsWith("{") -> JSONObject(t)
                    t.startsWith("[") -> JSONArray(t)
                    t.isNotEmpty() -> out.add(DiagnosticItem(1, "ملف JSON يجب أن يبدأ بـ { أو [", true))
                }
            } catch (e: Exception) {
                out.add(DiagnosticItem(1, "خطأ JSON: ${e.message ?: "صيغة غير صالحة"}", true))
            }
        }

        if (ext == "php") {
            analyzePhpStatements(text, lines, out)
        }

        if (ext in setOf("css", "js", "mjs", "ts", "php")) {
            // v4.2.1: ignore braces inside strings and comments (e.g.
            // "{$id}" interpolations or "}" inside a JSON string).
            var brace = 0
            var sSingle = false
            var sDouble = false
            var sBlock = false
            var esc = false
            for (line in lines) {
                var j = 0
                while (j < line.length) {
                    val c = line[j]
                    when {
                        sBlock -> {
                            if (c == '*' && j + 1 < line.length && line[j + 1] == '/') { sBlock = false; j += 2 } else j++
                        }
                        sSingle -> {
                            if (!esc && c == '\'') sSingle = false
                            esc = c == '\\' && !esc; j++
                        }
                        sDouble -> {
                            if (!esc && c == '"') sDouble = false
                            esc = c == '\\' && !esc; j++
                        }
                        c == '\'' -> { sSingle = true; j++ }
                        c == '"' -> { sDouble = true; j++ }
                        c == '/' && j + 1 < line.length && line[j + 1] == '/' -> break
                        c == '#' && ext == "php" -> break
                        c == '/' && j + 1 < line.length && line[j + 1] == '*' -> { sBlock = true; j += 2 }
                        c == '{' -> { brace++; j++ }
                        c == '}' -> { brace--; j++ }
                        else -> j++
                    }
                }
            }
            if (brace != 0) {
                out.add(DiagnosticItem(lines.size.coerceAtLeast(1), "عدم تطابق الأقواس المعقوفة { } (الفرق: $brace)", true))
            }
        }

        if (ext in setOf("html", "htm")) {
            val tagsToCheck = listOf("div", "form", "section", "script", "style", "table")
            for (tag in tagsToCheck) {
                val opens = Regex("""<$tag\b""", RegexOption.IGNORE_CASE).findAll(text).count()
                val closes = Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE).findAll(text).count()
                if (opens != closes) {
                    out.add(DiagnosticItem(1, "عدم تطابق وسوم <$tag> ($opens فتح / $closes إغلاق)", false))
                }
            }
        }

        if (ext in setOf("html", "htm", "php")) {
            val baseDir = file.parentFile ?: projectRoot
            lines.forEachIndexed { idx, line ->
                htmlAssetRe.findAll(line).forEach { m ->
                    val ref = m.groupValues[1].trim()
                    if (isLocalRelativeRef(ref)) {
                        val target = File(baseDir, ref)
                        val altTarget = File(projectRoot, ref.trimStart('/'))
                        if (!target.exists() && !altTarget.exists()) {
                            out.add(DiagnosticItem(idx + 1, "ملف مفقود (404 محتمل): $ref", false))
                        }
                    }
                }
                if (ext == "php") {
                    phpIncludeRe.findAll(line).forEach { m ->
                        val ref = m.groupValues[1].trim()
                        if (isLocalRelativeRef(ref)) {
                            val target = File(baseDir, ref)
                            val altTarget = File(projectRoot, ref.trimStart('/'))
                            if (!target.exists() && !altTarget.exists()) {
                                out.add(DiagnosticItem(idx + 1, "ملف PHP مضمّن غير موجود: $ref", true))
                            }
                        }
                    }
                }
            }
        }

        return out
    }

    /**
     * v4.2.1 statement grouping for PHP semicolon diagnostics.
     *
     * Lines are accumulated into logical statements. A statement only ends
     * at a top-level ';' (or a block opener/closer). If a NEW statement
     * begins while the previous one has no ';', the previous statement's
     * LAST line is flagged. This fixes the old per-line false positives on
     * wrapped conditions / ternary expressions / split function calls
     * (the exact shapes shown in the bug screenshots) without missing real
     * errors. Verified with a unit test on api.php shapes from the report.
     */
    private fun analyzePhpStatements(text: String, lines: List<String>, out: MutableList<DiagnosticItem>) {
        val codeLines = stripCommentsKeepStrings(lines)

        fun isStatementStart(t: String): Boolean =
            t.startsWith("$") || t.startsWith("echo ") || t.startsWith("echo\t") ||
            t.startsWith("print ") || t.startsWith("return ") || t.startsWith("return;") ||
            t.startsWith("throw ") || t.startsWith("require") || t.startsWith("include") ||
            t.startsWith("if (") || t.startsWith("if(") || t.startsWith("while (") ||
            t.startsWith("while(") || t.startsWith("foreach (") || t.startsWith("for (") ||
            t.startsWith("switch (") || t.startsWith("} elseif") || t.startsWith("} else") ||
            t.startsWith("case ") || t.startsWith("default:") || t.startsWith("unset(") ||
            t.startsWith("global ") || t.startsWith("static ") || t.startsWith("const ") ||
            t.startsWith("function ") || t.startsWith("class ") || t.startsWith("try {") ||
            t.startsWith("try{") || t.startsWith("do {") || t.startsWith("do{")

        fun endsWithOperator(t: String): Boolean =
            t.endsWith("=") || t.endsWith("==") || t.endsWith("===") || t.endsWith("!=") ||
            t.endsWith("!==") || t.endsWith("<") || t.endsWith(">") || t.endsWith("<=") ||
            t.endsWith(">=") || t.endsWith("+") || t.endsWith("-") || t.endsWith("*") ||
            t.endsWith("/") || t.endsWith("%") || t.endsWith("&&") || t.endsWith("||") ||
            t.endsWith("??") || t.endsWith("->") || t.endsWith("::") || t.endsWith(".") ||
            t.endsWith(",") || t.endsWith("=>") || t.endsWith("|") || t.endsWith("&") ||
            t.endsWith("(") || t.endsWith("[") || t.endsWith("?")

        fun statementCleanEnd(pt: String): Boolean =
            pt.endsWith(";") || pt.endsWith("{") || pt.endsWith("}") || pt.isEmpty()

        var inPhp = false
        var parenDepth = 0
        var bracketDepth = 0
        var pendingStartLine = -1
        var pendingLastLine = -1
        var pendingText = ""

        fun flushPending(missingSemi: Boolean) {
            if (missingSemi && pendingLastLine >= 0) {
                out.add(DiagnosticItem(pendingLastLine + 1, "متوقع فاصلة منقوطة ';' في نهاية السطر ${pendingLastLine + 1}", true))
            }
            pendingStartLine = -1
            pendingLastLine = -1
            pendingText = ""
        }

        codeLines.forEachIndexed { idx, code ->
            val trimmed = code.trim()
            if (trimmed.isEmpty()) return@forEachIndexed

            val hasOpen = Regex("""<\?(?!xml)""", RegexOption.IGNORE_CASE).containsMatchIn(code)
            if (hasOpen) inPhp = true

            var dParen = 0
            var dBracket = 0
            var q1 = false
            var q2 = false
            var e2 = false
            for (ch in code) {
                when {
                    q1 -> { if (!e2 && ch == '\'') q1 = false; e2 = ch == '\\' && !e2 }
                    q2 -> { if (!e2 && ch == '"') q2 = false; e2 = ch == '\\' && !e2 }
                    ch == '\'' -> q1 = true
                    ch == '"' -> q2 = true
                    ch == '(' -> dParen++
                    ch == ')' -> dParen--
                    ch == '[' -> dBracket++
                    ch == ']' -> dBracket--
                }
            }
            val depthBeforeParen = parenDepth
            val depthBeforeBracket = bracketDepth
            parenDepth = (parenDepth + dParen).coerceAtLeast(0)
            bracketDepth = (bracketDepth + dBracket).coerceAtLeast(0)
            val atTopLevel = depthBeforeParen == 0 && depthBeforeBracket == 0 &&
                parenDepth == 0 && bracketDepth == 0

            val lineStartsNew = isStatementStart(trimmed) ||
                (trimmed.startsWith("}") && (trimmed.contains("elseif") || trimmed.contains("else") ||
                    trimmed.contains("catch") || trimmed.contains("finally") || trimmed.contains("while")))

            if (inPhp && atTopLevel && pendingStartLine >= 0 && lineStartsNew) {
                val pt = pendingText.trimEnd()
                if (!statementCleanEnd(pt) && !endsWithOperator(pt)) {
                    flushPending(missingSemi = true)
                }
            }

            if (inPhp && atTopLevel && isStatementStart(trimmed) && pendingStartLine < 0) {
                pendingStartLine = idx
            }
            if (pendingStartLine >= 0) {
                pendingText = if (pendingText.isEmpty()) trimmed else pendingText + "\n" + trimmed
                pendingLastLine = idx
            }

            val ptNow = pendingText.trimEnd()
            if (pendingStartLine >= 0 && atTopLevel &&
                (ptNow.endsWith(";") || ptNow.endsWith("{") || ptNow.endsWith("}") || trimmed.endsWith("?>"))
            ) {
                flushPending(missingSemi = false)
            }

            if (code.contains("?>")) {
                if (inPhp && pendingStartLine >= 0) {
                    val pt = pendingText.trimEnd()
                    if (!statementCleanEnd(pt) && !endsWithOperator(pt)) {
                        flushPending(missingSemi = true)
                    } else {
                        flushPending(missingSemi = false)
                    }
                }
                inPhp = false
            }
        }

        if (inPhp && pendingStartLine >= 0) {
            val pt = pendingText.trimEnd()
            if (pt.isNotEmpty() && !statementCleanEnd(pt) && !endsWithOperator(pt)) {
                flushPending(missingSemi = true)
            } else {
                flushPending(missingSemi = false)
            }
        }
    }

    private fun stripCommentsKeepStrings(srcLines: List<String>): List<String> {
        val res = ArrayList<String>(srcLines.size)
        var sSingle = false
        var sDouble = false
        var sBlock = false
        var esc = false
        for (raw in srcLines) {
            val sb = StringBuilder()
            var j = 0
            while (j < raw.length) {
                val c = raw[j]
                when {
                    sBlock -> {
                        if (c == '*' && j + 1 < raw.length && raw[j + 1] == '/') { sBlock = false; j += 2 } else j++
                    }
                    sSingle -> {
                        sb.append(c)
                        if (!esc && c == '\'') sSingle = false
                        esc = c == '\\' && !esc; j++
                    }
                    sDouble -> {
                        sb.append(c)
                        if (!esc && c == '"') sDouble = false
                        esc = c == '\\' && !esc; j++
                    }
                    c == '\'' -> { sSingle = true; sb.append(c); j++ }
                    c == '"' -> { sDouble = true; sb.append(c); j++ }
                    c == '/' && j + 1 < raw.length && raw[j + 1] == '/' -> break
                    c == '#' -> break
                    c == '/' && j + 1 < raw.length && raw[j + 1] == '*' -> { sBlock = true; j += 2 }
                    else -> { sb.append(c); j++ }
                }
            }
            res.add(sb.toString())
        }
        return res
    }

    private fun isLocalRelativeRef(ref: String): Boolean {
        if (ref.isEmpty()) return false
        val low = ref.lowercase()
        if (low.startsWith("http://") || low.startsWith("https://") ||
            low.startsWith("mailto:") || low.startsWith("tel:") ||
            low.startsWith("javascript:") || low.startsWith("data:") ||
            low.startsWith("#") || low.contains("<?") || low.contains("$")
        ) return false
        return true
    }

    fun applyQuickFix(text: String, ext: String, tabSize: Int): String {
        if (ext.lowercase() == "php") {
            // v4.2.1: mirror the diagnostics logic — never append ';' to a
            // continuation line of a multi-line statement, a line inside
            // parentheses/brackets, or a line ending with an operator.
            // Group lines into statements exactly like analyzePhpStatements.
            val srcLines = text.split("\n")
            val codeLines = stripCommentsKeepStrings(srcLines)
            val result = srcLines.toMutableList()

            fun isStatementStart(t: String): Boolean =
                t.startsWith("$") || t.startsWith("echo ") || t.startsWith("echo\t") ||
                t.startsWith("print ") || t.startsWith("return ") || t.startsWith("throw ") ||
                t.startsWith("require") || t.startsWith("include") || t.startsWith("if (") ||
                t.startsWith("if(") || t.startsWith("while (") || t.startsWith("foreach (") ||
                t.startsWith("for (") || t.startsWith("switch (") || t.startsWith("unset(")

            fun endsWithOperator(t: String): Boolean =
                t.endsWith("=") || t.endsWith("==") || t.endsWith("===") || t.endsWith("!=") ||
                t.endsWith("!==") || t.endsWith("<") || t.endsWith(">") || t.endsWith("<=") ||
                t.endsWith(">=") || t.endsWith("+") || t.endsWith("-") || t.endsWith("*") ||
                t.endsWith("/") || t.endsWith("%") || t.endsWith("&&") || t.endsWith("||") ||
                t.endsWith("??") || t.endsWith("->") || t.endsWith("::") || t.endsWith(".") ||
                t.endsWith(",") || t.endsWith("=>") || t.endsWith("|") || t.endsWith("&") ||
                t.endsWith("(") || t.endsWith("[") || t.endsWith("?")

            var parenDepth = 0
            var bracketDepth = 0
            var pendingLastLine = -1
            var pendingText = ""
            var inPhp = false

            fun fixPendingIfNeeded() {
                if (pendingLastLine >= 0) {
                    val pt = pendingText.trimEnd()
                    val clean = pt.endsWith(";") || pt.endsWith("{") || pt.endsWith("}") || pt.isEmpty()
                    if (!clean && !endsWithOperator(pt)) {
                        result[pendingLastLine] = result[pendingLastLine].trimEnd() + ";"
                    }
                }
                pendingLastLine = -1
                pendingText = ""
            }

            codeLines.forEachIndexed { idx, code ->
                val trimmed = code.trim()
                if (trimmed.isEmpty()) return@forEachIndexed
                val hasOpen = Regex("""<\?(?!xml)""", RegexOption.IGNORE_CASE).containsMatchIn(code)
                if (hasOpen) inPhp = true

                var dParen = 0
                var dBracket = 0
                var q1 = false
                var q2 = false
                var e2 = false
                for (ch in code) {
                    when {
                        q1 -> { if (!e2 && ch == '\'') q1 = false; e2 = ch == '\\' && !e2 }
                        q2 -> { if (!e2 && ch == '"') q2 = false; e2 = ch == '\\' && !e2 }
                        ch == '\'' -> q1 = true
                        ch == '"' -> q2 = true
                        ch == '(' -> dParen++
                        ch == ')' -> dParen--
                        ch == '[' -> dBracket++
                        ch == ']' -> dBracket--
                    }
                }
                val depthBeforeParen = parenDepth
                val depthBeforeBracket = bracketDepth
                parenDepth = (parenDepth + dParen).coerceAtLeast(0)
                bracketDepth = (bracketDepth + dBracket).coerceAtLeast(0)
                val atTopLevel = depthBeforeParen == 0 && depthBeforeBracket == 0 &&
                    parenDepth == 0 && bracketDepth == 0

                if (inPhp && atTopLevel && pendingLastLine >= 0 && isStatementStart(trimmed)) {
                    fixPendingIfNeeded()
                }
                if (inPhp && atTopLevel && isStatementStart(trimmed) && pendingLastLine < 0) {
                    pendingLastLine = idx
                }
                if (pendingLastLine >= 0) {
                    pendingText = if (pendingText.isEmpty()) trimmed else pendingText + "\n" + trimmed
                    pendingLastLine = idx
                }
                val ptNow = pendingText.trimEnd()
                if (pendingLastLine >= 0 && atTopLevel &&
                    (ptNow.endsWith(";") || ptNow.endsWith("{") || ptNow.endsWith("}"))
                ) {
                    pendingLastLine = -1
                    pendingText = ""
                }
                if (code.contains("?>")) {
                    fixPendingIfNeeded()
                    inPhp = false
                }
            }
            fixPendingIfNeeded()
            return result.joinToString("\n")
        }
        return CodeFormatter.format(text, ext, tabSize)
    }
}
